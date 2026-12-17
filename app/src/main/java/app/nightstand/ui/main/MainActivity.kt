package app.nightstand.ui.main

import app.nightstand.i18n.Lang
import app.nightstand.i18n.LanguagePacks
import app.nightstand.i18n.T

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.nightstand.home.TuyaCloud
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material3.RadioButton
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
import app.nightstand.core.SPOTIFY_PACKAGE
import app.nightstand.core.ClockFace
import app.nightstand.core.ClockLook
import app.nightstand.core.NightMode
import app.nightstand.core.Notifications
import app.nightstand.core.Perms
import app.nightstand.core.SettingsStore
import app.nightstand.core.StandbySettings
import app.nightstand.core.TimeFormat
import app.nightstand.core.Xiaomi
import app.nightstand.data.ChooseFromGooglePhotos
import app.nightstand.data.GoogleApps
import app.nightstand.data.PickedPhotos
import app.nightstand.data.Cities
import app.nightstand.data.Place
import app.nightstand.data.WeatherRepository
import app.nightstand.home.HomeState
import app.nightstand.home.SmartHome
import app.nightstand.media.NowPlayingRepository
import app.nightstand.service.StandbyService
import app.nightstand.standby.StandbyActivity
import app.nightstand.update.AppUpdates
import android.content.Intent
import kotlin.math.roundToInt
import app.nightstand.ui.AccentColors
import app.nightstand.ui.AccentNames
import app.nightstand.ui.CardColor
import app.nightstand.ui.ClockFontChooser
import app.nightstand.ui.accentFor
import app.nightstand.ui.floatPaletteFor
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
import app.nightstand.ui.formatClockAmPm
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
        SmartHome.refresh(this)
    }
}

/** The app's accent: plain white on black. */
private val Accent = Color(0xFFF2F2F5)
private val Green = Color(0xFF4ADE80)

private enum class MainDialog { LEFT_STACK, RIGHT_STACK, CITIES, WEATHER_CITY, HOME_DEVICES, LANGUAGE }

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
    val update by AppUpdates.state.collectAsStateWithLifecycle()
    // Each time the app comes to the front: look for an update (at most every 12 hours), and carry on
    // installing one if "Install unknown apps" has just been allowed.
    LaunchedEffect(resumeTick) {
        if (settings.checkUpdates) AppUpdates.check(ctx)
        AppUpdates.onReturnFromPermission(ctx)
    }

    LazyColumn(
        Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { Header() }
        if (update.needsAttention) item { UpdateBanner(update) }
        item { HeroCard(settings, status) }
        item { SectionTitle("Language") }
        item { LanguageCard { dialog = it } }
        item { SectionTitle(T("Setup")) }
        item { SetupCard(status, request) }
        item { SectionTitle(T("When to open")) }
        item { BehaviourCard(settings) }
        item { SectionTitle(T("Display & night mode")) }
        item { DisplayCard(settings) }
        item { SectionTitle(T("Now Playing")) }
        item { MusicCard(settings) }
        item { SectionTitle(T("Widgets")) }
        item { WidgetsCard(settings, status, request) { dialog = it } }
        item { SectionTitle(T("Smart home")) }
        item { SmartHomeCard(settings) { dialog = it } }
        item { SectionTitle(T("Clock")) }
        item { ClockCard(settings) { dialog = it } }
        item { SectionTitle(T("Photos")) }
        item { PhotosCard(settings) }
        item { SectionTitle(T("Weather")) }
        item { WeatherCard(settings, status, request, refreshWeather) { dialog = it } }
        item { SectionTitle(T("Updates")) }
        item { UpdatesCard(settings, update) }
        item { AboutCard() }
    }

    when (dialog) {
        MainDialog.LEFT_STACK -> StackDialog(T("Left stack"), settings.leftStack, { l -> SettingsStore.update { it.copy(leftStack = l) } }) { dialog = null }
        MainDialog.RIGHT_STACK -> StackDialog(T("Right stack"), settings.rightStack, { l -> SettingsStore.update { it.copy(rightStack = l) } }) { dialog = null }
        MainDialog.CITIES -> CitiesDialog(settings.worldCities, { l -> SettingsStore.update { it.copy(worldCities = l) } }) { dialog = null }
        MainDialog.HOME_DEVICES -> HomeDevicesDialog(settings.homeDevices, { l -> SettingsStore.update { it.copy(homeDevices = l) } }) { dialog = null }
        MainDialog.LANGUAGE -> LanguageDialog { dialog = null }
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
        T(text).uppercase(),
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
            Text(T(title), fontSize = 16.sp, fontWeight = FontWeight.Medium)
            if (detail != null) Text(T(detail), color = Dim, fontSize = 13.sp)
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
    ActionRow(title, formatClockAmPm(h, m, h24)) {
        TimePickerDialog(ctx, { _, hour, minute -> onChange(hour * 60 + minute) }, h, m, h24).show()
    }
}

