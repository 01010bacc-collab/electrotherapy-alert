package com.rehab.electrotherapy

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class EmergencyAlertActivity : AppCompatActivity() {

    private lateinit var tvDeviceList: TextView
    private lateinit var tvTimestamp: TextView
    private lateinit var tvAlertBadge: TextView
    private var pulseAnimator: ObjectAnimator? = null

    private val alertReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                AlertMonitorService.BROADCAST_ALERT_UPDATE -> {
                    val names = intent.getStringArrayExtra(AlertMonitorService.EXTRA_DEVICE_NAMES)
                    if (names != null && names.isNotEmpty()) {
                        updateDeviceDisplay(names)
                    }
                }
                AlertMonitorService.BROADCAST_ALERT_CLEARED -> {
                    finish()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableLockScreenDisplay()
        setContentView(R.layout.activity_emergency_alert)

        tvDeviceList = findViewById(R.id.tvDeviceList)
        tvTimestamp = findViewById(R.id.tvTimestamp)
        tvAlertBadge = findViewById(R.id.tvAlertBadge)

        val btnOpenConsole: Button = findViewById(R.id.btnOpenConsole)
        val btnMuteLocal: Button = findViewById(R.id.btnMuteLocal)

        val initialNames = intent.getStringArrayExtra(AlertMonitorService.EXTRA_DEVICE_NAMES)
        if (initialNames != null && initialNames.isNotEmpty()) {
            updateDeviceDisplay(initialNames)
        }

        btnOpenConsole.setOnClickListener {
            muteServiceVibration()
            val mainIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            startActivity(mainIntent)
            finish()
        }

        btnMuteLocal.setOnClickListener {
            muteServiceVibration()
            finish()
        }

        startPulseAnimation()
        registerAlertReceiver()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val names = intent.getStringArrayExtra(AlertMonitorService.EXTRA_DEVICE_NAMES)
        if (names != null && names.isNotEmpty()) {
            updateDeviceDisplay(names)
        }
    }

    override fun onDestroy() {
        pulseAnimator?.cancel()
        try {
            unregisterReceiver(alertReceiver)
        } catch (_: Exception) {
        }
        super.onDestroy()
    }

    private fun updateDeviceDisplay(names: Array<String>) {
        tvDeviceList.text = names.joinToString("\n") { "• $it" }
        val timeText = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        tvTimestamp.text = "警訊觸發時間：$timeText（共 ${names.size} 台儀器）"
    }

    private fun muteServiceVibration() {
        val muteIntent = Intent(this, AlertMonitorService::class.java).apply {
            action = AlertMonitorService.ACTION_MUTE_LOCAL
        }
        startService(muteIntent)
    }

    private fun enableLockScreenDisplay() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
            val km = getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            km.requestDismissKeyguard(this, null)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD
            )
        }
    }

    private fun startPulseAnimation() {
        pulseAnimator = ObjectAnimator.ofFloat(tvAlertBadge, "alpha", 1f, 0.35f).apply {
            duration = 550L
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            start()
        }
    }

    private fun registerAlertReceiver() {
        val filter = IntentFilter().apply {
            addAction(AlertMonitorService.BROADCAST_ALERT_UPDATE)
            addAction(AlertMonitorService.BROADCAST_ALERT_CLEARED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(alertReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(alertReceiver, filter)
        }
    }
}
