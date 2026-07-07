package com.svt.testapplication

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.*
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.telephony.SmsManager
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import java.io.File

class EmergencyListenerService : Service() {

    companion object {
        const val CHANNEL_ID = "silent_guardian_channel"
        const val NOTIF_ID = 1

        const val ACTION_STOP = "ACTION_STOP_SERVICE"
        const val ACTION_TEST = "ACTION_TEST_EMERGENCY"

        // UI state broadcast -> MainActivity listens and recolors
        const val ACTION_STATE = "com.svt.testapplication.SG_STATE"
        const val EXTRA_STATE = "state"
        const val STATE_LISTENING = "listening"  // mic ON, waiting for keyword
        const val STATE_EMERGENCY = "emergency"  // keyword detected, handling
        const val STATE_IDLE = "idle"            // service stopped

        private const val DEFAULT_NUMBER = "112"
        private const val DEFAULT_KEYWORD = "help"
        private const val RECORD_SECONDS: Long = 45
    }

    private var speechRecognizer: SpeechRecognizer? = null
    private lateinit var recognizerIntent: Intent
    private val mainHandler = Handler(Looper.getMainLooper())
    private var cancelListenRestart = false

    private var mediaRecorder: MediaRecorder? = null
    private var handlingEmergency = false

    private val fused by lazy { LocationServices.getFusedLocationProviderClient(this) }

    private val phoneNumber: String
        get() = Prefs.getPhone(this) ?: DEFAULT_NUMBER
    private val keyword: String
        get() = Prefs.getKeyword(this) ?: DEFAULT_KEYWORD

