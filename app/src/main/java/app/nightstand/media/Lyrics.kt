package app.nightstand.media

import android.content.Context
import app.nightstand.core.SettingsStore
import app.nightstand.data.readTextCapped
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class LyricLine(val timeMs: Long, val text: String)

sealed interface LyricsState {
    /** Lyrics are switched off, or nothing is playing. */
    data object Idle : LyricsState
    data object Loading : LyricsState
    data object NotFound : LyricsState
    data object Instrumental : LyricsState
    /** No connection, or the lyrics service didn't answer. */
    data object Offline : LyricsState
    /** [synced] lines carry times; otherwise every line has time 0 and the text just scrolls. */
    data class Ready(val lines: List<LyricLine>, val synced: Boolean) : LyricsState
}

/**
 * Finds lyrics for the song that is playing. Apple Music doesn't share its own lyrics with other
 * apps, so they come from LRCLIB (lrclib.net), a free, open lyrics database that most songs are in,
 * with times for each line. Only the song's name, artist, album and length are sent.
 * Results are kept on the phone, so a song is looked up once.
 */
object LyricsRepository {
    private const val API = "https://lrclib.net/api"
    private const val USER_AGENT = "Nightstand/1.1 (Android StandBy app)"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow<LyricsState>(LyricsState.Idle)
    val state: StateFlow<LyricsState> = _state.asStateFlow()

