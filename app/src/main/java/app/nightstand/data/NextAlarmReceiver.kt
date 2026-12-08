package app.nightstand.data

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Wakes whenever Android's next alarm changes, even while Nightstand is closed, so that a Google
 * Clock alarm that's first in line for a moment (between two Calendar reminders, say) is
 * remembered by [NextAlarm] and can still be shown after another app's alarm hides it again.
 *
 * Only Android sends this broadcast (it's protected), and all this does is read the next alarm.
 */
class NextAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED) return
        runCatching { NextAlarm.current(context) }
    }
}
