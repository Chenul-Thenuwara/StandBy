package app.nightstand.media

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.VolumeProvider
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.drawable.toBitmap
import androidx.palette.graphics.Palette
import app.nightstand.core.SettingsStore
import app.nightstand.service.MediaListenerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.roundToInt

data class ArtColors(val dominant: Color, val vibrant: Color, val dark: Color)

/**
 * One of the music app's own buttons, besides play, pause and skip: Spotify's "Add to Liked
 * Songs" heart, shuffle, repeat, "30 seconds back" in podcast apps...
 */
data class MediaAction(val id: String, val name: String, val icon: Bitmap?)

data class NowPlaying(
    val packageName: String,
    val appLabel: String,
    val title: String,
    val artist: String,
    val album: String,
    val art: Bitmap?,
    val colors: ArtColors?,
    val durationMs: Long,
    val positionMs: Long,
    val positionUpdatedAt: Long,
    val speed: Float,
    val isPlaying: Boolean,
    val canSeek: Boolean,
    /** When playback last stopped (elapsedRealtime); 0 if it was already stopped when first seen. */
    val stoppedAt: Long = 0L,
    /** The music app's extra buttons (at most two), in its own order. */
    val actions: List<MediaAction> = emptyList(),
) {
    /** Playing now, or paused only a short while ago (a long-paused session shouldn't hang around). */
    fun isRecent(now: Long = SystemClock.elapsedRealtime()): Boolean =
        isPlaying || (stoppedAt > 0L && now - stoppedAt < RECENT_MS)

    companion object {
        const val RECENT_MS = 10 * 60_000L
    }

    fun positionAt(now: Long = SystemClock.elapsedRealtime()): Long {
        val p = if (isPlaying) positionMs + ((now - positionUpdatedAt) * speed).toLong() else positionMs
        return if (durationMs > 0) p.coerceIn(0, durationMs) else p.coerceAtLeast(0)
    }
}

/**
 * Follows whichever music app is playing (Apple Music first) through Android's media sessions.
 * Requires notification access (see [MediaListenerService]).
 */
object NowPlayingRepository {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow<NowPlaying?>(null)
    val state: StateFlow<NowPlaying?> = _state.asStateFlow()

    /** False when notification access hasn't been granted yet. */
    private val _available = MutableStateFlow(false)
    val available: StateFlow<Boolean> = _available.asStateFlow()

    private var appContext: Context? = null
    private var refs = 0
    private var manager: MediaSessionManager? = null
    private var controller: MediaController? = null
    private var registered = false

