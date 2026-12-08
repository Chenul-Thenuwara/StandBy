package app.nightstand.standby

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.nightstand.core.Notifications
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
            // A bedside clock doesn't need 120 Hz; this keeps the phone cooler overnight.
            it.preferredRefreshRate = 60f
        }
        hideSystemBars()

        controller = StandbyController(this, manual = intent.getBooleanExtra(EXTRA_MANUAL, false))
        lifecycle.addObserver(controller)
        onBackPressedDispatcher.addCallback(this) {
            if (!controller.handleBack()) finish()
        }
        setContent { StandbyRoot(controller) }
        NotificationManagerCompat.from(this).cancel(Notifications.ID_LAUNCH)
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

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        StandbyRuntime.alive = false
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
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
