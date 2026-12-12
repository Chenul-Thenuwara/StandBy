package app.nightstand.media

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A clock app's timer that's counting down (or paused), with the clock app's own buttons. */
data class RunningTimer(
    val key: String,
    val packageName: String,
    /** The timer's name ("5m Timer", "Pasta"), or blank. */
    val label: String,
    /** When it runs out (System.currentTimeMillis), or 0 while paused. */
    val endsAt: Long,
    /** Time left while paused, in ms (-1 while running). */
    val pausedLeft: Long,
    /** How many other timers are running beside this one. */
    val others: Int,
    val pause: PendingIntent?,
    val resume: PendingIntent?,
    /** "Reset" / "Stop" / "Delete" / "Cancel"; for several timers, "Reset all". */
    val stop: PendingIntent?,
    val addTime: PendingIntent?,
    val open: PendingIntent?,
) {
    val paused: Boolean get() = pausedLeft >= 0

    fun leftAt(now: Long): Long = if (paused) pausedLeft else (endsAt - now).coerceAtLeast(0)
}

/**
 * Follows timers that are counting down, through the notification the clock app keeps up meanwhile.
 * Android 17's Google Clock posts them as "metrics" with the exact end time; older clocks use a
 * counting-down chronometer. The ringing one is AlarmFeed's.
 */
object TimerFeed {
    private val _timer = MutableStateFlow<RunningTimer?>(null)
    val timer: StateFlow<RunningTimer?> = _timer.asStateFlow()

    private val pauseWords = listOf("pause", "暂停", "暂 停")
    private val resumeWords = listOf("resume", "start", "continue", "继续", "开始", "恢复")
    private val stopWords = listOf("reset", "stop", "delete", "cancel", "dismiss", "重置", "停止", "删除", "取消", "关闭")
    private val addWords = listOf("add 1", "+1", "+ 1", "+0:", "+1:00", "加 1", "加1", "延长", "增加")

    fun onPosted(ctx: Context, sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        if (sbn.packageName == ctx.packageName) return
        val current = _timer.value
        val t = if (n.fullScreenIntent == null && looksLikeClock(sbn, n)) read(ctx, sbn, n) else null
        when {
            t != null -> _timer.value = t
            current != null && current.key == sbn.key -> _timer.value = null
        }
    }

    fun onRemoved(sbn: StatusBarNotification) {
        if (_timer.value?.key == sbn.key) _timer.value = null
    }

    private fun looksLikeClock(sbn: StatusBarNotification, n: Notification): Boolean {
        val pkg = sbn.packageName.lowercase()
        val channel = n.channelId?.lowercase().orEmpty()
        return "clock" in pkg || "timer" in channel
    }

    private fun read(ctx: Context, sbn: StatusBarNotification, n: Notification): RunningTimer? {
        var pause: PendingIntent? = null
        var resume: PendingIntent? = null
        var stop: PendingIntent? = null
        var addTime: PendingIntent? = null
        for (a in n.actions.orEmpty()) {
            val t = a.title?.toString()?.lowercase()?.trim() ?: continue
            when {
                pause == null && pauseWords.any { t.startsWith(it) } -> pause = a.actionIntent
                resume == null && resumeWords.any { t.startsWith(it) } -> resume = a.actionIntent
                stop == null && stopWords.any { t.startsWith(it) } -> stop = a.actionIntent
                addTime == null && addWords.any { t.startsWith(it) } -> addTime = a.actionIntent
            }
        }
        val base = RunningTimer(
            key = sbn.key, packageName = sbn.packageName, label = "", endsAt = 0, pausedLeft = -1, others = 0,
            pause = pause, resume = resume, stop = stop, addTime = addTime, open = n.contentIntent,
        )
        return (if (Build.VERSION.SDK_INT >= 37) fromMetrics(ctx, n, base) else null) ?: fromChronometer(n, base)
    }

    /** Android 17 metric notifications: one countdown per timer, each with its own name. */
    private fun fromMetrics(ctx: Context, n: Notification, base: RunningTimer): RunningTimer? {
        if (Build.VERSION.SDK_INT < 37) return null
        val style = runCatching { Notification.Builder.recoverBuilder(ctx, n).style as? Notification.MetricStyle }
            .getOrNull() ?: return null
        val now = System.currentTimeMillis()
        val uptime = SystemClock.elapsedRealtime()
        val timers = style.metrics.mapNotNull { m ->
            val v = m.value as? Notification.Metric.TimeDifference ?: return@mapNotNull null
            if (!v.isTimer) return@mapNotNull null
            val paused = v.pausedDuration
            val label = m.label?.toString()?.trim().orEmpty()
            // The end is given either as a wall-clock time or on the phone's uptime clock.
            val zeroTime = v.zeroTime
            val zeroUptime = v.zeroElapsedRealtime
            when {
                paused != null -> Triple(label, 0L, paused.toMillis().coerceAtLeast(0))
                zeroTime != null -> Triple(label, zeroTime.toEpochMilli(), -1L)
                zeroUptime != null -> Triple(label, now + (zeroUptime - uptime), -1L)
                else -> null
            }
        }
        if (timers.isEmpty()) return null
        // The one that runs out first; paused ones only when nothing is running.
        val first = timers.filter { it.third < 0 }.minByOrNull { it.second }
            ?: timers.minBy { it.third }
        return base.copy(
            label = cleanLabel(first.first, n),
            endsAt = first.second,
            pausedLeft = first.third,
            others = timers.size - 1,
        ).takeIf { it.paused || it.endsAt > now - 1_000 }
    }

    /** Older clocks: a chronometer counting down to the notification's time. */
    private fun fromChronometer(n: Notification, base: RunningTimer): RunningTimer? {
        val extras = n.extras
        val countDown = extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false) &&
            extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (countDown && n.`when` > System.currentTimeMillis()) {
            return base.copy(label = cleanLabel(title, n), endsAt = n.`when`)
        }
        // Paused: no chronometer, but a Resume button and the time left written out ("4:32").
        if (base.resume != null && base.pause == null) {
            val left = parseDuration(text) ?: parseDuration(title) ?: return null
            val name = if (parseDuration(title) != null) "" else title
            return base.copy(label = cleanLabel(name, n), pausedLeft = left)
        }
        return null
    }

    private fun cleanLabel(label: String, n: Notification): String {
        // Google Clock renames a paused timer "Timer paused"; the bar says "Paused" itself.
        val s = label.replace(Regex("""(?i)[\s·•-]*paused$"""), "").trim()
        return when {
            n.visibility == Notification.VISIBILITY_SECRET -> ""
            s.equals("timer", ignoreCase = true) -> ""
            parseDuration(s) != null -> ""
            else -> s
        }
    }

    /** "4:32", "1:04:32" or "04:32" to milliseconds. */
    private fun parseDuration(s: String): Long? {
        val m = Regex("""^(?:(\d{1,2}):)?(\d{1,2}):(\d{2})$""").find(s.trim()) ?: return null
        val h = m.groupValues[1].toLongOrNull() ?: 0
        val min = m.groupValues[2].toLong()
        val sec = m.groupValues[3].toLong()
        return ((h * 60 + min) * 60 + sec) * 1000
    }
}
