package app.nightstand.data

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract

/**
 * Google's own Calendar, Clock and Photos apps. Every "open" asks for Google's app first and falls
 * back to whatever app the phone uses (on Xiaomi phones that's often Xiaomi's own Calendar/Clock).
 */
object GoogleApps {
    const val CALENDAR = "com.google.android.calendar"
    const val CLOCK = "com.google.android.deskclock"
    const val PHOTOS = "com.google.android.apps.photos"

    fun installed(context: Context, pkg: String): Boolean =
        context.packageManager.getLaunchIntentForPackage(pkg) != null

    /** [intent] aimed at Google's app (when it's installed and can open it), then the plain one. */
    private fun preferGoogle(context: Context, intent: Intent, pkg: String): List<Intent> = buildList {
        val google = Intent(intent).setPackage(pkg)
        if (google.resolveActivity(context.packageManager) != null) add(google)
        add(intent)
    }

    /** Opens one event (the right occurrence of a repeating one). */
    fun calendarEvent(context: Context, e: CalEvent): List<Intent> {
        if (e.id <= 0L) return calendarDay(context, e.begin)
        val view = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.instanceBegin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.instanceEnd)
        return preferGoogle(context, view, CALENDAR) + calendarDay(context, e.begin)
    }

    /** Opens the calendar on the day that contains [millis]. */
    fun calendarDay(context: Context, millis: Long = System.currentTimeMillis()): List<Intent> {
        val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").also { ContentUris.appendId(it, millis) }.build()
        val view = Intent(Intent.ACTION_VIEW, uri)
        return preferGoogle(context, view, CALENDAR) + launcher(context, CALENDAR)
    }

    /** The alarms list: Google Clock first. */
    fun alarms(context: Context): List<Intent> =
        preferGoogle(context, Intent(AlarmClock.ACTION_SHOW_ALARMS), CLOCK) + launcher(context, CLOCK)

    private fun launcher(context: Context, pkg: String): List<Intent> =
        listOfNotNull(context.packageManager.getLaunchIntentForPackage(pkg))

    /** A friendly name for the app that set an alarm, e.g. "Google Clock". */
    fun appName(context: Context, pkg: String?): String? {
        if (pkg.isNullOrBlank()) return null
        if (pkg == CLOCK) return "Google Clock"
        return try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) {
            null
        }
    }
}
