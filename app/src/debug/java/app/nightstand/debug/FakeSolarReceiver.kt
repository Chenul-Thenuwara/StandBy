package app.nightstand.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.nightstand.standby.SolarPreview

/**
 * Debug builds only: shows the Solar clock at another time of day.
 *   adb shell am broadcast -n app.nightstand/app.nightstand.debug.FakeSolarReceiver --ei minutes 1080   (18:00)
 *   ... --ei minutes -1   (back to the real time)
 */
class FakeSolarReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val m = intent.getIntExtra("minutes", -1)
        SolarPreview.minutes.value = if (m in 0 until 1440) m else null
    }
}