    private var appContext: Context? = null
    private var currentKey: String? = null
    private var job: Job? = null
    private val memory = object : LinkedHashMap<String, LyricsState>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LyricsState>?) = size > 40
    }

    /** Starts following the music. Safe to call more than once. */
    fun start(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        scope.launch {
            NowPlayingRepository.state.collect { np -> onTrack(np) }
        }
        scope.launch {
            SettingsStore.flow.collect { s ->
                if (!s.lyrics) {
                    job?.cancel()
                    currentKey = null
                    _state.value = LyricsState.Idle
                } else if (currentKey == null) {
                    onTrack(NowPlayingRepository.state.value)
                }
            }
        }
    }

    /** Try again after a failure (for example when the Wi-Fi comes back). */
    fun retry() {
        val key = currentKey ?: return
        memory.remove(key)
        currentKey = null
        onTrack(NowPlayingRepository.state.value)
    }

    private fun onTrack(np: NowPlaying?) {
        if (!SettingsStore.current.lyrics || np == null || np.title.isBlank()) {
            if (np == null || np.title.isBlank()) {
                job?.cancel()
                currentKey = null
                _state.value = LyricsState.Idle
            }
            return
        }
        val track = Track(np.title, np.artist, np.album, (np.durationMs / 1000.0).roundToInt())
        val key = track.key()
        if (key == currentKey) return
        currentKey = key
        job?.cancel()
        // Ads and podcasts have no lyrics: don't send them off to be looked up.
        if (isAdOrTalk(np)) {
            _state.value = LyricsState.NotFound
            return
        }
        memory[key]?.let {
            _state.value = it
            return
        }
        _state.value = LyricsState.Loading
        job = scope.launch {
            // Track changes arrive in bursts (title first, then length); wait for them to settle.
            delay(400)
            val result = withContext(Dispatchers.IO) { load(track, key) }
            if (currentKey == key) {
                if (result != LyricsState.Offline) memory[key] = result
                _state.value = result
            }
        }
    }

    // --- Lookup -----------------------------------------------------------------------------

    private data class Track(val title: String, val artist: String, val album: String, val durationSec: Int) {
        fun key(): String = "${title.lowercase()}|${artist.lowercase()}|$durationSec"
    }

    private fun load(track: Track, key: String): LyricsState {
        readCache(key)?.let { return it }
        val result = try {
            lookup(track)
        } catch (_: java.io.IOException) {
            return LyricsState.Offline
        } catch (_: Throwable) {
            return LyricsState.Offline
        }
        writeCache(key, result)
        return result
    }

    private fun lookup(t: Track): LyricsState {
        val artist = mainArtist(t.artist)
        val title = cleanTitle(t.title)
        val hasLength = t.durationSec in 1..3600

        // 1. Exact match on name, artist, album and length.
        if (hasLength) {
            get(t.title, artist, t.album, t.durationSec)?.let { return it }
            if (title != t.title) get(title, artist, t.album, t.durationSec)?.let { return it }
        }
        // 2. Search, then pick the closest length (songs often differ by a second or two between
        //    stores, and Apple Music titles carry extras like "(feat. …)" or "[Remastered]").
        val found = search(title, artist)
        val best = found
            .filter { it.optString("artistName").isNotBlank() }
            .sortedWith(
                compareBy<JSONObject> { if (it.isNull("syncedLyrics")) 1 else 0 }
                    .thenBy { if (hasLength) abs(it.optDouble("duration", 0.0) - t.durationSec) else 0.0 },
            )
            .firstOrNull { !hasLength || abs(it.optDouble("duration", 0.0) - t.durationSec) <= 4.0 }
        return best?.let { parse(it) } ?: LyricsState.NotFound
    }

    private fun get(title: String, artist: String, album: String, duration: Int): LyricsState? {
        if (artist.isBlank()) return null
        if (artist.isBlank()) return null
        val q = buildString {
            append("track_name=").append(enc(title))
            append("&artist_name=").append(enc(artist))
            if (album.isNotBlank()) append("&album_name=").append(enc(album))
            append("&duration=").append(duration)
        }
        val body = http("$API/get?$q") ?: return null
        return parse(JSONObject(body))
    }

    private fun search(title: String, artist: String): List<JSONObject> {
        val q = "track_name=${enc(title)}" + if (artist.isNotBlank()) "&artist_name=${enc(artist)}" else ""
        val body = http("$API/search?$q") ?: return emptyList()
        val arr = JSONArray(body)
        return List(arr.length()) { arr.getJSONObject(it) }
    }

    /** GET a URL; null when the song isn't there (404). Waits and retries once when asked to slow down. */
    private fun http(url: String, attempt: Int = 0): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 8_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("Accept", "application/json")
        try {
            return when (val code = conn.responseCode) {
                200 -> conn.inputStream.readTextCapped()
                404 -> null
                429, 503 -> {
                    if (attempt > 0) throw java.io.IOException("busy")
                    val wait = (conn.getHeaderField("Retry-After")?.toLongOrNull() ?: 2L).coerceIn(1, 20)
                    Thread.sleep(wait * 1000 + (0..300).random())
                    http(url, attempt + 1)
                }
                else -> throw java.io.IOException("HTTP $code")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(o: JSONObject): LyricsState {
        if (o.optBoolean("instrumental")) return LyricsState.Instrumental
        val synced = o.optString("syncedLyrics").takeUnless { o.isNull("syncedLyrics") }.orEmpty()
        if (synced.isNotBlank()) {
            val lines = parseLrc(synced)
            if (lines.isNotEmpty()) return LyricsState.Ready(lines, synced = true)
        }
        val plain = o.optString("plainLyrics").takeUnless { o.isNull("plainLyrics") }.orEmpty()
        if (plain.isNotBlank()) {
            return LyricsState.Ready(plain.lines().map { LyricLine(0L, it.trim()) }, synced = false)
        }
        return LyricsState.NotFound
    }

    private val stamp = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

    /** "[01:02.34] text" → LyricLine(62340, "text"). A line may carry several times. */
    fun parseLrc(lrc: String): List<LyricLine> {
        val out = ArrayList<LyricLine>()
        for (raw in lrc.lines()) {
            val stamps = stamp.findAll(raw).toList()
            if (stamps.isEmpty()) continue
            val text = raw.substring(stamps.last().range.last + 1).trim()
            for (m in stamps) {
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val frac = m.groupValues[3]
                val ms = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLong() * 100
                    2 -> frac.toLong() * 10
                    else -> frac.take(3).toLong()
                }
                out += LyricLine(min * 60_000 + sec * 1_000 + ms, text)
            }
        }
        out.sortBy { it.timeMs }
        return out
    }

    // --- Names ------------------------------------------------------------------------------

    /** "Artist A & Artist B" / "A, B" / "A feat. B" → "Artist A" (databases list the main artist). */
    private fun mainArtist(a: String): String =
        a.split(Regex("""\s*(?:,|&| feat\.? | ft\.? | x | with )\s*""", RegexOption.IGNORE_CASE))
            .firstOrNull()?.trim()?.ifBlank { a } ?: a

    /**
     * Drops "(feat. …)", "[Remastered 2011]", and the "- 2011 Remaster", "- Radio Edit",
     * "- From \"Film\"" or "- Live at …" endings Spotify puts on its titles.
     */
    private fun cleanTitle(t: String): String {
        var s = t.replace(Regex("""\s*[(\[](?:feat|ft|with|from|remaster|live|explicit|clean|bonus|single|radio|album|deluxe|mono|stereo|\d{4} remaster)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")
        s = s.replace(Regex("""\s+-\s+(?:.*\b(?:remaster(?:ed)?|live|single|radio|mono|stereo|edit|version|from|bonus|acoustic|demo|recorded at|sped up|slowed)\b.*)$""", RegexOption.IGNORE_CASE), "")
        return s.trim().ifBlank { t }
    }

    /**
     * Spotify's ads ("Advertisement", or the advertiser, by "Spotify") and podcast episodes
     * (much longer than a song) have no lyrics.
     */
    private fun isAdOrTalk(np: NowPlaying): Boolean {
        val title = np.title.trim().lowercase()
        val artist = np.artist.trim().lowercase()
        if (title == "advertisement" || title == "spotify" || (artist == "spotify" && np.album.isBlank())) return true
        return np.durationMs > 20 * 60_000L
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    // --- Cache on the phone -----------------------------------------------------------------

    private fun cacheFile(key: String): File? {
        val ctx = appContext ?: return null
        val hash = MessageDigest.getInstance("SHA-1").digest(key.toByteArray())
            .joinToString("") { "%02x".format(Locale.US, it) }
        return File(File(ctx.cacheDir, "lyrics").apply { mkdirs() }, "$hash.json")
    }

    private fun readCache(key: String): LyricsState? = try {
        cacheFile(key)?.takeIf { it.exists() }?.readText()?.let { txt ->
            val o = JSONObject(txt)
            when (o.optString("kind")) {
                "notfound" -> {
                    // Songs get added over time: look again after a week.
                    if (System.currentTimeMillis() - o.optLong("at") > 7L * 86_400_000) null else LyricsState.NotFound
                }
                "instrumental" -> LyricsState.Instrumental
                "synced" -> LyricsState.Ready(parseLrc(o.getString("text")), synced = true)
                "plain" -> LyricsState.Ready(o.getString("text").lines().map { LyricLine(0L, it) }, synced = false)
                else -> null
            }
        }
    } catch (_: Throwable) {
        null
    }

    private fun writeCache(key: String, state: LyricsState) {
        try {
            val o = JSONObject().put("at", System.currentTimeMillis())
            when (state) {
                LyricsState.NotFound -> o.put("kind", "notfound")
                LyricsState.Instrumental -> o.put("kind", "instrumental")
                is LyricsState.Ready -> if (state.synced) {
                    o.put("kind", "synced").put("text", state.lines.joinToString("\n") { l ->
                        val m = l.timeMs / 60_000
                        val s = (l.timeMs % 60_000) / 1000
                        val cs = (l.timeMs % 1000) / 10
                        "[%02d:%02d.%02d]%s".format(Locale.US, m, s, cs, l.text)
                    })
                } else {
                    o.put("kind", "plain").put("text", state.lines.joinToString("\n") { it.text })
                }
                else -> return
            }
            cacheFile(key)?.writeText(o.toString())
        } catch (_: Throwable) {
        }
    }

    /** Index of the line being sung at [positionMs], or -1 before the first line. */
    fun activeIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var lo = 0
        var hi = lines.size - 1
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }
}
