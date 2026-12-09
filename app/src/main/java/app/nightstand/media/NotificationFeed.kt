package app.nightstand.media

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.graphics.drawable.toBitmap
import app.nightstand.core.SettingsStore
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
        // Alarms and timers have their own screen on StandBy (AlarmLayer) and the Alarm widget.
        Notification.CATEGORY_ALARM,
    )

    fun onPosted(ctx: Context, sbn: StatusBarNotification, rankingMap: NotificationListenerService.RankingMap?) {
        if (!StandbyRuntime.visible.value) return
        if (sbn.packageName == ctx.packageName) return
        val n = sbn.notification ?: return
        if (sbn.isOngoing || !sbn.isClearable) return
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (n.category in ignoredCategories) return
        if (AlarmFeed.isAftermath(sbn)) return
        if (SettingsStore.current.followDnd && dndOn(ctx)) return
        val extras = n.extras
        if (extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return
        var override = NotificationListenerService.Ranking.VISIBILITY_NO_OVERRIDE
        if (rankingMap != null) {
            val ranking = NotificationListenerService.Ranking()
            if (rankingMap.getRanking(sbn.key, ranking)) {
                if (ranking.importance < NotificationManager.IMPORTANCE_DEFAULT) return
                // Android pops high-priority notifications up on top of StandBy by itself; showing our
                // banner as well would give two at once. Ours is only for the quieter ones it doesn't,
                // and never when Do Not Disturb hides pop-ups.
                if (ranking.importance >= NotificationManager.IMPORTANCE_HIGH) return
                if (ranking.suppressedVisualEffects and NotificationManager.Policy.SUPPRESSED_EFFECT_PEEK != 0) return
                override = ranking.lockscreenVisibilityOverride
            }
        }
        var title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        var text = (extras.getCharSequence(Notification.EXTRA_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        // StandBy sits on the lock screen, so follow the lock screen's own privacy rules (as Android's
        // System UI does): "secret" never shows; "private" shows its public version when the user hides
        // sensitive content for this app, or for every app.
        if (isLocked(ctx)) {
            val secret = Notification.VISIBILITY_SECRET
            if (n.visibility == secret || override == secret || settingOff(ctx, "lock_screen_show_notifications")) return
            val redact = override == Notification.VISIBILITY_PRIVATE ||
                (n.visibility == Notification.VISIBILITY_PRIVATE && settingOff(ctx, "lock_screen_allow_private_notifications"))
            if (redact) {
                val pub = n.publicVersion?.extras
                title = pub?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                text = pub?.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
            }
        }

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

    /** True while Do Not Disturb (or a bedtime / focus mode that silences notifications) is on. */
    private fun dndOn(ctx: Context): Boolean {
        val filter = ctx.getSystemService(NotificationManager::class.java)?.currentInterruptionFilter ?: return false
        return filter != NotificationManager.INTERRUPTION_FILTER_ALL && filter != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
    }

    private fun isLocked(ctx: Context): Boolean =
        ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked ?: true

    /**
     * True when the phone's lock-screen setting [key] is turned off ("don't show notifications" /
     * "hide sensitive content"). If Android won't let apps read it, only the per-app and
     * per-notification rules apply.
     */
    private fun settingOff(ctx: Context, key: String): Boolean = runCatching {
        Settings.Secure.getInt(ctx.contentResolver, key, 1) == 0
    }.getOrDefault(false)
}
