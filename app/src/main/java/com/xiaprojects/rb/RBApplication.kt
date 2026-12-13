package com.xiaprojects.rb

import android.app.Application
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import com.xiaprojects.rb.SplashScreenActivity.SettingsConst

class RBApplication : Application() {

    // Keep a strong reference: SharedPreferences only holds listeners weakly
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == SettingsConst.WIFI_ONLY) applyWifiOnly(prefs)
        if (key == SettingsConst.APP_SWITCH_BUTTON) AppSwitchService.sync(this)
    }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(AppForegroundTracker)
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        applyWifiOnly(prefs)
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
    }

    private fun applyWifiOnly(prefs: SharedPreferences) {
        if (prefs.getBoolean(SettingsConst.WIFI_ONLY, true)) {
            WifiNetworkBinder.start(this)
        } else {
            WifiNetworkBinder.stop(this)
        }
    }
}
