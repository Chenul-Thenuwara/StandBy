package app.nightstand.data

import app.nightstand.i18n.T

import app.nightstand.i18n.Lang

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.edit
import app.nightstand.core.Perms
import app.nightstand.core.SettingsStore
import app.nightstand.core.StandbySettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.resume

data class HourForecast(val hour: Int, val code: Int, val temp: Double, val isDay: Boolean)

data class Weather(
    val place: String,
    val temperature: Double,
    val code: Int,
    val isDay: Boolean,
    val high: Double,
    val low: Double,
    val hourly: List<HourForecast>,
    val fahrenheit: Boolean,
    val fetchedAt: Long,
    val lat: Double,
    val lon: Double,
    /** Strongest wind gust now and over the next 24 hours, in km/h (NaN when unknown). */
    val gustNow: Double = Double.NaN,
    val gustMax24: Double = Double.NaN,
    /** Rain expected over the next 24 hours, in mm (NaN when unknown). */
    val rain24: Double = Double.NaN,
    /** Hottest and coldest "feels like" temperature over the next 24 hours, in °C (NaN when unknown). */
    val feelsMax24: Double = Double.NaN,
    val feelsMin24: Double = Double.NaN,
)

data class Place(val name: String, val detail: String, val lat: Double, val lon: Double)

/**
 * Reads a whole response as UTF-8, but stops with an IOException past [max] bytes, so a broken or
 * hostile server can't make the app run out of memory. Real answers are a few kB.
 */
internal fun java.io.InputStream.readTextCapped(max: Int = 2 * 1024 * 1024): String = use { input ->
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    while (true) {
        val n = input.read(buf)
        if (n < 0) break
        if (out.size() + n > max) throw java.io.IOException(T("Response too large"))
        out.write(buf, 0, n)
    }
    out.toString(Charsets.UTF_8.name())
}

internal fun httpGet(url: String): String? = try {
    val conn = URL(url).openConnection() as HttpURLConnection
    conn.connectTimeout = 10_000
    conn.readTimeout = 10_000
    conn.setRequestProperty("User-Agent", "Nightstand-Android/1.0")
    try {
        if (conn.responseCode in 200..299) conn.inputStream.readTextCapped() else null
    } finally {
        conn.disconnect()
    }
} catch (_: Throwable) {
    null
}

/** Weather from Open-Meteo (free, no account or API key). */
object WeatherRepository {
    private const val PREFS = "nightstand_weather"
    private lateinit var prefs: SharedPreferences
    private val _state = MutableStateFlow<Weather?>(null)
    val state: StateFlow<Weather?> = _state.asStateFlow()
    private val mutex = Mutex()
    private var lastAttempt = 0L

    fun init(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _state.value = prefs.getString("cached", null)?.let { decode(it) }
    }

    /** Best known location for sun/globe drawings, falling back to the time zone. */
    fun approxLocation(): Pair<Double, Double> {
        _state.value?.let { return it.lat to it.lon }
        val s = SettingsStore.current
        if (s.hasManualLocation) return s.weatherLat to s.weatherLon
        val offsetHours = TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 3_600_000.0
        return 20.0 to (offsetHours * 15.0)
    }

    suspend fun refreshIfStale(context: Context, force: Boolean = false) {
        val s = SettingsStore.current
        val cur = _state.value
        val fresh = cur != null && cur.fahrenheit == s.fahrenheit &&
            System.currentTimeMillis() - cur.fetchedAt < 30 * 60_000
        if (fresh && !force) return
        if (!force && SystemClock.elapsedRealtime() - lastAttempt < 5 * 60_000 && lastAttempt != 0L) return
        lastAttempt = SystemClock.elapsedRealtime()
        mutex.withLock {
            val place = resolvePlace(context, s) ?: return
            val w = fetch(place, s.fahrenheit) ?: return
            _state.value = w
            prefs.edit { putString("cached", encode(w)) }
        }
    }

