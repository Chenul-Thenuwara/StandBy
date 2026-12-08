package app.nightstand.media

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.graphics.drawable.toBitmap
import app.nightstand.core.StandbyRuntime
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

data class IncomingNotification(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val icon: Bitmap?,
    val title: String,
    val text: String,
    val contentIntent: PendingIntent?,
)

/** New notifications that should pop up on the StandBy screen. */
object NotificationFeed {
    private val _events = MutableSharedFlow<IncomingNotification>(extraBufferCapacity = 8)
    val events: SharedFlow<IncomingNotification> = _events.asSharedFlow()

    private var lastSignature: String? = null
    private val icons = HashMap<String, Bitmap?>()
    private val labels = HashMap<String, String>()

    private val ignoredCategories = setOf(
        Notification.CATEGORY_TRANSPORT,
        Notification.CATEGORY_SERVICE,
        Notification.CATEGORY_PROGRESS,
        Notification.CATEGORY_SYSTEM,
        Notification.CATEGORY_STATUS,
    )

    fun onPosted(ctx: Context, sbn: StatusBarNotification, rankingMap: NotificationListenerService.RankingMap?) {
        if (!StandbyRuntime.visible.value) return
        if (sbn.packageName == ctx.packageName) return
        val n = sbn.notification ?: return
        if (sbn.isOngoing || !sbn.isClearable) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.category in ignoredCategories) return
        val extras = n.extras
        if (extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return
        if (rankingMap != null) {
            val ranking = NotificationListenerService.Ranking()
            if (rankingMap.getRanking(sbn.key, ranking)) {
                if (ranking.importance < NotificationManager.IMPORTANCE_DEFAULT) return
            }
        }
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (extras.getCharSequence(Notification.EXTRA_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val signature = "${sbn.key}|$title|$text"
        if (signature == lastSignature) return
        lastSignature = signature

        val pm = ctx.packageManager
        val label = labels.getOrPut(sbn.packageName) {
            try {
                pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
            } catch (_: Exception) {
                sbn.packageName
            }
        }
        val icon = icons.getOrPut(sbn.packageName) {
            try {
                pm.getApplicationIcon(sbn.packageName).toBitmap(128, 128)
            } catch (_: Exception) {
                null
            }
        }
        _events.tryEmit(
            IncomingNotification(sbn.key, sbn.packageName, label, icon, title, text, n.contentIntent),
        )
    }
}
