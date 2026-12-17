package app.nightstand.standby

import app.nightstand.i18n.T

import android.app.AlarmManager
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nightstand.core.ClockFace
import app.nightstand.core.ClockFont
import app.nightstand.core.ClockLook
import app.nightstand.ui.ClockFontChooser
import app.nightstand.ui.ClockLookChooser
import app.nightstand.ui.clockStyle
import app.nightstand.ui.clockTypeFor
import app.nightstand.core.SettingsStore
import app.nightstand.core.StandbySettings
import app.nightstand.data.Cities
import app.nightstand.data.NextAlarm
import app.nightstand.data.WakeAlarm
import app.nightstand.data.City
import app.nightstand.data.Sun
import app.nightstand.data.WeatherRepository
import app.nightstand.ui.AccentColors
import app.nightstand.ui.BurnInBleed
import app.nightstand.ui.Dim
import app.nightstand.ui.FitText
import app.nightstand.ui.FloatPalettes
import app.nightstand.ui.Glyph
import app.nightstand.ui.GlyphType
import app.nightstand.ui.WeatherGlyph
import app.nightstand.ui.accentFor
import app.nightstand.ui.amPm
import app.nightstand.ui.floatPaletteFor
import app.nightstand.ui.formatClock
import app.nightstand.ui.formatClockAmPm
import app.nightstand.ui.formatTemp
import app.nightstand.ui.formatTimeOfDay
import app.nightstand.ui.noRippleClickable
import app.nightstand.ui.pattern
import app.nightstand.ui.rememberNow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// ------------------------------------------------------------------------------------------------
// Clock page: swipe up/down between faces, long-press to pick a colour.
// ------------------------------------------------------------------------------------------------

@Composable
fun ClockPage(settings: StandbySettings, h24: Boolean, night: Boolean) {
    val faces = ClockFace.entries
    val pager = rememberPagerState(initialPage = settings.clockFace.ordinal) { faces.size }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { page ->
            SettingsStore.update { it.copy(clockFace = faces[page]) }
        }
    }
    var editing by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        VerticalPager(
            state = pager,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = !editing,
            key = { faces[it].name },
        ) { page ->
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures(onLongPress = { editing = true }) }
                    // Solar paints the whole screen itself; the others stay inside it.
                    .then(if (faces[page] == ClockFace.SOLAR) Modifier else Modifier.padding(BurnInBleed)),
            ) {
                ClockFaceContent(faces[page], settings, h24, night)
            }
        }
        VerticalDots(
            count = faces.size,
            current = pager.currentPage,
            scrolling = pager.isScrollInProgress,
            modifier = Modifier.align(Alignment.CenterEnd).padding(BurnInBleed).padding(end = 6.dp),
        )
        if (editing) {
            val face = faces[pager.currentPage]
            ColorEditOverlay(face = face, settings = settings, onDone = { editing = false })
        }
    }
}

@Composable
fun ClockFaceContent(face: ClockFace, settings: StandbySettings, h24: Boolean, night: Boolean) {
    val accent = accentFor(settings.colorIndex(face))
    val font = settings.fontFor(face)
    val look = settings.lookFor(face)
    when (face) {
        ClockFace.DIGITAL -> DigitalFace(accent, h24, font, look)
        ClockFace.ANALOG -> AnalogFace(accent, h24, night)
        ClockFace.WORLD -> WorldFace(accent, h24, settings)
        ClockFace.SOLAR -> SolarFace(h24, font)
        ClockFace.FLOAT -> FloatFace(settings.colorIndex(face), h24, animate = !night, font, look)
    }
}

@Composable
fun VerticalDots(count: Int, current: Int, scrolling: Boolean, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(current, scrolling) {
        visible = true
        if (!scrolling) {
            delay(1_600)
            visible = false
        }
    }
    AnimatedVisibility(visible, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            repeat(count) { i ->
                Box(
                    Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (i == current) Color.White else Color.White.copy(alpha = 0.3f)),
                )
            }
        }
    }
}

