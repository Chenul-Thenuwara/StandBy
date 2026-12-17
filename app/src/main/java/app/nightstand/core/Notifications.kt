package app.nightstand.core

import app.nightstand.i18n.T

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context

object Notifications {
    const val CHANNEL_SERVICE = "standby_service"
    const val CHANNEL_LAUNCH = "standby_launch"
    const val ID_SERVICE = 1001
    const val ID_LAUNCH = 1002

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val service = NotificationChannel(CHANNEL_SERVICE, T("StandBy watcher"), NotificationManager.IMPORTANCE_MIN).apply {
            description = T("Quietly waits for charging so the clock can appear by itself. You can hide this notification.")
            setShowBadge(false)
        }
        val launch = NotificationChannel(CHANNEL_LAUNCH, T("StandBy launcher"), NotificationManager.IMPORTANCE_HIGH).apply {
            description = T("Used to open the bedside clock over the lock screen.")
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        nm.createNotificationChannels(listOf(service, launch))
    }

    fun canPost(context: Context): Boolean = Perms.postNotifications(context) &&
        (context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() != false)
}
