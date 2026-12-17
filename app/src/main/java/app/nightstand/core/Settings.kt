package app.nightstand.core

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import app.nightstand.i18n.T
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

const val APPLE_MUSIC_PACKAGE = "com.apple.android.music"
const val ANY_PLAYER = "*"
const val SPOTIFY_PACKAGE = "com.spotify.music"

enum class NightMode(private val en: String) {
    OFF("Off"), AUTO("Auto"), SCHEDULE("Schedule"), ALWAYS("Always");
    val label: String get() = T(en)
}

enum class ClockFace(private val en: String) {
    DIGITAL("Digital"),
    ANALOG("Analog"),
    WORLD("World"),
    SOLAR("Solar"),
    FLOAT("Float");

    val label: String get() = T(en)

    /** The English key, for callers that build a longer string and translate it in one go. */
    val labelEn: String get() = en
}

/** Typefaces for the big time. The first three are the phone's own; the rest ship with the app (OFL). */
enum class ClockFont(private val en: String) {
    CLASSIC("Classic"),
    THIN("Thin"),
    HEAVY("Heavy"),
    SERIF("Serif"),
    TALL("Tall"),
    ROUNDED("Rounded"),
    DECO("Deco"),
    RETRO("Retro"),
    FUTURE("Future"),
    STENCIL("Stencil"),
    SCRIPT("Script"),
    MONO("Mono"),
    PIXEL("Pixel");

    val label: String get() = T(en)
}
/** How the big time is drawn: filled, as an outline, or filled with a soft glow. */
enum class ClockLook(private val en: String) {
    SOLID("Solid"), OUTLINE("Outline"), GLOW("Glow");
    val label: String get() = T(en)
}
enum class WidgetKind(private val en: String) {
    CLOCK("Clock"),
    MUSIC("Now Playing"),
    CALENDAR("Calendar"),
    UP_NEXT("Up Next"),
    WEATHER("Weather"),
    PHOTO("Photos"),
    BATTERY("Battery"),
    ALARM("Alarm"),
    WORLD_CLOCK("World Clock"),
    DATE("Date & Moon"),
    HOME("Home");

    val label: String get() = T(en)
}

const val GOOGLE_HOME_PACKAGE = "com.google.android.apps.chromecast.app"

/** Where the photo frame gets its pictures. */

enum class TimeFormat(private val en: String) {
    SYSTEM("System"), H12("12-hour"), H24("24-hour");
    val label: String get() = T(en)
}

