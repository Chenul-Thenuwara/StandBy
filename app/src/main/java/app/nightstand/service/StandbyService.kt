package app.nightstand.service

import app.nightstand.i18n.T

import android.app.KeyguardManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.nightstand.R
import app.nightstand.core.Notifications
import app.nightstand.core.Posture
import app.nightstand.core.PostureMonitor
import app.nightstand.core.SettingsStore
import app.nightstand.core.StandbyRuntime
import app.nightstand.media.AlarmFeed
import app.nightstand.media.CallFeed
import app.nightstand.standby.StandbyActivity
import app.nightstand.ui.main.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Always-on (foreground) watcher. Opens StandBy like an iPhone does:
 *  - the phone is charging (cable or wireless),
 *  - it is standing on its side (landscape), or lying face up on a wireless charger, and has stopped moving,
 *  - and it is locked or the screen is off (so it never interrupts a landscape video).
 * It never opens over a call or a ringing alarm, and comes back once it has ended.
 */
class StandbyService : Service() {

    companion object {
        private const val TAG = "StandbyService"
        const val ACTION_TEST_LAUNCH = "app.nightstand.action.TEST_LAUNCH"
        const val ACTION_STOP = "app.nightstand.action.STOP"

        @Volatile
        var running = false
            private set

        /** The live watcher, so a language switch can redraw its notification in place. */
        @Volatile
        private var instance: StandbyService? = null

        /** Re-posts the ongoing notification after the language changed. Safe to call anytime. */
        fun refreshNotification() {
            instance?.let { svc ->
                try {
                    svc.startInForeground()
                } catch (t: Throwable) {
                    Log.w(TAG, "Could not refresh the watcher notification", t)
                }
            }
        }

        fun start(context: Context) {
            if (!SettingsStore.current.enabled) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, StandbyService::class.java))
            } catch (t: Throwable) {
                Log.w(TAG, "Could not start the StandBy watcher", t)
            }
        }

        /** Opens StandBy 5 seconds from now so the user can lock the phone and check auto-launch works. */
        fun testLaunch(context: Context) {
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, StandbyService::class.java).setAction(ACTION_TEST_LAUNCH),
                )
            } catch (t: Throwable) {
                Log.w(TAG, "Could not start test launch", t)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, StandbyService::class.java))
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var powerManager: PowerManager
    private lateinit var keyguard: KeyguardManager

    private var receiverRegistered = false
    private var charging = false
    private var screenOn = true
    private var screenOnAt = 0L
    private var armedUntil = 0L
    private var lastLaunchAt = 0L
    private var lastPosture = Posture.UNKNOWN
    private var holdingPosture = false
    private var wakeLock: PowerManager.WakeLock? = null

    private fun now() = SystemClock.elapsedRealtime()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_BATTERY_CHANGED -> {
                    StandbyRuntime.updateBattery(intent)
                    setCharging(StandbyRuntime.battery.value.plugged)
                }
                Intent.ACTION_POWER_CONNECTED -> setCharging(true)
                Intent.ACTION_POWER_DISCONNECTED -> setCharging(false)
                Intent.ACTION_SCREEN_ON -> {
                    screenOn = true
                    screenOnAt = now()
                    if (charging) arm(8_000)
                }
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    // If StandBy itself was on screen, the user just turned the display off: respect that.
                    val standbyWasShowing = StandbyRuntime.visible.value ||
                        now() - StandbyRuntime.lastHiddenAt < 2_500
                    if (charging && !standbyWasShowing) arm(15_000)
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        instance = this
        super.onCreate()
        running = true
        powerManager = getSystemService(PowerManager::class.java)
        keyguard = getSystemService(KeyguardManager::class.java)
        startInForeground()
        screenOn = powerManager.isInteractive
        screenOnAt = now()

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        val sticky = ContextCompat.registerReceiver(this, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true
        if (sticky != null) {
            StandbyRuntime.updateBattery(sticky)
            setCharging(StandbyRuntime.battery.value.plugged)
        }

        scope.launch {
            PostureMonitor.state.collect { st ->
                if (st.posture != lastPosture && charging && docked(st)) arm(30_000)
                lastPosture = st.posture
            }
        }
        // A call just ended: StandBy steps aside for calls, so bring it back if the phone is still docked.
        scope.launch {
            var hadCall = false
            CallFeed.call.collect { call ->
                if (call != null) {
                    hadCall = true
                } else if (hadCall) {
                    hadCall = false
                    if (charging) arm(20_000)
                }
            }
        }
        // Same after an alarm: StandBy doesn't open over the clock app's alarm screen, so come back after.
        scope.launch {
            var hadAlarm = false
            AlarmFeed.alarm.collect { alarm ->
                if (alarm != null) {
                    hadAlarm = true
                } else if (hadAlarm) {
                    hadAlarm = false
                    if (charging) arm(20_000)
                }
            }
        }
        // Look for a new version on GitHub now and then (at most every 12 hours; see AppUpdates).
        scope.launch {
            while (true) {
                if (SettingsStore.flow.value.checkUpdates) {
                    app.nightstand.update.AppUpdates.check(this@StandbyService, notify = true)
                }
                kotlinx.coroutines.delay(3 * 60 * 60 * 1000L)
            }
        }
        scope.launch {
            SettingsStore.flow.map { it.enabled }.distinctUntilChanged().collect { enabled ->
                if (!enabled) stopSelf()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startInForeground()
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TEST_LAUNCH -> handler.postDelayed({ launch("test") }, 5_000)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        if (instance === this) instance = null
        handler.removeCallbacksAndMessages(null)
        if (receiverRegistered) {
            try {
                unregisterReceiver(receiver)
            } catch (_: Throwable) {
            }
            receiverRegistered = false
        }
        if (holdingPosture) {
            PostureMonitor.release("service")
            holdingPosture = false
        }
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    private fun setCharging(value: Boolean) {
        if (value == charging) return
        charging = value
        if (value) {
            if (!holdingPosture) {
                PostureMonitor.acquire(this, "service")
                holdingPosture = true
            }
            arm(60_000)
        } else {
            armedUntil = 0
            if (holdingPosture) {
                PostureMonitor.release("service")
                holdingPosture = false
            }
            releaseWakeLock()
        }
    }

    /** Watch closely for the next [windowMs] milliseconds (keeps the sensor awake while the screen is off). */
    private fun arm(windowMs: Long) {
        armedUntil = maxOf(armedUntil, now() + windowMs)
        acquireWakeLock(windowMs + 2_000)
        handler.removeCallbacks(tick)
        handler.post(tick)
    }

    private val tick = object : Runnable {
        override fun run() {
            evaluate()
            if (armedUntil > now()) handler.postDelayed(this, 400) else releaseWakeLock()
        }
    }

    private fun evaluate() {
        val now = now()
        if (armedUntil <= now) return
        val s = SettingsStore.current
        if (!s.enabled || !charging) {
            armedUntil = 0
            return
        }
        if (StandbyRuntime.visible.value) {
            armedUntil = 0
            return
        }
        // The screen just came on and StandBy is still the top screen: Android is about to show it.
        if (StandbyRuntime.alive && screenOn && now - screenOnAt < 1_500) return
        // Give the accelerometer a moment of fresh readings after the screen wakes.
        if (screenOn && now - screenOnAt < 700) return

        // Never cover a call that's ringing or in progress (the call screen comes first), and give
        // the call app a moment to finish after hanging up.
        if (CallFeed.inCall(this)) return
        if (now - CallFeed.endedAt < 2_000) return
        // The same for a ringing alarm or timer: its own alarm screen comes first. (StandBy that's
        // already open shows the alarm itself.)
        if (AlarmFeed.alarm.value != null) return
        if (now - AlarmFeed.endedAt < 2_000) return

        val p = PostureMonitor.state.value
        if (!docked(p)) return
        if (now - p.lastSampleAt > 1_500) return
        val settle = (s.launchDelaySec * 1000L).coerceAtLeast(800L)
        if (now - p.since < settle) return
        if (now - p.lastMotionAt < 700) return

        val locked = keyguard.isKeyguardLocked
        if (screenOn && !locked && !s.launchWhenUnlocked) return
        if (now - lastLaunchAt < 6_000) return

        armedUntil = 0
        launch("auto")
    }

    /**
     * Placed the way StandBy wants: on its side, or face up on a flat wireless charger (where
     * Android reports the charger as wireless, so a phone lying on a desk on a cable doesn't count).
     */
    private fun docked(p: app.nightstand.core.PostureState): Boolean = when (p.posture) {
        Posture.LANDSCAPE -> true
        Posture.FLAT -> p.faceUp && StandbyRuntime.battery.value.wireless && SettingsStore.current.openOnWirelessPad
        else -> false
    }

    private fun launch(reason: String) {
        lastLaunchAt = now()
        Log.i(TAG, "Opening StandBy ($reason)")
        try {
            startActivity(StandbyActivity.launchIntent(this, wake = true))
        } catch (t: Throwable) {
            Log.w(TAG, "Direct launch was blocked", t)
        }
        // If Android/MIUI blocked the direct launch, fall back to a full-screen notification.
        handler.postDelayed({
            if (!StandbyRuntime.visible.value) postFullScreenLaunch()
        }, 1_500)
    }

    private fun postFullScreenLaunch() {
        if (!Notifications.canPost(this)) return
        val pi = PendingIntent.getActivity(
            this, 7, StandbyActivity.launchIntent(this, wake = true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, Notifications.CHANNEL_LAUNCH)
            .setSmallIcon(R.drawable.ic_stat_standby)
            .setContentTitle(T("StandBy"))
            .setContentText(T("Tap to open the bedside clock"))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setFullScreenIntent(pi, true)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setTimeoutAfter(15_000)
            .build()
        try {
            NotificationManagerCompat.from(this).notify(Notifications.ID_LAUNCH, notification)
        } catch (_: SecurityException) {
        }
    }

    private fun startInForeground() {
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val show = PendingIntent.getActivity(
            this, 2, StandbyActivity.launchIntent(this, manual = true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, Notifications.CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_stat_standby)
            .setContentTitle(T("StandBy is ready"))
            .setContentText(T("Charge your phone on its side, or on a wireless charger, to show the clock"))
            .setOngoing(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setContentIntent(open)
            .addAction(0, T("Show now"), show)
            .build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        try {
            ServiceCompat.startForeground(this, Notifications.ID_SERVICE, notification, type)
        } catch (t: Throwable) {
            Log.e(TAG, "startForeground failed", t)
            stopSelf()
        }
    }

    private fun acquireWakeLock(timeoutMs: Long) {
        val lock = wakeLock ?: powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Nightstand:watch").also {
            it.setReferenceCounted(false)
            wakeLock = it
        }
        lock.acquire(timeoutMs)
    }

    private fun releaseWakeLock() {
        try {
            wakeLock?.takeIf { it.isHeld }?.release()
        } catch (_: Throwable) {
        }
    }
}
