package app.nightstand.media

import app.nightstand.i18n.T

import android.app.Notification
import android.app.PendingIntent
import android.app.Person
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A phone or app call (WhatsApp, Telegram...) that's ringing or in progress. */
data class PhoneCall(
    val key: String,
    val packageName: String,
    val appLabel: String,
    val appIcon: Bitmap?,
    /** The caller's name or number; blank when the call app hides it on the lock screen. */
    val caller: String,
    val photo: Bitmap?,
    val ringing: Boolean,
    /** When the call was answered (System.currentTimeMillis), or 0 when unknown. */
    val startedAt: Long,
    val answer: PendingIntent?,
    val decline: PendingIntent?,
    val hangUp: PendingIntent?,
    /** Opens the call app's own call screen. */
    val open: PendingIntent?,
)

/**
 * Follows calls through the notifications call apps post for them (category "call"): Android's
 * phone app, WhatsApp, Telegram, Meet... No phone permission is needed, and the Answer, Decline and
 * Hang up buttons are the call app's own.
 */
object CallFeed {
    private val _call = MutableStateFlow<PhoneCall?>(null)
    val call: StateFlow<PhoneCall?> = _call.asStateFlow()

    /** When the last call ended (elapsedRealtime), so StandBy can come back afterwards. */
    @Volatile
    var endedAt = 0L
        private set

    private val labels = HashMap<String, String>()
    private val icons = HashMap<String, Bitmap?>()

    // Words call apps use on their buttons, for those that don't use Android's call style (API 31).
    private val answerWords = listOf("answer", "accept", "pick up", "接听", "接通", "接起", "应答")
    private val declineWords = listOf("decline", "reject", "dismiss", "ignore", "挂断", "拒接", "拒绝", "忽略")
    private val hangUpWords = listOf("hang up", "end call", "end", "leave", "挂断", "结束通话", "结束")

    fun onPosted(ctx: Context, sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        if (n.category != Notification.CATEGORY_CALL) return
        if (sbn.packageName == ctx.packageName) return
        val call = read(ctx, sbn, n) ?: return
        _call.value = call
    }

    fun onRemoved(sbn: StatusBarNotification) {
        val current = _call.value ?: return
        if (current.key != sbn.key) return
        _call.value = null
        endedAt = SystemClock.elapsedRealtime()
    }

    /** True while a call rings or is in progress, by the call notification or the phone's audio mode. */
    fun inCall(ctx: Context): Boolean {
        if (_call.value != null) return true
        val mode = ctx.getSystemService(AudioManager::class.java)?.mode ?: return false
        return mode == AudioManager.MODE_RINGTONE || mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION ||
            (Build.VERSION.SDK_INT >= 30 && mode == AudioManager.MODE_CALL_SCREENING)
    }

    private fun read(ctx: Context, sbn: StatusBarNotification, n: Notification): PhoneCall? {
        val extras = n.extras
        var answer: PendingIntent? = null
        var decline: PendingIntent? = null
        var hangUp: PendingIntent? = null
        var ringing: Boolean? = null
        var caller = ""
        var photo: Bitmap? = null

        // Android 12+ call style: the call app says what each button does.
        if (Build.VERSION.SDK_INT >= 31) {
            answer = extras.parcelable(Notification.EXTRA_ANSWER_INTENT)
            decline = extras.parcelable(Notification.EXTRA_DECLINE_INTENT)
            hangUp = extras.parcelable(Notification.EXTRA_HANG_UP_INTENT)
            when (extras.getInt(Notification.EXTRA_CALL_TYPE, 0)) {
                Notification.CallStyle.CALL_TYPE_INCOMING -> ringing = true
                Notification.CallStyle.CALL_TYPE_ONGOING, Notification.CallStyle.CALL_TYPE_SCREENING -> ringing = false
            }
            extras.parcelable<Person>(Notification.EXTRA_CALL_PERSON)?.let { p ->
                caller = p.name?.toString().orEmpty()
                photo = runCatching { p.icon?.loadDrawable(ctx)?.toBitmap(160, 160) }.getOrNull()
            }
        }
        // Otherwise, go by the button labels.
        if (answer == null && decline == null && hangUp == null) {
            for (a in n.actions.orEmpty()) {
                val t = a.title?.toString()?.lowercase()?.trim() ?: continue
                when {
                    answer == null && answerWords.any { t.startsWith(it) } -> answer = a.actionIntent
                    decline == null && declineWords.any { t.startsWith(it) } -> decline = a.actionIntent
                    hangUp == null && hangUpWords.any { t.startsWith(it) } -> hangUp = a.actionIntent
                }
            }
        }
        if (caller.isBlank()) caller = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        // A secret notification shows no name on the lock screen, so neither do we.
        if (n.visibility == Notification.VISIBILITY_SECRET) {
            caller = ""
            photo = null
        }
        val isRinging = ringing ?: (answer != null)
        if (!isRinging && hangUp == null && answer == null && !sbn.isOngoing) return null

        val pm = ctx.packageManager
        val pkg = sbn.packageName
        val label = labels.getOrPut(pkg) {
            runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(T("Call"))
        }
        val icon = icons.getOrPut(pkg) { runCatching { pm.getApplicationIcon(pkg).toBitmap(96, 96) }.getOrNull() }
        val started = if (!isRinging && n.`when` > 0 && n.`when` <= System.currentTimeMillis()) n.`when` else 0L
        return PhoneCall(
            key = sbn.key,
            packageName = pkg,
            appLabel = label,
            appIcon = icon,
            caller = caller,
            photo = photo,
            ringing = isRinging,
            startedAt = started,
            answer = answer,
            decline = decline,
            hangUp = hangUp ?: if (!isRinging) decline else null,
            open = n.fullScreenIntent ?: n.contentIntent,
        )
    }

    private inline fun <reified T : android.os.Parcelable> android.os.Bundle.parcelable(key: String): T? =
        if (Build.VERSION.SDK_INT >= 33) {
            getParcelable(key, T::class.java)
        } else {
            @Suppress("DEPRECATION") getParcelable(key) as? T
        }
}