    // ---- Broadcast UI state to MainActivity ----
    private fun broadcastState(state: String) {
        sendBroadcast(Intent(ACTION_STATE).putExtra(EXTRA_STATE, state).setPackage(packageName))
    }

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        Log.d("SGuard", "Service onCreate()")
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification("Listening for keyword…"))
        initRecognizer()
        startListening() // will broadcast LISTENING when started
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d("SGuard", "onStartCommand action=${intent?.action}")
        when (intent?.action) {
            ACTION_STOP -> {
                // Tell UI we’re going idle, then stop
                broadcastState(STATE_IDLE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TEST -> onKeywordDetected() // simulate
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopListening()
        stopRecordingQuietly()
        broadcastState(STATE_IDLE)
        super.onDestroy()
    }

    // ---------------- Speech ----------------

    private fun initRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            updateNotif("Speech recognition not available")
            return
        }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onPartialResults(partials: Bundle?) { checkBundle(partials) }

                override fun onResults(results: Bundle?) {
                    checkBundle(results)
                    if (!handlingEmergency) restartListening(1500)
                }

                override fun onError(error: Int) {
                    val delay = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> 1200L
                        else -> 2000L
                    }
                    Log.e("SGuard", "Recognizer error=$error; restart in $delay ms")
                    if (!handlingEmergency) restartListening(delay)
                }
            })
        }

        recognizerIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 5000)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 5000)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 30000)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
    }

    private fun startListening() {
        if (speechRecognizer == null) initRecognizer()
        if (speechRecognizer == null) return
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            updateNotif("Missing RECORD_AUDIO permission")
            return
        }
        try {
            speechRecognizer?.startListening(recognizerIntent)
            updateNotif("Listening for \"$keyword\" …")
            broadcastState(STATE_LISTENING)
        } catch (e: Exception) {
            Log.d("SGuard", "startListening exception: ${e.message}")
            restartListening(800)
        }
    }

    private fun stopListening() {
        try {
            cancelListenRestart = true
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
            speechRecognizer = null
        } catch (_: Exception) {}
    }

    private fun restartListening(delayMs: Long = 300) {
        if (cancelListenRestart || handlingEmergency) return
        mainHandler.postDelayed({
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.startListening(recognizerIntent)
                updateNotif("Listening for \"$keyword\" …")
                broadcastState(STATE_LISTENING)
            } catch (_: Exception) {
                if (!cancelListenRestart && !handlingEmergency) restartListening(delayMs)
            }
        }, delayMs)
    }

    private fun checkBundle(bundle: Bundle?) {
        val matches = bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: return
        Log.d("SGuard", "Heard: $matches")
        if (matches.any { it.contains(keyword, ignoreCase = true) }) onKeywordDetected()
    }

    // -------------- Emergency flow --------------

    private fun onKeywordDetected() {
        if (handlingEmergency) return
        handlingEmergency = true
        cancelListenRestart = true
        updateNotif("Keyword detected — recording, call options & SMS")
        broadcastState(STATE_EMERGENCY)

        startRecording()

        // Show CALL options immediately (no auto-call)
        postEmergencyCallOptions()

        // Get location, then AUTO-SEND SMS in background to all saved numbers
        getLocationThenSendSmsToAll()
    }

    private fun startRecording() {
        try {
            val dir = File(getExternalFilesDir(null), "silent_guardian").apply { mkdirs() }
            val out = File(dir, "emergency_${System.currentTimeMillis()}.m4a")
            mediaRecorder = MediaRecorder().apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setOutputFile(out.absolutePath)
                prepare()
                start()
            }
        } catch (_: Exception) {
            updateNotif("Recording failed")
        }
    }

    private fun stopRecordingQuietly() {
        try {
            mediaRecorder?.apply { stop(); reset(); release() }
        } catch (_: Exception) {}
        mediaRecorder = null
    }

    // --- Get location, then AUTO-send SMS to all saved numbers ---
    private fun getLocationThenSendSmsToAll() {
        val recipients = Prefs.getSmsList(this)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (recipients.isEmpty()) {
            updateNotif("No SMS recipients saved")
            finishCycle()
            return
        }

        val base = "EMERGENCY! I need help."

        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            val msg = "$base Location: permission not granted."
            sendSmsToAll(msg, recipients)
            finishCycle()
            return
        }

        val cts = CancellationTokenSource()
        fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
            .addOnSuccessListener { loc ->
                val msg = if (loc != null) {
                    val map = "https://www.google.com/maps?q=${loc.latitude},${loc.longitude}"
                    "$base Location: $map"
                } else {
                    "$base Location: unavailable"
                }
                sendSmsToAll(msg, recipients)
                finishCycle()
            }
            .addOnFailureListener {
                val msg = "$base Location: unavailable"
                sendSmsToAll(msg, recipients)
                finishCycle()
            }
    }

    // --- AUTO-send to all recipients using SmsManager (multipart-safe) ---
    private fun sendSmsToAll(messageBody: String, recipients: List<String>) {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            updateNotif("Missing SEND_SMS permission")
            return
        }

        val sms = SmsManager.getDefault()
        var sent = 0
        var failed = 0

        recipients.forEach { to ->
            try {
                val parts = sms.divideMessage(messageBody)
                if (parts.size > 1) {
                    sms.sendMultipartTextMessage(to, null, parts, null, null)
                } else {
                    sms.sendTextMessage(to, null, messageBody, null, null)
                }
                sent++
            } catch (e: Exception) {
                Log.e("SGuard", "SMS to $to failed: ${e.message}")
                failed++
            }
        }

        val summary = buildString {
            append("SMS sent to $sent contact")
            if (sent != 1) append("s")
            if (failed > 0) append(" ($failed failed)")
            append(".")
        }
        postToastNotif(summary)
    }

    /** Shows the call options notification (Call saved contact or Call 112). */
    private fun postEmergencyCallOptions() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val contact = phoneNumber
        val emer = "112"

        fun callPendingIntent(number: String, reqCode: Int): PendingIntent {
            val uri = Uri.parse("tel:$number")
            val canCall = ActivityCompat.checkSelfPermission(
                this, Manifest.permission.CALL_PHONE
            ) == PackageManager.PERMISSION_GRANTED

            val intent = (if (canCall) {
                Intent(Intent.ACTION_CALL, uri)
            } else {
                Intent(Intent.ACTION_DIAL, uri)
            }).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

            return PendingIntent.getActivity(
                this, reqCode, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
        }

        val callContactPi = callPendingIntent(contact, 201)
        val call112Pi = callPendingIntent(emer, 202)

        val nb = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_outgoing)
            .setContentTitle("Emergency options")
            .setContentText("Keyword detected. Choose who to call.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(android.R.drawable.sym_call_outgoing, "Call $contact", callContactPi)
            .addAction(android.R.drawable.sym_call_outgoing, "Call 112", call112Pi)

        nm.notify(1003, nb.build())
    }

    private fun finishCycle() {
        mainHandler.postDelayed({
            stopRecordingQuietly()
            handlingEmergency = false
            cancelListenRestart = false
            updateNotif("Listening for \"$keyword\" …")
            broadcastState(STATE_LISTENING)
            restartListening(800)
        }, RECORD_SECONDS * 1000)
    }

    // ---------------- Notifications ----------------

    private fun createNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Silent Guardian",
                NotificationManager.IMPORTANCE_HIGH
            )
        )
    }

    /** Persistent foreground notification — only Stop button */
    private fun buildNotification(text: String): Notification {
        val stopIntent =
            Intent(this, EmergencyListenerService::class.java).apply { action = ACTION_STOP }
        val stopPi =
            PendingIntent.getService(this, 0, stopIntent, PendingIntent.FLAG_IMMUTABLE)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Silent Guardian")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPi)
            .build()
    }

    private fun updateNotif(text: String) {
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(NOTIF_ID, buildNotification(text))
    }

    private fun postToastNotif(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val nb = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle("Silent Guardian")
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify(1005, nb)
    }
}