@Composable
private fun ColorEditOverlay(face: ClockFace, settings: StandbySettings, onDone: () -> Unit) {
    val selected = settings.colorIndex(face)
    val onSelect = { idx: Int -> SettingsStore.update { it.copy(clockColors = it.clockColors + (face to idx)) } }
    val hasFont = face == ClockFace.DIGITAL || face == ClockFace.FLOAT || face == ClockFace.SOLAR
    val hasLook = face == ClockFace.DIGITAL || face == ClockFace.FLOAT
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .noRippleClickable(onDone)
            .padding(BurnInBleed),
    ) {
        Text(
            T("${face.labelEn} clock"),
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp),
        )
        Column(
            Modifier.align(Alignment.BottomCenter).padding(bottom = 18.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (hasFont) {
                val sample = when (face) {
                    ClockFace.FLOAT -> floatPaletteFor(selected).first()
                    ClockFace.SOLAR -> Color.White
                    else -> accentFor(selected)
                }
                ClockFontChooser(
                    selected = settings.fontFor(face),
                    color = sample,
                    modifier = Modifier
                        .clip(RoundedCornerShape(26.dp))
                        .background(Color(0xFF141418))
                        .noRippleClickable { }
                        .padding(10.dp),
                ) { font -> SettingsStore.update { it.copy(clockFonts = it.clockFonts + (face to font)) } }
            }
            EditBar(face, selected, hasLook, settings, onSelect, onDone)
        }
    }
}

@Composable
private fun EditBar(
    face: ClockFace,
    selected: Int,
    hasLook: Boolean,
    settings: StandbySettings,
    onSelect: (Int) -> Unit,
    onDone: () -> Unit,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(36.dp))
            .background(Color(0xFF1C1C21))
            .noRippleClickable { }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasLook) {
            ClockLookChooser(settings.lookFor(face)) { look ->
                SettingsStore.update { it.copy(clockLooks = it.clockLooks + (face to look)) }
            }
            Spacer(Modifier.width(4.dp))
        }
        when (face) {
            ClockFace.SOLAR -> Text(T("The sky follows the sun. Pick a font above."), color = Dim, fontSize = 16.sp)
            ClockFace.FLOAT -> FloatPalettes.forEachIndexed { i, pal ->
                Swatch(Brush.linearGradient(pal), i == selected) { onSelect(i) }
            }
            else -> AccentColors.forEachIndexed { i, c ->
                Swatch(SolidColor(c), i == selected) { onSelect(i) }
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(
            T("Done"),
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.noRippleClickable(onDone).padding(8.dp),
        )
    }
}

@Composable
private fun Swatch(brush: Brush, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(brush)
            .then(if (selected) Modifier.border(3.dp, Color.White, CircleShape) else Modifier)
            .noRippleClickable(onClick),
    )
}

// ------------------------------------------------------------------------------------------------
// Small shared pieces
// ------------------------------------------------------------------------------------------------

/** When the next wake-up alarm rings (calendar reminders left out), or null. */
@Composable
fun rememberNextAlarm(): State<Long?> {
    val alarm = rememberWakeAlarm()
    return remember { androidx.compose.runtime.derivedStateOf { alarm.value?.time } }
}

/** The next wake-up alarm from a clock app; see [NextAlarm]. */
@Composable
fun rememberWakeAlarm(): State<WakeAlarm?> {
    val ctx = LocalContext.current
    return produceState<WakeAlarm?>(null) {
        // Update as soon as an alarm is set or switched off in Google Clock (or any clock app).
        val changed = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, i: android.content.Intent) {
                changed.trySend(Unit)
            }
        }
        val registered = runCatching {
            androidx.core.content.ContextCompat.registerReceiver(
                ctx, receiver, android.content.IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED),
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }.isSuccess
        try {
            while (true) {
                value = NextAlarm.current(ctx)
                kotlinx.coroutines.withTimeoutOrNull(60_000) { changed.receive() }
            }
        } finally {
            if (registered) runCatching { ctx.unregisterReceiver(receiver) }
        }
    }
}