    suspend fun searchCity(query: String): List<Place> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val url = "https://geocoding-api.open-meteo.com/v1/search?count=8&language=${if (Lang.isZh()) "zh" else "en"}&format=json&name=" +
            URLEncoder.encode(query.trim(), "UTF-8")
        val body = httpGet(url) ?: return@withContext emptyList()
        try {
            val arr = JSONObject(body).optJSONArray("results") ?: return@withContext emptyList()
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val detail = listOf(o.optString("admin1"), o.optString("country")).filter { it.isNotBlank() }
                Place(o.getString("name"), detail.joinToString(", "), o.getDouble("latitude"), o.getDouble("longitude"))
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private suspend fun resolvePlace(context: Context, s: StandbySettings): Place? {
        val manual = if (s.hasManualLocation) Place(s.weatherPlace, "", s.weatherLat, s.weatherLon) else null
        if (!s.weatherUseDeviceLocation || !Perms.location(context)) return manual
        val loc = deviceLocation(context) ?: return manual
        // Stored in English: the value is cached and shown by widgets, so translating it
        // here would freeze the language it was fetched in.
        val name = reverseGeocode(context, loc.latitude, loc.longitude) ?: "My Location"
        return Place(name, "", loc.latitude, loc.longitude)
    }

    @SuppressLint("MissingPermission")
    private suspend fun deviceLocation(context: Context): Location? {
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER, LocationManager.GPS_PROVIDER)
        val last = providers.mapNotNull { p ->
            try {
                lm.getLastKnownLocation(p)
            } catch (_: Exception) {
                null
            }
        }.maxByOrNull { it.time }
        if (last != null && System.currentTimeMillis() - last.time < 6 * 3_600_000L) return last
        if (Build.VERSION.SDK_INT >= 30) {
            val provider = when {
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                else -> return last
            }
            val fresh = withTimeoutOrNull(12_000) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val signal = CancellationSignal()
                    cont.invokeOnCancellation { signal.cancel() }
                    try {
                        lm.getCurrentLocation(provider, signal, context.mainExecutor) { l ->
                            if (cont.isActive) cont.resume(l)
                        }
                    } catch (_: Exception) {
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
            return fresh ?: last
        }
        return last
    }

    @Suppress("DEPRECATION")
    private suspend fun reverseGeocode(context: Context, lat: Double, lon: Double): String? = withContext(Dispatchers.IO) {
        try {
            if (!Geocoder.isPresent()) return@withContext null
            val a = Geocoder(context, Locale.getDefault()).getFromLocation(lat, lon, 1)?.firstOrNull()
                ?: return@withContext null
            a.locality ?: a.subAdminArea ?: a.adminArea ?: a.countryName
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun fetch(place: Place, fahrenheit: Boolean): Weather? = withContext(Dispatchers.IO) {
        val url = buildString {
            append("https://api.open-meteo.com/v1/forecast?latitude=")
            append(String.format(Locale.US, "%.4f", place.lat))
            append("&longitude=")
            append(String.format(Locale.US, "%.4f", place.lon))
            append("&current=temperature_2m,weather_code,is_day,wind_gusts_10m")
            append("&hourly=temperature_2m,weather_code,is_day,precipitation,wind_gusts_10m,apparent_temperature")
            append("&daily=weather_code,temperature_2m_max,temperature_2m_min")
            append("&timezone=auto&forecast_days=2")
            if (fahrenheit) append("&temperature_unit=fahrenheit")
        }
        val body = httpGet(url) ?: return@withContext null
        try {
            val root = JSONObject(body)
            val cur = root.getJSONObject("current")
            val daily = root.getJSONObject("daily")
            val hourly = root.getJSONObject("hourly")
            val times = hourly.getJSONArray("time")
            val temps = hourly.getJSONArray("temperature_2m")
            val codes = hourly.getJSONArray("weather_code")
            val days = hourly.optJSONArray("is_day")
            val nowHour = cur.getString("time").take(13)
            var start = 0
            for (i in 0 until times.length()) {
                if (times.getString(i).take(13) >= nowHour) {
                    start = i
                    break
                }
            }
            val hours = (1..5).mapNotNull { k ->
                val i = start + k
                if (i >= times.length()) return@mapNotNull null
                HourForecast(
                    hour = times.getString(i).substring(11, 13).toInt(),
                    code = codes.optInt(i, 3),
                    temp = temps.optDouble(i, 0.0),
                    isDay = (days?.optInt(i, 1) ?: 1) == 1,
                )
            }
            // The next 24 hours, for warnings worked out from the forecast (storms, heavy rain, heat).
            val next = start until minOf(start + 24, times.length())
            fun series(name: String) = hourly.optJSONArray(name)?.let { a ->
                next.mapNotNull { i -> a.optDouble(i, Double.NaN).takeUnless { it.isNaN() } }
            }.orEmpty()
            val toC = { v: Double -> if (fahrenheit) (v - 32) * 5 / 9 else v }
            val feels = series("apparent_temperature").map(toC)
            Weather(
                place = place.name,
                temperature = cur.getDouble("temperature_2m"),
                code = cur.optInt("weather_code", 3),
                isDay = cur.optInt("is_day", 1) == 1,
                high = daily.getJSONArray("temperature_2m_max").optDouble(0, 0.0),
                low = daily.getJSONArray("temperature_2m_min").optDouble(0, 0.0),
                hourly = hours,
                fahrenheit = fahrenheit,
                fetchedAt = System.currentTimeMillis(),
                lat = place.lat,
                lon = place.lon,
                gustNow = cur.optDouble("wind_gusts_10m", Double.NaN),
                gustMax24 = series("wind_gusts_10m").maxOrNull() ?: Double.NaN,
                rain24 = series("precipitation").takeIf { it.isNotEmpty() }?.sum() ?: Double.NaN,
                feelsMax24 = feels.maxOrNull() ?: Double.NaN,
                feelsMin24 = feels.minOrNull() ?: Double.NaN,
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun encode(w: Weather): String = JSONObject().apply {
        put("place", w.place); put("t", w.temperature); put("code", w.code); put("day", w.isDay)
        put("hi", w.high); put("lo", w.low); put("f", w.fahrenheit); put("at", w.fetchedAt)
        put("lat", w.lat); put("lon", w.lon)
        putOpt("gust", w.gustNow.finite()); putOpt("gust24", w.gustMax24.finite()); putOpt("rain24", w.rain24.finite())
        putOpt("feelsMax", w.feelsMax24.finite()); putOpt("feelsMin", w.feelsMin24.finite())
        put("hours", JSONArray().apply {
            w.hourly.forEach { h ->
                put(JSONObject().apply { put("h", h.hour); put("c", h.code); put("t", h.temp); put("d", h.isDay) })
            }
        })
    }.toString()

    private fun decode(s: String): Weather? = try {
        val o = JSONObject(s)
        val hours = o.optJSONArray("hours")
        Weather(
            place = o.optString("place"),
            temperature = o.getDouble("t"),
            code = o.getInt("code"),
            isDay = o.optBoolean("day", true),
            high = o.optDouble("hi"),
            low = o.optDouble("lo"),
            hourly = (0 until (hours?.length() ?: 0)).map { i ->
                val h = hours!!.getJSONObject(i)
                HourForecast(h.getInt("h"), h.getInt("c"), h.getDouble("t"), h.optBoolean("d", true))
            },
            fahrenheit = o.optBoolean("f"),
            fetchedAt = o.optLong("at"),
            lat = o.optDouble("lat"),
            lon = o.optDouble("lon"),
            gustNow = o.optDouble("gust"),
            gustMax24 = o.optDouble("gust24"),
            rain24 = o.optDouble("rain24"),
            feelsMax24 = o.optDouble("feelsMax"),
            feelsMin24 = o.optDouble("feelsMin"),
        )
    } catch (_: Throwable) {
        null
    }
}

private fun Double.finite(): Double? = takeUnless { it.isNaN() || it.isInfinite() }
