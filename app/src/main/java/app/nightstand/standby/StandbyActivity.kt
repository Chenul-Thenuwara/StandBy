package app.nightstand.standby

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import app.nightstand.core.Notifications
import app.nightstand.core.PostureMonitor
import app.nightstand.core.StandbyRuntime

/** The full-screen, landscape bedside display. Shows over the lock screen. */
class StandbyActivity : ComponentActivity() {

    companion object {
        const val EXTRA_WAKE = "app.nightstand.extra.WAKE"
        const val EXTRA_MANUAL = "app.nightstand.extra.MANUAL"

        fun launchIntent(context: Context, wake: Boolean = false, manual: Boolean = false): Intent =
            Intent(context, StandbyActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(EXTRA_WAKE, wake)
                .putExtra(EXTRA_MANUAL, manual)
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var controller: StandbyController
    private val resetTurnScreenOn = Runnable { setTurnScreenOn(false) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        StandbyRuntime.alive = true
        setShowWhenLocked(true)
        handleWake(intent)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.attributes = window.attributes.also {
            it.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        applyFrameRate()
        hideSystemBars()

        controller = StandbyController(this, manual = intent.getBooleanExtra(EXTRA_MANUAL, false))
        lifecycle.addObserver(controller)
        onBackPressedDispatcher.addCallback(this) {
            if (!controller.handleBack()) finish()
        }
        setContent { LandscapeGuard { StandbyRoot(controller) } }
        NotificationManagerCompat.from(this).cancel(Notifications.ID_LAUNCH)
        androidx.core.content.ContextCompat.registerReceiver(
            this, screenOn, IntentFilter(Intent.ACTION_SCREEN_ON), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    // --- Staying landscape. The manifest asks for landscape, but HyperOS sometimes hands the display
    // to a portrait window (the lock screen, or a portrait app StandBy opened over) and leaves StandBy
    // laid out upright. When that happens, ask again with a fixed landscape side, which makes Android
    // turn the display, then go back to following the sensor. LandscapeGuard covers the rest.
    private var lastNudgeAt = 0L
    private val backToSensorLandscape = Runnable {
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }
    private val recheck = Runnable { keepLandscape() }
    private val screenOn = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            handler.removeCallbacks(recheck)
            handler.postDelayed(recheck, 400)
        }
    }

    private fun keepLandscape() {
        if (isFinishing || !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return
        if (resources.configuration.orientation != Configuration.ORIENTATION_PORTRAIT) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastNudgeAt < 2_000) return
        lastNudgeAt = now
        requestedOrientation = if (PostureMonitor.state.value.side < 0) {
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        handler.removeCallbacks(backToSensorLandscape)
        handler.postDelayed(backToSensorLandscape, 1_500)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        handler.removeCallbacks(recheck)
        handler.postDelayed(recheck, 300)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWake(intent)
        NotificationManagerCompat.from(this).cancel(Notifications.ID_LAUNCH)
    }

    override fun onStart() {
        super.onStart()
        StandbyRuntime.visible.value = true
    }

    override fun onResume() {
        super.onResume()
        hideSystemBars()
        app.nightstand.home.SmartHome.refresh(this)
        handler.removeCallbacks(recheck)
        handler.postDelayed(recheck, 300)
    }

    override fun onStop() {
        super.onStop()
        StandbyRuntime.visible.value = false
        StandbyRuntime.lastHiddenAt = SystemClock.elapsedRealtime()
        // Display turned off -> stay ready behind the lock screen.
        // Display still on -> the user went somewhere else, so StandBy ends.
        val interactive = getSystemService(PowerManager::class.java)?.isInteractive == true
        if (!isChangingConfigurations && !isFinishing && interactive) finish()
    }

    // --- Refresh rate. A bedside clock barely changes, so the panel runs at its slowest mode (30 Hz on
    // the Redmi Note 13 Pro+) while untouched: less power and heat overnight. A touch, or the full-screen
    // player in the daytime, switches to 60 Hz so swipes and lyrics stay smooth.
    private var touchedUntil = 0L
    private var keepSmooth = false
    private var appliedModeId = -1
    private val backToSlow = Runnable { applyFrameRate() }

    /** Keeps 60 Hz on (true) or lets the panel slow down when untouched (false). */
    fun setKeepSmooth(on: Boolean) {
        if (keepSmooth == on) return
        keepSmooth = on
        applyFrameRate()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        touchedUntil = SystemClock.elapsedRealtime() + 4_000
        if (ev.actionMasked == MotionEvent.ACTION_DOWN && ::controller.isInitialized) controller.onTouch()
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            applyFrameRate()
            handler.removeCallbacks(backToSlow)
            handler.postDelayed(backToSlow, 4_100)
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun applyFrameRate() {
        val display: Display = (if (Build.VERSION.SDK_INT >= 30) display else null)
            ?: @Suppress("DEPRECATION") windowManager.defaultDisplay
            ?: return
        val current = display.mode
        // Only modes at the current resolution, so the picture never changes size.
        val modes = display.supportedModes.filter {
            it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
        }
        if (modes.isEmpty()) return
        val smooth = keepSmooth || SystemClock.elapsedRealtime() < touchedUntil
        val mode = if (smooth) {
            modes.filter { it.refreshRate >= 59f }.minByOrNull { it.refreshRate } ?: modes.maxBy { it.refreshRate }
        } else {
            modes.minBy { it.refreshRate }
        }
        if (mode.modeId == appliedModeId) return
        appliedModeId = mode.modeId
        window.attributes = window.attributes.also {
            it.preferredDisplayModeId = mode.modeId
            it.preferredRefreshRate = mode.refreshRate
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(screenOn) }
        StandbyRuntime.alive = false
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hideSystemBars()
            keepLandscape()
        }
    }

    private fun handleWake(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_WAKE, false) != true) return
        setTurnScreenOn(true)
        handler.removeCallbacks(resetTurnScreenOn)
        handler.postDelayed(resetTurnScreenOn, 5_000)
    }

    private fun hideSystemBars() {
        val insets = WindowCompat.getInsetsController(window, window.decorView)
        insets.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insets.hide(WindowInsetsCompat.Type.systemBars())
    }

    /** Runs [action] after the user unlocks (Face/fingerprint/PIN), or right away if already unlocked. */
    fun runUnlocked(action: () -> Unit) {
        val km = getSystemService(KeyguardManager::class.java)
        if (km != null && km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    action()
                }
            })
        } else {
            action()
        }
    }
}
