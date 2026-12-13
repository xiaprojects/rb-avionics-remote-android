package com.xiaprojects.rb

import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceManager
import com.xiaprojects.rb.SplashScreenActivity.SettingsConst

/**
 * Foreground service that keeps a floating button over every app (overlay window).
 * Tap: if RB-Avionics is in front, open the target app (e.g. EasyVFR4); otherwise bring
 * RB-Avionics back. Long-press, then drag: move the button. A tap never moves it, so a
 * shaky finger in turbulence still switches.
 */
class AppSwitchService : Service() {

    private lateinit var windowManager: WindowManager
    private var button: ImageView? = null
    private var params: WindowManager.LayoutParams? = null
    private var lastSwitchAt = 0L

    private val prefs by lazy { PreferenceManager.getDefaultSharedPreferences(this) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startAsForeground()
        } catch (e: Exception) {
            Log.w(TAG, "Cannot start as foreground service", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (button == null) addButton()
        return START_STICKY
    }

    override fun onDestroy() {
        button?.let { runCatching { windowManager.removeView(it) } }
        button = null
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // After a rotation the saved position may be off screen
        val b = button ?: return
        val p = params ?: return
        clamp(p)
        windowManager.updateViewLayout(b, p)
    }

    private fun startAsForeground() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.app_switch_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_app_switch)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.app_switch_notification_text))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun clamp(p: WindowManager.LayoutParams) {
        val dm = resources.displayMetrics
        p.x = p.x.coerceIn(0, maxOf(0, dm.widthPixels - p.width))
        p.y = p.y.coerceIn(0, maxOf(0, dm.heightPixels - p.height))
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addButton() {
        val size = dp(BUTTON_SIZE_DP)
        val dm = resources.displayMetrics
        @Suppress("DEPRECATION")
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_PHONE

        val p = WindowManager.LayoutParams(
            size, size, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt(PREF_POS_X, dm.widthPixels - size - dp(8))
            y = prefs.getInt(PREF_POS_Y, dm.heightPixels / 2 - size / 2)
        }
        clamp(p)

        val b = ImageView(this).apply {
            setImageResource(R.drawable.ic_app_switch)
            setBackgroundResource(R.drawable.app_switch_button_background)
            val pad = dp(14)
            setPadding(pad, pad, pad, pad)
            alpha = IDLE_ALPHA
            contentDescription = getString(R.string.app_switch_button_title)
            setOnClickListener { onTap() }
            setOnTouchListener(DragOnLongPress(p))
        }

        try {
            windowManager.addView(b, p)
            button = b
            params = p
        } catch (e: Exception) {
            Log.w(TAG, "Cannot add overlay button", e)
            stopSelf()
        }
    }

    private inner class DragOnLongPress(private val p: WindowManager.LayoutParams) : View.OnTouchListener {
        private var downRawX = 0f
        private var downRawY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false
        private var view: View? = null
        private val armDrag = Runnable {
            dragging = true
            view?.alpha = 1f
            view?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }

        override fun onTouch(v: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view = v
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = p.x
                    startY = p.y
                    dragging = false
                    v.alpha = PRESSED_ALPHA
                    v.postDelayed(armDrag, LONG_PRESS_MS)
                }
                MotionEvent.ACTION_MOVE -> if (dragging) {
                    p.x = startX + (event.rawX - downRawX).toInt()
                    p.y = startY + (event.rawY - downRawY).toInt()
                    clamp(p)
                    windowManager.updateViewLayout(v, p)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.removeCallbacks(armDrag)
                    v.alpha = IDLE_ALPHA
                    if (dragging) {
                        dragging = false
                        prefs.edit().putInt(PREF_POS_X, p.x).putInt(PREF_POS_Y, p.y).apply()
                    } else if (event.actionMasked == MotionEvent.ACTION_UP) {
                        v.performClick()
                    }
                }
            }
            return true
        }
    }

    private fun onTap() {
        // Debounce: turbulence can turn one tap into two
        val now = SystemClock.elapsedRealtime()
        if (now - lastSwitchAt < DEBOUNCE_MS) return
        lastSwitchAt = now

        try {
            if (AppForegroundTracker.isInForeground) openTargetApp() else bringRbToFront()
        } catch (e: Exception) {
            Log.w(TAG, "App switch failed", e)
            Toast.makeText(this, R.string.app_switch_launch_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openTargetApp() {
        val target = prefs.getString(SettingsConst.APP_SWITCH_TARGET, "").orEmpty()
        if (target.isEmpty()) {
            Toast.makeText(this, R.string.app_switch_target_none, Toast.LENGTH_LONG).show()
            return
        }
        val launch = packageManager.getLaunchIntentForPackage(target)
        if (launch == null) {
            Toast.makeText(this, R.string.app_switch_launch_failed, Toast.LENGTH_SHORT).show()
            return
        }
        startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun bringRbToFront() {
        val last = AppForegroundTracker.lastActivity
        val intent = if (last != null) {
            // Reuse the existing activity (keeps the WebView state) instead of recreating it
            Intent(this, last).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        } else {
            packageManager.getLaunchIntentForPackage(packageName)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        intent?.let { startActivity(it) }
    }

    companion object {
        private const val TAG = "AppSwitchService"
        private const val CHANNEL_ID = "app_switch"
        private const val NOTIFICATION_ID = 1001
        private const val BUTTON_SIZE_DP = 72
        private const val IDLE_ALPHA = 0.6f
        private const val PRESSED_ALPHA = 0.85f
        private const val LONG_PRESS_MS = 800L
        private const val DEBOUNCE_MS = 1000L
        private const val PREF_POS_X = "appSwitchButtonX"
        private const val PREF_POS_Y = "appSwitchButtonY"

        fun canDrawOverlays(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(context)

        /** Start or stop the service to match the preference and the overlay permission. */
        fun sync(context: Context) {
            val prefs = PreferenceManager.getDefaultSharedPreferences(context)
            val intent = Intent(context, AppSwitchService::class.java)
            if (prefs.getBoolean(SettingsConst.APP_SWITCH_BUTTON, false) && canDrawOverlays(context)) {
                try {
                    ContextCompat.startForegroundService(context, intent)
                } catch (e: Exception) {
                    // Android 12+ refuses a foreground-service start from the background
                    Log.w(TAG, "Cannot start app switch service", e)
                }
            } else {
                context.stopService(intent)
            }
        }
    }
}

/**
 * Knows whether one of our activities on the main display is resumed, and which one was last.
 * SecondActivity (mirror on a secondary display) is ignored.
 */
object AppForegroundTracker : Application.ActivityLifecycleCallbacks {
    private var resumed = 0
    var lastActivity: Class<out Activity>? = null
        private set

    val isInForeground: Boolean get() = resumed > 0

    private fun tracked(activity: Activity) = activity !is SecondActivity

    override fun onActivityResumed(activity: Activity) {
        if (!tracked(activity)) return
        resumed++
        lastActivity = activity.javaClass
    }

    override fun onActivityPaused(activity: Activity) {
        if (!tracked(activity)) return
        resumed = maxOf(0, resumed - 1)
    }

    override fun onActivityDestroyed(activity: Activity) {
        if (tracked(activity) && activity.isFinishing && lastActivity == activity.javaClass) {
            lastActivity = null
        }
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
    override fun onActivityStarted(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
}
