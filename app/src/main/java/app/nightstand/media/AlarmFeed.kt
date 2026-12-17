package app.nightstand.media

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** An alarm or timer that's ringing right now, with the clock app's own Snooze and Stop. */
data class RingingAlarm(
    val key: String,
    val packageName: String,
    /** The alarm's name ("Wake up"), or blank. */
    val label: String,
    /** A timer that has run out rather than an alarm (it has no Snooze). */
    val isTimer: Boolean,
    val snooze: PendingIntent?,
    val stop: PendingIntent?,
    /** A timer's "Add 1 min". */
    val addTime: PendingIntent?,
    /** Opens the clock app's own alarm screen. */
    val open: PendingIntent?,
)

/**
 * Follows ringing alarms and timers through the notification clock apps post while they ring
 * (category "alarm", with a full-screen alarm screen): Google Clock, Xiaomi Clock, Samsung Clock...
 * Upcoming, snoozed and running-timer notifications have no full-screen screen, so they don't count.
 */
object AlarmFeed {
    private val _alarm = MutableStateFlow<RingingAlarm?>(null)
    val alarm: StateFlow<RingingAlarm?> = _alarm.asStateFlow()

    /** When the last alarm stopped ringing (elapsedRealtime), so StandBy can come back afterwards. */
    @Volatile
    var endedAt = 0L
        private set

    /** The clock app whose alarm rang last. */
    @Volatile
    var lastPackage: String? = null
        private set

    /**
     * True for what a clock app posts as its alarm stops ringing ("Snoozing until 7:10", "Missed
     * alarm"): you just saw it, so it doesn't need to pop up on StandBy as well.
     */
    fun isAftermath(sbn: StatusBarNotification): Boolean =
        sbn.packageName == lastPackage && SystemClock.elapsedRealtime() - endedAt < 15_000

    // English and Chinese, so the buttons of both kinds of clock app are found.
    private val snoozeWords = listOf("snooze", "稍后", "再响", "小睡", "延时")
    private val stopWords = listOf("stop", "dismiss", "turn off", "done", "停止", "关闭", "结束", "停止闹钟")
    private val addWords = listOf("add 1", "+1", "+ 1", "+0:", "+1:00", "加 1", "加1", "延长", "增加")

    fun onPosted(ctx: Context, sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        if (sbn.packageName == ctx.packageName) return
        val current = _alarm.value
        val ringing = if (n.category == Notification.CATEGORY_ALARM) read(sbn, n) else null
        when {
            ringing != null -> {
                lastPackage = ringing.packageName
                _alarm.value = ringing
            }
            // The same notification now says something else ("Missed alarm", "Snoozing until 7:10").
            current != null && current.key == sbn.key -> end()
        }
    }

    fun onRemoved(sbn: StatusBarNotification) {
        val current = _alarm.value ?: return
        if (current.key == sbn.key) end()
    }

    private fun end() {
        _alarm.value = null
        endedAt = SystemClock.elapsedRealtime()
    }

    private fun read(sbn: StatusBarNotification, n: Notification): RingingAlarm? {
        var snooze: PendingIntent? = null
        var stop: PendingIntent? = null
        var addTime: PendingIntent? = null
        for (a in n.actions.orEmpty()) {
            val t = a.title?.toString()?.lowercase()?.trim() ?: continue
            when {
                snooze == null && snoozeWords.any { t.startsWith(it) } -> snooze = a.actionIntent
                stop == null && stopWords.any { t.startsWith(it) } -> stop = a.actionIntent
                addTime == null && addWords.any { t.startsWith(it) } -> addTime = a.actionIntent
            }
        }
        // Only the ringing one opens a full-screen alarm screen; some clocks leave that out but
        // still offer Snooze while it rings.
        if (n.fullScreenIntent == null && snooze == null) return null

        val extras = n.extras
        // Newer Google Clock draws its notification as "metrics" (Android 17) and leaves the title empty.
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
            ?.takeIf { it.isNotEmpty() } ?: metricLabels(extras).firstOrNull().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        // A timer's notification is titled exactly "Timer"/"计时"/"定时"; an alarm called
        // "定时起床" must stay an alarm, so match the whole title and only fall back to the body.
        val timerTitles = setOf("timer", "计时", "计时器", "定时", "定时器")
        val timerNotes = listOf("time's up", "time’s up", "time is up", "时间到")
        val isTimer = snooze == null && (
            addTime != null ||
                title.lowercase() in timerTitles ||
                timerNotes.any { text.lowercase().contains(it) }
            )
        // The clock apps title the notification "Alarm" or with its name; the name is what's worth showing.
        val label = when {
            n.visibility == Notification.VISIBILITY_SECRET -> ""
            title.isBlank() || title.equals("alarm", ignoreCase = true) || title == "闹钟" || title == "警报" -> ""
            isTimer -> ""
            looksLikeTime(title) -> ""
            else -> title
        }
        return RingingAlarm(
            key = sbn.key,
            packageName = sbn.packageName,
            label = label,
            isTimer = isTimer,
            snooze = snooze,
            stop = stop,
            addTime = addTime,
            open = n.fullScreenIntent ?: n.contentIntent,
        )
    }

    private fun metricLabels(extras: android.os.Bundle): List<String> {
        @Suppress("DEPRECATION")
        val metrics = runCatching { extras.get("android.metrics") as? List<*> }.getOrNull() ?: return emptyList()
        return metrics.mapNotNull { (it as? android.os.Bundle)?.getCharSequence("label")?.toString()?.trim() }
            .filter { it.isNotEmpty() }
    }

    private fun looksLikeTime(s: String) = Regex("""^\d{1,2}[:.]\d{2}(\s?[ap]\.?m\.?)?$""", RegexOption.IGNORE_CASE).matches(s)
}
