package app.nightstand.standby

import android.app.AlarmManager
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nightstand.core.ClockFace
import app.nightstand.core.SettingsStore
import app.nightstand.core.StandbySettings
import app.nightstand.data.Cities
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
            ColorEditOverlay(
                face = face,
                selected = settings.colorIndex(face),
                onSelect = { idx -> SettingsStore.update { it.copy(clockColors = it.clockColors + (face to idx)) } },
                onDone = { editing = false },
            )
        }
    }
}

@Composable
fun ClockFaceContent(face: ClockFace, settings: StandbySettings, h24: Boolean, night: Boolean) {
    val accent = accentFor(settings.colorIndex(face))
    when (face) {
        ClockFace.DIGITAL -> DigitalFace(accent, h24)
        ClockFace.ANALOG -> AnalogFace(accent, h24, night)
        ClockFace.WORLD -> WorldFace(accent, h24, settings)
        ClockFace.SOLAR -> SolarFace(h24)
        ClockFace.FLOAT -> FloatFace(settings.colorIndex(face), h24, animate = !night)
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
private fun ColorEditOverlay(face: ClockFace, selected: Int, onSelect: (Int) -> Unit, onDone: () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.45f))
            .noRippleClickable(onDone)
            .padding(BurnInBleed),
    ) {
        Text(
            "${face.label} clock",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp),
        )
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 18.dp)
                .clip(RoundedCornerShape(36.dp))
                .background(Color(0xFF1C1C21))
                .noRippleClickable { }
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (face) {
                ClockFace.SOLAR -> Text("Solar follows the sun — nothing to pick.", color = Dim, fontSize = 16.sp)
                ClockFace.FLOAT -> FloatPalettes.forEachIndexed { i, pal ->
                    Swatch(Brush.linearGradient(pal), i == selected) { onSelect(i) }
                }
                else -> AccentColors.forEachIndexed { i, c ->
                    Swatch(SolidColor(c), i == selected) { onSelect(i) }
                }
            }
            Spacer(Modifier.width(6.dp))
            Text(
                "Done",
                color = Color(0xFFFFA24C),
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.noRippleClickable(onDone).padding(8.dp),
            )
        }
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

@Composable
fun rememberNextAlarm(): State<Long?> {
    val ctx = LocalContext.current
    return produceState<Long?>(null) {
        val am = ctx.getSystemService(AlarmManager::class.java)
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
                value = am?.nextAlarmClock?.triggerTime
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
fun DigitalFace(accent: Color, h24: Boolean) {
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
            style = ClockDigits.copy(color = accent, fontWeight = FontWeight.Light),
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
                (weather?.place?.takeIf { it.isNotBlank() } ?: "Local time").uppercase(),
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
            centerLon = home.second,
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
        Text(city.name, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f), maxLines = 1)
        Text(relativeDayOffset(now, t), color = Dim, fontSize = 14.sp, maxLines = 1)
        Spacer(Modifier.width(12.dp))
        Text(
            formatClock(t, h24) + if (h24) "" else " " + amPm(t.hour),
            color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium, style = ClockDigits,
        )
    }
}

fun relativeDayOffset(local: ZonedDateTime, other: ZonedDateTime): String {
    val diffMin = (other.offset.totalSeconds - local.offset.totalSeconds) / 60
    val day = when {
        other.toLocalDate().isAfter(local.toLocalDate()) -> "Tomorrow"
        other.toLocalDate().isBefore(local.toLocalDate()) -> "Yesterday"
        else -> "Today"
    }
    if (diffMin == 0) return day
    val sign = if (diffMin > 0) "+" else "−"
    val a = abs(diffMin)
    val h = a / 60
    val m = a % 60
    return "$day, $sign${h}h" + if (m != 0) " ${m}m" else ""
}

