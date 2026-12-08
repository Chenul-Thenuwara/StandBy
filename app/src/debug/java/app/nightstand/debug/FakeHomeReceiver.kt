package app.nightstand.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.nightstand.home.DeviceKind
import app.nightstand.home.HomeTile
import app.nightstand.home.SmartHome

/**
 * Debug builds only: fills the Home widget with made-up devices (an emulator has no Google Home).
 *   adb shell am broadcast -n app.nightstand/app.nightstand.debug.FakeHomeReceiver -a app.nightstand.debug.HOME
 *   ... -a app.nightstand.debug.HOME_OFF   (back to "not connected")
 *   ... -a app.nightstand.debug.TUYA_SELFTEST   (logs whether Tuya signing matches Tuya's examples)
 */
class FakeHomeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            "app.nightstand.debug.HOME" -> SmartHome.showSamples(
                listOf(
                    HomeTile("1", "Bedside lamp", "Bedroom", DeviceKind.LIGHT, on = true, online = true),
                    HomeTile("2", "Ceiling light", "Bedroom", DeviceKind.LIGHT, on = false, online = true),
                    HomeTile("3", "Fan", "Bedroom", DeviceKind.FAN, on = false, online = true),
                    HomeTile("4", "Heater plug", "Living room", DeviceKind.PLUG, on = true, online = true),
                    HomeTile("5", "Hall light", "Hall", DeviceKind.LIGHT, on = null, online = false),
                    HomeTile("6", "Living room TV", "Living room", DeviceKind.TV, on = false, online = true),
                ),
            )
            "app.nightstand.debug.HOME_OFF" -> SmartHome.showSamples(null)
            // Checks Tuya request signing against Tuya's documented examples.
            "app.nightstand.debug.TUYA_SELFTEST" -> android.util.Log.i("TuyaCloud", "selfTest=" + app.nightstand.home.TuyaCloud.selfTest())
        }
    }
}
