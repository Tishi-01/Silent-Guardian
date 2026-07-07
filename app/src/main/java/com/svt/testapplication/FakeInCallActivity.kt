package com.svt.testapplication

import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class FakeInCallActivity : AppCompatActivity() {

    private var player: MediaPlayer? = null
    private lateinit var tvTimer: TextView
    private val handler = Handler(Looper.getMainLooper())
    private var startMs = 0L
    private val tick = object : Runnable {
        override fun run() {
            val sec = ((System.currentTimeMillis() - startMs) / 1000).toInt()
            tvTimer.text = String.format("%02d:%02d", sec / 60, sec % 60)
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_fake_incall)

        val caller = intent.getStringExtra(FakeCallActivity.EXTRA_CALLER_NAME) ?: "Caller"
        val number = intent.getStringExtra(FakeCallActivity.EXTRA_CALLER_NUMBER) ?: ""

        findViewById<TextView>(R.id.tvInCallName).text = "$caller\n$number"
        tvTimer = findViewById(R.id.tvTimer)

        findViewById<Button>(R.id.btnEndCall).setOnClickListener {
            stopPlayback()
            finish()
        }

        startPlayback()
    }

    private fun startPlayback() {
        // plays res/raw/fakecall_audio.mp3
        player = MediaPlayer.create(this, R.raw.fakecall_audio)
        player?.setOnCompletionListener {
            stopPlayback()
            finish()
        }
        player?.start()
        startMs = System.currentTimeMillis()
        handler.post(tick)
    }

    private fun stopPlayback() {
        try { player?.stop() } catch (_: Exception) {}
        try { player?.release() } catch (_: Exception) {}
        player = null
        handler.removeCallbacksAndMessages(null)
    }

    override fun onDestroy() {
        stopPlayback()
        super.onDestroy()
    }
}