@Composable
private fun Globe(
    modifier: Modifier,
    centerLat: Double,
    centerLon: Double,
    home: Pair<Double, Double>,
    cities: List<City>,
    accent: Color,
    now: ZonedDateTime,
) {
    val minute = now.toEpochSecond() / 60
    val image by produceState<ImageBitmap?>(null, minute, centerLat, centerLon) {
        value = withContext(Dispatchers.Default) {
            renderGlobe(360, centerLat, centerLon, Instant.ofEpochSecond(minute * 60))
        }
    }
    val measurer = rememberTextMeasurer(cacheSize = 8)
    Canvas(modifier.aspectRatio(1f)) {
        val r = size.minDimension / 2f * 0.92f
        val c = center
        drawCircle(
            Brush.radialGradient(listOf(accent.copy(alpha = 0.20f), Color.Transparent), center = c, radius = r * 1.14f),
            radius = r * 1.14f, center = c,
        )
        image?.let {
            drawImage(
                it,
                dstOffset = IntOffset((c.x - r).roundToInt(), (c.y - r).roundToInt()),
                dstSize = IntSize((2 * r).roundToInt(), (2 * r).roundToInt()),
                filterQuality = FilterQuality.High,
            )
        }
        val phi0 = Math.toRadians(centerLat)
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
                val layout = measurer.measure(city.name, labelStyle)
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

/** Draws an orthographic globe lit by the real sun position (with a lat/long grid). */
private fun renderGlobe(n: Int, lat0: Double, lon0: Double, instant: Instant): ImageBitmap {
    val pixels = IntArray(n * n)
    val (sLatD, sLonD) = Sun.subsolarPoint(instant)
    val sLat = Math.toRadians(sLatD)
    val sLon = Math.toRadians(sLonD)
    val sx = cos(sLat) * cos(sLon)
    val sy = cos(sLat) * sin(sLon)
    val sz = sin(sLat)
    val phi0 = Math.toRadians(lat0)
    val lam0 = Math.toRadians(lon0)
    val radius = n / 2.0
    val gridStep = 30.0
    val gridWidth = 0.55

    fun mix(a: Int, b: Int, t: Double): Int = (a + (b - a) * t).roundToInt().coerceIn(0, 255)

    for (j in 0 until n) {
        for (i in 0 until n) {
            val x = (i + 0.5 - radius) / radius
            val y = (radius - (j + 0.5)) / radius
            val rho2 = x * x + y * y
            if (rho2 > 1.0) {
                pixels[j * n + i] = 0
                continue
            }
            val z = sqrt(1.0 - rho2)
            val sinLat = (z * sin(phi0) + y * cos(phi0)).coerceIn(-1.0, 1.0)
            val lat = asin(sinLat)
            val lon = lam0 + atan2(x, z * cos(phi0) - y * sin(phi0))
            val cl = cos(lat)
            val sunDot = cl * cos(lon) * sx + cl * sin(lon) * sy + sinLat * sz
            // 0 = night, 1 = day, with a soft twilight band.
            val t = ((sunDot + 0.12) / 0.24).coerceIn(0.0, 1.0)
            val day = t * t * (3 - 2 * t)
            var r = mix(10, 40, day)
            var g = mix(16, 98, day)
            var b = mix(38, 168, day)
            // Warm glow along the terminator.
            val twilight = (1.0 - abs(sunDot) / 0.12).coerceIn(0.0, 1.0) * 0.55
            r = mix(r, 255, twilight * 0.6)
            g = mix(g, 140, twilight * 0.35)
            // Lat / long grid.
            val latD = Math.toDegrees(lat)
            var lonD = Math.toDegrees(lon) % 360.0
            if (lonD < 0) lonD += 360.0
            val nearLat = abs(latD - Math.round(latD / gridStep) * gridStep) < gridWidth
            val nearLon = abs(lonD - Math.round(lonD / gridStep) * gridStep) < gridWidth / cl.coerceAtLeast(0.25)
            if (nearLat || nearLon) {
                r = mix(r, 255, 0.22)
                g = mix(g, 255, 0.22)
                b = mix(b, 255, 0.22)
            }
            // Limb darkening + soft edge.
            val shade = 0.55 + 0.45 * z
            r = (r * shade).roundToInt()
            g = (g * shade).roundToInt()
            b = (b * shade).roundToInt()
            val edge = ((1.0 - sqrt(rho2)) * radius).coerceIn(0.0, 1.0)
            val a = (edge * 255).roundToInt()
            pixels[j * n + i] = (a shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
    return Bitmap.createBitmap(pixels, n, n, Bitmap.Config.ARGB_8888).asImageBitmap()
}

// ------------------------------------------------------------------------------------------------
// Solar: the sky follows the real sun.
// ------------------------------------------------------------------------------------------------

private val SkyKeys: List<Pair<Double, Pair<Color, Color>>> = listOf(
    -18.0 to (Color(0xFF02040C) to Color(0xFF070B1C)),
    -10.0 to (Color(0xFF070B22) to Color(0xFF1C1640)),
    -4.0 to (Color(0xFF1A1E52) to Color(0xFF6B3A6E)),
    0.0 to (Color(0xFF2B3A82) to Color(0xFFE0775A)),
    6.0 to (Color(0xFF3A63B8) to Color(0xFFF7B27A)),
    15.0 to (Color(0xFF2F6FD6) to Color(0xFF9CCBFF)),
    40.0 to (Color(0xFF1F62D0) to Color(0xFF7EB8FF)),
)

private fun skyColors(elevation: Double): Pair<Color, Color> {
    if (elevation <= SkyKeys.first().first) return SkyKeys.first().second
    if (elevation >= SkyKeys.last().first) return SkyKeys.last().second
    for (k in 0 until SkyKeys.lastIndex) {
        val (e0, c0) = SkyKeys[k]
        val (e1, c1) = SkyKeys[k + 1]
        if (elevation in e0..e1) {
            val f = ((elevation - e0) / (e1 - e0)).toFloat()
            return lerp(c0.first, c1.first, f) to lerp(c0.second, c1.second, f)
        }
    }
    return SkyKeys.last().second
}

private val Stars: List<Triple<Float, Float, Float>> = Random(7).let { rnd ->
    List(70) { Triple(rnd.nextFloat(), rnd.nextFloat() * 0.62f, 0.6f + rnd.nextFloat() * 1.4f) }
}

@Composable
fun SolarFace(h24: Boolean) {
    val now by rememberNow(1_000)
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
    val (top, bottom) = skyColors(elevation)
    val measurer = rememberTextMeasurer(cacheSize = 4)

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(top, bottom))),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            // The bottom BurnInBleed is off screen, so lay out against the visible height.
            val h = size.height - BurnInBleed.toPx()
            val horizon = h * 0.78f
            val left = w * 0.07f
            val right = w * 0.93f
            val arcH = h * 0.58f

            // Stars fade in after dusk.
            val starAlpha = ((-elevation - 4.0) / 10.0).coerceIn(0.0, 1.0).toFloat()
            if (starAlpha > 0f) {
                Stars.forEach { (sx, sy, sr) ->
                    drawCircle(Color.White.copy(alpha = starAlpha * 0.8f), sr.dp.toPx(), Offset(sx * w, sy * h))
                }
            }

            // The sun's daytime path.
            val path = androidx.compose.ui.graphics.Path().apply {
                val steps = 60
                for (k in 0..steps) {
                    val f = k / steps.toFloat()
                    val x = left + (right - left) * f
                    val y = horizon - sin(PI * f).toFloat() * arcH
                    if (k == 0) moveTo(x, y) else lineTo(x, y)
                }
            }
            drawPath(
                path, Color.White.copy(alpha = 0.35f),
                style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 12f))),
            )
            // Ground: a dark band below the horizon.
            drawRect(
                Brush.verticalGradient(
                    listOf(Color(0xFF0E0E14).copy(alpha = 0.72f), Color(0xFF050507).copy(alpha = 0.92f)),
                    startY = horizon, endY = size.height,
                ),
                topLeft = Offset(0f, horizon),
                size = androidx.compose.ui.geometry.Size(w, size.height - horizon),
            )
            drawLine(Color.White.copy(alpha = 0.35f), Offset(0f, horizon), Offset(w, horizon), strokeWidth = 1.dp.toPx())

            // Where is the sun on its path?
            val rise = times.sunrise?.toInstant()?.toEpochMilli()
            val set = times.sunset?.toInstant()?.toEpochMilli()
            val nowMs = now.toInstant().toEpochMilli()
            val (fraction, aboveHorizon) = when {
                times.alwaysUp -> ((now.hour * 60 + now.minute) / 1440f) to true
                times.alwaysDown || rise == null || set == null -> ((now.hour * 60 + now.minute) / 1440f) to false
                nowMs in rise..set -> ((nowMs - rise).toFloat() / (set - rise)) to true
                nowMs > set -> ((nowMs - set).toFloat() / (rise + 86_400_000L - set)) to false
                else -> ((nowMs - (set - 86_400_000L)).toFloat() / (rise - (set - 86_400_000L))) to false
            }
            val f = fraction.coerceIn(0f, 1f)
            val sunX = left + (right - left) * f
            val sunY = if (aboveHorizon) horizon - sin(PI * f).toFloat() * arcH else horizon + sin(PI * f).toFloat() * (h - horizon) * 0.35f
            val sunR = h * 0.055f
            val glowAlpha = if (aboveHorizon) 0.45f else 0.12f
            drawCircle(
                Brush.radialGradient(listOf(Color(0xFFFFE08A).copy(alpha = glowAlpha), Color.Transparent), center = Offset(sunX, sunY), radius = sunR * 4f),
                radius = sunR * 4f, center = Offset(sunX, sunY),
            )
            drawCircle(if (aboveHorizon) Color(0xFFFFE6A3) else Color(0xFFFFB36B).copy(alpha = 0.35f), sunR, Offset(sunX, sunY))

            // Sunrise / sunset labels, low in the ground band so the sun never sits on them.
            val labelStyle = TextStyle(color = Color.White.copy(alpha = 0.75f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
            times.sunrise?.let {
                val layout = measurer.measure("Sunrise " + formatTimeOfDay(it, h24), labelStyle)
                drawText(layout, topLeft = Offset(left, h - 16.dp.toPx() - layout.size.height))
            }
            times.sunset?.let {
                val layout = measurer.measure("Sunset " + formatTimeOfDay(it, h24), labelStyle)
                drawText(layout, topLeft = Offset(right - layout.size.width, h - 16.dp.toPx() - layout.size.height))
            }
        }
        Column(Modifier.align(Alignment.TopStart).padding(BurnInBleed).padding(start = 32.dp, top = 16.dp)) {
            Text(
                formatClock(now, h24),
                color = Color.White, fontSize = 92.sp, fontWeight = FontWeight.Light, style = ClockDigits, lineHeight = 96.sp,
            )
            Text(now.format(pattern("EEEE, d MMMM")), color = Color.White.copy(alpha = 0.85f), fontSize = 20.sp)
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Float: big, colourful, gently bobbing numbers.
// ------------------------------------------------------------------------------------------------

@Composable
fun FloatFace(paletteIndex: Int, h24: Boolean, animate: Boolean) {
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
        val base = TextStyle(fontWeight = FontWeight.Black, fontFeatureSettings = "tnum")
        val maxW = constraints.maxWidth
        val maxH = constraints.maxHeight
        val fontSize = remember(maxW, maxH) {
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
                    style = TextStyle(
                        brush = brush,
                        fontSize = fontSize.sp,
                        fontWeight = FontWeight.Black,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.graphicsLayer {
                        if (animate) {
                            translationY = sin(phase + i * 1.1f) * 9.dp.toPx()
                            rotationZ = sin(phase * 0.5f + i) * 2.2f
                        }
                    },
                )
            }
        }
    }
}