    private var trackKey: String? = null
    private var art: Bitmap? = null
    private var colors: ArtColors? = null
    private var artJob: Job? = null
    private val labels = HashMap<String, String>()
    private var stopKey: Any? = null
    private var wasPlaying = false
    private var stoppedAt = 0L

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { list ->
        choose(list.orEmpty())
    }

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = publish()

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publish()
            if (state?.state != PlaybackState.STATE_PLAYING) rechoose()
        }

        override fun onSessionDestroyed() {
            setController(null)
            rechoose()
        }
    }

    fun attach(context: Context) {
        appContext = context.applicationContext
        refs++
        if (refs == 1) register()
    }

    fun detach() {
        if (refs > 0) refs--
        if (refs == 0) unregister()
    }

    /** Call after notification access changes. */
    fun refresh() {
        if (refs > 0) {
            unregister()
            register()
        }
    }

    private fun component(ctx: Context) = ComponentName(ctx, MediaListenerService::class.java)

    private fun register() {
        val ctx = appContext ?: return
        val msm = ctx.getSystemService(MediaSessionManager::class.java) ?: return
        manager = msm
        try {
            msm.addOnActiveSessionsChangedListener(sessionsListener, component(ctx), main)
            registered = true
            _available.value = true
            choose(msm.getActiveSessions(component(ctx)))
        } catch (_: SecurityException) {
            registered = false
            _available.value = false
            setController(null)
        }
    }

    private fun unregister() {
        if (registered) {
            try {
                manager?.removeOnActiveSessionsChangedListener(sessionsListener)
            } catch (_: Throwable) {
            }
        }
        registered = false
        setController(null)
    }

    private fun rechoose() {
        val ctx = appContext ?: return
        val msm = manager ?: return
        if (!registered) return
        try {
            choose(msm.getActiveSessions(component(ctx)))
        } catch (_: SecurityException) {
        }
    }

    private fun isPlaying(c: MediaController): Boolean {
        val st = c.playbackState?.state
        return st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING
    }

    private fun choose(list: List<MediaController>) {
        val preferred = SettingsStore.current.preferredPlayer
        val chosen = list.firstOrNull { it.packageName == preferred && isPlaying(it) }
            ?: list.firstOrNull { isPlaying(it) }
            ?: list.firstOrNull { it.packageName == preferred }
            ?: list.firstOrNull()
        if (chosen != null && chosen.sessionToken == controller?.sessionToken) {
            publish()
            return
        }
        setController(chosen)
    }

    private fun setController(c: MediaController?) {
        controller?.unregisterCallback(callback)
        controller = c
        c?.registerCallback(callback, main)
        publish()
    }

    private fun publish() {
        val c = controller
        val ctx = appContext
        if (c == null || ctx == null) {
            _state.value = null
            return
        }
        val md = c.metadata
        val ps = c.playbackState
        if (md == null && ps == null) {
            _state.value = null
            return
        }
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE) ?: ""
        val album = md?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val duration = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val st = ps?.state ?: PlaybackState.STATE_NONE
        val playing = st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING ||
            st == PlaybackState.STATE_FAST_FORWARDING || st == PlaybackState.STATE_REWINDING
        val actions = ps?.actions ?: 0L

        // Album art: keep it per track so the picture doesn't flicker on every update.
        val key = "${c.packageName}|$title|$artist|$album"
        val bitmap = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        val artUri = md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
            ?: md?.getString(MediaMetadata.METADATA_KEY_ART_URI)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
        if (key != trackKey) {
            trackKey = key
            art = bitmap
            colors = null
            artJob?.cancel()
            artJob = scope.launch {
                val bmp = bitmap ?: artUri?.let { loadArt(ctx, it) }
                val pal = bmp?.let { withContext(Dispatchers.Default) { paletteOf(it) } }
                if (trackKey == key) {
                    art = bmp
                    colors = pal
                    publish()
                }
            }
        } else if (art == null && bitmap != null) {
            art = bitmap
        }

        // Remember when this session stopped playing, so a long-paused song can step aside.
        val sessionKey = c.sessionToken
        if (sessionKey != stopKey) {
            stopKey = sessionKey
            // A session that was already paused when first seen counts as paused long ago.
            stoppedAt = 0L
            wasPlaying = playing
        } else if (wasPlaying && !playing) {
            stoppedAt = SystemClock.elapsedRealtime()
            wasPlaying = false
        } else if (playing) {
            wasPlaying = true
            stoppedAt = 0L
        }

        _state.value = NowPlaying(
            packageName = c.packageName,
            appLabel = label(ctx, c.packageName),
            title = title,
            artist = artist,
            album = album,
            art = art,
            colors = colors,
            durationMs = duration,
            positionMs = ps?.position ?: 0L,
            positionUpdatedAt = ps?.lastPositionUpdateTime?.takeIf { it > 0 } ?: SystemClock.elapsedRealtime(),
            speed = ps?.playbackSpeed?.takeIf { it > 0f } ?: 1f,
            isPlaying = playing,
            canSeek = duration > 0 && (actions == 0L || actions and PlaybackState.ACTION_SEEK_TO != 0L),
            stoppedAt = stoppedAt,
            actions = customActions(ctx, c.packageName, ps),
        )
    }

    // --- The app's own buttons ----------------------------------------------------------------
    // Spotify (and others) put buttons like "Add to Liked Songs" in the media session, with icons
    // from their own app. Android's media controls draw them the same way.

    private val actionIcons = HashMap<String, Bitmap?>()

    private fun customActions(ctx: Context, pkg: String, ps: PlaybackState?): List<MediaAction> {
        val list = ps?.customActions.orEmpty()
        if (list.isEmpty()) return emptyList()
        return list.take(2).map { a ->
            val icon = if (a.icon == 0) null else actionIcons.getOrPut("$pkg/${a.icon}") {
                runCatching {
                    val res = ctx.packageManager.getResourcesForApplication(pkg)
                    res.getDrawable(a.icon, null)?.toBitmap(96, 96)
                }.getOrNull()
            }
            MediaAction(a.action, a.name?.toString().orEmpty(), icon)
        }
    }

    fun sendAction(id: String) {
        controller?.transportControls?.sendCustomAction(id, null)
    }

    // --- Volume -----------------------------------------------------------------------------
    // When the music is cast to a speaker (a Nest speaker, a TV...), its volume belongs to that
    // speaker, not to the phone, so the volume bar talks to the session instead.

    private fun remote(): MediaController.PlaybackInfo? = controller?.playbackInfo?.takeIf {
        it.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE &&
            it.volumeControl != VolumeProvider.VOLUME_CONTROL_FIXED && it.maxVolume > 0
    }

    /** True when the music plays on another device (cast), not the phone. */
    fun isRemote(): Boolean = remote() != null

    fun volume(am: AudioManager?): Float {
        remote()?.let { return it.currentVolume.toFloat() / it.maxVolume }
        val max = (am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 1).coerceAtLeast(1)
        return (am?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0).toFloat() / max
    }

    fun setVolume(am: AudioManager?, fraction: Float) {
        val f = fraction.coerceIn(0f, 1f)
        val info = remote()
        if (info != null) {
            controller?.setVolumeTo((f * info.maxVolume).roundToInt(), 0)
            return
        }
        val max = (am?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 1).coerceAtLeast(1)
        try {
            am?.setStreamVolume(AudioManager.STREAM_MUSIC, (f * max).roundToInt(), 0)
        } catch (_: SecurityException) {
            // Do Not Disturb can block volume changes.
        }
    }

    // --- Controls ---------------------------------------------------------------------------

    fun playPause() {
        val c = controller ?: return
        if (isPlaying(c)) c.transportControls.pause() else c.transportControls.play()
    }

    fun next() {
        controller?.transportControls?.skipToNext()
    }

    fun previous() {
        controller?.transportControls?.skipToPrevious()
    }

    fun seekTo(positionMs: Long) {
        controller?.transportControls?.seekTo(positionMs)
    }

    fun sessionActivity(): PendingIntent? = controller?.sessionActivity

    fun currentPackage(): String? = controller?.packageName

    // --- Helpers ----------------------------------------------------------------------------

    private fun label(ctx: Context, pkg: String): String = labels.getOrPut(pkg) {
        try {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) {
            when (pkg) {
                "com.apple.android.music" -> "Apple Music"
                "com.spotify.music" -> "Spotify"
                else -> pkg
            }
        }
    }

    private suspend fun loadArt(ctx: Context, uri: String): Bitmap? = withContext(Dispatchers.IO) {
        try {
            val u = Uri.parse(uri)
            when (u.scheme) {
                "http", "https" -> {
                    val conn = URL(uri).openConnection() as HttpURLConnection
                    conn.connectTimeout = 8_000
                    conn.readTimeout = 8_000
                    try {
                        conn.inputStream.use { BitmapFactory.decodeStream(it) }
                    } finally {
                        conn.disconnect()
                    }
                }
                else -> ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it) }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun paletteOf(bmp: Bitmap): ArtColors? = try {
        val soft = if (bmp.config == Bitmap.Config.HARDWARE) bmp.copy(Bitmap.Config.ARGB_8888, false) else bmp
        val small = Bitmap.createScaledBitmap(soft, 96, 96, true)
        val p = Palette.from(small).maximumColorCount(16).generate()
        val dominant = p.getDominantColor(0xFF333338.toInt())
        val vibrant = p.getVibrantColor(p.getLightVibrantColor(dominant))
        val dark = p.getDarkMutedColor(p.getDarkVibrantColor(0xFF121214.toInt()))
        ArtColors(Color(dominant), Color(vibrant), Color(dark))
    } catch (_: Throwable) {
        null
    }
}