data class StandbySettings(
    // Behaviour
    val enabled: Boolean = true,
    val launchDelaySec: Int = 2,
    val launchWhenUnlocked: Boolean = false,
    val keepScreenOn: Boolean = true,
    val exitOnUnplug: Boolean = true,
    /** Also open when the phone lies face up on a flat wireless charger (not only on its side). */
    val openOnWirelessPad: Boolean = true,
    val exitOnPortrait: Boolean = true,
    // Display
    val nightMode: NightMode = NightMode.AUTO,
    val nightSensitivity: Int = 1,
    val nightStartMinutes: Int = 22 * 60,
    val nightEndMinutes: Int = 7 * 60,
    val dimAtNight: Boolean = true,
    val nightBrightness: Float = 0.05f,
    /** For the last minutes before a Google Clock alarm, the screen lights up warm like a sunrise. */
    val sunriseWake: Boolean = true,
    val burnInProtection: Boolean = true,
    /** At night, after a few untouched minutes, everything goes black but a small dim clock. */
    val bedtimeMode: Boolean = false,
    val showNotifications: Boolean = true,
    /** No notification pop-ups on StandBy while Do Not Disturb is on. */
    val followDnd: Boolean = true,
    val notificationPreviews: Boolean = false,
    val timeFormat: TimeFormat = TimeFormat.SYSTEM,
    // Now playing
    val autoNowPlaying: Boolean = true,
    val preferredPlayer: String = APPLE_MUSIC_PACKAGE,
    /** Look up lyrics for the song that's playing. */
    val lyrics: Boolean = true,
    /** Now Playing shows the lyrics (rather than the big controls) when there are some. */
    val lyricsOpen: Boolean = true,
    // Widgets
    val leftStack: List<WidgetKind> = listOf(
        WidgetKind.CLOCK, WidgetKind.WORLD_CLOCK, WidgetKind.DATE, WidgetKind.BATTERY, WidgetKind.ALARM,
    ),
    val rightStack: List<WidgetKind> = listOf(
        WidgetKind.MUSIC, WidgetKind.CALENDAR, WidgetKind.WEATHER, WidgetKind.UP_NEXT, WidgetKind.HOME, WidgetKind.PHOTO,
    ),
    val smartRotate: Boolean = true,
    /** Google Home devices shown on the Home widget, in order. Empty: the first few, automatically. */
    val homeDevices: List<String> = emptyList(),
    /** Let the Home widget's switches work without unlocking (like the iPhone). Off: unlock first. */
    val homeSwitchesLocked: Boolean = true,
    /** Look for a newer version on GitHub Releases now and then, and offer it. */
    val checkUpdates: Boolean = true,
    // Views
    val lastPage: Int = 0,
    val clockFace: ClockFace = ClockFace.DIGITAL,
    val clockColors: Map<ClockFace, Int> = emptyMap(),
    val clockFonts: Map<ClockFace, ClockFont> = emptyMap(),
    val clockLooks: Map<ClockFace, ClockLook> = emptyMap(),
    // Photos
    val photoIntervalSec: Int = 20,
    // Weather
    val weatherUseDeviceLocation: Boolean = true,
    /** Official disaster alerts near you (GDACS, tsunami.gov) on the Weather widget. */
    val disasterAlerts: Boolean = true,
    val weatherPlace: String = "",
    val weatherLat: Double = Double.NaN,
    val weatherLon: Double = Double.NaN,
    val fahrenheit: Boolean = false,
    // World clock
    val worldCities: List<String> = listOf("London", "New York", "Tokyo", "Sydney"),
) {
    fun colorIndex(face: ClockFace): Int = clockColors[face] ?: when (face) {
        ClockFace.DIGITAL -> 0
        ClockFace.ANALOG -> 2
        ClockFace.WORLD -> 6
        ClockFace.SOLAR -> 0
        ClockFace.FLOAT -> 0
    }

    fun fontFor(face: ClockFace): ClockFont = clockFonts[face] ?: when (face) {
        ClockFace.FLOAT -> ClockFont.HEAVY
        else -> ClockFont.CLASSIC
    }
    fun lookFor(face: ClockFace): ClockLook = clockLooks[face] ?: ClockLook.SOLID

    val hasManualLocation: Boolean get() = !weatherLat.isNaN() && !weatherLon.isNaN()
}

/** Settings live in SharedPreferences; the StateFlow is the single source of truth in-process. */
object SettingsStore {
    private const val PREFS = "nightstand_settings"
    private lateinit var prefs: SharedPreferences
    private val _flow = MutableStateFlow(StandbySettings())
    val flow: StateFlow<StandbySettings> = _flow.asStateFlow()
    val current: StandbySettings get() = _flow.value

    fun init(context: Context) {
        if (::prefs.isInitialized) return
        prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        _flow.value = read(prefs)
        // Version 1.1 added the Home widget: put it in the right stack once, for people who
        // already had their stacks saved.
        if (prefs.contains("right_stack") && !prefs.getBoolean("home_widget_added", false)) {
            val s = _flow.value
            if (WidgetKind.HOME !in s.leftStack && WidgetKind.HOME !in s.rightStack) {
                _flow.value = s.copy(rightStack = s.rightStack + WidgetKind.HOME)
            }
            write(_flow.value)
        }
    }

    @Synchronized
    fun update(transform: (StandbySettings) -> StandbySettings) {
        val old = _flow.value
        val new = transform(old)
        if (new == old) return
        _flow.value = new
        if (::prefs.isInitialized) write(new)
    }

