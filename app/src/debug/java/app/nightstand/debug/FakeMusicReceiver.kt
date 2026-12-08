package app.nightstand.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.SystemClock

/**
 * Debug builds only. Fakes a playing song so Now Playing can be checked without a music app:
 *   adb shell am broadcast -n app.nightstand/app.nightstand.debug.FakeMusicReceiver -a app.nightstand.debug.PLAY
 * Actions: PLAY, PAUSE, NEXT, STOP.
 */
class FakeMusicReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Optional: --es title "…" --es artist "…" --es album "…" --el duration <ms> --el position <ms>
        intent.getStringExtra("title")?.let { title ->
            FakeMusic.custom = FakeMusic.Custom(
                title,
                intent.getStringExtra("artist").orEmpty(),
                intent.getStringExtra("album").orEmpty(),
                intent.getLongExtra("duration", 214_000L),
            )
            FakeMusic.position = intent.getLongExtra("position", 0L)
        }
        when (intent.action) {
            "app.nightstand.debug.PLAY" -> FakeMusic.play(context)
            "app.nightstand.debug.PAUSE" -> FakeMusic.pause()
            "app.nightstand.debug.NEXT" -> FakeMusic.next(context)
            "app.nightstand.debug.STOP" -> FakeMusic.stop()
        }
    }
}

private object FakeMusic {
    private val tracks = listOf(
        Triple("Midnight Drive", "Test Artist", 0xFFFF6A3D.toInt() to 0xFF5B2A86.toInt()),
        Triple("Slow Tide", "Another Band", 0xFF2EC4B6.toInt() to 0xFF0B3C5D.toInt()),
    )
    data class Custom(val title: String, val artist: String, val album: String, val duration: Long)

    var custom: Custom? = null
    private var session: MediaSession? = null
    private var track = 0
    var position = 63_000L
    private var since = 0L
    private var playing = false

    private fun ensure(ctx: Context): MediaSession = session ?: MediaSession(ctx.applicationContext, "fake-music").also { s ->
        s.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = resume()
            override fun onPause() = pause()
            override fun onSkipToNext() = next(ctx)
            override fun onSkipToPrevious() = next(ctx)
            override fun onSeekTo(pos: Long) {
                position = pos
                since = SystemClock.elapsedRealtime()
                publishState()
            }
        })
        session = s
    }

    fun play(ctx: Context) {
        val s = ensure(ctx)
        publishMetadata(s)
        resume()
        s.isActive = true
    }

    fun next(ctx: Context) {
        custom = null
        track = (track + 1) % tracks.size
        position = 0
        since = SystemClock.elapsedRealtime()
        publishMetadata(ensure(ctx))
        publishState()
    }

    private fun resume() {
        since = SystemClock.elapsedRealtime()
        playing = true
        publishState()
    }

    fun pause() {
        if (playing) position += SystemClock.elapsedRealtime() - since
        playing = false
        publishState()
    }

    fun stop() {
        session?.isActive = false
        session?.release()
        session = null
        playing = false
    }

    private fun publishMetadata(s: MediaSession) {
        val (title, artist, colors) = tracks[track]
        val c = custom
        s.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, c?.title ?: title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, c?.artist ?: artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, c?.album ?: "Night Sessions")
                .putLong(MediaMetadata.METADATA_KEY_DURATION, c?.duration ?: 214_000L)
                .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover(colors.first, colors.second))
                .build(),
        )
    }

    private fun publishState() {
        val now = SystemClock.elapsedRealtime()
        val pos = if (playing) position + (now - since) else position
        position = pos
        since = now
        session?.setPlaybackState(
            PlaybackState.Builder()
                .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, pos, 1f, now)
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO,
                )
                .build(),
        )
    }

    private fun cover(a: Int, b: Int): Bitmap {
        val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 512f, 512f, a, b, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 512f, 512f, p)
        p.shader = null
        p.color = 0xD9FFFFFF.toInt()
        c.drawCircle(256f, 256f, 120f, p)
        return bmp
    }
}