@Composable
private fun Hint(text: String, actionLabel: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(T(text), color = Dim, fontSize = 13.sp, modifier = Modifier.weight(1f))
        if (actionLabel != null && onAction != null) {
            Text(
                T(actionLabel),
                color = Accent,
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
        false -> Box(Modifier.size(26.dp).clip(CircleShape).border(2.5.dp, Accent, CircleShape))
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
            Text(T(title), fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(T(detail), color = Dim, fontSize = 13.sp)
        }
        Spacer(Modifier.width(8.dp))
        if (done == true) {
            Text(T("Done"), color = Green, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        } else {
            Text(
                if (done == false) T("Turn on") else T("Check"),
                color = Color(0xFF0B0B0D),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (done == false) Accent else Color(0xFFB9B9C2))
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
        drawCircle(Accent, r, c, style = Stroke(stroke))
        drawLine(Accent, c, c + Offset(0f, -r * 0.62f), strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(Accent, c, c + Offset(r * 0.5f, 0f), strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp)) {
        AppMark(Modifier.size(54.dp))
        Spacer(Modifier.width(14.dp))
        Column {
            Text(T("Nightstand"), fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text(T("A bedside clock for when your phone charges on its side"), color = Dim, fontSize = 14.sp)
        }
    }
}

@Composable
private fun HeroCard(settings: StandbySettings, status: SetupStatus) {
    val ctx = LocalContext.current
    SettingsCard {
        SwitchRow(
            T("Open StandBy automatically"),
            T("When the phone is charging, on its side and still."),
            settings.enabled,
        ) { on ->
            SettingsStore.update { it.copy(enabled = on) }
            if (on) StandbyService.start(ctx) else StandbyService.stop(ctx)
        }
        Hint(
            when {
                !settings.enabled -> T("StandBy only opens when you tap Show now, or from the quick-settings tile.")
                status.missing == 0 -> T("All set. Put your phone on charge, sideways, and lock it.")
                status.missing == 1 -> T("One more step below so StandBy can open by itself.")
                else -> T("${status.missing} more steps below so StandBy can open by itself.")
            },
        )
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = { ctx.startActivity(StandbyActivity.launchIntent(ctx, manual = true)) },
                modifier = Modifier.weight(1f),
            ) { Text(T("Show now")) }
            OutlinedButton(
                onClick = {
                    StandbyService.testLaunch(ctx)
                    Toast.makeText(ctx, T("Lock your phone now. StandBy will open in 5 seconds."), Toast.LENGTH_LONG).show()
                },
                modifier = Modifier.weight(1f),
            ) { Text(T("Test pop-up")) }
        }
    }
}

@Composable
private fun SetupCard(status: SetupStatus, request: (Array<String>) -> Unit) {
    val ctx = LocalContext.current
    SettingsCard {
        SetupRow(T("Now Playing access"), T("Lets Nightstand see what Apple Music or Spotify is playing, and show notifications and calls."), status.notificationAccess) {
            Perms.openNotificationAccess(ctx)
        }
        if (!status.notificationAccess) {
            Hint(
                T("Switch greyed out? Open App info, tap ⋮ at the top right, choose “Allow restricted settings”, then come back."),
                T("App info"),
            ) { Perms.openAppDetails(ctx) }
        }
        if (Build.VERSION.SDK_INT >= 33) {
            SetupRow(T("Notifications"), T("Needed so StandBy can appear over the lock screen."), status.postNotifications) {
                request(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
        }
        SetupRow(T("Display over other apps"), T("Lets StandBy open by itself when you start charging."), status.overlay) {
            Perms.openOverlay(ctx)
        }
        if (Build.VERSION.SDK_INT >= 34) {
            SetupRow(T("Full-screen pop-ups"), T("Lets StandBy show on the lock screen."), status.fullScreen) {
                Perms.openFullScreenIntent(ctx)
            }
        }
        SetupRow(T("Unrestricted battery"), T("Keeps the charging watcher running overnight."), status.battery) {
            Perms.openBattery(ctx)
        }
        if (Xiaomi.isXiaomi) {
            SetupRow(T("Show on Lock screen"), T("Xiaomi: Other permissions → Show on Lock screen."), status.miuiLockScreen) {
                Xiaomi.openOtherPermissions(ctx)
            }
            SetupRow(
                T("Open new windows in background"),
                T("Xiaomi: Other permissions → Open new windows while running in the background."),
                status.miuiBackground,
            ) { Xiaomi.openOtherPermissions(ctx) }
            SetupRow(T("Battery saver: No restrictions"), T("Xiaomi: App battery saver → No restrictions."), null) {
                Xiaomi.openBatterySaver(ctx)
            }
            SetupRow(T("Autostart"), T("Xiaomi: lets Nightstand start again after a restart."), null) {
                Xiaomi.openAutostart(ctx)
            }
            Hint(T("Tip: open Recents, long-press Nightstand and tap the lock icon so the phone never closes it."))
        }
    }
}

@Composable
private fun BehaviourCard(s: StandbySettings) {
    val delays = listOf(0, 2, 5, 10)
    SettingsCard {
        ChoiceRow(
            T("Wait before opening"),
            delays.map { T("$it s") },
            delays.indexOf(s.launchDelaySec).coerceAtLeast(0),
            T("How long the phone must sit still first."),
        ) { i -> SettingsStore.update { it.copy(launchDelaySec = delays[i]) } }
        SwitchRow(
            T("Open on a wireless charger"),
            T("Also opens when the phone lies face up on a flat wireless charging pad, not only when it stands on its side."),
            s.openOnWirelessPad,
        ) { v -> SettingsStore.update { it.copy(openOnWirelessPad = v) } }
        SwitchRow(
            T("Open even when unlocked"),
            T("Normally StandBy opens only while the phone is locked or the screen is off."),
            s.launchWhenUnlocked,
        ) { v -> SettingsStore.update { it.copy(launchWhenUnlocked = v) } }
        SwitchRow(T("Keep screen on"), T("Turn off to let the screen sleep. Tap it to see StandBy again."), s.keepScreenOn) { v ->
            SettingsStore.update { it.copy(keepScreenOn = v) }
        }
        SwitchRow(T("Close when unplugged"), null, s.exitOnUnplug) { v -> SettingsStore.update { it.copy(exitOnUnplug = v) } }
        SwitchRow(T("Close when picked up"), null, s.exitOnPortrait) { v -> SettingsStore.update { it.copy(exitOnPortrait = v) } }
    }
}

@Composable
private fun DisplayCard(s: StandbySettings) {
    SettingsCard {
        ChoiceRow(
            T("Night mode"),
            NightMode.entries.map { it.label },
            s.nightMode.ordinal,
            when (s.nightMode) {
                NightMode.AUTO -> T("Turns everything dim red when the room gets dark.")
                NightMode.SCHEDULE -> T("Dim red between the times below.")
                NightMode.ALWAYS -> T("Always dim red.")
                NightMode.OFF -> T("Never turns red.")
            },
        ) { i -> SettingsStore.update { it.copy(nightMode = NightMode.entries[i]) } }
        if (s.nightMode == NightMode.AUTO) {
            ChoiceRow(T("Darkness sensitivity"), listOf(T("Low"), T("Medium"), T("High")), s.nightSensitivity.coerceIn(0, 2), T("High turns red sooner.")) { i ->
                SettingsStore.update { it.copy(nightSensitivity = i) }
            }
        }
        if (s.nightMode == NightMode.SCHEDULE) {
            TimeRow(T("From"), s.nightStartMinutes) { m -> SettingsStore.update { it.copy(nightStartMinutes = m) } }
            TimeRow(T("Until"), s.nightEndMinutes) { m -> SettingsStore.update { it.copy(nightEndMinutes = m) } }
        }
        SwitchRow(T("Dim the screen at night"), null, s.dimAtNight) { v -> SettingsStore.update { it.copy(dimAtNight = v) } }
        if (s.dimAtNight) {
            SliderRow(T("Night brightness"), T("${(s.nightBrightness * 100).toInt()}%"), s.nightBrightness, 0.01f..0.4f) { v ->
                SettingsStore.update { it.copy(nightBrightness = v) }
            }
        }
        SwitchRow(
            T("Sunrise before alarms"),
            T("For 10 minutes before your alarm, the screen slowly lights up warm, like the sun coming up."),
            s.sunriseWake,
        ) { v -> SettingsStore.update { it.copy(sunriseWake = v) } }
        if (s.nightMode != NightMode.OFF) {
            SwitchRow(
                T("Bedtime mode"),
                T("At night, after 2 minutes without a touch, everything goes black except a small, dim clock. Tap to bring it all back."),
                s.bedtimeMode,
            ) { v -> SettingsStore.update { it.copy(bedtimeMode = v) } }
        }
        SwitchRow(T("Prevent burn-in"), T("Moves everything a few pixels now and then."), s.burnInProtection) { v ->
            SettingsStore.update { it.copy(burnInProtection = v) }
        }
        ChoiceRow(T("Time format"), TimeFormat.entries.map { it.label }, s.timeFormat.ordinal) { i ->
            SettingsStore.update { it.copy(timeFormat = TimeFormat.entries[i]) }
        }
        SwitchRow(T("Show notifications"), T("New notifications pop up on StandBy."), s.showNotifications) { v ->
            SettingsStore.update { it.copy(showNotifications = v) }
        }
        if (s.showNotifications) {
            SwitchRow(
                T("Show notification text"),
                T("Otherwise only the app name shows until you tap. Apps and chats you've hidden from the lock screen stay hidden."),
                s.notificationPreviews,
            ) { v ->
                SettingsStore.update { it.copy(notificationPreviews = v) }
            }
            SwitchRow(T("Follow Do Not Disturb"), T("No pop-ups while Do Not Disturb is on."), s.followDnd) { v ->
                SettingsStore.update { it.copy(followDnd = v) }
            }
        }
    }
}

@Composable
private fun MusicCard(s: StandbySettings) {
    val ctx = LocalContext.current
    val appleMusic = remember { ctx.packageManager.getLaunchIntentForPackage(APPLE_MUSIC_PACKAGE) != null }
    val spotify = remember { ctx.packageManager.getLaunchIntentForPackage(SPOTIFY_PACKAGE) != null }
    val players = listOf(APPLE_MUSIC_PACKAGE, SPOTIFY_PACKAGE, ANY_PLAYER)
    SettingsCard {
        SwitchRow(T("Open Now Playing automatically"), T("Shows the full-screen player when music starts."), s.autoNowPlaying) { v ->
            SettingsStore.update { it.copy(autoNowPlaying = v) }
        }
        ChoiceRow(
            T("Music app"),
            listOf(T("Apple Music first"), T("Spotify first"), T("Any app")),
            players.indexOf(s.preferredPlayer).takeIf { it >= 0 } ?: 2,
        ) { i -> SettingsStore.update { it.copy(preferredPlayer = players[i]) } }
        SwitchRow(
            T("Lyrics"),
            T("Shows the words, timed to the song. Tap the lyrics button on Now Playing to switch views."),
            s.lyrics,
        ) { v -> SettingsStore.update { it.copy(lyrics = v) } }
        if (s.lyrics) {
            Hint(T("Music apps like Apple Music and Spotify don't share their own lyrics with other apps, so they come from LRCLIB, a free lyrics database. Only the song's name, artist and length are sent. Ads and podcasts are skipped."))
        }
        val missing = when (s.preferredPlayer) {
            APPLE_MUSIC_PACKAGE -> T("Apple Music").takeUnless { appleMusic }
            SPOTIFY_PACKAGE -> T("Spotify").takeUnless { spotify }
            else -> null
        }
        if (missing != null) Hint("$missing isn't installed on this phone, so whatever is playing will be shown.")
    }
}

@Composable
private fun WidgetsCard(s: StandbySettings, status: SetupStatus, request: (Array<String>) -> Unit, open: (MainDialog) -> Unit) {
    SettingsCard {
        ActionRow(T("Left stack"), s.leftStack.joinToString(", ") { it.label }.ifBlank { T("Empty") }) { open(MainDialog.LEFT_STACK) }
        ActionRow(T("Right stack"), s.rightStack.joinToString(", ") { it.label }.ifBlank { T("Empty") }) { open(MainDialog.RIGHT_STACK) }
        SwitchRow(T("Smart Rotate"), T("Shows the most useful widget, like music while it plays or your next event."), s.smartRotate) { v ->
            SettingsStore.update { it.copy(smartRotate = v) }
        }
        if (!status.calendar) {
            SetupRow(T("Calendar access"), T("For the Calendar and Up Next widgets."), false) {
                request(arrayOf(Manifest.permission.READ_CALENDAR))
            }
        } else {
            Hint(T("Calendar shows your Google Calendar events (keep Calendar sync on for your Google account). Calendars you hide in Google Calendar stay hidden here. Tap an event to open it."))
        }
        Hint(T("On StandBy, swipe up or down on a stack to flip widgets, or long-press it to edit."))
    }
}

@Composable
private fun ClockCard(s: StandbySettings, open: (MainDialog) -> Unit) {
    val face = s.clockFace
    SettingsCard {
        ChoiceRow(T("Style"), ClockFace.entries.map { it.label }, face.ordinal) { i ->
            SettingsStore.update { it.copy(clockFace = ClockFace.entries[i]) }
        }
        if (face != ClockFace.SOLAR) {
            val selected = s.colorIndex(face)
            val names = if (face == ClockFace.FLOAT) FloatPaletteNames else AccentNames
            val brushes: List<Brush> =
                if (face == ClockFace.FLOAT) FloatPalettes.map { Brush.linearGradient(it) } else AccentColors.map { SolidColor(it) }
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp)) {
                Text(T("Colour"), fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(T(names.getOrElse(selected) { "" }), color = Dim, fontSize = 14.sp)
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                val gap = 8.dp
                val count = brushes.size
                val size = ((maxWidth - gap * (count - 1)) / count).coerceAtMost(40.dp)
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    brushes.forEachIndexed { i, b ->
                        Swatch(b, T(names[i]), i == selected, size) {
                            SettingsStore.update { it.copy(clockColors = it.clockColors + (face to i)) }
                        }
                    }
                }
            }
        }
        if (face == ClockFace.DIGITAL || face == ClockFace.FLOAT || face == ClockFace.SOLAR) {
            val font = s.fontFor(face)
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp)) {
                Text(T("Font"), fontSize = 16.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                Text(font.label, color = Dim, fontSize = 14.sp)
            }
            val sample = when (face) {
                ClockFace.FLOAT -> floatPaletteFor(s.colorIndex(face)).first()
                ClockFace.SOLAR -> Color.White
                else -> accentFor(s.colorIndex(face))
            }
            ClockFontChooser(font, sample, Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) { f ->
                SettingsStore.update { it.copy(clockFonts = it.clockFonts + (face to f)) }
            }
        }
        if (face == ClockFace.DIGITAL || face == ClockFace.FLOAT) {
            ChoiceRow(T("Look"), ClockLook.entries.map { it.label }, s.lookFor(face).ordinal) { i ->
                SettingsStore.update { it.copy(clockLooks = it.clockLooks + (face to ClockLook.entries[i])) }
            }
        }
        ActionRow(
            T("World Clock cities"),
            s.worldCities.map { Cities.byName(it)?.label ?: it }.joinToString("、").ifBlank { T("None") },
        ) { open(MainDialog.CITIES) }
        Hint(T("On StandBy, swipe up or down on the clock to change style, or long-press it to change the colour and font."))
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
private fun PhotosCard(s: StandbySettings) {
    val intervals = listOf(10, 20, 60, 300)
    val labels = listOf(T("10 s"), T("20 s"), T("1 min"), T("5 min"))
    val ctx = LocalContext.current
    val hasGooglePhotos = remember { GoogleApps.installed(ctx, GoogleApps.PHOTOS) }
    val picked by PickedPhotos.count.collectAsStateWithLifecycle()
    val progress by PickedPhotos.progress.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { PickedPhotos.refresh(ctx) }
    val chooser = rememberLauncherForActivityResult(ChooseFromGooglePhotos()) { uris -> PickedPhotos.add(ctx, uris) }
    var confirmClear by remember { mutableStateOf(false) }
    SettingsCard {
        val p = progress
        ActionRow(
            if (picked > 0) T("Add more photos") else T("Choose photos"),
            when {
                p != null -> T("Adding ${p.done} of ${p.total}…")
                picked > 0 -> T("$picked chosen")
                else -> T("None yet")
            },
        ) { if (p == null) chooser.launch(Unit) }
        Hint(
            if (hasGooglePhotos) {
                T("Only the photos you choose here show on StandBy. Opens Google Photos: open an album and tick the photos you want (tick a date to take the whole day), then tap Done. Nightstand keeps its own small copy, so they show offline and it never sees your other photos.")
            } else {
                T("Only the photos you choose here show on StandBy. Google Photos isn't installed, so the phone's own photo picker opens instead.")
            },
            if (picked > 0 && p == null) T("Clear photos") else null,
        ) { confirmClear = true }
        ChoiceRow(T("Change photo every"), labels, intervals.indexOf(s.photoIntervalSec).coerceAtLeast(0)) { i ->
            SettingsStore.update { it.copy(photoIntervalSec = intervals[i]) }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text(T("Clear chosen photos?")) },
            text = { Text(T("Removes Nightstand's copies of the $picked photos. Your photos in Google Photos aren't touched.")) },
            confirmButton = {
                TextButton(onClick = {
                    PickedPhotos.clear(ctx)
                    confirmClear = false
                }) { Text(T("Delete")) }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text(T("Cancel")) } },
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
        SwitchRow(T("Use my location"), T("Approximate location only."), s.weatherUseDeviceLocation) { v ->
            SettingsStore.update { it.copy(weatherUseDeviceLocation = v) }
            if (v && !status.location) request(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION)) else refresh()
        }
        ActionRow(T("City"), s.weatherPlace.ifBlank { T("Not set") }) { open(MainDialog.WEATHER_CITY) }
        ChoiceRow(T("Units"), listOf("°C", "°F"), if (s.fahrenheit) 1 else 0) { i ->
            SettingsStore.update { it.copy(fahrenheit = i == 1) }
            refresh()
        }
        SwitchRow(
            T("Disaster alerts"),
            T("Cyclones, earthquakes, tsunamis, floods, volcanoes and wildfires near you, from GDACS (UN and EU) and the ") +
                T("tsunami warning centers. Nightstand downloads their worldwide lists and checks them on the phone, ") +
                T("so your location isn't sent. Always follow your local authorities' warnings."),
            s.disasterAlerts,
        ) { v -> SettingsStore.update { it.copy(disasterAlerts = v) } }
        val w = weather
        Hint(
            if (w != null) "${T(w.place)}: ${formatTemp(w.temperature)}, ${weatherLabel(w.code, w.isDay)}" else T("No weather yet."),
            T("Refresh"),
            refresh,
        )
    }
}

/** True when an update is on offer or under way, so it's shown at the top of the screen. */
private val AppUpdates.State.needsAttention: Boolean
    get() = this is AppUpdates.State.Available || this is AppUpdates.State.Downloading ||
        this is AppUpdates.State.NeedsPermission || this is AppUpdates.State.Installing ||
        (this is AppUpdates.State.Failed && release != null)

/** A new version, with the button that installs it (and its progress). */
@Composable
private fun UpdateBanner(state: AppUpdates.State) {
    val ctx = LocalContext.current
    SettingsCard {
        val (title, detail) = when (state) {
            is AppUpdates.State.Available -> T("Nightstand ${state.release.version} is available") to
                T("You have ${AppUpdates.currentVersion(ctx)}. Your settings are kept.")
            is AppUpdates.State.Downloading -> T("Downloading ${state.release.version}…") to
                T("${(state.progress * 100).roundToInt()}%")
            is AppUpdates.State.NeedsPermission -> T("One step first") to
                T("Allow Nightstand to install its updates: turn on \"Allow from this source\", then come back.")
            is AppUpdates.State.Installing -> T("Installing ${state.release.version}…") to
                T("Tap Update (or Install) on Android's screen. Nightstand restarts by itself.")
            is AppUpdates.State.Failed -> T("The update didn't finish") to T(state.message)
            else -> return@SettingsCard
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(detail, color = Dim, fontSize = 13.sp)
            if (state is AppUpdates.State.Downloading) {
                Spacer(Modifier.height(10.dp))
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color.White,
                    trackColor = Color(0xFF2C2C33),
                )
            }
        }
        val release = when (state) {
            is AppUpdates.State.Available -> state.release
            is AppUpdates.State.NeedsPermission -> state.release
            is AppUpdates.State.Failed -> state.release
            else -> null
        }
        if (release != null) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Button(
                    onClick = {
                        AppUpdates.cancelNotification(ctx)
                        if (state is AppUpdates.State.NeedsPermission) AppUpdates.openInstallPermission(ctx)
                        else AppUpdates.install(ctx, release)
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        when (state) {
                            is AppUpdates.State.NeedsPermission -> T("Allow")
                            is AppUpdates.State.Failed -> T("Try again")
                            else -> T("Update")
                        },
                    )
                }
                if (release.pageUrl.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(release.pageUrl)))
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) { Text(T("What's new")) }
                }
            }
        }
    }
}