    private inline fun <reified T : Enum<T>> SharedPreferences.enumOf(key: String, default: T): T {
        val name = getString(key, null) ?: return default
        return enumValues<T>().firstOrNull { it.name == name } ?: default
    }

    private inline fun <reified T : Enum<T>> SharedPreferences.enumListOf(key: String, default: List<T>): List<T> {
        val raw = getString(key, null) ?: return default
        if (raw.isBlank()) return emptyList()
        return raw.split(',').mapNotNull { n -> enumValues<T>().firstOrNull { it.name == n } }.distinct()
    }

    private fun SharedPreferences.double(key: String): Double =
        java.lang.Double.longBitsToDouble(getLong(key, java.lang.Double.doubleToRawLongBits(Double.NaN)))

    private fun read(p: SharedPreferences): StandbySettings {
        val d = StandbySettings()
        val colors = ClockFace.entries.mapNotNull { face ->
            val key = "color_${face.name}"
            if (p.contains(key)) face to p.getInt(key, 0) else null
        }.toMap()
        val fonts = ClockFace.entries.mapNotNull { face ->
            val name = p.getString("font_${face.name}", null) ?: return@mapNotNull null
            ClockFont.entries.firstOrNull { it.name == name }?.let { face to it }
        }.toMap()
        val looks = ClockFace.entries.mapNotNull { face ->
            val name = p.getString("look_${face.name}", null) ?: return@mapNotNull null
            ClockLook.entries.firstOrNull { it.name == name }?.let { face to it }
        }.toMap()
        return StandbySettings(
            enabled = p.getBoolean("enabled", d.enabled),
            launchDelaySec = p.getInt("launch_delay", d.launchDelaySec),
            launchWhenUnlocked = p.getBoolean("launch_unlocked", d.launchWhenUnlocked),
            keepScreenOn = p.getBoolean("keep_screen_on", d.keepScreenOn),
            exitOnUnplug = p.getBoolean("exit_unplug", d.exitOnUnplug),
            openOnWirelessPad = p.getBoolean("open_wireless_pad", d.openOnWirelessPad),
            exitOnPortrait = p.getBoolean("exit_portrait", d.exitOnPortrait),
            nightMode = p.enumOf("night_mode", d.nightMode),
            nightSensitivity = p.getInt("night_sensitivity", d.nightSensitivity),
            nightStartMinutes = p.getInt("night_start", d.nightStartMinutes),
            nightEndMinutes = p.getInt("night_end", d.nightEndMinutes),
            dimAtNight = p.getBoolean("dim_night", d.dimAtNight),
            nightBrightness = p.getFloat("night_brightness", d.nightBrightness),
            sunriseWake = p.getBoolean("sunrise_wake", d.sunriseWake),
            burnInProtection = p.getBoolean("burn_in", d.burnInProtection),
            bedtimeMode = p.getBoolean("bedtime_mode", d.bedtimeMode),
            followDnd = p.getBoolean("follow_dnd", d.followDnd),
            showNotifications = p.getBoolean("show_notifications", d.showNotifications),
            notificationPreviews = p.getBoolean("notification_previews", d.notificationPreviews),
            timeFormat = p.enumOf("time_format", d.timeFormat),
            autoNowPlaying = p.getBoolean("auto_now_playing", d.autoNowPlaying),
            preferredPlayer = p.getString("preferred_player", d.preferredPlayer) ?: d.preferredPlayer,
            lyrics = p.getBoolean("lyrics", d.lyrics),
            lyricsOpen = p.getBoolean("lyrics_open", d.lyricsOpen),
            leftStack = p.enumListOf("left_stack", d.leftStack),
            rightStack = p.enumListOf("right_stack", d.rightStack),
            smartRotate = p.getBoolean("smart_rotate", d.smartRotate),
            homeDevices = p.getString("home_devices", null)?.split('|')?.filter { it.isNotBlank() } ?: d.homeDevices,
            homeSwitchesLocked = p.getBoolean("home_switches_locked", d.homeSwitchesLocked),
            checkUpdates = p.getBoolean("check_updates", d.checkUpdates),
            lastPage = p.getInt("last_page", d.lastPage),
            clockFace = p.enumOf("clock_face", d.clockFace),
            clockColors = colors,
            clockFonts = fonts,
            clockLooks = looks,
            photoIntervalSec = p.getInt("photo_interval", d.photoIntervalSec),
            weatherUseDeviceLocation = p.getBoolean("weather_device_location", d.weatherUseDeviceLocation),
            disasterAlerts = p.getBoolean("disaster_alerts", d.disasterAlerts),
            weatherPlace = p.getString("weather_place", d.weatherPlace) ?: "",
            weatherLat = p.double("weather_lat"),
            weatherLon = p.double("weather_lon"),
            fahrenheit = p.getBoolean("fahrenheit", d.fahrenheit),
            worldCities = p.getString("world_cities", null)?.split('|')?.filter { it.isNotBlank() } ?: d.worldCities,
        )
    }

