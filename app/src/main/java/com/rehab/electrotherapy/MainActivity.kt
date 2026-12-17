package com.rehab.electrotherapy

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var tvMonitorStatus: TextView
    private lateinit var btnToggleMonitor: Button
    private lateinit var btnTestAlert: Button
    private lateinit var layoutPermissions: HorizontalScrollView
    private lateinit var btnGrantNotify: Button
    private lateinit var btnGrantBattery: Button
    private lateinit var btnGrantOverlay: Button
    private lateinit var btnGrantFullScreen: Button
    private lateinit var webView: WebView

    private val requestNotifyPermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshPermissionBanner()
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvMonitorStatus = findViewById(R.id.tvMonitorStatus)
        btnToggleMonitor = findViewById(R.id.btnToggleMonitor)
        btnTestAlert = findViewById(R.id.btnTestAlert)
        layoutPermissions = findViewById(R.id.layoutPermissions)
        btnGrantNotify = findViewById(R.id.btnGrantNotify)
        btnGrantBattery = findViewById(R.id.btnGrantBattery)
        btnGrantOverlay = findViewById(R.id.btnGrantOverlay)
        btnGrantFullScreen = findViewById(R.id.btnGrantFullScreen)
        webView = findViewById(R.id.webView)

        setupWebView()
        setupButtons()

        if (AlertPreferences.isMonitoringEnabled(this)) {
            startMonitorService()
        }
        updateMonitorUI()
        refreshPermissionBanner()
    }

    override fun onResume() {
        super.onResume()
        updateMonitorUI()
        refreshPermissionBanner()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        webView.webViewClient = WebViewClient()
        webView.webChromeClient = WebChromeClient()
        webView.loadUrl(AlertPreferences.getServerUrl(this))
    }

    private fun setupButtons() {
        btnToggleMonitor.setOnClickListener {
            if (AlertMonitorService.isRunning) {
                val stopIntent = Intent(this, AlertMonitorService::class.java).apply {
                    action = AlertMonitorService.ACTION_STOP
                }
                startService(stopIntent)
                Toast.makeText(this, "已暫停背景監控", Toast.LENGTH_SHORT).show()
            } else {
                startMonitorService()
                Toast.makeText(this, "已開啟背景監控", Toast.LENGTH_SHORT).show()
            }
            btnToggleMonitor.postDelayed({ updateMonitorUI() }, 250L)
        }

        btnTestAlert.setOnClickListener {
            val testIntent = Intent(this, AlertMonitorService::class.java).apply {
                action = AlertMonitorService.ACTION_TEST_ALERT
            }
            ContextCompat.startForegroundService(this, testIntent)
            Toast.makeText(
                this,
                "4 秒後將觸發測試警報！請現在按電源鍵鎖屏或切換到其他 App",
                Toast.LENGTH_LONG
            ).show()
        }

        btnGrantNotify.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requestNotifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        btnGrantBattery.setOnClickListener {
            val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        }

        btnGrantOverlay.setOnClickListener {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION).apply {
                data = Uri.parse("package:$packageName")
            }
            startActivity(intent)
        }

        btnGrantFullScreen.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val intent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            }
        }
    }

    private fun startMonitorService() {
        val intent = Intent(this, AlertMonitorService::class.java).apply {
            action = AlertMonitorService.ACTION_START
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun updateMonitorUI() {
        val active = AlertMonitorService.isRunning || AlertPreferences.isMonitoringEnabled(this)
        if (active) {
            tvMonitorStatus.text = "🟢 黑屏警報監控中（1.5秒同步）"
            btnToggleMonitor.text = "監控開"
        } else {
            tvMonitorStatus.text = "⚪ 背景監控已暫停"
            btnToggleMonitor.text = "監控關"
        }
    }

    private fun refreshPermissionBanner() {
        val needNotify = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED

        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        val needBattery = !pm.isIgnoringBatteryOptimizations(packageName)

        val needOverlay = !Settings.canDrawOverlays(this)

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val needFullScreen = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            !nm.canUseFullScreenIntent()

        btnGrantNotify.visibility = if (needNotify) View.VISIBLE else View.GONE
        btnGrantBattery.visibility = if (needBattery) View.VISIBLE else View.GONE
        btnGrantOverlay.visibility = if (needOverlay) View.VISIBLE else View.GONE
        btnGrantFullScreen.visibility = if (needFullScreen) View.VISIBLE else View.GONE

        val anyMissing = needNotify || needBattery || needOverlay || needFullScreen
        layoutPermissions.visibility = if (anyMissing) View.VISIBLE else View.GONE
    }
}