/** Automatic update checks, and checking now. */
@Composable
private fun UpdatesCard(s: StandbySettings, state: AppUpdates.State) {
    val ctx = LocalContext.current
    SettingsCard {
        SwitchRow(
            T("Check for updates"),
            T("Looks for a new version on GitHub twice a day and tells you. Only GitHub is contacted."),
            s.checkUpdates,
        ) { on -> SettingsStore.update { it.copy(checkUpdates = on) } }
        ActionRow(
            T("Check now"),
            when (state) {
                AppUpdates.State.Checking -> T("Checking…")
                AppUpdates.State.UpToDate -> T("You have the latest version (${AppUpdates.currentVersion(ctx)}).")
                is AppUpdates.State.Available -> T("Version ${state.release.version} is available. See the top of this page.")
                // The updater stores its message in English so a language switch can still
                // translate it; translate at the point of use, like UpdateBanner does.
                is AppUpdates.State.Failed -> T(state.message)
                is AppUpdates.State.Downloading, is AppUpdates.State.Installing -> T("Updating…")
                is AppUpdates.State.NeedsPermission -> T("Waiting for permission to install.")
                AppUpdates.State.Idle -> T("Version ${AppUpdates.currentVersion(ctx)}")
            },
        ) { AppUpdates.check(ctx, force = true) }
        ActionRow(T("Nightstand website"), T("Get the newest version, or send the link to a friend.")) {
            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(WEBSITE_URL))) }
        }
    }
}

