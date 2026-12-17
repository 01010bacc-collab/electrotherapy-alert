package com.rehab.electrotherapy

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED &&
            AlertPreferences.isMonitoringEnabled(context)
        ) {
            val serviceIntent = Intent(context, AlertMonitorService::class.java).apply {
                action = AlertMonitorService.ACTION_START
            }
            ContextCompat.startForegroundService(context, serviceIntent)
        }
    }
}
