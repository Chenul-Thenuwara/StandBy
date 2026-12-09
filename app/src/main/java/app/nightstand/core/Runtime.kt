package app.nightstand.core

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.roundToInt

data class BatteryInfo(
    val percent: Int = -1,
    val plugged: Boolean = false,
    val charging: Boolean = false,
    val full: Boolean = false,
    val wireless: Boolean = false,
)

/** Shared, in-process state between the background service and the StandBy screen. */
object StandbyRuntime {
    /** True while the StandBy screen is started (on screen). */
    val visible = MutableStateFlow(false)

    /** True while a StandBy activity instance exists (even if the display is off). */
    @Volatile var alive = false

    /** elapsedRealtime of the last moment StandBy stopped being visible. */
    @Volatile var lastHiddenAt = 0L

    val battery = MutableStateFlow(BatteryInfo())

    fun updateBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val pct = if (level >= 0 && scale > 0) (level * 100f / scale).roundToInt() else -1
        val info = BatteryInfo(
            percent = pct,
            plugged = plugged != 0,
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
            full = status == BatteryManager.BATTERY_STATUS_FULL || pct >= 100,
            wireless = plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS,
        )
        battery.value = info
        ChargeEstimate.onBattery(info)
    }

    fun readBatteryNow(context: Context) {
        val sticky = context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (sticky != null) updateBattery(sticky)
    }
}

/**
 * When charging will be done. Android's own estimate is used when it's believable (some phones
 * report nonsense, like 1,400 hours); otherwise Nightstand times how fast the level is rising.
 */
object ChargeEstimate {
    private var startPercent = -1
    private var startAt = 0L

    fun onBattery(b: BatteryInfo) {
        if (!b.charging || b.full || b.percent < 0) {
            startPercent = -1
            return
        }
        if (startPercent < 0 || b.percent < startPercent) {
            startPercent = b.percent
            startAt = SystemClock.elapsedRealtime()
        }
    }

    /** When the battery will be full (System.currentTimeMillis), or 0 when there's no good guess yet. */
    fun fullAt(context: Context, b: BatteryInfo): Long {
        if (!b.charging || b.full || b.percent !in 0..99) return 0L
        val now = System.currentTimeMillis()
        val left = 100 - b.percent
        val system = runCatching {
            context.getSystemService(BatteryManager::class.java)?.computeChargeTimeRemaining() ?: -1L
        }.getOrDefault(-1L)
        // Believable: between 15 seconds and 15 minutes a percent, and at most a day.
        if (system > 0 && system in left * MIN_PER_PERCENT..minOf(left * MAX_PER_PERCENT, DAY)) return now + system
        val gained = b.percent - startPercent
        val elapsed = SystemClock.elapsedRealtime() - startAt
        if (startPercent < 0 || gained < 2 || elapsed < 3 * 60_000L) return 0L
        val perPercent = elapsed / gained
        if (perPercent !in MIN_PER_PERCENT..MAX_PER_PERCENT) return 0L
        // Phones slow down for the last 20% to spare the battery.
        val fast = (80 - b.percent).coerceAtLeast(0)
        val slow = left - fast
        return now + perPercent * fast + (perPercent * 1.8).toLong() * slow
    }

    private const val MIN_PER_PERCENT = 15_000L
    private const val MAX_PER_PERCENT = 15 * 60_000L
    private const val DAY = 24 * 3_600_000L
}
