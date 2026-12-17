package app.nightstand.standby

import app.nightstand.i18n.T

import android.animation.ValueAnimator
import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.nightstand.core.NightMode
import app.nightstand.core.Posture
import app.nightstand.core.PostureMonitor
import app.nightstand.core.PostureState
import app.nightstand.core.SettingsStore
import app.nightstand.core.StandbyRuntime
import app.nightstand.core.StandbySettings
import app.nightstand.data.WeatherRepository
import app.nightstand.home.HomeTile
import app.nightstand.home.SmartHome
import app.nightstand.data.NextAlarm
import app.nightstand.media.AlarmFeed
import app.nightstand.media.NowPlayingRepository
import app.nightstand.ui.main.MainActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.LocalTime

/**
 * Everything the StandBy screen does besides drawing: night mode (red, dim), keeping the screen on,
 * leaving when unplugged or picked up, and opening apps after unlocking.
 */
class StandbyController(
    private val activity: StandbyActivity,
    private val manual: Boolean,
) : DefaultLifecycleObserver, SensorEventListener {

    val night = MutableStateFlow(false)
    val nowPlayingOpen = MutableStateFlow(false)

    /**
     * Sunrise wake: 0 until the last [SUNRISE_MS] before the next alarm, then rising to 1 by the
     * time it rings. The screen draws a warm glow by it, and night mode's red and dimming let go.
     */
    val sunrise = MutableStateFlow(0f)

    /**
     * Bedtime mode: at night, after [BEDTIME_AFTER_MS] without a touch, the screen goes black but
     * for a small dim clock. A touch brings everything back.
     */
    val bedtime = MutableStateFlow(false)
    private var lastTouch = SystemClock.elapsedRealtime()

    private val handler = Handler(Looper.getMainLooper())
    private val sensorManager = activity.getSystemService(SensorManager::class.java)
    private val lightSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_LIGHT)
    private val jobs = mutableListOf<Job>()

    private var lux = -1f
    private var darkSince = 0L
    private var brightSince = 0L
    private var seenLandscape = false
    private var wasCharging = false
    private var wasWireless = false
    private var receiverRegistered = false

    private val filterPaint = Paint()
    private var nightFraction = 0f
    private var nightAnimator: ValueAnimator? = null

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            StandbyRuntime.updateBattery(intent)
            val b = StandbyRuntime.battery.value
            if (b.plugged) {
                wasCharging = true
                wasWireless = b.wireless
                handler.removeCallbacks(checkUnplugged)
            } else if (wasCharging) {
                handler.removeCallbacks(checkUnplugged)
                // Wireless chargers pause now and then (to cool down, or when the phone shifts a
                // little), so give them longer before deciding the phone was taken off.
                handler.postDelayed(checkUnplugged, if (wasWireless) 8_000 else 1_500)
            }
        }
    }

    private val checkUnplugged = Runnable {
        if (!StandbyRuntime.battery.value.plugged && wasCharging && SettingsStore.current.exitOnUnplug) activity.finish()
    }

    override fun onStart(owner: LifecycleOwner) {
        val scope = owner.lifecycleScope
        PostureMonitor.acquire(activity, "standby")
        lightSensor?.let { sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
        val sticky = ContextCompat.registerReceiver(
            activity, batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
        if (sticky != null) {
            StandbyRuntime.updateBattery(sticky)
            if (StandbyRuntime.battery.value.plugged) {
                wasCharging = true
                wasWireless = StandbyRuntime.battery.value.wireless
            }
        }
        NowPlayingRepository.attach(activity)
        app.nightstand.media.LyricsRepository.start(activity)
        app.nightstand.home.SmartHome.start(activity)

        jobs += scope.launch { PostureMonitor.state.collect { onPosture(it) } }
        jobs += scope.launch {
            SettingsStore.flow.collect {
                applyKeepScreenOn(it)
                evaluateNight()
                updateSunrise()
                applyBrightness()
            }
        }
        jobs += scope.launch {
            while (true) {
                evaluateNight()
                delay(30_000)
            }
        }
        jobs += scope.launch {
            night.collect {
                refreshLook()
                // Night has only just begun: give it the full wait before going black.
                if (it) lastTouch = SystemClock.elapsedRealtime()
                evaluateBedtime()
            }
        }
        jobs += scope.launch {
            while (true) {
                evaluateBedtime()
                delay(5_000)
            }
        }
        jobs += scope.launch {
            while (true) {
                updateSunrise()
                delay(10_000)
            }
        }
        // A ringing alarm lifts night mode, so its screen is bright enough to wake to.
        jobs += scope.launch {
            AlarmFeed.alarm.collect {
                updateSunrise()
                refreshLook()
                evaluateBedtime()
            }
        }
        // Full-screen player in the daytime: keep 60 Hz for smooth lyrics. Otherwise the panel slows down.
        jobs += scope.launch {
            kotlinx.coroutines.flow.combine(nowPlayingOpen, night) { open, n -> open && !n }
                .collect { activity.setKeepSmooth(it) }
        }
        jobs += scope.launch {
            while (true) {
                WeatherRepository.refreshIfStale(activity)
                WeatherRepository.state.value?.let { app.nightstand.data.AlertRepository.refreshIfStale(it.lat, it.lon) }
                delay(15 * 60_000L)
            }
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        jobs.forEach { it.cancel() }
        jobs.clear()
        PostureMonitor.release("standby")
        sensorManager?.unregisterListener(this)
        if (receiverRegistered) {
            try {
                activity.unregisterReceiver(batteryReceiver)
            } catch (_: Throwable) {
            }
            receiverRegistered = false
        }
        handler.removeCallbacksAndMessages(null)
        NowPlayingRepository.detach()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        nightAnimator?.cancel()
    }

    /** Back gesture: close Now Playing first; returns false to let StandBy close. */
    fun handleBack(): Boolean {
        if (nowPlayingOpen.value) {
            nowPlayingOpen.value = false
            return true
        }
        return false
    }

    // --- Leaving StandBy when the phone is picked up -------------------------------------------

    private fun onPosture(p: PostureState) {
        // On its side, or lying face up on a wireless charger: either way, lifting it upright means
        // it was picked up.
        if (p.posture == Posture.LANDSCAPE) seenLandscape = true
        if (p.posture == Posture.FLAT && p.faceUp && StandbyRuntime.battery.value.wireless) seenLandscape = true
        if (!SettingsStore.current.exitOnPortrait || !seenLandscape) return
        if (p.posture == Posture.PORTRAIT && SystemClock.elapsedRealtime() - p.since > 1_200) {
            activity.finish()
        }
    }

    // --- Keep the display on ------------------------------------------------------------------

    private fun applyKeepScreenOn(s: StandbySettings) {
        if (s.keepScreenOn) {
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // --- Night mode ---------------------------------------------------------------------------

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_LIGHT) return
        lux = event.values[0]
        val now = SystemClock.elapsedRealtime()
        val (enter, exit) = thresholds(SettingsStore.current.nightSensitivity)
        if (lux < enter) {
            if (darkSince == 0L) darkSince = now
        } else {
            darkSince = 0L
        }
        if (lux > exit) {
            if (brightSince == 0L) brightSince = now
        } else {
            brightSince = 0L
        }
        evaluateNight()
        // Re-check shortly in case the light level stays put (the sensor only reports changes).
        handler.removeCallbacks(nightRecheck)
        handler.postDelayed(nightRecheck, 6_500)
    }

    private val nightRecheck = Runnable { evaluateNight() }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private fun thresholds(sensitivity: Int): Pair<Float, Float> = when (sensitivity) {
        0 -> 1.5f to 5f
        2 -> 12f to 30f
        else -> 5f to 14f
    }

    private fun inSchedule(start: Int, end: Int): Boolean {
        val t = LocalTime.now()
        val m = t.hour * 60 + t.minute
        return if (start <= end) m in start until end else m >= start || m < end
    }

    private fun evaluateNight() {
        val s = SettingsStore.current
        val now = SystemClock.elapsedRealtime()
        val on = when (s.nightMode) {
            NightMode.OFF -> false
            NightMode.ALWAYS -> true
            NightMode.SCHEDULE -> inSchedule(s.nightStartMinutes, s.nightEndMinutes)
            NightMode.AUTO -> when {
                lightSensor == null -> inSchedule(s.nightStartMinutes, s.nightEndMinutes)
                lux < 0f -> night.value
                night.value -> !(brightSince != 0L && now - brightSince > 3_000)
                else -> darkSince != 0L && now - darkSince > 6_000
            }
        }
        if (night.value != on) night.value = on
    }

    // --- Bedtime mode ---------------------------------------------------------------------------

    /** Any touch on StandBy: wakes it from bedtime and starts the wait over. */
    fun onTouch() {
        lastTouch = SystemClock.elapsedRealtime()
        if (bedtime.value) bedtime.value = false
    }

    private fun evaluateBedtime() {
        val on = SettingsStore.current.bedtimeMode && night.value &&
            AlarmFeed.alarm.value == null && sunrise.value <= 0f &&
            SystemClock.elapsedRealtime() - lastTouch >= BEDTIME_AFTER_MS
        if (bedtime.value != on) bedtime.value = on
    }

    // --- Sunrise wake ---------------------------------------------------------------------------

    private fun updateSunrise() {
        val s = SettingsStore.current
        val p = when {
            !s.sunriseWake -> 0f
            else -> {
                val next = runCatching { NextAlarm.current(activity) }.getOrNull()?.time ?: 0L
                val left = next - System.currentTimeMillis()
                if (next > 0 && left in 1..SUNRISE_MS) 1f - left.toFloat() / SUNRISE_MS else 0f
            }
        }
        if (kotlin.math.abs(p - sunrise.value) > 0.001f) {
            sunrise.value = p
            refreshLook()
        }
    }

    /** How red the screen should be now: night mode, eased off by the sunrise and a ringing alarm. */
    private fun nightTarget(): Float {
        if (!night.value || AlarmFeed.alarm.value != null) return 0f
        // The red lets go over the second half of the sunrise, so the light turns orange, then warm.
        return 1f - ((sunrise.value - 0.4f) / 0.6f).coerceIn(0f, 1f)
    }

    private fun refreshLook() {
        val target = nightTarget()
        if (kotlin.math.abs(target - nightFraction) > 0.001f) {
            nightAnimator?.cancel()
            nightAnimator = ValueAnimator.ofFloat(nightFraction, target).apply {
                duration = 1_400
                addUpdateListener { setNightFraction(it.animatedValue as Float) }
                start()
            }
        }
        applyBrightness()
    }

    private fun applyBrightness() {
        val s = SettingsStore.current
        val lp = activity.window.attributes
        lp.screenBrightness = if (night.value && s.dimAtNight) {
            val dim = s.nightBrightness.coerceIn(0.01f, 1f)
            // Brighter through the sunrise, and bright enough to wake to while the alarm rings.
            val wake = if (AlarmFeed.alarm.value != null) 1f else sunrise.value
            dim + (maxOf(dim, WAKE_BRIGHTNESS) - dim) * wake
        } else {
            WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        activity.window.attributes = lp
    }

    /** Tints the whole screen red (0 = normal colours, 1 = full night red). */
    private fun setNightFraction(f: Float) {
        nightFraction = f
        val decor = activity.window.decorView
        if (f <= 0.001f) {
            decor.setLayerType(View.LAYER_TYPE_NONE, null)
            return
        }
        val identity = floatArrayOf(
            1f, 0f, 0f, 0f, 0f,
            0f, 1f, 0f, 0f, 0f,
            0f, 0f, 1f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
        val red = floatArrayOf(
            0.36f, 0.62f, 0.14f, 0f, 0f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
        val m = FloatArray(20) { i -> identity[i] + (red[i] - identity[i]) * f }
        filterPaint.colorFilter = ColorMatrixColorFilter(ColorMatrix(m))
        if (decor.layerType != View.LAYER_TYPE_HARDWARE) {
            decor.setLayerType(View.LAYER_TYPE_HARDWARE, filterPaint)
        } else {
            decor.setLayerPaint(filterPaint)
        }
    }

    // --- Opening things (needs unlock) ----------------------------------------------------------

    /**
     * Presses a call app's Answer, Decline or Hang up button, or a clock app's Snooze or Stop. Both
     * work from the lock screen as usual, so this doesn't ask to unlock first. False if refused.
     */
    fun sendCallAction(pi: PendingIntent?): Boolean {
        if (pi == null) return false
        return try {
            val options = ActivityOptions.makeBasic()
            if (Build.VERSION.SDK_INT >= 36) {
                options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE)
            } else if (Build.VERSION.SDK_INT >= 34) {
                @Suppress("DEPRECATION")
                options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            }
            pi.send(activity, 0, null, null, null, null, options.toBundle())
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun openPendingIntent(pi: PendingIntent?, fallbackPackage: String?) {
        activity.runUnlocked {
            val sent = pi?.let {
                try {
                    val options = ActivityOptions.makeBasic()
                    if (Build.VERSION.SDK_INT >= 36) {
                        options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE)
                    } else if (Build.VERSION.SDK_INT >= 34) {
                        @Suppress("DEPRECATION")
                        options.setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                    }
                    it.send(activity, 0, null, null, null, null, options.toBundle())
                    true
                } catch (_: Throwable) {
                    false
                }
            } ?: false
            if (!sent && fallbackPackage != null) {
                activity.packageManager.getLaunchIntentForPackage(fallbackPackage)?.let { launch ->
                    try {
                        activity.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    fun openIntent(intent: Intent) {
        activity.runUnlocked {
            try {
                activity.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Throwable) {
            }
        }
    }

    /** Flips a smart-home switch; asks to unlock first unless switches are allowed while locked. */
    fun toggleHome(tile: HomeTile, allowWhileLocked: Boolean) {
        if (allowWhileLocked) SmartHome.toggle(tile) else activity.runUnlocked { SmartHome.toggle(tile) }
    }

    /** Opens the first of [intents] that some app on the phone can handle. */
    fun openFirst(intents: List<Intent>) {
        if (intents.isEmpty()) return
        activity.runUnlocked {
            for (intent in intents) {
                val opened = try {
                    activity.startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                } catch (_: Throwable) {
                    false
                }
                if (opened) break
            }
        }
    }

    /** True when Google Home is installed (the Home widget opens it). */
    fun hasGoogleHome(): Boolean =
        activity.packageManager.getLaunchIntentForPackage(app.nightstand.core.GOOGLE_HOME_PACKAGE) != null

    fun openGoogleHome() {
        val pkg = app.nightstand.core.GOOGLE_HOME_PACKAGE
        val launch = activity.packageManager.getLaunchIntentForPackage(pkg)
        if (launch != null) {
            openIntent(launch)
        } else {
            openIntent(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$pkg")))
        }
    }

    /**
     * Starts the phone's voice assistant (Gemini or Google Assistant), already listening, so you
     * can say "Turn off the bedroom light". (VOICE_COMMAND is not used: Google's app only answers
     * it for Bluetooth headsets.)
     */
    fun startVoiceAssistant(): Boolean {
        val pm = activity.packageManager
        val voice = listOf(Intent("android.intent.action.VOICE_ASSIST"), Intent(Intent.ACTION_ASSIST))
            .firstOrNull { it.resolveActivity(pm) != null } ?: return false
        openIntent(voice)
        return true
    }

    fun openMusicApp() {
        openPendingIntent(NowPlayingRepository.sessionActivity(), NowPlayingRepository.currentPackage())
    }

    fun openSettings() {
        activity.runUnlocked {
            activity.startActivity(Intent(activity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    val isManual: Boolean get() = manual

    private companion object {
        /** How long the sunrise takes before an alarm. */
        const val SUNRISE_MS = 10 * 60_000L

        /** Screen brightness the sunrise ends at, and while an alarm rings at night. */
        const val WAKE_BRIGHTNESS = 0.6f

        /** How long StandBy waits, untouched at night, before bedtime mode turns it black. */
        const val BEDTIME_AFTER_MS = 2 * 60_000L
    }
}
