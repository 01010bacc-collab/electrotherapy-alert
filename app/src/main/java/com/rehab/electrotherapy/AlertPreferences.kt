package com.rehab.electrotherapy

import android.content.Context

object AlertPreferences {
    private const val PREF_NAME = "electrotherapy_prefs"
    private const val KEY_MONITORING_ENABLED = "monitoring_enabled"
    private const val KEY_SERVER_URL = "server_url"

    fun isMonitoringEnabled(context: Context): Boolean {
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_MONITORING_ENABLED, true)
    }

    fun setMonitoringEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_MONITORING_ENABLED, enabled)
            .apply()
    }

    fun getServerUrl(context: Context): String {
        val defaultUrl = context.getString(R.string.default_server_url)
        return context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SERVER_URL, defaultUrl)
            ?.trimEnd('/')
            ?: defaultUrl
    }
}
