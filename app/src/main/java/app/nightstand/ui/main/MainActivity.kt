package app.nightstand.ui.main

import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nightstand.core.ANY_PLAYER
import app.nightstand.core.APPLE_MUSIC_PACKAGE
import app.nightstand.core.ClockFace
import app.nightstand.core.NightMode
import app.nightstand.core.Perms
import app.nightstand.core.PhotoSource
import app.nightstand.core.SettingsStore
import app.nightstand.core.StandbySettings
import app.nightstand.core.TimeFormat
import app.nightstand.core.Xiaomi
import app.nightstand.data.Album
import app.nightstand.data.ChooseFromGooglePhotos
import app.nightstand.data.GoogleApps
import app.nightstand.data.PickedPhotos
import app.nightstand.data.Cities
import app.nightstand.data.PhotoRepository
import app.nightstand.data.Place
import app.nightstand.data.WeatherRepository
import app.nightstand.home.HomeState
import app.nightstand.home.SmartHome
import app.nightstand.media.NowPlayingRepository
import app.nightstand.service.StandbyService
import app.nightstand.standby.StandbyActivity
import app.nightstand.ui.AccentColors
import app.nightstand.ui.AccentNames
import app.nightstand.ui.CardColor
import app.nightstand.ui.Dim
import app.nightstand.ui.FloatPaletteNames
import app.nightstand.ui.FloatPalettes
import app.nightstand.ui.Glyph
import app.nightstand.ui.GlyphType
import app.nightstand.ui.NightstandTheme
import app.nightstand.ui.NsSlider
import app.nightstand.ui.NsSwitch
import app.nightstand.ui.StackEditorList
import app.nightstand.ui.amPm
import app.nightstand.ui.formatClock
import app.nightstand.ui.formatTemp
import app.nightstand.ui.weatherLabel
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.ZonedDateTime

/** The settings app: setup checklist plus every StandBy option. */
class MainActivity : ComponentActivity() {
    private val resumeTick = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Light status-bar icons: the app is always dark.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        // Google Home's "allow access to your home" screen opens from here; it must be hooked up now.
        SmartHome.registerForPermissions(this, this)
        SmartHome.start(this)
        setContent {
            NightstandTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    MainScreen(resumeTick.intValue)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick.intValue++
        StandbyService.start(this)
        NowPlayingRepository.refresh()
    }
}

private val Orange = Color(0xFFFFA24C)
private val Green = Color(0xFF4ADE80)

private enum class MainDialog { LEFT_STACK, RIGHT_STACK, CITIES, ALBUMS, WEATHER_CITY, HOME_DEVICES }

/** What the phone has allowed so far. null = this phone won't say. */
private data class SetupStatus(
    val notificationAccess: Boolean,
    val postNotifications: Boolean,
    val overlay: Boolean,
    val fullScreen: Boolean,
    val battery: Boolean,
    val miuiLockScreen: Boolean?,
    val miuiBackground: Boolean?,
    val calendar: Boolean,
    val location: Boolean,
    val photos: Boolean,
) {
    val missing: Int
        get() = listOf(notificationAccess, postNotifications, overlay, fullScreen, battery, miuiLockScreen != false, miuiBackground != false)
            .count { !it }

    companion object {
        fun read(c: Context) = SetupStatus(
            notificationAccess = Perms.notificationAccess(c),
            postNotifications = Perms.postNotifications(c),
            overlay = Perms.overlay(c),
            fullScreen = Perms.fullScreenIntent(c),
            battery = Perms.batteryUnrestricted(c),
            miuiLockScreen = if (Xiaomi.isXiaomi) Xiaomi.miuiOp(c, Xiaomi.OP_SHOW_WHEN_LOCKED) else null,
            miuiBackground = if (Xiaomi.isXiaomi) Xiaomi.miuiOp(c, Xiaomi.OP_BACKGROUND_START_ACTIVITY) else null,
            calendar = Perms.calendar(c),
            location = Perms.location(c),
            photos = Perms.photos(c),
        )
    }
}

