package com.svt.testapplication

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

object FakeCallNotificationHelper {
    const val CHANNEL_ID = "fake_call_channel"
    const val INCOMING_NOTIF_ID = 9001

    fun createChannelIfNeeded(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "Fake call", NotificationManager.IMPORTANCE_HIGH)
            nm.createNotificationChannel(ch)
        }
    }

    fun postIncomingCall(ctx: Context, callerName: String, callerNumber: String) {
        createChannelIfNeeded(ctx)

        val intent = Intent(ctx, FakeCallActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(FakeCallActivity.EXTRA_CALLER_NAME, callerName)
            putExtra(FakeCallActivity.EXTRA_CALLER_NUMBER, callerNumber)
        }

        val fullPi = PendingIntent.getActivity(
            ctx, 111, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val nb = NotificationCompat.Builder(ctx, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_call_incoming)
            .setContentTitle("Incoming call")
            .setContentText("$callerName\n$callerNumber")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setAutoCancel(true)
            .setFullScreenIntent(fullPi, true)

        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(INCOMING_NOTIF_ID, nb.build())
    }
}