/** Nightstand's own website, with the download. */
private const val WEBSITE_URL = "https://nightstand.dev"


@Composable
private fun AboutCard() {
    val ctx = LocalContext.current
    // The installed version, so this never goes stale.
    val version = remember {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 18.dp)) {
        Text(T("Nightstand $version").trim(), color = Dim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(
            T("An independent bedside-clock app. Not made by or affiliated with Apple. ") +
                T("Weather from Open-Meteo. Earth images: NASA. Country borders: Natural Earth."),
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
        confirmButton = { TextButton(onClick = onDismiss) { Text(T("Done")) } },
        title = { Text(title) },
        text = { StackEditorList(stack, onChange, Modifier.heightIn(max = 460.dp)) },
    )
}

@Composable
private fun CitiesDialog(selected: List<String>, onChange: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val now = remember { ZonedDateTime.now() }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(T("Done")) } },
        title = { Text(T("World Clock cities")) },
        text = {
            Column {
                Text(T("Pick up to four."), color = Dim, fontSize = 14.sp)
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
                            Text(city.label, fontSize = 16.sp, modifier = Modifier.weight(1f))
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
private fun SmartHomeCard(s: StandbySettings, open: (MainDialog) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val home by SmartHome.googleState.collectAsStateWithLifecycle()
    val all by SmartHome.state.collectAsStateWithLifecycle()
    val tuya by TuyaCloud.status.collectAsStateWithLifecycle()
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var tuyaDialog by remember { mutableStateOf(false) }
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
    val devices = (all as? HomeState.Connected)?.devices.orEmpty()
    SettingsCard {
        if (devices.isNotEmpty()) {
            val shown = SmartHome.pick(devices, s.homeDevices)
            ActionRow(
                T("Devices on StandBy"),
                if (s.homeDevices.isEmpty()) T("Automatic: ") + shown.joinToString(", ") { it.name } else shown.joinToString(", ") { it.name },
            ) { open(MainDialog.HOME_DEVICES) }
        }
        // Google Home.
        when (val h = home) {
            HomeState.Unavailable -> Hint(T("Switches for your Google Home devices need Google Play services, which this phone doesn't have."))
            HomeState.NotConnected -> {
                SetupRow(
                    T("Connect Google Home"),
                    T("Shows your lights, plugs and other devices as switches on the Home widget."),
                    false,
                ) { connect(false) }
                Hint(T("Google asks you to pick your home and allow Nightstand to see and control its devices."))
            }
            HomeState.Loading -> Hint(if (busy) T("Waiting for Google Home…") else T("Loading your Google Home devices…"))
            is HomeState.Connected -> Hint(
                T("Google Home: ") + when (h.devices.size) {
                    0 -> T("no devices with an on/off switch shared.")
                    1 -> T("1 device.")
                    else -> T("${h.devices.size} devices.")
                } + T(" Missing some? Tap Change access and allow them on Google's screen."),
                T("Change access"),
            ) { connect(true) }
            is HomeState.Failed -> Hint(h.message, T("Try again")) { connect(true) }
        }
        message?.let { Hint(it) }
        // Tuya / Smart Life, for devices Google won't share.
        when (val t = tuya) {
            TuyaCloud.Status.Off -> ActionRow(
                T("Tuya / Smart Life"),
                T("Not connected. For Tuya devices Google Home doesn't share, like Zigbee lamps."),
            ) { tuyaDialog = true }
            TuyaCloud.Status.Loading -> Hint(T("Loading your Tuya devices…"), T("Keys")) { tuyaDialog = true }
            is TuyaCloud.Status.Ok -> Hint(
                "Tuya / Smart Life: " + if (t.devices == 1) "1 device." else "${t.devices} devices.",
                T("Keys"),
            ) { tuyaDialog = true }
            is TuyaCloud.Status.Failed -> Hint(T("Tuya: ${T(t.message)}"), T("Try again")) { TuyaCloud.refresh(force = true) }
        }
        if (devices.isNotEmpty()) {
            SwitchRow(
                T("Use switches while locked"),
                T("Off: StandBy asks for your fingerprint, face or PIN before switching a device."),
                s.homeSwitchesLocked,
            ) { v -> SettingsStore.update { it.copy(homeSwitchesLocked = v) } }
        }
    }
    if (tuyaDialog) TuyaKeysDialog { tuyaDialog = false }
}

/** Access ID, Secret and data centre of the person's own Tuya cloud project. */
@Composable
private fun TuyaKeysDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val connected = remember { TuyaCloud.isSetUp(ctx) }
    var accessId by remember { mutableStateOf(TuyaCloud.savedAccessId(ctx).orEmpty()) }
    var secret by remember { mutableStateOf("") }
    var region by remember { mutableStateOf(TuyaCloud.savedRegion(ctx) ?: TuyaCloud.Region.INDIA) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        val r = TuyaCloud.connect(ctx, accessId, secret, region)
                        busy = false
                        if (r == null) onDismiss() else error = r
                    }
                },
            ) { Text(if (busy) T("Checking…") else T("Connect")) }
        },
        dismissButton = {
            Row {
                if (connected) {
                    TextButton(enabled = !busy, onClick = { TuyaCloud.disconnect(ctx); onDismiss() }) { Text(T("Disconnect")) }
                }
                TextButton(enabled = !busy, onClick = onDismiss) { Text(T("Cancel")) }
            }
        },
        title = { Text(T("Tuya / Smart Life")) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                // At the top, so it's seen without scrolling.
                error?.let {
                    Text(it, color = Accent, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(10.dp))
                }
                Text(
                    T("Uses your own free Tuya cloud project. Make one at iot.tuya.com, link your Smart Life ") +
                        T("account to it (Devices > Link App Account), then copy its Access ID and Access Secret here. ") +
                        T("Step by step: TUYA_SETUP.md in the Nightstand project on your computer."),
                    color = Dim, fontSize = 13.sp,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = accessId,
                    onValueChange = { accessId = it },
                    singleLine = true,
                    label = { Text(T("Access ID / Client ID")) },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    singleLine = true,
                    label = { Text(if (connected) T("Access Secret (enter again to change)") else T("Access Secret")) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                Text(T("Data centre (the one your cloud project uses)"), fontSize = 13.sp, color = Dim)
                TuyaCloud.Region.entries.forEach { r ->
                    Row(
                        Modifier.fillMaxWidth().clickable { region = r }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = r == region, onClick = { region = r })
                        Text(T(r.label), fontSize = 15.sp)
                    }
                }
                Text(T("Kept encrypted on this phone and sent only to Tuya."), color = Dim, fontSize = 12.sp)
            }
        },
    )
}

