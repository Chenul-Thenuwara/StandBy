package app.nightstand.data

import android.os.SystemClock
import app.nightstand.core.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** What a warning is about; the Weather card draws a scene for each. */
enum class AlertKind {
    TSUNAMI, CYCLONE, EARTHQUAKE, VOLCANO, WILDFIRE, FLOOD, LANDSLIDE,
    HURRICANE_WIND, BLIZZARD, HEAT, COLD, GALE,
}

data class WeatherAlert(
    val kind: AlertKind,
    val title: String,
    val detail: String,
    /** Who says so: "GDACS", "tsunami.gov", or "Forecast" for ones worked out from the forecast. */
    val source: String,
    /** Red (danger) rather than amber (be aware). */
    val severe: Boolean,
)

/**
 * Natural disasters near you, from official sources: GDACS (the UN and European Commission's
 * Global Disaster Alert and Coordination System) for tropical cyclones, earthquakes, floods,
 * volcanoes and wildfires, and the US tsunami warning centers (tsunami.gov) for tsunamis.
 * Both publish one worldwide list; Nightstand downloads it and checks the distance on the phone,
 * so your location is never sent. Landslides, storms and heat come from the forecast instead.
 */
object AlertRepository {
    private val _alert = MutableStateFlow<WeatherAlert?>(null)
    /** The most serious official alert near you, or null. */
    val alert: StateFlow<WeatherAlert?> = _alert.asStateFlow()

    private val mutex = Mutex()
    private var lastFetch = 0L
    private var lastPlace: Pair<Double, Double>? = null

    suspend fun refreshIfStale(lat: Double, lon: Double, force: Boolean = false) {
        if (!SettingsStore.current.disasterAlerts || lat.isNaN() || lon.isNaN()) {
            _alert.value = null
            return
        }
        val now = SystemClock.elapsedRealtime()
        val moved = lastPlace?.let { distanceKm(it.first, it.second, lat, lon) > 25 } ?: true
        if (!force && !moved && lastFetch != 0L && now - lastFetch < 20 * 60_000L) return
        mutex.withLock {
            lastFetch = now
            lastPlace = lat to lon
            _alert.value = withContext(Dispatchers.IO) { find(lat, lon) }
        }
    }

    private fun find(lat: Double, lon: Double): WeatherAlert? {
        val found = mutableListOf<WeatherAlert>()
        found += tsunamiWarnings(lat, lon)
        found += gdacs(lat, lon)
        return found.minByOrNull { it.kind.ordinal }
    }

    // --- tsunami.gov ----------------------------------------------------------------------------

    private val tsunamiFeeds = listOf(
        "https://www.tsunami.gov/events/xml/PHEBAtom.xml", // Pacific Tsunami Warning Center
        "https://www.tsunami.gov/events/xml/PAAQAtom.xml", // National Tsunami Warning Center
    )

    private fun tsunamiWarnings(lat: Double, lon: Double): List<WeatherAlert> = tsunamiFeeds.mapNotNull { url ->
        val xml = httpGet(url) ?: return@mapNotNull null
        val entry = xml.substringAfter("<entry>", "").ifBlank { return@mapNotNull null }
        val updated = Regex("<updated>([^<]+)</updated>").find(entry)?.groupValues?.get(1) ?: return@mapNotNull null
        val at = runCatching { Instant.parse(updated.trim()) }.getOrNull() ?: return@mapNotNull null
        if (Duration.between(at, Instant.now()).toHours() >= 12) return@mapNotNull null
        val category = Regex("""Category:</strong>\s*([A-Za-z]+)""").find(entry)?.groupValues?.get(1)?.trim()
            ?: return@mapNotNull null
        // "Information" statements are for quakes that don't threaten a tsunami.
        if (category.lowercase(Locale.US) !in setOf("warning", "watch", "advisory", "threat")) return@mapNotNull null
        val qLat = Regex("<geo:lat>([^<]+)</geo:lat>").find(entry)?.groupValues?.get(1)?.trim()?.toDoubleOrNull()
        val qLon = Regex("<geo:long>([^<]+)</geo:long>").find(entry)?.groupValues?.get(1)?.trim()?.toDoubleOrNull()
        if (qLat == null || qLon == null || distanceKm(lat, lon, qLat, qLon) > 3_000) return@mapNotNull null
        val region = Regex("<title>([^<]+)</title>").find(entry)?.groupValues?.get(1)?.trim().orEmpty()
        WeatherAlert(
            AlertKind.TSUNAMI,
            "Tsunami ${category.lowercase(Locale.US)}",
            listOf(region.titleCase(), "Follow local instructions").filter { it.isNotBlank() }.joinToString(" · "),
            "tsunami.gov",
            severe = category.lowercase(Locale.US) != "advisory",
        )
    }

