package com.svt.testapplication

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import android.media.MediaPlayer
import java.io.File

class MainActivity : AppCompatActivity() {

    private lateinit var etKeyword: EditText
    private lateinit var etPhone: EditText
    private lateinit var btnStart: Button
    private lateinit var btnStop: Button
    private lateinit var btnTest: Button
    private var player: MediaPlayer? = null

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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        findViewById<Button>(R.id.btnPlayLast).setOnClickListener {
            playLastRecording()
        }

        etKeyword = findViewById(R.id.etKeyword)
        etPhone = findViewById(R.id.etPhone)
        btnStart = findViewById(R.id.btnStart)
        btnStop = findViewById(R.id.btnStop)
        btnTest = findViewById(R.id.btnTest)

        // Load saved values
        etKeyword.setText(Prefs.getKeyword(this) ?: "help")
        etPhone.setText(Prefs.getPhone(this) ?: "112")

        btnStart.setOnClickListener {
            saveInputs()
            requestAllPermissionsThen {
                startService(Intent(this, EmergencyListenerService::class.java))
                Toast.makeText(this, "Service started", Toast.LENGTH_SHORT).show()
            }
        }

        btnStop.setOnClickListener {
            stopService(Intent(this, EmergencyListenerService::class.java))
            Toast.makeText(this, "Service stopped", Toast.LENGTH_SHORT).show()
        }

        btnTest.setOnClickListener {
            saveInputs()
            requestAllPermissionsThen {
                val i = Intent(this, EmergencyListenerService::class.java)
                i.action = EmergencyListenerService.ACTION_TEST
                startService(i)
            }
        }
    }

    private fun playLastRecording() {
        try {
            // Stop any existing playback first
            player?.run {
                stop()
                release()
            }
            player = null

            // Look for the newest .m4a in /Android/data/<pkg>/files/silent_guardian
            val dir = File(getExternalFilesDir(null), "silent_guardian")
            if (!dir.exists()) {
                Toast.makeText(this, "No recordings yet.", Toast.LENGTH_SHORT).show()
                return
            }
            val last = dir.listFiles()
                ?.filter { it.isFile && it.extension.equals("m4a", ignoreCase = true) }
                ?.maxByOrNull { it.lastModified() }

            if (last == null) {
                Toast.makeText(this, "No recordings found.", Toast.LENGTH_SHORT).show()
                return
            }

            // Play in-app using MediaPlayer (no FileProvider needed)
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
            player?.release()
            player = null
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onStop() {
        super.onStop()
        player?.run {
            try { stop() } catch (_: Exception) {}
            release()
        }
        player = null
    }

    private fun saveInputs() {
        val k = etKeyword.text?.toString()?.trim().orEmpty()
        val p = etPhone.text?.toString()?.trim().orEmpty()
        Prefs.setKeyword(this, if (k.isEmpty()) "help" else k)
        Prefs.setPhone(this, if (p.isEmpty()) "112" else p)
    }

    private fun requestAllPermissionsThen(onAllGranted: () -> Unit) {
        val missing = reqPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            onAllGranted()
        } else {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 1001)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001) {
            val allGranted = grantResults.all { it == PackageManager.PERMISSION_GRANTED }
            if (allGranted) {
                startService(Intent(this, EmergencyListenerService::class.java))
                Toast.makeText(this, "Permissions granted, service started", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Please allow all permissions", Toast.LENGTH_LONG).show()
            }
        }
    }
}