@Composable
private fun MainScreen(resumeTick: Int) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by SettingsStore.flow.collectAsStateWithLifecycle()
    var permTick by remember { mutableIntStateOf(0) }
    val status = remember(resumeTick, permTick) { SetupStatus.read(ctx) }
    var dialog by remember { mutableStateOf<MainDialog?>(null) }
    val refreshWeather: () -> Unit = { scope.launch { WeatherRepository.refreshIfStale(ctx, force = true) } }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        permTick++
        if (result[Manifest.permission.ACCESS_COARSE_LOCATION] == true) refreshWeather()
    }
    val request: (Array<String>) -> Unit = { launcher.launch(it) }

    LazyColumn(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Header() }
        item { HeroCard(settings, status) }
        item { SectionTitle("Setup") }
        item { SetupCard(status, request) }
        item { SectionTitle("When to open") }
        item { BehaviourCard(settings) }
        item { SectionTitle("Display & night mode") }
        item { DisplayCard(settings) }
        item { SectionTitle("Now Playing") }
        item { MusicCard(settings) }
        item { SectionTitle("Widgets") }
        item { WidgetsCard(settings, status, request) { dialog = it } }
        item { SectionTitle("Smart home") }
        item { SmartHomeCard(settings) { dialog = it } }
        item { SectionTitle("Clock") }
        item { ClockCard(settings) { dialog = it } }
        item { SectionTitle("Photos") }
        item { PhotosCard(settings, status, request) { dialog = it } }
        item { SectionTitle("Weather") }
        item { WeatherCard(settings, status, request, refreshWeather) { dialog = it } }
        item { AboutCard() }
    }

    when (dialog) {
        MainDialog.LEFT_STACK -> StackDialog("Left stack", settings.leftStack, { l -> SettingsStore.update { it.copy(leftStack = l) } }) { dialog = null }
        MainDialog.RIGHT_STACK -> StackDialog("Right stack", settings.rightStack, { l -> SettingsStore.update { it.copy(rightStack = l) } }) { dialog = null }
        MainDialog.CITIES -> CitiesDialog(settings.worldCities, { l -> SettingsStore.update { it.copy(worldCities = l) } }) { dialog = null }
        MainDialog.HOME_DEVICES -> HomeDevicesDialog(settings.homeDevices, { l -> SettingsStore.update { it.copy(homeDevices = l) } }) { dialog = null }
        MainDialog.ALBUMS -> AlbumsDialog(settings.photoAlbums, { set -> SettingsStore.update { it.copy(photoAlbums = set) } }) { dialog = null }
        MainDialog.WEATHER_CITY -> CityDialog(
            onPicked = { p ->
                SettingsStore.update {
                    it.copy(weatherPlace = p.name, weatherLat = p.lat, weatherLon = p.lon, weatherUseDeviceLocation = false)
                }
                refreshWeather()
                dialog = null
            },
            onDismiss = { dialog = null },
        )
        null -> Unit
    }
}

// ------------------------------------------------------------------------------------------------
// Building blocks
// ------------------------------------------------------------------------------------------------

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(CardColor)
            .padding(vertical = 6.dp),
        content = content,
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text.uppercase(),
        color = Dim,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 6.dp, top = 12.dp),
    )
}

@Composable
private fun SwitchRow(title: String, detail: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (detail != null) Text(detail, color = Dim, fontSize = 13.sp)
        }
        Spacer(Modifier.width(12.dp))
        NsSwitch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun ChoiceRow(title: String, options: List<String>, selected: Int, detail: String? = null, onSelect: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        if (detail != null) Text(detail, color = Dim, fontSize = 13.sp)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF0D0D10))
                .padding(3.dp),
        ) {
            options.forEachIndexed { i, label ->
                val isSelected = i == selected
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isSelected) Color(0xFF2D2D34) else Color.Transparent)
                        .clickable { onSelect(i) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        color = if (isSelected) Color.White else Dim,
                        fontSize = 13.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ActionRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(value, color = Dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(8.dp))
        Glyph(GlyphType.CHEVRON_DOWN, Modifier.size(18.dp).rotate(-90f), Dim)
    }
}