    // --- GDACS ----------------------------------------------------------------------------------

    private fun gdacs(lat: Double, lon: Double): List<WeatherAlert> {
        val today = LocalDate.now(ZoneOffset.UTC)
        val base = "https://www.gdacs.org/gdacsapi/api/events/geteventlist/SEARCH?alertlevel=Green;Orange;Red" +
            "&fromDate=${today.minusDays(14)}&toDate=${today.plusDays(1)}&eventlist="
        // Wildfires on their own: there are so many that they'd crowd the rest out of one list.
        return listOf("TC;EQ;FL;VO", "WF").flatMap { types ->
            val body = httpGet(base + types) ?: return@flatMap emptyList()
            val features = runCatching { JSONObject(body).optJSONArray("features") }.getOrNull() ?: return@flatMap emptyList()
            (0 until features.length()).mapNotNull { i -> runCatching { gdacsEvent(features.getJSONObject(i), lat, lon) }.getOrNull() }
        }
    }

    private fun gdacsEvent(f: JSONObject, lat: Double, lon: Double): WeatherAlert? {
        val p = f.getJSONObject("properties")
        val coords = f.getJSONObject("geometry").getJSONArray("coordinates")
        val eLon = coords.getDouble(0)
        val eLat = coords.getDouble(1)
        val km = distanceKm(lat, lon, eLat, eLon)
        val level = p.optString("alertlevel")
        val redOrOrange = level == "Red" || level == "Orange"
        val current = p.optBoolean("iscurrent", true)
        val sev = p.optJSONObject("severitydata")
        val severity = sev?.optDouble("severity", Double.NaN) ?: Double.NaN
        val away = awayText(km)
        return when (p.optString("eventtype")) {
            "TC" -> {
                if (!current || km > 700) return null
                val name = p.optString("eventname").substringBefore('-').lowercase(Locale.US)
                    .replaceFirstChar { it.titlecase(Locale.US) }
                val strong = !severity.isNaN() && severity >= 119
                val what = when {
                    !strong -> "Tropical storm"
                    lon in -180.0..-100.0 || (lon in -100.0..0.0 && lat > 0) -> "Hurricane"
                    lon in 100.0..180.0 && lat > 0 -> "Typhoon"
                    else -> "Cyclone"
                }
                WeatherAlert(
                    AlertKind.CYCLONE,
                    "$what $name".trim(),
                    listOfNotNull(severity.takeUnless { it.isNaN() }?.let { "Winds up to ${windText(it)}" }, away).joinToString(" · "),
                    "GDACS",
                    severe = redOrOrange || strong || km < 250,
                )
            }
            "EQ" -> {
                val at = gdacsTime(p.optString("fromdate")) ?: return null
                val hours = Duration.between(at, Instant.now()).toMinutes() / 60.0
                val mag = severity.takeUnless { it.isNaN() } ?: return null
                val depth = Regex("""Depth:\s*([\d.]+)""").find(sev?.optString("severitytext").orEmpty())
                    ?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
                // A big, shallow quake can set off a tsunami up to a few hours' sailing away.
                if (mag >= 7.0 && depth <= 100 && km <= 1_500 && hours <= 6) {
                    return WeatherAlert(
                        AlertKind.TSUNAMI,
                        "Tsunami risk",
                        "Magnitude ${"%.1f".format(Locale.US, mag)} earthquake $away · Near the coast, follow local warnings",
                        "GDACS",
                        severe = true,
                    )
                }
                // Felt further away the stronger it is: about 200 km for a 5, 800 km for a 7.
                if (mag < 4.5 || hours > 24 || km > 200 * 2.0.pow(mag - 5)) return null
                WeatherAlert(
                    AlertKind.EARTHQUAKE,
                    "Earthquake",
                    "Magnitude ${"%.1f".format(Locale.US, mag)} · $away · ${agoText(hours)}",
                    "GDACS",
                    severe = redOrOrange || mag >= 6,
                )
            }
            "FL" -> if (current && km <= 200) {
                WeatherAlert(AlertKind.FLOOD, "Flooding", "${p.optString("description").ifBlank { "Floods" }} · $away", "GDACS", severe = redOrOrange)
            } else null
            "VO" -> if (current && km <= 150) {
                WeatherAlert(AlertKind.VOLCANO, "Volcano", "${p.optString("eventname").ifBlank { p.optString("description") }} · $away", "GDACS", severe = redOrOrange || km < 50)
            } else null
            "WF" -> if (current && km <= 40) {
                WeatherAlert(AlertKind.WILDFIRE, "Wildfire nearby", away.replaceFirstChar { it.titlecase(Locale.US) }, "GDACS", severe = redOrOrange || km < 15)
            } else null
            else -> null
        }
    }