/** Weather + next alarm, shown in a corner of several clocks. */
@Composable
fun Complications(h24: Boolean, color: Color = Dim, modifier: Modifier = Modifier) {
    val weather by WeatherRepository.state.collectAsStateWithLifecycle()
    val alarm by rememberNextAlarm()
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        weather?.let { w ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                WeatherGlyph(w.code, w.isDay, Modifier.size(28.dp))
                Spacer(Modifier.width(6.dp))
                Text(formatTemp(w.temperature), color = color, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            }
        }
        alarm?.let { t ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Glyph(GlyphType.ALARM, Modifier.size(22.dp), color)
                Spacer(Modifier.width(6.dp))
                Text(formatTimeOfDay(t, h24), color = color, fontSize = 22.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

private val ClockDigits = TextStyle(fontFeatureSettings = "tnum", letterSpacing = (-0.02).em)

// ------------------------------------------------------------------------------------------------
// Digital
// ------------------------------------------------------------------------------------------------

@Composable
fun DigitalFace(accent: Color, h24: Boolean, font: ClockFont = ClockFont.CLASSIC, look: ClockLook = ClockLook.SOLID) {
    val now by rememberNow(1_000)
    Column(Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(now.format(pattern("EEE d MMMM")), color = accent, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Complications(h24)
        }
        FitText(
            text = formatClock(now, h24),
            sample = "00:00",
            style = clockStyle(font, look, accent),
            raiseEm = clockTypeFor(font).raiseEm,
            modifier = Modifier.fillMaxWidth().weight(1f),
            heightFactor = 0.8f,
        )
    }
}

// ------------------------------------------------------------------------------------------------
// Analog
// ------------------------------------------------------------------------------------------------

@Composable
fun AnalogDial(
    time: ZonedDateTime,
    modifier: Modifier = Modifier,
    accent: Color,
    showSeconds: Boolean = true,
    showNumerals: Boolean = true,
    face: Color = Color(0xFF0E0E11),
    ink: Color = Color.White,
    minorTicks: Color = Color(0xFF55555C),
) {
    val measurer = rememberTextMeasurer(cacheSize = 16)
    Canvas(modifier.aspectRatio(1f)) {
        val r = size.minDimension / 2f
        val c = center
        drawCircle(face, r, c)
        for (i in 0 until 60) {
            val major = i % 5 == 0
            if (!showNumerals && !major) continue
            val a = Math.toRadians(i * 6.0 - 90.0)
            val dir = Offset(cos(a).toFloat(), sin(a).toFloat())
            val outer = r * 0.93f
            val inner = if (major) r * 0.81f else r * 0.885f
            drawLine(
                if (major) ink else minorTicks, c + dir * inner, c + dir * outer,
                strokeWidth = if (major) r * 0.024f else r * 0.009f, cap = StrokeCap.Round,
            )
        }
        if (showNumerals) {
            val style = TextStyle(color = ink, fontSize = (r * 0.17f).toSp(), fontWeight = FontWeight.Medium)
            for (h in 1..12) {
                val a = Math.toRadians(h * 30.0 - 90.0)
                val pos = c + Offset(cos(a).toFloat(), sin(a).toFloat()) * (r * 0.64f)
                val layout = measurer.measure(h.toString(), style)
                drawText(layout, topLeft = pos - Offset(layout.size.width / 2f, layout.size.height / 2f))
            }
        }
        val sec = time.second.toFloat()
        val minute = time.minute + sec / 60f
        val hour = (time.hour % 12) + minute / 60f
        fun hand(deg: Float, length: Float, width: Float, color: Color, tail: Float = 0f) {
            val a = Math.toRadians(deg - 90.0)
            val dir = Offset(cos(a).toFloat(), sin(a).toFloat())
            drawLine(color, c - dir * tail, c + dir * length, strokeWidth = width, cap = StrokeCap.Round)
        }
        hand(hour * 30f, r * 0.48f, r * 0.065f, ink)
        hand(minute * 6f, r * 0.74f, r * 0.045f, ink)
        drawCircle(ink, r * 0.055f, c)
        if (showSeconds) {
            hand(sec * 6f, r * 0.84f, r * 0.016f, accent, tail = r * 0.16f)
            drawCircle(accent, r * 0.035f, c)
        }
        drawCircle(face, r * 0.015f, c)
    }
}

@Composable
fun AnalogFace(accent: Color, h24: Boolean, night: Boolean) {
    val now by rememberNow(1_000)
    Row(
        Modifier.fillMaxSize().padding(horizontal = 36.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnalogDial(now, Modifier.fillMaxHeight(), accent = accent, showSeconds = !night)
        Spacer(Modifier.width(40.dp))
        Column(Modifier.weight(1f)) {
            Text(
                now.format(pattern("EEEE")).uppercase(),
                color = accent, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
            )
            Text(
                now.dayOfMonth.toString(),
                color = Color.White, fontSize = 120.sp, fontWeight = FontWeight.Light, lineHeight = 124.sp,
            )
            Text(now.format(pattern("MMMM yyyy")), color = Dim, fontSize = 22.sp)
            Spacer(Modifier.height(18.dp))
            Complications(h24)
        }
    }
}

// ------------------------------------------------------------------------------------------------
// World: a live globe with day and night, plus city times.
// ------------------------------------------------------------------------------------------------

@Composable
fun WorldFace(accent: Color, h24: Boolean, settings: StandbySettings) {
    val now by rememberNow(1_000)
    val weather by WeatherRepository.state.collectAsStateWithLifecycle()
    val home = remember(weather) { WeatherRepository.approxLocation() }
    val cities = remember(settings.worldCities) { settings.worldCities.mapNotNull { Cities.byName(it) }.take(4) }

    Row(
        Modifier.fillMaxSize().padding(horizontal = 30.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            Text(
                (weather?.place?.takeIf { it.isNotBlank() }?.let { T(it) } ?: T("Local time")).uppercase(),
                color = accent, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            FitText(
                text = formatClock(now, h24),
                sample = "00:00",
                style = ClockDigits.copy(color = Color.White, fontWeight = FontWeight.Normal),
                modifier = Modifier.fillMaxWidth().height(128.dp),
                alignment = Alignment.CenterStart,
                heightFactor = 0.85f,
            )
            Text(now.format(pattern("EEEE, d MMMM")), color = Dim, fontSize = 18.sp)
            Spacer(Modifier.height(16.dp))
            cities.forEach { city -> CityLine(city, now, h24) }
        }
        Spacer(Modifier.width(20.dp))
        Globe(
            modifier = Modifier.fillMaxHeight(),
            centerLat = home.first.coerceIn(-30.0, 30.0),
            home = home,
            cities = cities,
            accent = accent,
            now = now,
        )
    }
}

@Composable
private fun CityLine(city: City, now: ZonedDateTime, h24: Boolean) {
    val t = now.withZoneSameInstant(ZoneId.of(city.zone))
    val daylight = Sun.elevation(now.toInstant(), city.lat, city.lon) > -6
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(if (daylight) Color(0xFFFFC94D) else Color(0xFF7C83D6)),
        )
        Spacer(Modifier.width(10.dp))
        Text(city.label, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1)
        Text(relativeDayOffset(now, t), color = Dim, fontSize = 14.sp, maxLines = 1)
        Spacer(Modifier.width(12.dp))
        Text(
            formatClockAmPm(t.hour, t.minute, h24),
            color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium, style = ClockDigits,
        )
    }
}

fun relativeDayOffset(local: ZonedDateTime, other: ZonedDateTime): String {
    val diffMin = (other.offset.totalSeconds - local.offset.totalSeconds) / 60
    val day = when {
        other.toLocalDate().isAfter(local.toLocalDate()) -> T("Tomorrow")
        other.toLocalDate().isBefore(local.toLocalDate()) -> T("Yesterday")
        else -> T("Today")
    }
    if (diffMin == 0) return day
    val sign = if (diffMin > 0) "+" else "−"
    val a = abs(diffMin)
    val h = a / 60
    val m = a % 60
    // The units are translated on their own, like the day label, so Chinese reads "9 小时 30 分"
    // instead of a bare "9h 30m". Built in English first, because that is what the pack keys on.
    val offset = "${h}h" + if (m != 0) " ${m}m" else ""
    return "$day, $sign" + T(offset)
}

private const val GLOBE_TICK_S = 6L

/** While the globe is being dragged or springing back it's drawn this small (in pixels), so it keeps up. */
private const val GLOBE_MOVING_PX = 340

/** One drawn frame of the globe and the point it's centred on. */
private class GlobeFrame(val image: ImageBitmap, val lat: Double, val lon: Double)

@Composable
private fun Globe(
    modifier: Modifier,
    centerLat: Double,
    home: Pair<Double, Double>,
    cities: List<City>,
    accent: Color,
    now: ZonedDateTime,
) {
    val ctx = LocalContext.current
    // The globe faces your location and holds still; only day and night move across it, with the
    // real sun. Redrawn every few seconds: the line between them moves 1.5° a minute.
    val tick = now.toEpochSecond() / GLOBE_TICK_S
    val tickState = rememberUpdatedState(tick)
    val homeLon = home.second
    // Drag to spin the whole globe; let go and it springs back to your location.
    // The offset is (degrees of longitude, degrees of latitude) away from home.
    val spin = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var moving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Android 13+: drawn on the GPU at full sharpness on every frame. Older phones (or if that
    // fails) draw it on the CPU below, smaller while it moves.
    var gpuFailed by remember { mutableStateOf(Build.VERSION.SDK_INT < 33) }
    val gpuGlobe by produceState<GlobeShader?>(null) {
        if (Build.VERSION.SDK_INT >= 33) {
            value = withContext(Dispatchers.IO) { GlobeShader.load(ctx) }
            if (value == null) gpuFailed = true
        }
    }
    val borderLines by produceState<BorderLines?>(null) {
        value = withContext(Dispatchers.IO) { EarthData.borders(ctx)?.let { BorderLines(it) } }
    }
    val globePaint = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG) }
    val borderPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeJoin = android.graphics.Paint.Join.ROUND
            strokeCap = android.graphics.Paint.Cap.ROUND
            color = android.graphics.Color.argb(150, 235, 242, 255)
        }
    }
    // CPU fallback: drawn at the globe's real size on screen (capped), so the map stays sharp.
    var sizePx by remember { mutableIntStateOf(0) }
    val renderPx = (sizePx * 0.92f).roundToInt().coerceIn(0, 1100)
    var rendered by remember { mutableStateOf<GlobeFrame?>(null) }
    LaunchedEffect(renderPx, centerLat, homeLon, gpuFailed) {
        if (!gpuFailed || renderPx < 32) return@LaunchedEffect
        // conflate: while one frame is being drawn, only the newest position waits for the next.
        snapshotFlow { Triple(tickState.value, spin.value, moving) }
            .conflate()
            .collect { (t, off, isMoving) ->
                val lat = (centerLat + off.y).coerceIn(-85.0, 85.0)
                val lon = homeLon + off.x
                val px = if (isMoving) minOf(renderPx, GLOBE_MOVING_PX) else renderPx
                val image = withContext(Dispatchers.Default) {
                    renderEarth(ctx, px, lat, lon, Instant.ofEpochSecond(t * GLOBE_TICK_S)).asImageBitmap()
                }
                rendered = GlobeFrame(image, lat, lon)
            }
    }
    val measurer = rememberTextMeasurer(cacheSize = 8)
    Canvas(
        modifier
            .aspectRatio(1f)
            .onSizeChanged { sizePx = minOf(it.width, it.height) }
            .pointerInput(Unit) {
                // Consuming the drag keeps the pages and clock faces from swiping meanwhile.
                detectDragGestures(
                    onDragStart = {
                        moving = true
                        scope.launch { spin.stop() }
                    },
                    onDragEnd = { scope.launch { springBack(spin) { moving = false } } },
                    onDragCancel = { scope.launch { springBack(spin) { moving = false } } },
                ) { change, drag ->
                    change.consume()
                    // Under the finger the surface moves about one radius per 57° of turn.
                    val degPerPx = Math.toDegrees(1.0 / (size.width / 2f * 0.92f)).toFloat()
                    val next = Offset(
                        spin.value.x - drag.x * degPerPx,
                        (spin.value.y + drag.y * degPerPx).coerceIn(-85f - centerLat.toFloat(), 85f - centerLat.toFloat()),
                    )
                    scope.launch { spin.snapTo(next) }
                }
            },
    ) {
        val r = size.minDimension / 2f * 0.92f
        val c = center
        // Soft blue glow of the atmosphere around the planet.
        drawCircle(
            Brush.radialGradient(
                0.80f to Color(0xFF4A8CFF).copy(alpha = 0.22f),
                1f to Color.Transparent,
                center = c, radius = r * 1.12f,
            ),
            radius = r * 1.12f, center = c,
        )
        val gpu = gpuGlobe
        val viewLat: Double
        val centerLon: Double
        if (gpu != null) {
            // Reading the spin here redraws (without recomposing) on every frame of a drag.
            val off = spin.value
            viewLat = (centerLat + off.y).coerceIn(-85.0, 85.0)
            centerLon = homeLon + off.x
            gpu.update(c.x, c.y, r, viewLat, centerLon, now.toInstant())
            // Set afresh each frame so the paint picks up the new uniforms.
            globePaint.shader = null
            globePaint.shader = gpu.shader
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawCircle(c.x, c.y, r + 1f, globePaint)
                borderLines?.let { lines ->
                    borderPaint.strokeWidth = maxOf(1f, r / 260f)
                    canvas.nativeCanvas.drawPath(lines.path(c.x, c.y, r, viewLat, centerLon), borderPaint)
                }
            }
        } else {
            val frame = rendered ?: return@Canvas
            drawImage(
                frame.image,
                dstOffset = IntOffset((c.x - r).roundToInt(), (c.y - r).roundToInt()),
                dstSize = IntSize((2 * r).roundToInt(), (2 * r).roundToInt()),
                filterQuality = FilterQuality.High,
            )
            viewLat = frame.lat
            centerLon = frame.lon
        }
        val phi0 = Math.toRadians(viewLat)
        val lam0 = Math.toRadians(centerLon)
        fun project(lat: Double, lon: Double): Offset? {
            val phi = Math.toRadians(lat)
            val dl = Math.toRadians(lon) - lam0
            val cosC = sin(phi0) * sin(phi) + cos(phi0) * cos(phi) * cos(dl)
            if (cosC < 0.05) return null
            val x = cos(phi) * sin(dl)
            val y = cos(phi0) * sin(phi) - sin(phi0) * cos(phi) * cos(dl)
            return Offset(c.x + (x * r).toFloat(), c.y - (y * r).toFloat())
        }
        val labelStyle = TextStyle(color = Color.White.copy(alpha = 0.85f), fontSize = (r * 0.075f).toSp(), fontWeight = FontWeight.Medium)
        cities.forEach { city ->
            project(city.lat, city.lon)?.let { p ->
                drawCircle(Color.White, r * 0.022f, p)
                val layout = measurer.measure(city.label, labelStyle)
                drawText(layout, topLeft = Offset(p.x + r * 0.04f, p.y - layout.size.height / 2f))
            }
        }
        project(home.first, home.second)?.let { p ->
            drawCircle(accent.copy(alpha = 0.35f), r * 0.07f, p)
            drawCircle(accent, r * 0.035f, p)
            drawCircle(Color.White, r * 0.014f, p)
        }
    }
}