    private fun write(s: StandbySettings) {
        prefs.edit {
            putBoolean("enabled", s.enabled)
            putInt("launch_delay", s.launchDelaySec)
            putBoolean("launch_unlocked", s.launchWhenUnlocked)
            putBoolean("keep_screen_on", s.keepScreenOn)
            putBoolean("exit_unplug", s.exitOnUnplug)
            putBoolean("open_wireless_pad", s.openOnWirelessPad)
            putBoolean("exit_portrait", s.exitOnPortrait)
            putString("night_mode", s.nightMode.name)
            putInt("night_sensitivity", s.nightSensitivity)
            putInt("night_start", s.nightStartMinutes)
            putInt("night_end", s.nightEndMinutes)
            putBoolean("dim_night", s.dimAtNight)
            putFloat("night_brightness", s.nightBrightness)
            putBoolean("sunrise_wake", s.sunriseWake)
            putBoolean("burn_in", s.burnInProtection)
            putBoolean("bedtime_mode", s.bedtimeMode)
            putBoolean("follow_dnd", s.followDnd)
            putBoolean("show_notifications", s.showNotifications)
            putBoolean("notification_previews", s.notificationPreviews)
            putString("time_format", s.timeFormat.name)
            putBoolean("auto_now_playing", s.autoNowPlaying)
            putString("preferred_player", s.preferredPlayer)
            putBoolean("home_widget_added", true)
            putBoolean("lyrics", s.lyrics)
            putBoolean("lyrics_open", s.lyricsOpen)
            putString("left_stack", s.leftStack.joinToString(",") { it.name })
            putString("right_stack", s.rightStack.joinToString(",") { it.name })
            putBoolean("smart_rotate", s.smartRotate)
            putString("home_devices", s.homeDevices.joinToString("|"))
            putBoolean("home_switches_locked", s.homeSwitchesLocked)
            putBoolean("check_updates", s.checkUpdates)
            putInt("last_page", s.lastPage)
            putString("clock_face", s.clockFace.name)
            ClockFace.entries.forEach { face ->
                val v = s.clockColors[face]
                if (v != null) putInt("color_${face.name}", v) else remove("color_${face.name}")
                val font = s.clockFonts[face]
                if (font != null) putString("font_${face.name}", font.name) else remove("font_${face.name}")
                val look = s.clockLooks[face]
                if (look != null) putString("look_${face.name}", look.name) else remove("look_${face.name}")
            }
            // Older versions could show phone albums; those choices are gone.
            remove("photo_source")
            remove("photo_albums")
            putInt("photo_interval", s.photoIntervalSec)
            putBoolean("weather_device_location", s.weatherUseDeviceLocation)
            putBoolean("disaster_alerts", s.disasterAlerts)
            putString("weather_place", s.weatherPlace)
            putLong("weather_lat", java.lang.Double.doubleToRawLongBits(s.weatherLat))
            putLong("weather_lon", java.lang.Double.doubleToRawLongBits(s.weatherLon))
            putBoolean("fahrenheit", s.fahrenheit)
            putString("world_cities", s.worldCities.joinToString("|"))
        }
    }
}
