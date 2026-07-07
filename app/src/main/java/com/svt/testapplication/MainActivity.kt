package com.svt.testapplication

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File

class MainActivity : AppCompatActivity() {

    // ---------- Views ----------
    private lateinit var root: LinearLayout
    private lateinit var topBar: LinearLayout
    private lateinit var centerArea: LinearLayout
    private lateinit var bottomBar: LinearLayout

    private lateinit var customKeywordLabel: TextView
    private lateinit var etKeyword: EditText

    private lateinit var tileEmergency: LinearLayout
    private lateinit var tilePlay: LinearLayout
    private lateinit var tileFake: LinearLayout
    private lateinit var tileLocate: LinearLayout

    private lateinit var navMic: ImageView

    // ---------- State ----------
    private var player: MediaPlayer? = null
    private var serviceRunning = false

    // Permissions used by the service features
    private val reqPermissions = mutableListOf(
        Manifest.permission.RECORD_AUDIO,
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.SEND_SMS,
        Manifest.permission.CALL_PHONE,
        Manifest.permission.WAKE_LOCK
    ).apply {
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    // ---------- Palettes ----------
    private data class SgPalette(
        val name: String,
        val bgColor: Int,
        val accent: Int,
        val editBgRes: Int,
        val micBgRes: Int
    )

    private fun paletteNeutral() = SgPalette(
        name = "neutral",
        bgColor = getColorCompat(R.color.sg_blue_primary),
        accent = getColorCompat(R.color.sg_blue_accent),
        editBgRes = R.drawable.edit_text_bg_blue,
        micBgRes = R.drawable.circle_button_blue
    )

    private fun paletteListening() = SgPalette(
        name = "listening",
        bgColor = getColorCompat(R.color.sg_green_primary),
        accent = getColorCompat(R.color.sg_green_accent),
        editBgRes = R.drawable.edit_text_bg_green,
        micBgRes = R.drawable.circle_button_green
    )

    private fun paletteEmergency() = SgPalette(
        name = "emergency",
        bgColor = getColorCompat(R.color.sg_red_primary),
        accent = getColorCompat(R.color.sg_red_accent),
        editBgRes = R.drawable.edit_text_bg_red,
        micBgRes = R.drawable.circle_button_red
    )

    // ---------- Lifecycle ----------
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        wireKeywordPersistence()
        wireTiles()
        wireMicButton()

        // Start in NEUTRAL (blue)
        applyPalette(paletteNeutral())
    }

    override fun onResume() {
        super.onResume()
        val filter = IntentFilter(EmergencyListenerService.ACTION_STATE)

        // Safer cross-API way (uses flags automatically on 33+)
        ContextCompat.registerReceiver(
            /* context = */ this,
            /* receiver = */ stateReceiver,
            /* filter = */ filter,
            /* flags = */ if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                Context.RECEIVER_NOT_EXPORTED   // app-internal broadcast
            else
                0
        )
    }

    override fun onPause() {
        // Avoid IllegalArgumentException if not registered for some reason
        try { unregisterReceiver(stateReceiver) } catch (_: Exception) {}
        super.onPause()
    }

    override fun onStop() {
        super.onStop()
        player?.run {
            try { stop() } catch (_: Exception) {}
            try { release() } catch (_: Exception) {}
        }
        player = null
    }

    // ---------- Binding / Wiring ----------
    private fun bindViews() {
        root = findViewById(R.id.main_root)
        topBar = findViewById(R.id.topBar)
        centerArea = findViewById(R.id.centerArea)
        bottomBar = findViewById(R.id.bottomBar)

        customKeywordLabel = findViewById(R.id.customKeywordLabel)
        etKeyword = findViewById(R.id.customKeywordInput)

        tileEmergency = findViewById(R.id.tileEmergency)
        tilePlay = findViewById(R.id.tilePlay)
        tileFake = findViewById(R.id.tileFake)
        tileLocate = findViewById(R.id.tileLocate)

        navMic = findViewById(R.id.navMic)
    }

