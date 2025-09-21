package com.svt.testapplication

import android.Manifest
import android.app.*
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

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        Log.d("SGuard", "Service onCreate()")
        createNotificationChannel()
        startForeground(NOTIF_ID, buildNotification("Listening for keyword…"))
        initRecognizer()
        startListening()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d("SGuard", "onStartCommand action=${intent?.action}")
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TEST -> {
                onKeywordDetected() // simulate
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopListening()
        stopRecordingQuietly()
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

                override fun onPartialResults(partials: Bundle?) {
                    checkBundle(partials)
                }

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
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)

            // Keep a session alive longer -> fewer restarts (less mic chime)
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                5000
            )
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                5000
            )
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
        } catch (_: Exception) {
        }
    }

    private fun restartListening(delayMs: Long = 300) {
        if (cancelListenRestart || handlingEmergency) return
        mainHandler.postDelayed({
            try {
                speechRecognizer?.cancel()
                speechRecognizer?.startListening(recognizerIntent)
            } catch (_: Exception) {
                if (!cancelListenRestart && !handlingEmergency) restartListening(delayMs)
            }
        }, delayMs)
    }

    private fun checkBundle(bundle: Bundle?) {
        val matches =
            bundle?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: return
        Log.d("SGuard", "Heard: $matches")
        if (matches.any { it.contains(keyword, ignoreCase = true) }) onKeywordDetected()
    }

    // -------------- Emergency flow --------------

    private fun onKeywordDetected() {
        if (handlingEmergency) return
        handlingEmergency = true
        cancelListenRestart = true
        updateNotif("Keyword detected — recording & notifying")

        startRecording()
        getLocationThenNotify()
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
            mediaRecorder?.apply {
                stop()
                reset()
                release()
            }
        } catch (_: Exception) {
        }
        mediaRecorder = null
    }

    private fun getLocationThenNotify() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            sendSms(null)
            placeCall()
            finishCycle()
            return
        }
        val cts = CancellationTokenSource()
        fused.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
            .addOnSuccessListener { loc ->
                val pair = loc?.let { it.latitude to it.longitude }
                sendSms(pair)
                placeCall()
                finishCycle()
            }
            .addOnFailureListener {
                sendSms(null)
                placeCall()
                finishCycle()
            }
    }

    private fun sendSms(coords: Pair<Double, Double>?) {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            updateNotif("Missing SEND_SMS permission")
            return
        }
        val map =
            coords?.let { "https://www.google.com/maps?q=${it.first},${it.second}" }
                ?: "Location unavailable"
        val msg = "EMERGENCY! I need help. Location: $map"
        try {
            SmsManager.getDefault().sendTextMessage(phoneNumber, null, msg, null, null)
            updateNotif("SMS sent to $phoneNumber")
        } catch (_: Exception) {
            updateNotif("Failed to send SMS")
        }
    }

    // ====== Minimal additions to improve CALL reliability (no behavior break) ======
    private fun placeCall() {
        val uri = Uri.parse("tel:$phoneNumber")
        val call = Intent(Intent.ACTION_CALL, uri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val dial = Intent(Intent.ACTION_DIAL, uri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

        try {
            if (ActivityCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE)
                == PackageManager.PERMISSION_GRANTED
            ) {
                startActivity(call) // may be blocked by some OEMs in background
                updateNotif("Calling $phoneNumber …")
            } else {
                startActivity(dial)
                updateNotif("Open dialer for $phoneNumber")
            }
        } catch (e: Exception) {
            // Post a user-tap ‘Call Now’ action (always works)
            postCallActionNotification(uri)
            updateNotif("Tap 'Call Now' to place call")
            Log.e("SGuard", "placeCall failed: ${e.message}")
        }
    }

    private fun postCallActionNotification(uri: Uri) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val callPi = PendingIntent.getActivity(
            this, 101,
            Intent(Intent.ACTION_CALL, uri)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val nb = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_outgoing)
            .setContentTitle("Silent Guardian")
            .setContentText("Tap to call $phoneNumber now")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(android.R.drawable.sym_call_outgoing, "Call Now", callPi)
        nm.notify(1002, nb.build())
    }
    // ==============================================================================

    private fun finishCycle() {
        mainHandler.postDelayed({
            stopRecordingQuietly()
            handlingEmergency = false
            cancelListenRestart = false
            updateNotif("Listening for \"$keyword\" …")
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

    private fun buildNotification(text: String): Notification {
        val stopIntent =
            Intent(this, EmergencyListenerService::class.java).apply { action = ACTION_STOP }
        val stopPi =
            PendingIntent.getService(this, 0, stopIntent, PendingIntent.FLAG_IMMUTABLE)

        // Extra convenience: Call Now action in the persistent notif too
        val callUri = Uri.parse("tel:$phoneNumber")
        val callPi = PendingIntent.getActivity(
            this, 102,
            Intent(Intent.ACTION_CALL, callUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Silent Guardian")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_lock_silent_mode_off)
            .setOngoing(true)
            .addAction(android.R.drawable.sym_call_outgoing, "Call Now", callPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPi)
            .build()
    }

    private fun updateNotif(text: String) {
        (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
            .notify(NOTIF_ID, buildNotification(text))
    }
}