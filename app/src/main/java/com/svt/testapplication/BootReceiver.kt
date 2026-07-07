package com.svt.testapplication

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == "android.intent.action.BOOT_COMPLETED") {
            Log.d("SGuard", "BOOT_COMPLETED received")
            // Auto-start if you want:
            // context.startForegroundService(Intent(context, EmergencyListenerService::class.java))
        }
    }
}