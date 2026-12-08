package app.nightstand.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context

/** A wake-up alarm: when it rings, the app that set it, and how to open it there (if known). */
data class WakeAlarm(val time: Long, val pkg: String?, val showIntent: PendingIntent?)

/**
 * The next wake-up alarm: from Google Clock when it's installed, otherwise from any clock app.
 *
 * Android only tells apps about the single next "alarm clock", whichever app set it. Calendar apps
 * set one for some event reminders ("Calendar storage"), and Xiaomi's own Clock sets them for its
 * alarms and Bedtime, so with Google Clock installed only its alarms count. While another app's
 * alarm is first in line Android hides the Google Clock one behind it, so the last one seen is
 * remembered and shown until it has rung. (If it's turned off meanwhile, it can show until the
 * other alarm has passed and Android reports the real next one.)
 */
object NextAlarm {
    private const val PREFS = "nightstand_alarm"

    private fun isReminder(pkg: String?): Boolean {
        if (pkg == null) return false
        val p = pkg.lowercase()
        return "calendar" in p || p == "com.google.android.keep" || p == "com.google.android.apps.tasks" ||
            p == "com.xiaomi.notes" || p == "com.miui.notes"
    }

    fun current(context: Context): WakeAlarm? {
        val now = System.currentTimeMillis()
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val info = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock
        val pkg = info?.showIntent?.creatorPackage
        val accepted = if (GoogleApps.installed(context, GoogleApps.CLOCK)) pkg == GoogleApps.CLOCK else !isReminder(pkg)
        if (info != null && accepted) {
            prefs.edit().putLong("time", info.triggerTime).putString("pkg", pkg).apply()
            return WakeAlarm(info.triggerTime, pkg, info.showIntent)
        }
        if (info == null) {
            // No alarm at all: nothing is hidden, so forget the remembered one.
            prefs.edit().clear().apply()
            return null
        }
        val time = prefs.getLong("time", 0L)
        return if (time > now) WakeAlarm(time, prefs.getString("pkg", null), null) else null
    }

    /**
     * When [current] knows no alarm but Android does have one from another app (a Calendar
     * reminder, say), that one: it's what hides the Google Clock alarm until it has passed.
     */
    fun hiddenBehind(context: Context): WakeAlarm? {
        if (current(context) != null) return null
        val info = context.getSystemService(AlarmManager::class.java)?.nextAlarmClock ?: return null
        return WakeAlarm(info.triggerTime, info.showIntent?.creatorPackage, null)
    }
}