@Composable
private fun SliderRow(title: String, valueLabel: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            Text(valueLabel, color = Dim, fontSize = 14.sp)
        }
        NsSlider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun TimeRow(title: String, minutes: Int, onChange: (Int) -> Unit) {
    val ctx = LocalContext.current
    val h24 = DateFormat.is24HourFormat(ctx)
    val h = minutes / 60
    val m = minutes % 60
    ActionRow(title, formatClock(h, m, h24) + if (h24) "" else " " + amPm(h)) {
        TimePickerDialog(ctx, { _, hour, minute -> onChange(hour * 60 + minute) }, h, m, h24).show()
    }
}

@Composable
private fun Hint(text: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = Dim, fontSize = 13.sp, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            Text(
                actionLabel,
                color = Orange,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable(onClick = onAction).padding(start = 10.dp, top = 4.dp, bottom = 4.dp),
            )
        }
    }
}

@Composable
private fun StatusDot(done: Boolean?) {
    when (done) {
        true -> Box(Modifier.size(26.dp).clip(CircleShape).background(Green).padding(5.dp)) {
            Glyph(GlyphType.CHECK, Modifier.fillMaxSize(), Color(0xFF0B2614))
        }
        false -> Box(Modifier.size(26.dp).clip(CircleShape).border(2.5.dp, Orange, CircleShape))
        null -> Box(Modifier.size(26.dp).clip(CircleShape).border(2.5.dp, Dim, CircleShape))
    }
}

