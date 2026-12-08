package app.nightstand.service

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.nightstand.media.NotificationFeed
import app.nightstand.media.NowPlayingRepository

/**
 * Android only lets an app read other apps' music sessions (Apple Music, Spotify...) if the user
 * grants it "notification access". This service is that access point; it also feeds incoming
 * notifications to the StandBy screen.
 */
class MediaListenerService : NotificationListenerService() {

    companion object {
        @Volatile
        var connected = false
            private set
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        connected = true
        NowPlayingRepository.refresh()
        StandbyService.start(this)
    }

    override fun onListenerDisconnected() {
        connected = false
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?, rankingMap: RankingMap?) {
        if (sbn != null) NotificationFeed.onPosted(this, sbn, rankingMap)
    }
}
