package app.nightstand.data

import android.content.ContentUris
import android.content.Context
import android.provider.CalendarContract
import app.nightstand.core.Perms
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

data class CalEvent(
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val color: Int,
    val location: String?,
    /** Event id, for opening it in Google Calendar. */
    val id: Long = 0L,
    /** The occurrence's times as the calendar stores them (UTC midnight for all-day events). */
    val instanceBegin: Long = begin,
    val instanceEnd: Long = end,
)

object CalendarRepository {
    suspend fun upcoming(context: Context, max: Int = 6): List<CalEvent> = withContext(Dispatchers.IO) {
        if (!Perms.calendar(context)) return@withContext emptyList()
        val now = System.currentTimeMillis()
        val from = now - 12 * 3_600_000L
        val to = now + 3 * 24 * 3_600_000L
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from)
            ContentUris.appendId(it, to)
        }.build()
        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS,
            CalendarContract.Instances.EVENT_ID,
        )
        val out = ArrayList<CalEvent>()
        try {
            context.contentResolver.query(
                uri, projection, "${CalendarContract.Instances.VISIBLE} = 1", null,
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val allDay = c.getInt(3) == 1
                    val rawBegin = c.getLong(1)
                    val rawEnd = c.getLong(2)
                    var begin = rawBegin
                    var end = rawEnd
                    if (allDay) {
                        begin = utcMidnightToLocal(begin)
                        end = utcMidnightToLocal(end)
                    }
                    if (end <= now) continue
                    if (c.getInt(6) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED) continue
                    out += CalEvent(
                        title = c.getString(0)?.takeIf { it.isNotBlank() } ?: "(No title)",
                        begin = begin,
                        end = end,
                        allDay = allDay,
                        color = c.getInt(4),
                        location = c.getString(5)?.takeIf { it.isNotBlank() },
                        id = c.getLong(7),
                        instanceBegin = rawBegin,
                        instanceEnd = rawEnd,
                    )
                }
            }
        } catch (_: Throwable) {
        }
        out.sortedBy { it.begin }.take(max)
    }

    private fun utcMidnightToLocal(utcMillis: Long): Long {
        val date = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
        return date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }
}