@Composable
private fun SetupRow(title: String, detail: String, done: Boolean?, onFix: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onFix)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(done)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(detail, color = Dim, fontSize = 13.sp)
        }
        Spacer(Modifier.width(8.dp))
        if (done == true) {
            Text("Done", color = Green, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        } else {
            Text(
                if (done == false) "Turn on" else "Check",
                color = Color(0xFF261400),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (done == false) Orange else Color(0xFFB9B9C2))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Sections
// ------------------------------------------------------------------------------------------------

@Composable
private fun AppMark(modifier: Modifier) {
    Canvas(modifier) {
        val d = size.minDimension
        drawRoundRect(Color(0xFF1D1D21), cornerRadius = CornerRadius(d * 0.26f))
        val w = d * 0.74f
        val h = d * 0.46f
        val tl = Offset((size.width - w) / 2f, (size.height - h) / 2f)
        val stroke = d * 0.045f
        drawRoundRect(Color.White.copy(alpha = 0.85f), tl, Size(w, h), CornerRadius(h * 0.24f), style = Stroke(stroke))
        val c = center
        val r = h * 0.3f
        drawCircle(Orange, r, c, style = Stroke(stroke))
        drawLine(Orange, c, c + Offset(0f, -r * 0.62f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(Orange, c, c + Offset(r * 0.5f, 0f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)) {
        AppMark(Modifier.size(54.dp))
        Spacer(Modifier.width(14.dp))
        Column {
            Text("Nightstand", fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("A bedside clock for when your phone charges on its side", color = Dim, fontSize = 14.sp)
        }
    }
}

@Composable
private fun HeroCard(settings: StandbySettings, status: SetupStatus) {
    val ctx = LocalContext.current
    SettingsCard {
        SwitchRow(
            "Open StandBy automatically",
            "When the phone is charging, on its side and still.",
            settings.enabled,
        ) { on ->
            SettingsStore.update { it.copy(enabled = on) }
            if (on) StandbyService.start(ctx) else StandbyService.stop(ctx)
        }
        Hint(
            when {
                !settings.enabled -> "StandBy only opens when you tap Show now, or from the quick-settings tile."
                status.missing == 0 -> "All set. Put your phone on charge, sideways, and lock it."
                status.missing == 1 -> "One more step below so StandBy can open by itself."
                else -> "${status.missing} more steps below so StandBy can open by itself."
            },
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = { ctx.startActivity(StandbyActivity.launchIntent(ctx, manual = true)) },
                modifier = Modifier.weight(1f),
            ) { Text("Show now") }
            OutlinedButton(
                onClick = {
                    StandbyService.testLaunch(ctx)
                    Toast.makeText(ctx, "Lock your phone now. StandBy will open in 5 seconds.", Toast.LENGTH_LONG).show()
                },
                modifier = Modifier.weight(1f),
            ) { Text("Test pop-up") }
        }
    }
}

@Composable
private fun SetupCard(status: SetupStatus, request: (Array<String>) -> Unit) {
    val ctx = LocalContext.current
    SettingsCard {
        SetupRow("Now Playing access", "Lets Nightstand see what Apple Music is playing and show notifications.", status.notificationAccess) {
            Perms.openNotificationAccess(ctx)
        }
        if (!status.notificationAccess) {
            Hint(
                "Switch greyed out? Open App info, tap ⋮ at the top right, choose “Allow restricted settings”, then come back.",
                "App info",
            ) { Perms.openAppDetails(ctx) }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            SetupRow("Notifications", "Needed so StandBy can appear over the lock screen.", status.postNotifications) {
                request(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
        }
        SetupRow("Display over other apps", "Lets StandBy open by itself when you start charging.", status.overlay) {
            Perms.openOverlay(ctx)
        }
        if (Build.VERSION.SDK_INT >= 34) {
            SetupRow("Full-screen pop-ups", "Lets StandBy show on the lock screen.", status.fullScreen) {
                Perms.openFullScreenIntent(ctx)
            }
        }
        SetupRow("Unrestricted battery", "Keeps the charging watcher running overnight.", status.battery) {
            Perms.openBattery(ctx)
        }
        if (Xiaomi.isXiaomi) {
            SetupRow("Show on Lock screen", "Xiaomi: Other permissions → Show on Lock screen.", status.miuiLockScreen) {
                Xiaomi.openOtherPermissions(ctx)
            }
            SetupRow(
                "Open new windows in background",
                "Xiaomi: Other permissions → Open new windows while running in the background.",
                status.miuiBackground,
            ) { Xiaomi.openOtherPermissions(ctx) }
            SetupRow("Battery saver: No restrictions", "Xiaomi: App battery saver → No restrictions.", null) {
                Xiaomi.openBatterySaver(ctx)
            }
            SetupRow("Autostart", "Xiaomi: lets Nightstand start again after a restart.", null) {
                Xiaomi.openAutostart(ctx)
            }
            Hint("Tip: open Recents, long-press Nightstand and tap the lock icon so the phone never closes it.")
        }
    }
}

@Composable
private fun BehaviourCard(s: StandbySettings) {
    val delays = listOf(0, 2, 5, 10)
    SettingsCard {
        ChoiceRow(
            "Wait before opening",
            delays.map { "$it s" },
            delays.indexOf(s.launchDelaySec).coerceAtLeast(0),
            "How long the phone must sit still on its side first.",
        ) { i -> SettingsStore.update { it.copy(launchDelaySec = delays[i]) } }
        SwitchRow(
            "Open even when unlocked",
            "Normally StandBy opens only while the phone is locked or the screen is off.",
            s.launchWhenUnlocked,
        ) { v -> SettingsStore.update { it.copy(launchWhenUnlocked = v) } }
        SwitchRow("Keep screen on", "Turn off to let the screen sleep. Tap it to see StandBy again.", s.keepScreenOn) { v ->
            SettingsStore.update { it.copy(keepScreenOn = v) }
        }
        SwitchRow("Close when unplugged", null, s.exitOnUnplug) { v -> SettingsStore.update { it.copy(exitOnUnplug = v) } }
        SwitchRow("Close when picked up", null, s.exitOnPortrait) { v -> SettingsStore.update { it.copy(exitOnPortrait = v) } }
    }
}

@Composable
private fun DisplayCard(s: StandbySettings) {
    SettingsCard {
        ChoiceRow(
            "Night mode",
            NightMode.entries.map { it.label },
            s.nightMode.ordinal,
            when (s.nightMode) {
                NightMode.AUTO -> "Turns everything dim red when the room gets dark."
                NightMode.SCHEDULE -> "Dim red between the times below."
                NightMode.ALWAYS -> "Always dim red."
                NightMode.OFF -> "Never turns red."
            },
        ) { i -> SettingsStore.update { it.copy(nightMode = NightMode.entries[i]) } }
        if (s.nightMode == NightMode.AUTO) {
            ChoiceRow("Darkness sensitivity", listOf("Low", "Medium", "High"), s.nightSensitivity.coerceIn(0, 2), "High turns red sooner.") { i ->
                SettingsStore.update { it.copy(nightSensitivity = i) }
            }
        }
        if (s.nightMode == NightMode.SCHEDULE) {
            TimeRow("From", s.nightStartMinutes) { m -> SettingsStore.update { it.copy(nightStartMinutes = m) } }
            TimeRow("Until", s.nightEndMinutes) { m -> SettingsStore.update { it.copy(nightEndMinutes = m) } }
        }
        SwitchRow("Dim the screen at night", null, s.dimAtNight) { v -> SettingsStore.update { it.copy(dimAtNight = v) } }
        if (s.dimAtNight) {
            SliderRow("Night brightness", "${(s.nightBrightness * 100).toInt()}%", s.nightBrightness, 0.01f..0.4f) { v ->
                SettingsStore.update { it.copy(nightBrightness = v) }
            }
        }
        SwitchRow("Prevent burn-in", "Moves everything a few pixels now and then.", s.burnInProtection) { v ->
            SettingsStore.update { it.copy(burnInProtection = v) }
        }
        ChoiceRow("Time format", TimeFormat.entries.map { it.label }, s.timeFormat.ordinal) { i ->
            SettingsStore.update { it.copy(timeFormat = TimeFormat.entries[i]) }
        }
        SwitchRow("Show notifications", "New notifications pop up on StandBy.", s.showNotifications) { v ->
            SettingsStore.update { it.copy(showNotifications = v) }
        }
        if (s.showNotifications) {
            SwitchRow("Show notification text", "Otherwise only the app name shows until you tap.", s.notificationPreviews) { v ->
                SettingsStore.update { it.copy(notificationPreviews = v) }
            }
        }
    }
}

@Composable
private fun MusicCard(s: StandbySettings) {
    val ctx = LocalContext.current
    val installed = remember { ctx.packageManager.getLaunchIntentForPackage(APPLE_MUSIC_PACKAGE) != null }
    SettingsCard {
        SwitchRow("Open Now Playing automatically", "Shows the full-screen player when music starts.", s.autoNowPlaying) { v ->
            SettingsStore.update { it.copy(autoNowPlaying = v) }
        }
        ChoiceRow(
            "Music app",
            listOf("Apple Music first", "Any app"),
            if (s.preferredPlayer == APPLE_MUSIC_PACKAGE) 0 else 1,
        ) { i -> SettingsStore.update { it.copy(preferredPlayer = if (i == 0) APPLE_MUSIC_PACKAGE else ANY_PLAYER) } }
        SwitchRow(
            "Lyrics",
            "Shows the words, timed to the song. Tap the lyrics button on Now Playing to switch views.",
            s.lyrics,
        ) { v -> SettingsStore.update { it.copy(lyrics = v) } }
        if (s.lyrics) {
            Hint("Apple Music doesn't share its own lyrics with other apps, so they come from LRCLIB, a free lyrics database. Only the song's name, artist and length are sent.")
        }
        if (!installed) Hint("Apple Music isn't installed on this phone, so whatever is playing will be shown.")
    }
}

@Composable
private fun WidgetsCard(s: StandbySettings, status: SetupStatus, request: (Array<String>) -> Unit, open: (MainDialog) -> Unit) {
    SettingsCard {
        ActionRow("Left stack", s.leftStack.joinToString(", ") { it.label }.ifBlank { "Empty" }) { open(MainDialog.LEFT_STACK) }
        ActionRow("Right stack", s.rightStack.joinToString(", ") { it.label }.ifBlank { "Empty" }) { open(MainDialog.RIGHT_STACK) }
        SwitchRow("Smart Rotate", "Shows the most useful widget, like music while it plays or your next event.", s.smartRotate) { v ->
            SettingsStore.update { it.copy(smartRotate = v) }
        }
        if (!status.calendar) {
            SetupRow("Calendar access", "For the Calendar and Up Next widgets.", false) {
                request(arrayOf(Manifest.permission.READ_CALENDAR))
            }
        } else {
            Hint("Calendar shows your Google Calendar events (keep Calendar sync on for your Google account). Calendars you hide in Google Calendar stay hidden here. Tap an event to open it.")
        }
        Hint("On StandBy, swipe up or down on a stack to flip widgets, or long-press it to edit.")
    }
}

@Composable
private fun ClockCard(s: StandbySettings, open: (MainDialog) -> Unit) {
    val face = s.clockFace
    SettingsCard {
        ChoiceRow("Style", ClockFace.entries.map { it.label }, face.ordinal) { i ->
            SettingsStore.update { it.copy(clockFace = ClockFace.entries[i]) }
        }
        if (face != ClockFace.SOLAR) {
            val selected = s.colorIndex(face)
            val names = if (face == ClockFace.FLOAT) FloatPaletteNames else AccentNames
            val brushes: List<Brush> =
                if (face == ClockFace.FLOAT) FloatPalettes.map { Brush.linearGradient(it) } else AccentColors.map { SolidColor(it) }
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp)) {
                Text("Colour", fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(names.getOrElse(selected) { "" }, color = Dim, fontSize = 14.sp)
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                val gap = 8.dp
                val count = brushes.size
                val size = ((maxWidth - gap * (count - 1)) / count).coerceAtMost(40.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    brushes.forEachIndexed { i, b ->
                        Swatch(b, names[i], i == selected, size) {
                            SettingsStore.update { it.copy(clockColors = it.clockColors + (face to i)) }
                        }
                    }
                }
            }
        }
        ActionRow("World Clock cities", s.worldCities.joinToString(", ").ifBlank { "None" }) { open(MainDialog.CITIES) }
        Hint("On StandBy, swipe up or down on the clock to change style, or long-press it to change colour.")
    }
}

@Composable
private fun Swatch(brush: Brush, name: String, selected: Boolean, size: Dp, onClick: () -> Unit) {
    // A ring around the chosen colour, with a dark gap so it reads on every colour.
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .then(if (selected) Modifier.border(2.dp, Color.White, CircleShape).padding(4.dp) else Modifier)
            .clip(CircleShape)
            .background(brush)
            .semantics { contentDescription = name }
            .clickable(onClick = onClick),
    )
}

@Composable
private fun PhotosCard(s: StandbySettings, status: SetupStatus, request: (Array<String>) -> Unit, open: (MainDialog) -> Unit) {
    val intervals = listOf(10, 20, 60, 300)
    val labels = listOf("10 s", "20 s", "1 min", "5 min")
    val ctx = LocalContext.current
    val hasGooglePhotos = remember { GoogleApps.installed(ctx, GoogleApps.PHOTOS) }
    val picked by PickedPhotos.count.collectAsStateWithLifecycle()
    val progress by PickedPhotos.progress.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { PickedPhotos.refresh(ctx) }
    val chooser = rememberLauncherForActivityResult(ChooseFromGooglePhotos()) { uris -> PickedPhotos.add(ctx, uris) }
    var confirmClear by remember { mutableStateOf(false) }
    SettingsCard {
        ChoiceRow(
            "Show photos from",
            PhotoSource.entries.map { it.label },
            s.photoSource.ordinal,
            when (s.photoSource) {
                PhotoSource.PHONE -> "Pictures saved on this phone."
                PhotoSource.PICKED -> "Photos you choose in Google Photos, from any album, even ones only in the cloud."
            },
        ) { i -> SettingsStore.update { it.copy(photoSource = PhotoSource.entries[i]) } }
        if (s.photoSource == PhotoSource.PICKED) {
            val p = progress
            ActionRow(
                if (picked > 0) "Add more photos" else "Choose photos",
                when {
                    p != null -> "Adding ${p.done} of ${p.total}…"
                    picked > 0 -> "$picked chosen"
                    else -> "None yet"
                },
            ) { if (p == null) chooser.launch(Unit) }
            Hint(
                if (hasGooglePhotos) {
                    "Opens Google Photos: open an album and tick the photos you want (tick a date to take the whole day), then tap Done. Nightstand keeps its own small copy, so they show offline and no photo access is needed."
                } else {
                    "Google Photos isn't installed, so the phone's own photo picker opens instead."
                },
                if (picked > 0 && p == null) "Clear" else null,
            ) { confirmClear = true }
        } else if (!status.photos) {
            SetupRow("Photo access", "For the Photos view and the Photos widget.", false) { request(Perms.photoPermissions) }
        } else {
            ActionRow(
                "Albums",
                if (s.photoAlbums.isEmpty()) "All photos (screenshots skipped)" else "${s.photoAlbums.size} selected",
            ) { open(MainDialog.ALBUMS) }
        }
        ChoiceRow("Change photo every", labels, intervals.indexOf(s.photoIntervalSec).coerceAtLeast(0)) { i ->
            SettingsStore.update { it.copy(photoIntervalSec = intervals[i]) }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear chosen photos?") },
            text = { Text("Removes Nightstand's copies of the $picked photos. Your photos in Google Photos aren't touched.") },
            confirmButton = {
                TextButton(onClick = {
                    PickedPhotos.clear(ctx)
                    confirmClear = false
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun WeatherCard(
    s: StandbySettings,
    status: SetupStatus,
    request: (Array<String>) -> Unit,
    refresh: () -> Unit,
    open: (MainDialog) -> Unit,
) {
    val weather by WeatherRepository.state.collectAsStateWithLifecycle()
    SettingsCard {
        SwitchRow("Use my location", "Approximate location only.", s.weatherUseDeviceLocation) { v ->
            SettingsStore.update { it.copy(weatherUseDeviceLocation = v) }
            if (v && !status.location) request(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)) else refresh()
        }
        ActionRow("City", s.weatherPlace.ifBlank { "Not set" }) { open(MainDialog.WEATHER_CITY) }
        ChoiceRow("Units", listOf("°C", "°F"), if (s.fahrenheit) 1 else 0) { i ->
            SettingsStore.update { it.copy(fahrenheit = i == 1) }
            refresh()
        }
        val w = weather
        Hint(
            if (w != null) "${w.place}: ${formatTemp(w.temperature)}, ${weatherLabel(w.code, w.isDay)}" else "No weather yet.",
            "Refresh",
            refresh,
        )
    }
}

@Composable
private fun AboutCard() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 18.dp)) {
        Text("Nightstand 1.0", color = Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "An independent bedside-clock app. Not made by or affiliated with Apple. " +
                "Weather from Open-Meteo.",
            color = Dim,
            fontSize = 12.sp,
        )
    }
}

// ------------------------------------------------------------------------------------------------
// Dialogs
// ------------------------------------------------------------------------------------------------

@Composable
private fun StackDialog(
    title: String,
    stack: List<app.nightstand.core.WidgetKind>,
    onChange: (List<app.nightstand.core.WidgetKind>) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        title = { Text(title) },
        text = { StackEditorList(stack, onChange, Modifier.heightIn(max = 460.dp)) },
    )
}

@Composable
private fun CitiesDialog(selected: List<String>, onChange: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val now = remember { ZonedDateTime.now() }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        title = { Text("World Clock cities") },
        text = {
            Column {
                Text("Pick up to four.", color = Dim, fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(Cities.all, key = { it.name }) { city ->
                        val checked = city.name in selected
                        val enabled = checked || selected.size < 4
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = enabled) {
                                    onChange(if (checked) selected - city.name else selected + city.name)
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
                            Spacer(Modifier.width(8.dp))
                            Text(city.name, fontSize = 16.sp, modifier = Modifier.weight(1f))
                            val t = now.withZoneSameInstant(ZoneId.of(city.zone))
                            Text(formatClock(t, true), color = Dim, fontSize = 13.sp)
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun AlbumsDialog(selected: Set<String>, onChange: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val albums by produceState<List<Album>?>(null) { value = PhotoRepository.albums(ctx) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        title = { Text("Albums") },
        text = {
            val list = albums
            when {
                list == null -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                list.isEmpty() -> Text("No albums found on this phone.", color = Dim)
                else -> LazyColumn(Modifier.heightIn(max = 440.dp)) {
                    item {
                        Row(
                            Modifier.fillMaxWidth().clickable { onChange(emptySet()) }.padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = selected.isEmpty(), onCheckedChange = null)
                            Spacer(Modifier.width(8.dp))
                            Text("All photos", fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    items(list, key = { it.id }) { album ->
                        val checked = album.id in selected
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { onChange(if (checked) selected - album.id else selected + album.id) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Spacer(Modifier.width(8.dp))
                            AlbumThumb(album.cover)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(album.name, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${album.count} photos", color = Dim, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun SmartHomeCard(s: StandbySettings, open: (MainDialog) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val home by SmartHome.state.collectAsStateWithLifecycle()
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val connect: (Boolean) -> Unit = { again ->
        if (!busy) {
            busy = true
            message = null
            scope.launch {
                message = SmartHome.connect(ctx, again)
                busy = false
            }
        }
    }
    SettingsCard {
        when (val h = home) {
            HomeState.Unavailable -> Hint("Switches for your Google Home devices need Google Play services, which this phone doesn't have.")
            HomeState.NotConnected -> {
                SetupRow(
                    "Connect Google Home",
                    "Shows your lights, plugs and other devices as switches on the Home widget.",
                    false,
                ) { connect(false) }
                Hint("Google asks you to pick your home and allow Nightstand to see and control its devices.")
            }
            HomeState.Loading -> Hint(if (busy) "Waiting for Google Home…" else "Loading your devices…")
            is HomeState.Connected -> {
                val shown = SmartHome.pick(h.devices, s.homeDevices)
                ActionRow(
                    "Devices on StandBy",
                    when {
                        h.devices.isEmpty() -> "None found"
                        s.homeDevices.isEmpty() -> "Automatic: " + shown.joinToString(", ") { it.name }
                        else -> shown.joinToString(", ") { it.name }
                    },
                ) { open(MainDialog.HOME_DEVICES) }
                Hint(
                    if (h.devices.isEmpty()) {
                        "Google Home didn't share any devices that switch on and off. Tap Change access to pick more."
                    } else {
                        "${h.devices.size} devices can be switched. Tap one on the Home widget to turn it on or off."
                    },
                    "Change access",
                ) { connect(true) }
            }
            is HomeState.Failed -> Hint(h.message, "Try again") { connect(true) }
        }
        message?.let { Hint(it) }
    }
}

@Composable
private fun HomeDevicesDialog(selected: List<String>, onChange: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val home by SmartHome.state.collectAsStateWithLifecycle()
    val devices = (home as? HomeState.Connected)?.devices.orEmpty()
    // With nothing chosen the widget picks for you; show those as ticked so it's clear.
    val current = selected.filter { id -> devices.any { it.id == id } }.ifEmpty { SmartHome.pick(devices, emptyList()).map { it.id } }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = { TextButton(onClick = { onChange(emptyList()); onDismiss() }) { Text("Automatic") } },
        title = { Text("Devices on StandBy") },
        text = {
            if (devices.isEmpty()) {
                Text("No devices found.", color = Dim)
            } else {
                Column {
                    Text("Pick up to 5, in the order you tap them.", color = Dim, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    LazyColumn(Modifier.heightIn(max = 440.dp)) {
                        items(devices, key = { it.id }) { d ->
                            val checked = d.id in current
                            val full = current.size >= 5
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = checked || !full) {
                                        onChange(if (checked) current - d.id else current + d.id)
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = checked, onCheckedChange = null, enabled = checked || !full)
                                Spacer(Modifier.width(8.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(d.name, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        listOf(d.room, if (!d.online) "Offline" else null).filter { !it.isNullOrBlank() }.joinToString(" · ").ifBlank { " " },
                                        color = Dim, fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun AlbumThumb(uri: Uri) {
    val ctx = LocalContext.current
    val bmp by produceState<ImageBitmap?>(null, uri) { value = PhotoRepository.load(ctx, uri, 160)?.asImageBitmap() }
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xFF26262C))) {
        bmp?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

@Composable
private fun CityDialog(onPicked: (Place) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>?>(null) }
    var searching by remember { mutableStateOf(false) }
    fun search() {
        val q = query.trim()
        if (q.isEmpty() || searching) return
        searching = true
        scope.launch {
            results = WeatherRepository.searchCity(q)
            searching = false
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { search() }) { Text("Search") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        title = { Text("Weather city") },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("City name") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                val list = results
                when {
                    searching -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    list != null && list.isEmpty() -> Text("No places found. Check the spelling.", color = Dim)
                    list != null -> LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(list) { p ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onPicked(p) }
                                    .padding(vertical = 10.dp),
                            ) {
                                Text(p.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                                if (p.detail.isNotBlank()) Text(p.detail, color = Dim, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        },
    )
}
