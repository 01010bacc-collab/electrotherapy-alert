package com.rehab.electrotherapy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

class AlertMonitorService : Service() {

    companion object {
        const val CHANNEL_MONITOR = "electro_monitor_channel"
        const val CHANNEL_EMERGENCY = "electro_emergency_channel"
        const val NOTIF_MONITOR_ID = 1001
        const val NOTIF_EMERGENCY_ID = 2002

        const val ACTION_START = "com.rehab.electrotherapy.ACTION_START"
        const val ACTION_STOP = "com.rehab.electrotherapy.ACTION_STOP"
        const val ACTION_MUTE_LOCAL = "com.rehab.electrotherapy.ACTION_MUTE_LOCAL"
        const val ACTION_TEST_ALERT = "com.rehab.electrotherapy.ACTION_TEST_ALERT"

        const val BROADCAST_ALERT_UPDATE = "com.rehab.electrotherapy.ALERT_UPDATE"
        const val BROADCAST_ALERT_CLEARED = "com.rehab.electrotherapy.ALERT_CLEARED"
        const val EXTRA_DEVICE_NAMES = "device_names"
        const val EXTRA_IS_TEST = "is_test"

        @Volatile
        var isRunning: Boolean = false
            private set
    }

    private val executor = Executors.newSingleThreadScheduledExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private var pollFuture: ScheduledFuture<*>? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private var lastUpdatedAt: Long = 0L
    private var currentRedSignature: String = ""
    private var silencedSignature: String = ""
    private var isVibrating: Boolean = false
    private var isTestMode: Boolean = false

    override fun onCreate() {
        super.onCreate()
        createChannels()
        acquireWakeLock()
        isRunning = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                AlertPreferences.setMonitoringEnabled(this, false)
                stopAlertEffects()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_MUTE_LOCAL -> {
                silencedSignature = currentRedSignature
                isTestMode = false
                stopVibration()
                cancelEmergencyNotification()
                sendBroadcast(Intent(BROADCAST_ALERT_CLEARED).setPackage(packageName))
                return START_STICKY
            }
            ACTION_TEST_ALERT -> {
                startForegroundWithNotification()
                ensurePollingStarted()
                mainHandler.postDelayed({
                    triggerTestAlert()
                }, 4000L)
                return START_STICKY
            }
        }