    private fun wireKeywordPersistence() {
        etKeyword.setText(Prefs.getKeyword(this) ?: "help")
        etKeyword.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val k = (s?.toString() ?: "").trim()
                if (k.isNotEmpty()) Prefs.setKeyword(this@MainActivity, k)
            }
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
        })
    }

    private fun wireTiles() {
        tileEmergency.setOnClickListener {
            startActivity(Intent(this, EmergencyContactActivity::class.java))
        }
        tilePlay.setOnClickListener { playLastRecording() }
        tileFake.setOnClickListener {
            FakeCallNotificationHelper.postIncomingCall(
                this,
                callerName = "Alex Johnson",
                callerNumber = "+44 7700 900123"
            )
        }
        tileLocate.setOnClickListener { openPoliceNearbyInMaps() }
    }

    private fun wireMicButton() {
        navMic.setOnClickListener { toggleService() }
    }

    // ---------- Broadcast: react to service state ----------
    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val st = intent?.getStringExtra(EmergencyListenerService.EXTRA_STATE) ?: return
            when (st) {
                EmergencyListenerService.STATE_LISTENING -> {
                    serviceRunning = true
                    applyPalette(paletteListening())
                }
                EmergencyListenerService.STATE_EMERGENCY -> {
                    serviceRunning = true
                    applyPalette(paletteEmergency())
                }
                EmergencyListenerService.STATE_IDLE -> {
                    serviceRunning = false
                    applyPalette(paletteNeutral())
                }
            }
        }
    }

    // ---------- Service control ----------
    private fun toggleService() {
        if (serviceRunning) {
            stopService(Intent(this, EmergencyListenerService::class.java))
            serviceRunning = false
            applyPalette(paletteNeutral())
            Toast.makeText(this, "Service stopped", Toast.LENGTH_SHORT).show()
        } else {
            requestAllPermissionsThen {
                ContextCompat.startForegroundService(
                    this, Intent(this, EmergencyListenerService::class.java)
                )
                serviceRunning = true
                applyPalette(paletteListening())
                Toast.makeText(this, "Service started", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun requestAllPermissionsThen(onAllGranted: () -> Unit) {
        val missing = reqPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) onAllGranted()
        else ActivityCompat.requestPermissions(this, missing.toTypedArray(), 1001)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001) {
            val allGranted = grantResults.all { it == PackageManager.PERMISSION_GRANTED }
            if (allGranted) {
                ContextCompat.startForegroundService(
                    this, Intent(this, EmergencyListenerService::class.java)
                )
                serviceRunning = true
                applyPalette(paletteListening())
                Toast.makeText(this, "Permissions granted, service started", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Please allow all permissions", Toast.LENGTH_LONG).show()
            }
        }
    }

    // ---------- Palette application ----------
    private fun applyPalette(p: SgPalette) {
        // Color the main content (center) + full root; keep top/bottom custom drawables as-is
        root.setBackgroundColor(p.bgColor)
        centerArea.setBackgroundColor(p.bgColor)

        // Keyword styling
        customKeywordLabel.setTextColor(p.accent)
        etKeyword.setBackgroundResource(p.editBgRes)
        etKeyword.setTextColor(getColorCompat(R.color.sg_black))
        etKeyword.setHintTextColor(adjustAlpha(p.accent, 0.55f))

        // Mic ring + icon
        navMic.setBackgroundResource(p.micBgRes)
        when (p.name) {
            "neutral" -> navMic.setImageResource(R.drawable.baseline_mic_off_24)
            "listening", "emergency" -> navMic.setImageResource(R.drawable.baseline_mic_on_24)
        }

        // Tint mic + first icon in each tile
        tint(navMic, p.accent)
        tintFirstImageIn(tileEmergency, p.accent)
        tintFirstImageIn(tilePlay, p.accent)
        tintFirstImageIn(tileFake, p.accent)
        tintFirstImageIn(tileLocate, p.accent)
    }

    private fun tint(iv: ImageView, color: Int) {
        iv.setColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN)
    }

    private fun tintFirstImageIn(tile: LinearLayout, color: Int) {
        (tile.getChildAt(0) as? ImageView)?.let { tint(it, color) }
    }

    private fun getColorCompat(resId: Int) = ContextCompat.getColor(this, resId)

    private fun adjustAlpha(color: Int, factor: Float): Int {
        val a = (android.graphics.Color.alpha(color) * factor).toInt()
        val r = android.graphics.Color.red(color)
        val g = android.graphics.Color.green(color)
        val b = android.graphics.Color.blue(color)
        return android.graphics.Color.argb(a, r, g, b)
    }

    // ---------- Helpers ----------
    private fun playLastRecording() {
        try {
            player?.run { try { stop() } catch (_: Exception) {}; release() }
            player = null

            val dir = File(getExternalFilesDir(null), "silent_guardian")
            val last = dir.listFiles()
                ?.filter { it.isFile && it.extension.equals("m4a", true) }
                ?.maxByOrNull { it.lastModified() }

            if (last == null) {
                Toast.makeText(this, "No recordings yet.", Toast.LENGTH_SHORT).show()
                return
            }

            player = MediaPlayer().apply {
                setDataSource(last.absolutePath)
                setOnPreparedListener { it.start() }
                setOnCompletionListener {
                    it.release()
                    if (player === it) player = null
                    Toast.makeText(this@MainActivity, "Playback finished", Toast.LENGTH_SHORT).show()
                }
                setOnErrorListener { mp, _, _ ->
                    mp.release()
                    if (player === mp) player = null
                    Toast.makeText(this@MainActivity, "Failed to play recording", Toast.LENGTH_SHORT).show()
                    true
                }
                prepareAsync()
            }

            Toast.makeText(this, "Playing: ${last.name}", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            player?.run { try { release() } catch (_: Exception) {} }
            player = null
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openPoliceNearbyInMaps() {
        val query = Uri.encode("police station")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$query"))
            .setPackage("com.google.android.apps.maps")
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.google.com/maps/search/?api=1&query=$query")
                )
            )
        }
    }
}