    private fun gdacsTime(s: String): Instant? =
        runCatching { LocalDateTime.parse(s.take(19)).toInstant(ZoneOffset.UTC) }.getOrNull()

    // --- From the forecast ----------------------------------------------------------------------

    /** Warnings worked out from the forecast itself: storms, heavy rain, snowstorms, heat and cold. */
    fun fromForecast(w: Weather): WeatherAlert? {
        val gust = maxOf(w.gustNow.orZero(), w.gustMax24.orZero())
        val rain = w.rain24.orZero()
        val snowy = w.code in 71..77 || w.code in 85..86
        return when {
            gust >= 118 -> WeatherAlert(AlertKind.HURRICANE_WIND, "Hurricane-force winds", "Gusts up to ${windText(gust)} in the next 24 hours", "Forecast", true)
            rain >= 100 -> WeatherAlert(
                AlertKind.LANDSLIDE, "Flood and landslide risk",
                "${rain.roundToInt()} mm of rain in the next 24 hours · Keep away from slopes and rivers", "Forecast", rain >= 150,
            )
            snowy && gust >= 56 -> WeatherAlert(AlertKind.BLIZZARD, "Snowstorm", "Snow with gusts up to ${windText(gust)}", "Forecast", gust >= 75)
            rain >= 60 -> WeatherAlert(AlertKind.FLOOD, "Heavy rain", "${rain.roundToInt()} mm in the next 24 hours · Flooding possible", "Forecast", false)
            w.feelsMax24.orZero() >= 40 -> WeatherAlert(
                AlertKind.HEAT, "Extreme heat", "Feels like up to ${tempText(w.feelsMax24, w.fahrenheit)} · Drink water, stay in the shade", "Forecast", w.feelsMax24 >= 46,
            )
            !w.feelsMin24.isNaN() && w.feelsMin24 <= -25 -> WeatherAlert(
                AlertKind.COLD, "Extreme cold", "Feels like down to ${tempText(w.feelsMin24, w.fahrenheit)}", "Forecast", w.feelsMin24 <= -35,
            )
            gust >= 75 -> WeatherAlert(AlertKind.GALE, "Strong winds", "Gusts up to ${windText(gust)}", "Forecast", gust >= 90)
            else -> null
        }
    }

    // --- Helpers --------------------------------------------------------------------------------

    private fun Double.orZero() = if (isNaN()) 0.0 else this

    private fun windText(kmh: Double): String =
        if (SettingsStore.current.fahrenheit) "${(kmh / 1.609).roundToInt()} mph" else "${kmh.roundToInt()} km/h"

    private fun tempText(celsius: Double, fahrenheit: Boolean): String =
        if (fahrenheit) "${(celsius * 9 / 5 + 32).roundToInt()}°" else "${celsius.roundToInt()}°"

    private fun awayText(km: Double): String = when {
        km < 10 -> "very close"
        SettingsStore.current.fahrenheit -> "${(km / 1.609).roundToInt()} mi away"
        else -> "${km.roundToInt()} km away"
    }

    private fun agoText(hours: Double): String = when {
        hours < 1 -> "${(hours * 60).roundToInt().coerceAtLeast(1)} min ago"
        else -> "${hours.roundToInt()} h ago"
    }

    private fun String.titleCase(): String =
        lowercase(Locale.US).split(Regex("\\s+")).filter { it.isNotBlank() }.joinToString(" ") { it.replaceFirstChar { c -> c.titlecase(Locale.US) } }

    /** Great-circle distance in km. */
    fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(a))
    }
}