/** Turns the globe back to your location the short way round, then calls [done]. */
private suspend fun springBack(spin: Animatable<Offset, AnimationVector2D>, done: () -> Unit) {
    // After several spins, go back the short way (the view looks the same every 360°).
    val x = spin.value.x
    spin.snapTo(Offset(x - 360f * kotlin.math.round(x / 360f), spin.value.y))
    try {
        spin.animateTo(Offset.Zero, spring(dampingRatio = 0.85f, stiffness = 90f))
    } finally {
        // Also when a new drag interrupts it: that drag sets "moving" again itself.
        if (spin.value == Offset.Zero) done()
    }
}

// ------------------------------------------------------------------------------------------------
// Solar: the sky follows the real sun.
// ------------------------------------------------------------------------------------------------

@Composable
fun SolarFace(h24: Boolean, font: ClockFont = ClockFont.CLASSIC) {
    val realNow by rememberNow(1_000)
    // Debug builds can preview any time of day; normal builds always show the real time.
    val previewMinutes by SolarPreview.minutes.collectAsStateWithLifecycle()
    val now = previewMinutes?.let { m ->
        realNow.withHour((m / 60) % 24).withMinute(m % 60).withSecond(realNow.second)
    } ?: realNow
    val weather by WeatherRepository.state.collectAsStateWithLifecycle()
    val loc = remember(weather) { WeatherRepository.approxLocation() }
    val today = now.toLocalDate()
    // Sunrise and sunset for yesterday, today and tomorrow, so the current day or night can be
    // found from the real moments, not from the calendar date (they differ when the place is far
    // from the phone's time zone, or just after midnight).
    val days = remember(today, loc) {
        (-1L..1L).map { Sun.times(today.plusDays(it), loc.first, loc.second, now.zone) }
    }
    val nowMsOuter = now.toInstant().toEpochMilli()
    val times = remember(days, now.minute) {
        val events = days.flatMap { t ->
            listOfNotNull(t.sunrise?.let { it to true }, t.sunset?.let { it to false })
        }.sortedBy { it.first }
        val lastIdx = events.indexOfLast { it.first.toInstant().toEpochMilli() <= nowMsOuter }
        val last = events.getOrNull(lastIdx)
        val next = events.getOrNull(lastIdx + 1)
        when {
            last == null || next == null -> days[1]
            // Daytime: the arc runs from this sunrise to the coming sunset.
            last.second && !next.second -> Sun.Times(last.first, next.first, alwaysUp = false, alwaysDown = false)
            // Night: show the coming day (next sunrise and the sunset after it).
            !last.second && next.second -> Sun.Times(
                next.first,
                events.getOrNull(lastIdx + 2)?.takeIf { !it.second }?.first ?: days[1].sunset,
                alwaysUp = false, alwaysDown = false,
            )
            else -> days[1]
        }
    }
    val elevation = Sun.elevation(now.toInstant(), loc.first, loc.second)
    val measurer = rememberTextMeasurer(cacheSize = 6)

    // Where the sun is on its path.
    val rise = times.sunrise?.toInstant()?.toEpochMilli()
    val set = times.sunset?.toInstant()?.toEpochMilli()
    val nowMs = now.toInstant().toEpochMilli()
    val (fraction, sunUp) = when {
        times.alwaysUp -> ((now.hour * 60 + now.minute) / 1440f) to true
        times.alwaysDown || rise == null || set == null -> ((now.hour * 60 + now.minute) / 1440f) to false
        nowMs in rise..set -> ((nowMs - rise).toFloat() / (set - rise)) to true
        nowMs > set -> ((nowMs - set).toFloat() / (rise + 86_400_000L - set)) to false
        else -> ((nowMs - (set - 86_400_000L)).toFloat() / (rise - (set - 86_400_000L))) to false
    }
    // The moon follows the sun's path about phase × 24 hours later (new moon with the sun, full moon
    // rising at sunset). Close enough for a picture, and it uses no extra data.
    val moonPhase = Sun.moonPhase(now.toInstant())
    val moonFraction = run {
        val r0 = days[1].sunrise?.toInstant()?.toEpochMilli() ?: return@run null
        val s0 = days[1].sunset?.toInstant()?.toEpochMilli() ?: return@run null
        val dayLen = 86_400_000L
        val lag = (moonPhase * dayLen).toLong()
        val since = Math.floorMod(nowMs - (r0 + lag), dayLen)
        if (moonPhase < 0.04 || moonPhase > 0.96) null // new moon: lost in the sun's glare
        else if (since <= s0 - r0) since.toFloat() / (s0 - r0) else null
    }
    val state = SolarState(
        elevation = elevation,
        sunFraction = fraction,
        sunUp = sunUp,
        moonPhase = moonPhase,
        moonFraction = moonFraction,
        seconds = nowMs / 1000.0,
    )
    // Under the hills: sunrise, sunset and how long the day is (or how long until sunrise).
    val info = when {
        times.alwaysUp -> T("The sun doesn't set today")
        times.alwaysDown -> T("The sun doesn't rise today")
        rise == null || set == null -> ""
        sunUp -> T("${hoursMinutesEn(set - rise)} of daylight")
        nowMs < rise -> T("Sunrise in ${hoursMinutesEn(rise - nowMs)}")
        else -> ""
    }
    val textShadow = Shadow(Color.Black.copy(alpha = 0.28f), Offset(0f, 2f), blurRadius = 16f)
    val songLineLift = LocalSongLineLift.current

    Box(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            // The bottom BurnInBleed is off screen, so lay out against the visible height.
            val h = size.height - BurnInBleed.toPx()
            val horizon = h * 0.74f
            val left = w * 0.07f
            val right = w * 0.93f
            val arcH = h * 0.56f
            drawSolarScene(state, horizon, left, right, arcH, h)

            // Labels on the hills.
            val labelStyle = TextStyle(color = Color.White.copy(alpha = 0.82f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
            val infoStyle = TextStyle(color = Color.White.copy(alpha = 0.55f), fontSize = 14.sp)
            // Up out of the way while the song line shows in the bottom-left corner.
            val baseY = h - 14.dp.toPx() - songLineLift.value.toPx()
            val icon = 20.dp.toPx()
            times.sunrise?.let {
                val layout = measurer.measure(formatTimeOfDay(it, h24), labelStyle)
                val y = baseY - layout.size.height
                drawSunMark(Offset(left, y + layout.size.height / 2f), icon, rising = true)
                drawText(layout, topLeft = Offset(left + icon + 8.dp.toPx(), y))
            }
            times.sunset?.let {
                val layout = measurer.measure(formatTimeOfDay(it, h24), labelStyle)
                val y = baseY - layout.size.height
                val x = right - layout.size.width
                drawText(layout, topLeft = Offset(x, y))
                drawSunMark(Offset(x - 8.dp.toPx() - icon, y + layout.size.height / 2f), icon, rising = false)
            }
            if (info.isNotEmpty()) {
                val layout = measurer.measure(info, infoStyle)
                drawText(layout, topLeft = Offset((w - layout.size.width) / 2f, baseY - layout.size.height))
            }
        }
        Column(Modifier.align(Alignment.TopStart).padding(BurnInBleed).padding(start = 32.dp, top = 16.dp)) {
            Text(
                formatClock(now, h24),
                fontSize = 92.sp, lineHeight = 104.sp, maxLines = 1, softWrap = false,
                style = clockStyle(font, ClockLook.SOLID, Color.White).copy(shadow = textShadow),
                modifier = Modifier.graphicsLayer { translationY = -clockTypeFor(font).raiseEm * 92.sp.toPx() },
            )
            Text(
                now.format(pattern("EEEE, d MMMM")),
                color = Color.White.copy(alpha = 0.88f), fontSize = 20.sp,
                style = TextStyle(shadow = textShadow),
            )
        }
    }
}

/** "12h 30m", always English: used when building a longer key that [T] translates as a whole. */
private fun hoursMinutesEn(ms: Long): String {
    val totalMin = (ms / 60_000).toInt()
    val hh = totalMin / 60
    val mm = totalMin % 60
    return if (hh > 0) "${hh}h ${mm}m" else "${mm}m"
}

private fun hoursMinutes(ms: Long): String = T(hoursMinutesEn(ms))

/** A small half sun on a line, with an arrow up (sunrise) or down (sunset). */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSunMark(leftCenter: Offset, size: Float, rising: Boolean) {
    val c = Color(0xFFFFD27A)
    val stroke = 1.6.dp.toPx()
    val cx = leftCenter.x + size / 2f
    val lineY = leftCenter.y + size * 0.28f
    val r = size * 0.30f
    drawArc(c, 180f, 180f, useCenter = true, topLeft = Offset(cx - r, lineY - r), size = androidx.compose.ui.geometry.Size(2 * r, 2 * r))
    drawLine(c, Offset(leftCenter.x, lineY), Offset(leftCenter.x + size, lineY), stroke)
    // Arrow above the half sun: up for sunrise, down for sunset.
    val top = lineY - r - size * 0.50f
    val bottom = lineY - r - size * 0.10f
    drawLine(c, Offset(cx, top), Offset(cx, bottom), stroke)
    val tip = if (rising) top else bottom
    val dir = if (rising) 1f else -1f
    drawLine(c, Offset(cx - size * 0.16f, tip + dir * size * 0.15f), Offset(cx, tip), stroke)
    drawLine(c, Offset(cx + size * 0.16f, tip + dir * size * 0.15f), Offset(cx, tip), stroke)
}

// ------------------------------------------------------------------------------------------------
// Float: big, colourful, gently bobbing numbers.
// ------------------------------------------------------------------------------------------------

@Composable
fun FloatFace(
    paletteIndex: Int,
    h24: Boolean,
    animate: Boolean,
    font: ClockFont = ClockFont.HEAVY,
    look: ClockLook = ClockLook.SOLID,
) {
    val now by rememberNow(1_000)
    val colors = floatPaletteFor(paletteIndex)
    val text = formatClock(now, h24)
    val transition = rememberInfiniteTransition(label = "float")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(7_000, easing = LinearEasing)),
        label = "phase",
    )
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        val measurer = rememberTextMeasurer(cacheSize = 2)
        val base = clockStyle(font, ClockLook.SOLID, Color.White).copy(letterSpacing = 0.sp)
        val raiseEm = clockTypeFor(font).raiseEm
        val maxW = constraints.maxWidth
        val maxH = constraints.maxHeight
        val fontSize = remember(maxW, maxH, font) {
            // Each character is its own Text (so it can bob on its own), so measure them one by one.
            val probeStyle = base.copy(fontSize = 100.sp)
            val widths = "00:00".map { measurer.measure(it.toString(), probeStyle).size.width }
            val height = measurer.measure("0", probeStyle).size.height
            val s = minOf(maxW / widths.sum().toFloat(), maxH / (height * 0.78f))
            (100f * s * 0.94f).coerceIn(20f, 640f)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            text.forEachIndexed { i, ch ->
                val brush = Brush.verticalGradient(if (i % 2 == 0) colors else colors.reversed())
                Text(
                    ch.toString(),
                    style = clockStyle(font, look, brush = brush, glow = colors.first())
                        .copy(fontSize = fontSize.sp, letterSpacing = 0.sp),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.graphicsLayer {
                        translationY = -raiseEm * fontSize.sp.toPx()
                        if (animate) {
                            translationY += sin(phase + i * 1.1f) * 9.dp.toPx()
                            rotationZ = sin(phase * 0.5f + i) * 2.2f
                        }
                    },
                )
            }
        }
    }
}
