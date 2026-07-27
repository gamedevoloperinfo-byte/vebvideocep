package com.sirketadi.videocep.settings

import android.content.Context

class AppSettings(context: Context) {
    private val preferences = context.getSharedPreferences("videocep_settings", Context.MODE_PRIVATE)

    var wifiOnly: Boolean
        get() = preferences.getBoolean(KEY_WIFI_ONLY, false)
        set(value) = preferences.edit().putBoolean(KEY_WIFI_ONLY, value).apply()

    var adBlocking: Boolean
        get() = preferences.getBoolean(KEY_AD_BLOCKING, true)
        set(value) = preferences.edit().putBoolean(KEY_AD_BLOCKING, value).apply()

    var concurrentDownloads: Int
        get() = preferences.getInt(KEY_CONCURRENT_DOWNLOADS, 2).coerceIn(1, 3)
        set(value) = preferences.edit()
            .putInt(KEY_CONCURRENT_DOWNLOADS, value.coerceIn(1, 3))
            .apply()

    var rightsConfirmationAccepted: Boolean
        get() = preferences.getBoolean(KEY_RIGHTS_CONFIRMATION_ACCEPTED, false)
        set(value) = preferences.edit()
            .putBoolean(KEY_RIGHTS_CONFIRMATION_ACCEPTED, value)
            .apply()

    fun initializeWifiOnlyDefault(): Boolean {
        if (preferences.contains(KEY_WIFI_ONLY)) return false
        preferences.edit().putBoolean(KEY_WIFI_ONLY, false).apply()
        return true
    }

    private companion object {
        const val KEY_WIFI_ONLY = "wifi_only"
        const val KEY_AD_BLOCKING = "ad_blocking"
        const val KEY_CONCURRENT_DOWNLOADS = "concurrent_downloads"
        const val KEY_RIGHTS_CONFIRMATION_ACCEPTED = "rights_confirmation_accepted"
    }
}