        AlertPreferences.setMonitoringEnabled(this, true)
        startForegroundWithNotification()
        ensurePollingStarted()
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        pollFuture?.cancel(true)
        executor.shutdownNow()
        stopAlertEffects()
        releaseWakeLock()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundWithNotification() {
        val notification = buildMonitorNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIF_MONITOR_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIF_MONITOR_ID, notification)
        }
    }

    private fun ensurePollingStarted() {
        if (pollFuture != null && !pollFuture!!.isCancelled) return
        pollFuture = executor.scheduleWithFixedDelay(
            { pollServerState() },
            0L,
            1500L,
            TimeUnit.MILLISECONDS
        )
    }

    private fun pollServerState() {
        if (isTestMode) return
        try {
            val baseUrl = AlertPreferences.getServerUrl(this)
            val endpoint = if (lastUpdatedAt > 0L) {
                "$baseUrl/api/state?since=$lastUpdatedAt"
            } else {
                "$baseUrl/api/state"
            }
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                return
            }
            val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
            conn.disconnect()

            val json = JSONObject(body)
            if (json.optBoolean("unchanged", false)) {
                return
            }
            val updatedAt = json.optLong("updatedAt", 0L)
            if (updatedAt > 0L) {
                lastUpdatedAt = updatedAt
            }

            val devices = json.optJSONArray("devices") ?: return
            val redIds = mutableListOf<Int>()
            val redNames = mutableListOf<String>()
            for (i in 0 until devices.length()) {
                val d = devices.getJSONObject(i)
                if (d.optString("status") == "red") {
                    redIds.add(d.optInt("id"))
                    redNames.add(d.optString("name", "儀器 ${d.optInt("id")}"))
                }
            }

            val signature = redIds.sorted().joinToString(",")
            mainHandler.post {
                handleRedDevices(signature, redNames)
            }
        } catch (_: Exception) {
            // Keep polling on transient network errors
        }
    }

    private fun triggerTestAlert() {
        isTestMode = true
        val testNames = listOf("中頻干擾波 2（測試）", "TENS 1（測試）")
        currentRedSignature = "TEST"
        silencedSignature = ""
        startContinuousVibration()
        showEmergencyAlert(testNames, isTest = true)
    }

    private fun handleRedDevices(signature: String, redNames: List<String>) {
        if (redNames.isEmpty()) {
            currentRedSignature = ""
            silencedSignature = ""
            stopAlertEffects()
            return
        }

        val changed = signature != currentRedSignature
        currentRedSignature = signature

        if (signature == silencedSignature) {
            return
        }

        if (!isVibrating || changed) {
            startContinuousVibration()
            showEmergencyAlert(redNames, isTest = false)
        }
    }

    private fun showEmergencyAlert(redNames: List<String>, isTest: Boolean) {
        val namesArray = redNames.toTypedArray()

        val fullScreenIntent = Intent(this, EmergencyAlertActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DEVICE_NAMES, namesArray)
            putExtra(EXTRA_IS_TEST, isTest)
        }

        val fullScreenPendingIntent = PendingIntent.getActivity(
            this,
            3001,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val summaryText = redNames.joinToString("、")
        val notif = NotificationCompat.Builder(this, CHANNEL_EMERGENCY)
            .setSmallIcon(R.drawable.ic_alert)
            .setContentTitle("🚨 緊急呼叫：$summaryText")
            .setContentText("請立即前往電療室處理紅色警示儀器")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(fullScreenPendingIntent)
            .build()

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIF_EMERGENCY_ID, notif)

        // Update already-open EmergencyAlertActivity if visible
        val updateBroadcast = Intent(BROADCAST_ALERT_UPDATE).apply {
            setPackage(packageName)
            putExtra(EXTRA_DEVICE_NAMES, namesArray)
            putExtra(EXTRA_IS_TEST, isTest)
        }
        sendBroadcast(updateBroadcast)

        // Also attempt direct activity launch when screen is on or overlay permission granted
        if (Settings.canDrawOverlays(this)) {
            try {
                startActivity(fullScreenIntent)
            } catch (_: Exception) {
            }
        }
    }

    private fun startContinuousVibration() {
        val vibrator = getAppVibrator() ?: return
        if (!vibrator.hasVibrator()) return
        isVibrating = true

        val pattern = longArrayOf(0L, 550L, 160L, 550L, 160L, 850L, 220L)
        val effect = VibrationEffect.createWaveform(pattern, 0)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attrs = VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_ALARM)
                .build()
            vibrator.vibrate(effect, attrs)
        } else {
            @Suppress("DEPRECATION")
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            @Suppress("DEPRECATION")
            vibrator.vibrate(effect, audioAttrs)
        }
    }

    private fun stopVibration() {
        isVibrating = false
        getAppVibrator()?.cancel()
    }

    private fun stopAlertEffects() {
        stopVibration()
        cancelEmergencyNotification()
        sendBroadcast(Intent(BROADCAST_ALERT_CLEARED).setPackage(packageName))
    }

    private fun cancelEmergencyNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIF_EMERGENCY_ID)
    }

    private fun getAppVibrator(): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun buildMonitorNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            1001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_alert)
            .setContentTitle("電療室警報監控運作中")
            .setContentText("黑屏或背景時會自動接收紅燈警示並持續震動")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun createChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val monitorChannel = NotificationChannel(
            CHANNEL_MONITOR,
            "背景監控服務",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setSound(null, null)
            enableVibration(false)
        }
        nm.createNotificationChannel(monitorChannel)

        val emergencyChannel = NotificationChannel(
            CHANNEL_EMERGENCY,
            "電療室緊急呼叫警報",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            enableLights(true)
            enableVibration(true)
            setBypassDnd(true)
        }
        nm.createNotificationChannel(emergencyChannel)
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "ElectrotherapyAlert::MonitorWakeLock"
        ).apply {
            acquire(24 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (_: Exception) {
        }
        wakeLock = null
    }
}
