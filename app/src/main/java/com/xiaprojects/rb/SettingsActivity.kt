package com.xiaprojects.rb

import android.content.DialogInterface
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SeekBarPreference
import androidx.preference.SwitchPreferenceCompat


class SettingsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.settings_activity)
        if (savedInstanceState == null) {
            supportFragmentManager
                .beginTransaction()
                .replace(R.id.settings, SettingsFragment())
                .commit()
        }
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
    }

    override fun onResume() {
        super.onResume()
        // Back from the "Display over other apps" screen: start the button if now allowed
        AppSwitchService.sync(this)
    }

    fun showTimeoutConfirmModal(pref: Preference, newValue: Any) {
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_timeout_warning_title)
            .setMessage(R.string.settings_timeout_warning_text)
            .setIcon(android.R.drawable.ic_dialog_alert)
            .setPositiveButton(
                android.R.string.ok
            ) { dialog, whichButton ->

            }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    class SettingsFragment : PreferenceFragmentCompat() {
        override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
            setPreferencesFromResource(R.xml.root_preferences, rootKey)
            findPreference<SeekBarPreference>(SplashScreenActivity.SettingsConst.SETTINGS_BUTTON_TIMEOUT)
                ?.setOnPreferenceChangeListener { pref, newValue ->
                    if (newValue as Int > 1) {
                        return@setOnPreferenceChangeListener true
                    }
                    AlertDialog.Builder(pref.context)
                        .setTitle(R.string.settings_timeout_warning_title)
                        .setMessage(R.string.settings_timeout_warning_text)
                        .setIcon(android.R.drawable.ic_dialog_alert)
                        .setPositiveButton(
                            android.R.string.ok
                        ) { dialog, whichButton ->
                            findPreference<SeekBarPreference>(SplashScreenActivity.SettingsConst.SETTINGS_BUTTON_TIMEOUT)?.value =
                                newValue
                        }
                        .setNegativeButton(android.R.string.cancel, null).show()
                    false
                }

            setupAppSwitch()

            // Set app version
            try {
                val context = requireContext()
                val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
                findPreference<Preference>("version")?.summary = packageInfo.versionName
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        private fun setupAppSwitch() {
            val context = requireContext()
            val pm = context.packageManager

            // Launchable apps (except this one), sorted by name
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            @Suppress("DEPRECATION")
            val apps = pm.queryIntentActivities(launcher, 0)
                .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
                .filter { it.first != context.packageName }
                .distinctBy { it.first }
                .sortedBy { it.second.lowercase() }

            findPreference<ListPreference>(SplashScreenActivity.SettingsConst.APP_SWITCH_TARGET)?.let { target ->
                target.entries = apps.map { it.second }.toTypedArray()
                target.entryValues = apps.map { it.first }.toTypedArray()
                if (target.value.isNullOrEmpty()) {
                    apps.firstOrNull { it.first.contains("easyvfr", ignoreCase = true) }
                        ?.let { target.value = it.first }
                }
            }

            findPreference<SwitchPreferenceCompat>(SplashScreenActivity.SettingsConst.APP_SWITCH_BUTTON)
                ?.setOnPreferenceChangeListener { _, newValue ->
                    if (newValue == true && !AppSwitchService.canDrawOverlays(context)
                        && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                    ) {
                        Toast.makeText(context, R.string.app_switch_permission_toast, Toast.LENGTH_LONG).show()
                        startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:" + context.packageName)
                            )
                        )
                    }
                    true
                }
        }
    }
}