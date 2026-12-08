package app.nightstand.core

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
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
        battery.value = BatteryInfo(
            percent = pct,
            plugged = plugged != 0,
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
            full = status == BatteryManager.BATTERY_STATUS_FULL || pct >= 100,
            wireless = plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS,
        )
    }

    fun readBatteryNow(context: Context) {
        val sticky = context.applicationContext.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (sticky != null) updateBattery(sticky)
    }
}
