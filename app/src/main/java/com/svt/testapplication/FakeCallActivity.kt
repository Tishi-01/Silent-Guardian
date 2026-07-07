package com.svt.testapplication

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Bundle
import android.os.Vibrator
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class FakeCallActivity : AppCompatActivity() {

    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Show over lock screen / turn screen on
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )

        setContentView(R.layout.activity_fake_call)

        val caller = intent.getStringExtra(EXTRA_CALLER_NAME) ?: "Unknown caller"
        val number = intent.getStringExtra(EXTRA_CALLER_NUMBER) ?: ""

        findViewById<TextView>(R.id.tvCallerName).text = caller
        findViewById<TextView>(R.id.tvCallerNumber).text = number
        findViewById<ImageView>(R.id.ivAvatar).setImageResource(R.mipmap.ic_launcher)

        startRinging()

        findViewById<Button>(R.id.btnAccept).setOnClickListener {
            stopRinging()
            // clear incoming notification if present
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .cancel(FakeCallNotificationHelper.INCOMING_NOTIF_ID)

            startActivity(Intent(this, FakeInCallActivity::class.java).apply {
                putExtra(EXTRA_CALLER_NAME, caller)
                putExtra(EXTRA_CALLER_NUMBER, number)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            finish()
        }

        findViewById<Button>(R.id.btnDecline).setOnClickListener {
            stopRinging()
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .cancel(FakeCallNotificationHelper.INCOMING_NOTIF_ID)
            finish()
        }
    }

    private fun startRinging() {
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ringtone = RingtoneManager.getRingtone(this, uri).apply {
                isLooping = true
                play()
            }
        } catch (_: Exception) {}
        try {
            vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            val pattern = longArrayOf(0, 600, 400) // vibrate, pause
            vibrator?.vibrate(pattern, 0)
        } catch (_: Exception) {}
    }

    private fun stopRinging() {
        try { ringtone?.stop() } catch (_: Exception) {}
        ringtone = null
        try { vibrator?.cancel() } catch (_: Exception) {}
        vibrator = null
    }

    override fun onDestroy() {
        stopRinging()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CALLER_NAME = "extra_caller_name"
        const val EXTRA_CALLER_NUMBER = "extra_caller_number"
    }
}