@Composable
private fun HomeDevicesDialog(selected: List<String>, onChange: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val home by SmartHome.state.collectAsStateWithLifecycle()
    val devices = (home as? HomeState.Connected)?.devices.orEmpty()
    // With nothing chosen the widget picks for you; show those as ticked so it's clear.
    val current = selected.filter { id -> devices.any { it.id == id } }.ifEmpty { SmartHome.pick(devices, emptyList()).map { it.id } }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(T("Done")) } },
        dismissButton = { TextButton(onClick = { onChange(emptyList()); onDismiss() }) { Text(T("Automatic")) } },
        title = { Text(T("Devices on StandBy")) },
        text = {
            if (devices.isEmpty()) {
                Text(T("No devices found."), color = Dim)
            } else {
                Column {
                    Text(T("Pick up to 5, in the order you tap them."), color = Dim, fontSize = 13.sp)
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
                                        listOf(d.room, if (!d.online) T("Offline") else null).filter { !it.isNullOrBlank() }.joinToString(" · ").ifBlank { " " },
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
        confirmButton = { TextButton(onClick = { search() }) { Text(T("Search")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(T("Cancel")) } },
        title = { Text(T("Weather city")) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text(T("City name")) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                val list = results
                when {
                    searching -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    list != null && list.isEmpty() -> Text(T("No places found. Check the spelling."), color = Dim)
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


// ------------------------------------------------------------------------------------------------
// Language
// ------------------------------------------------------------------------------------------------

/** Switching language also refreshes the notification channels, whose names are set at creation. */
private fun switchLanguage(ctx: Context, code: String) {
    Lang.set(ctx, code)
    Notifications.createChannels(ctx)
    // The updater has a channel of its own; without this it keeps the previous language.
    AppUpdates.createChannel(ctx)
    // The ongoing watcher notification was built in the old language.
    StandbyService.refreshNotification()
}

@Composable
private fun LanguageCard(open: (MainDialog) -> Unit) {
    val ctx = LocalContext.current
    val extras = Lang.packs.values.filter { it.code != Lang.EN && it.code != Lang.ZH }
    SettingsCard {
        ChoiceRow(
            title = T("Language"),
            options = listOf("简体中文", "English"),
            // A downloaded pack is neither of the two choices, so show none of them as selected.
            selected = when (Lang.code) {
                Lang.ZH -> 0
                Lang.EN -> 1
                else -> -1
            },
            detail = T("Switch straight away, no restart needed."),
        ) { i -> switchLanguage(ctx, if (i == 0) Lang.ZH else Lang.EN) }
        ActionRow(
            T("More languages"),
            if (extras.isEmpty()) T("Download others from the internet") else extras.joinToString("、") { it.name },
        ) { open(MainDialog.LANGUAGE) }
    }
}

@Composable
private fun LanguageDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(LanguagePacks.DEFAULT_CATALOG) }
    var entries by remember { mutableStateOf<List<LanguagePacks.Entry>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val packs = Lang.packs.values.sortedBy { it.code }

    fun fetchList() {
        if (busy) return
        busy = true
        message = null
        entries = null
        // Read the field once: it stays editable while the request runs, and the base URL used
        // to resolve relative pack paths has to belong to the address that was actually fetched.
        val target = url.trim()
        scope.launch {
            val res = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val text = LanguagePacks.fetch(target)
                    val base = target.substringBeforeLast('/', "")
                    LanguagePacks.parseCatalog(text, base)
                }
            }
            busy = false
            res.onSuccess { list ->
                entries = list.filter { it.code != Lang.EN }
                if (list.isEmpty()) message = "Nothing found at that address."
            }.onFailure { message = "Couldn't download the list. Check the link and try again." }
        }
    }

    fun download(entry: LanguagePacks.Entry) {
        if (busy) return
        busy = true
        // Stored in English; T() runs where the text is drawn, so switching language rewords it.
        message = "Downloading ${entry.name}…"
        scope.launch {
            val res = runCatching {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    LanguagePacks.install(ctx, LanguagePacks.fetch(entry.url))
                }
            }
            busy = false
            res.onSuccess { pack ->
                Lang.refresh(ctx, pack)
                switchLanguage(ctx, pack.code)
                message = "${pack.name} is ready."
            }.onFailure { message = "That language pack didn't work. It may be for a newer Nightstand." }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(T("Done")) } },
        title = { Text(T("Language packs")) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                packs.forEach { pack ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { switchLanguage(ctx, pack.code) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = Lang.code == pack.code, onClick = { switchLanguage(ctx, pack.code) })
                        Text(pack.name, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        Text(pack.code, color = Dim, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(T("Download more languages"), fontSize = 16.sp, fontWeight = FontWeight.Medium)
                Text(
                    T("Paste the address of a language index (a small JSON list) and Nightstand will offer what it finds."),
                    color = Dim, fontSize = 13.sp,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    singleLine = true,
                    label = { Text(T("Language index address")) },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { fetchList() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = { fetchList() }, enabled = !busy) { Text(T("Fetch the list")) }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 10.dp))
                message?.let { Text(T(it), color = Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp)) }
                entries?.forEach { entry ->
                    val have = Lang.packs.containsKey(entry.code)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !have && !busy) { download(entry) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(entry.name, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text(if (have) T("Already installed") else entry.code, color = Dim, fontSize = 13.sp)
                        }
                        Text(
                            if (have) T("Installed") else T("Download"),
                            color = if (have) Dim else Accent,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        },
    )
}
