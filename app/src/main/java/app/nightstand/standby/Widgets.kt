package app.nightstand.standby

import app.nightstand.i18n.T

import android.app.AlarmManager
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nightstand.core.ANY_PLAYER
import app.nightstand.core.APPLE_MUSIC_PACKAGE
import app.nightstand.core.ClockFace
import app.nightstand.core.Perms
import app.nightstand.core.SettingsStore
import app.nightstand.core.StandbyRuntime
import app.nightstand.core.StandbySettings
import app.nightstand.core.WidgetKind
import app.nightstand.data.CalEvent
import app.nightstand.data.CalendarRepository
import app.nightstand.data.Cities
import app.nightstand.data.City
import app.nightstand.data.PhotoRepository
import app.nightstand.ui.Sky
import app.nightstand.data.Sun
import app.nightstand.data.WeatherRepository
import app.nightstand.media.NowPlayingRepository
import app.nightstand.ui.clearOfCamera
import app.nightstand.ui.CardColorHigh
import app.nightstand.ui.Dim
import app.nightstand.ui.Faint
import app.nightstand.ui.Glyph
import app.nightstand.ui.NsSwitch
import app.nightstand.ui.GlyphType
import app.nightstand.ui.StackEditorList
import app.nightstand.ui.WeatherGlyph
import app.nightstand.ui.accentFor
import app.nightstand.ui.amPm
import app.nightstand.ui.formatClock
import app.nightstand.ui.formatClockAmPm
import app.nightstand.ui.formatTemp
import app.nightstand.ui.formatTimeOfDay
import app.nightstand.ui.noRippleClickable
import app.nightstand.ui.pattern
import app.nightstand.ui.rememberNow
import app.nightstand.ui.skyFor
import app.nightstand.ui.weatherLabel
import app.nightstand.data.GoogleApps
import app.nightstand.data.NextAlarm
import app.nightstand.home.DeviceKind
import app.nightstand.home.HomeState
import app.nightstand.home.HomeTile
import app.nightstand.home.SmartHome
import app.nightstand.data.PickedPhotos
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import java.time.format.TextStyle as JavaTextStyle

// ------------------------------------------------------------------------------------------------
// Data the widgets share
// ------------------------------------------------------------------------------------------------

/** Upcoming calendar events. [permitted] is false while calendar access is off. */
data class Agenda(val permitted: Boolean, val loaded: Boolean, val events: List<CalEvent>)

@Composable
private fun rememberAgenda(): State<Agenda> {
    val ctx = LocalContext.current
    return produceState(Agenda(permitted = Perms.calendar(ctx), loaded = false, events = emptyList())) {
        // Reload when Google Calendar syncs a change to the phone, and every 5 minutes anyway.
        val changed = Channel<Unit>(Channel.CONFLATED)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                changed.trySend(Unit)
            }
        }
        var watching = false
        try {
            while (true) {
                val permitted = Perms.calendar(ctx)
                if (permitted && !watching) {
                    watching = runCatching {
                        ctx.contentResolver.registerContentObserver(CalendarContract.CONTENT_URI, true, observer)
                    }.isSuccess
                }
                value = Agenda(permitted, true, if (permitted) CalendarRepository.upcoming(ctx, 8) else emptyList())
                if (withTimeoutOrNull(5 * 60_000L) { changed.receive() } != null) {
                    delay(1_500) // a sync changes many rows; wait for it to settle
                    changed.tryReceive()
                }
            }
        } finally {
            if (watching) runCatching { ctx.contentResolver.unregisterContentObserver(observer) }
        }
    }
}

class WidgetContext(
    val settings: StandbySettings,
    val h24: Boolean,
    val night: Boolean,
    val controller: StandbyController,
    val agenda: Agenda,
)

private enum class StackSide { LEFT, RIGHT }

// ------------------------------------------------------------------------------------------------
// Widgets view: two Smart Stacks side by side
// ------------------------------------------------------------------------------------------------

@Composable
fun WidgetsPage(
    settings: StandbySettings,
    h24: Boolean,
    night: Boolean,
    controller: StandbyController,
    onMusicShowing: (Boolean) -> Unit = {},
) {
    val agenda by rememberAgenda()
    val playing by NowPlayingRepository.state.collectAsStateWithLifecycle()
    val alarm by rememberNextAlarm()
    val now by rememberNow(60_000)
    var editing by remember { mutableStateOf<StackSide?>(null) }
    val isPlaying = playing?.isPlaying == true

    // Tell StandBy whether the music widget is on screen, so it can hide the music bubble.
    var leftShowing by remember { mutableStateOf<WidgetKind?>(null) }
    var rightShowing by remember { mutableStateOf<WidgetKind?>(null) }
    val musicShowing = leftShowing == WidgetKind.MUSIC || rightShowing == WidgetKind.MUSIC
    val report by rememberUpdatedState(onMusicShowing)
    LaunchedEffect(musicShowing) { report(musicShowing) }
    DisposableEffect(Unit) { onDispose { report(false) } }

    // Smart Rotate: the most useful widget right now, most important first.
    val priorities = remember(isPlaying, agenda, alarm, now) {
        val nowMs = System.currentTimeMillis()
        buildList {
            if (isPlaying) add(WidgetKind.MUSIC)
            val next = agenda.events.firstOrNull { !it.allDay && it.end > nowMs }
            if (next != null && next.begin - nowMs < 60 * 60_000L) {
                add(WidgetKind.UP_NEXT)
                add(WidgetKind.CALENDAR)
            }
            val hour = now.hour
            if (alarm != null && (hour >= 21 || hour < 5)) add(WidgetKind.ALARM)
            if (hour in 5..9) add(WidgetKind.WEATHER)
        }
    }
    val wc = WidgetContext(settings, h24, night, controller, agenda)

    // Keep the stacks clear of the selfie camera, which sits at the middle of one side edge.
    val side = clearOfCamera(18.dp, app.nightstand.ui.rememberSideCutout())
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = side, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SmartStack(
                widgets = settings.leftStack,
                focus = priorities.firstOrNull { it in settings.leftStack },
                wc = wc,
                onEdit = { editing = StackSide.LEFT },
                onShowing = { leftShowing = it },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            SmartStack(
                widgets = settings.rightStack,
                focus = priorities.firstOrNull { it in settings.rightStack },
                wc = wc,
                onEdit = { editing = StackSide.RIGHT },
                onShowing = { rightShowing = it },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }
        editing?.let { side -> StackEditorOverlay(side, settings, controller) { editing = null } }
    }
}

@Composable
private fun SmartStack(
    widgets: List<WidgetKind>,
    focus: WidgetKind?,
    wc: WidgetContext,
    onEdit: () -> Unit,
    onShowing: (WidgetKind?) -> Unit,
    modifier: Modifier,
) {
    // Pure black, with no grey card behind the widget: those pixels stay off on the OLED screen.
    Box(modifier.clip(RoundedCornerShape(32.dp)).background(Color.Black)) {
        if (widgets.isEmpty()) {
            LaunchedEffect(Unit) { onShowing(null) }
            CenterMessage(
                icon = { Glyph(GlyphType.CALENDAR, Modifier.size(44.dp), Faint) },
                title = T("Empty stack"),
                body = T("Tap to add widgets."),
                onClick = onEdit,
            )
        } else {
            val pager = rememberPagerState { widgets.size }
            LaunchedEffect(focus, wc.settings.smartRotate) {
                if (!wc.settings.smartRotate || focus == null) return@LaunchedEffect
                val i = widgets.indexOf(focus)
                if (i >= 0 && i != pager.currentPage) pager.animateScrollToPage(i)
            }
            val showing = widgets.getOrNull(pager.currentPage)
            LaunchedEffect(showing) { onShowing(showing) }
            VerticalPager(
                state = pager,
                modifier = Modifier.fillMaxSize(),
                key = { widgets.getOrNull(it)?.name ?: it },
            ) { page ->
                Box(
                    Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) { detectTapGestures(onLongPress = { onEdit() }) },
                ) {
                    widgets.getOrNull(page)?.let { WidgetContent(it, wc) }
                }
            }
            VerticalDots(
                count = widgets.size,
                current = pager.currentPage,
                scrolling = pager.isScrollInProgress,
                modifier = Modifier.align(Alignment.CenterEnd).padding(end = 8.dp),
            )
        }
    }
}

@Composable
private fun WidgetContent(kind: WidgetKind, wc: WidgetContext) {
    when (kind) {
        WidgetKind.CLOCK -> ClockWidget(wc)
        WidgetKind.MUSIC -> MusicWidget(wc)
        WidgetKind.CALENDAR -> CalendarWidget(wc)
        WidgetKind.UP_NEXT -> UpNextWidget(wc)
        WidgetKind.WEATHER -> WeatherWidget(wc)
        WidgetKind.PHOTO -> PhotoWidget(wc)
        WidgetKind.BATTERY -> BatteryWidget(wc)
        WidgetKind.ALARM -> AlarmWidget(wc)
        WidgetKind.WORLD_CLOCK -> WorldClockWidget(wc)
        WidgetKind.DATE -> DateWidget(wc)
        WidgetKind.HOME -> HomeWidget(wc)
    }
}

// ------------------------------------------------------------------------------------------------
// Shared helpers
// ------------------------------------------------------------------------------------------------

@Composable
internal fun CenterMessage(
    icon: @Composable () -> Unit,
    title: String,
    body: String,
    onClick: (() -> Unit)? = null,
) {
    Column(
        Modifier
            .fillMaxSize()
            .then(if (onClick != null) Modifier.noRippleClickable(onClick) else Modifier)
            .padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        icon()
        Spacer(Modifier.height(14.dp))
        Text(title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(body, color = Dim, fontSize = 16.sp, textAlign = TextAlign.Center)
    }
}

/** The photos you picked for StandBy, reloaded when you add or clear some. */
@Composable
internal fun rememberPhotoUris(): State<List<Uri>?> {
    val ctx = LocalContext.current
    val picked by PickedPhotos.count.collectAsStateWithLifecycle()
    return produceState<List<Uri>?>(null, picked) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { PickedPhotos.uris(ctx).shuffled() }
    }
}

@Composable
internal fun rememberPhoto(uri: Uri?, maxDim: Int): State<ImageBitmap?> {
    val ctx = LocalContext.current
    return produceState<ImageBitmap?>(null, uri, maxDim) {
        if (uri != null) PhotoRepository.load(ctx, uri, maxDim)?.let { value = it.asImageBitmap() }
    }
}

/** "30 min", "2 hr", "1 hr 5 min" — English, so callers can translate a longer key as one string. */
internal fun durationTextEn(ms: Long): String {
    val totalMin = ((ms + 59_999) / 60_000).coerceAtLeast(0)
    val h = totalMin / 60
    val m = totalMin % 60
    return when {
        h == 0L -> "$m min"
        m == 0L -> "$h hr"
        else -> "$h hr $m min"
    }
}

internal fun durationText(ms: Long): String = T(durationTextEn(ms))

private fun dayLabelEn(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    today.minusDays(1) -> "Yesterday"
    else -> date.format(pattern("EEEE"))
}

private fun dayLabel(date: LocalDate, today: LocalDate): String = T(dayLabelEn(date, today))

private fun appLabel(ctx: Context, pkg: String): String = try {
    val pm = ctx.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
} catch (_: Exception) {
    when (pkg) {
        APPLE_MUSIC_PACKAGE -> T("Apple Music")
        app.nightstand.core.SPOTIFY_PACKAGE -> T("Spotify")
        else -> T("your music app")
    }
}

private val Red = Color(0xFFFF5A4E)
private val Orange = Color(0xFFFFA24C)

// ------------------------------------------------------------------------------------------------
// Clock
// ------------------------------------------------------------------------------------------------

@Composable
private fun ClockWidget(wc: WidgetContext) {
    val now by rememberNow(1_000)
    val accent = accentFor(wc.settings.colorIndex(ClockFace.ANALOG))
    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
        AnalogDial(now, Modifier.fillMaxHeight(), accent = accent, showSeconds = !wc.night)
    }
}

// ------------------------------------------------------------------------------------------------
// Music
// ------------------------------------------------------------------------------------------------

@Composable
private fun MusicWidget(wc: WidgetContext) {
    val ctx = LocalContext.current
    val state by NowPlayingRepository.state.collectAsStateWithLifecycle()
    val available by NowPlayingRepository.available.collectAsStateWithLifecycle()
    val np = state
    if (np == null) {
        // The chosen music app; with "Any app", whichever of Apple Music or Spotify is installed.
        val pkg = remember(wc.settings.preferredPlayer) {
            wc.settings.preferredPlayer.takeIf { it != ANY_PLAYER }
                ?: listOf(APPLE_MUSIC_PACKAGE, app.nightstand.core.SPOTIFY_PACKAGE)
                    .firstOrNull { ctx.packageManager.getLaunchIntentForPackage(it) != null }
                ?: APPLE_MUSIC_PACKAGE
        }
        val name = remember(pkg) { appLabel(ctx, pkg) }
        CenterMessage(
            icon = { Glyph(GlyphType.NOTE, Modifier.size(54.dp), Color(0xFFFF5A6E)) },
            title = if (available) T("Nothing playing") else T("Music needs access"),
            body = if (available) T("Tap to open $name.") else T("Turn on notification access in Nightstand."),
            onClick = {
                if (available) wc.controller.openPendingIntent(null, pkg) else wc.controller.openSettings()
            },
        )
        return
    }
    // The cover fills the whole card; a soft dark fade at the bottom carries the song and controls.
    val shadow = androidx.compose.ui.graphics.Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), 12f)
    val base = np.colors?.dark ?: CardColorHigh
    Box(
        Modifier
            .fillMaxSize()
            .background(base)
            .noRippleClickable { wc.controller.nowPlayingOpen.value = true },
    ) {
        AlbumArt(
            np.art,
            Modifier
                .fillMaxSize()
                // Dimmed at night, so the bright cover doesn't light up the room.
                .dimmedTo(if (wc.night) 0.3f else 1f),
            corner = 0.dp,
        )
        // Fade to black behind the text and buttons, tinted with the cover's own colour.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.28f),
                        0.22f to Color.Transparent,
                        0.42f to Color.Transparent,
                        0.72f to base.copy(alpha = 0.55f).compositeOver(Color.Black.copy(alpha = 0.35f)),
                        1f to Color.Black.copy(alpha = 0.92f),
                    ),
                ),
        )
        Equalizer(
            np.isPlaying, Color.White.copy(alpha = 0.92f),
            Modifier.align(Alignment.TopEnd).padding(top = 22.dp, end = 22.dp).size(width = 22.dp, height = 18.dp),
        )
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 14.dp),
        ) {
            Text(
                np.title.ifBlank { T("Not playing") },
                color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = androidx.compose.ui.text.TextStyle(shadow = shadow),
            )
            if (np.artist.isNotBlank()) {
                Text(
                    np.artist, color = Color.White.copy(alpha = 0.78f), fontSize = 15.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = androidx.compose.ui.text.TextStyle(shadow = shadow),
                )
            }
            Spacer(Modifier.height(10.dp))
            SongProgress(np)
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TransportButton(GlyphType.PREVIOUS, 26.dp) { NowPlayingRepository.previous() }
                // Play / pause in a frosted circle.
                Box(
                    Modifier.size(58.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    TransportButton(if (np.isPlaying) GlyphType.PAUSE else GlyphType.PLAY, 30.dp) { NowPlayingRepository.playPause() }
                }
                TransportButton(GlyphType.NEXT, 26.dp) { NowPlayingRepository.next() }
            }
        }
    }
}

/** A thin line showing how far into the song it is. */
@Composable
private fun SongProgress(np: app.nightstand.media.NowPlaying) {
    val duration = np.durationMs
    if (duration <= 0) return
    val tick by produceState(android.os.SystemClock.elapsedRealtime(), np.isPlaying) {
        while (true) {
            value = android.os.SystemClock.elapsedRealtime()
            delay(if (np.isPlaying) 1_000L else 5_000L)
        }
    }
    val fraction = (np.positionAt(tick).toFloat() / duration).coerceIn(0f, 1f)
    Box(Modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f))) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(CircleShape).background(Color.White.copy(alpha = 0.9f)))
    }
}

private fun Modifier.dimmedTo(a: Float): Modifier =
    if (a >= 1f) this else this.then(Modifier.graphicsLayer { alpha = a })

// ------------------------------------------------------------------------------------------------
// Calendar (month) and Up Next
// ------------------------------------------------------------------------------------------------

@Composable
private fun CalendarWidget(wc: WidgetContext) {
    val now by rememberNow(60_000)
    val today = now.toLocalDate()
    val nowMs = now.toInstant().toEpochMilli()
    val ctx = LocalContext.current
    val next = wc.agenda.events.firstOrNull {
        it.end > nowMs && Instant.ofEpochMilli(it.begin).atZone(now.zone).toLocalDate() == today
    }
    Row(
        Modifier
            .fillMaxSize()
            // Tap: today's next event in Google Calendar, or today's page.
            .noRippleClickable {
                when {
                    !wc.agenda.permitted -> wc.controller.openSettings()
                    next != null -> wc.controller.openFirst(GoogleApps.calendarEvent(ctx, next))
                    else -> wc.controller.openFirst(GoogleApps.calendarDay(ctx))
                }
            }
            .padding(24.dp),
    ) {
        Column(Modifier.weight(0.42f).fillMaxHeight()) {
            Text(
                today.format(pattern("EEEE")).uppercase(),
                color = Red, fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, maxLines = 1,
            )
            Text(today.dayOfMonth.toString(), color = Color.White, fontSize = 92.sp, fontWeight = FontWeight.Light, lineHeight = 96.sp)
            Spacer(Modifier.weight(1f))
            when {
                !wc.agenda.permitted -> Text(T("Calendar access is off"), color = Dim, fontSize = 15.sp)
                next != null -> {
                    Text(
                        next.title.ifBlank { T("(No title)") }, color = Color.White, fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Text(eventWhen(next, nowMs, wc.h24), color = Dim, fontSize = 14.sp, maxLines = 1)
                }
                wc.agenda.loaded -> Text(T("No more events today"), color = Dim, fontSize = 15.sp)
            }
        }
        Spacer(Modifier.width(18.dp))
        MonthGrid(today, Red, Modifier.weight(0.58f).fillMaxHeight())
    }
}

@Composable
private fun MonthGrid(today: LocalDate, accent: Color, modifier: Modifier) {
    val locale = Locale.getDefault()
    val firstDow = WeekFields.of(locale).firstDayOfWeek
    val first = today.withDayOfMonth(1)
    val lead = (first.dayOfWeek.value - firstDow.value + 7) % 7
    val days = today.lengthOfMonth()
    val rows = (lead + days + 6) / 7
    Column(modifier) {
        Text(today.format(pattern("MMMM")).uppercase(), color = accent, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Row {
            for (i in 0 until 7) {
                Text(
                    firstDow.plus(i.toLong()).getDisplayName(JavaTextStyle.NARROW, locale),
                    color = Dim, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
            }
        }
        for (r in 0 until rows) {
            Row(Modifier.weight(1f).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                for (c in 0 until 7) {
                    val day = r * 7 + c - lead + 1
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        if (day in 1..days) {
                            val isToday = day == today.dayOfMonth
                            if (isToday) Box(Modifier.size(28.dp).clip(CircleShape).background(accent))
                            Text(
                                day.toString(),
                                color = if (isToday) Color.White else Color(0xFFDADADF),
                                fontSize = 14.sp,
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun eventWhen(e: CalEvent, nowMs: Long, h24: Boolean): String {
    val zone = ZoneId.systemDefault()
    val start = Instant.ofEpochMilli(e.begin).atZone(zone)
    val end = Instant.ofEpochMilli(e.end).atZone(zone)
    val today = LocalDate.now(zone)
    val day = if (start.toLocalDate() == today) null else dayLabel(start.toLocalDate(), today)
    if (e.allDay) return listOfNotNull(day ?: T("Today"), T("All day")).joinToString(" · ")
    val range = T("${formatTimeOfDay(start, h24)} – ${formatTimeOfDay(end, h24)}")
    val rel = when {
        e.begin <= nowMs -> T("Now")
        e.begin - nowMs < 60 * 60_000L -> T("in ${(e.begin - nowMs + 59_999) / 60_000} min")
        else -> null
    }
    return listOfNotNull(day, range, rel).joinToString(" · ")
}

@Composable
private fun UpNextWidget(wc: WidgetContext) {
    val now by rememberNow(60_000)
    val nowMs = now.toInstant().toEpochMilli()
    val ctx = LocalContext.current
    Column(
        Modifier
            .fillMaxSize()
            .noRippleClickable { if (wc.agenda.permitted) wc.controller.openFirst(GoogleApps.calendarDay(ctx)) }
            .padding(24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(GlyphType.CALENDAR, Modifier.size(22.dp), Red)
            Spacer(Modifier.width(8.dp))
            Text(T("UP NEXT"), color = Red, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }
        Spacer(Modifier.height(16.dp))
        when {
            !wc.agenda.permitted -> {
                Text(T("Calendar is off"), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    T("Allow calendar access in Nightstand to see your events here."),
                    color = Dim, fontSize = 16.sp,
                    modifier = Modifier.noRippleClickable { wc.controller.openSettings() },
                )
            }
            else -> {
                val upcoming = wc.agenda.events.filter { it.end > nowMs }.take(3)
                if (upcoming.isEmpty()) {
                    if (wc.agenda.loaded) {
                        Column(
                            Modifier.fillMaxWidth().weight(1f).padding(bottom = 24.dp),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Glyph(GlyphType.CHECK, Modifier.size(44.dp), Color(0xFF4ADE80))
                            Spacer(Modifier.height(14.dp))
                            Text(T("No upcoming events"), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(T("The next three days are clear."), color = Dim, fontSize = 16.sp)
                        }
                    }
                } else {
                    upcoming.forEachIndexed { i, e ->
                        // Tap an event to open it in Google Calendar.
                        EventRow(
                            e, nowMs, wc.h24, large = i == 0,
                            modifier = Modifier.noRippleClickable { wc.controller.openFirst(GoogleApps.calendarEvent(ctx, e)) },
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun EventRow(e: CalEvent, nowMs: Long, h24: Boolean, large: Boolean, modifier: Modifier = Modifier) {
    val color = if (e.color != 0) Color(e.color).copy(alpha = 1f) else Red
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Box(Modifier.width(5.dp).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                e.title.ifBlank { T("(No title)") },
                color = Color.White,
                fontSize = if (large) 24.sp else 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = if (large) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                lineHeight = if (large) 28.sp else 22.sp,
            )
            Text(eventWhen(e, nowMs, h24), color = Dim, fontSize = if (large) 16.sp else 14.sp, maxLines = 1)
            if (large && !e.location.isNullOrBlank()) {
                Text(e.location, color = Dim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Weather
// ------------------------------------------------------------------------------------------------

private fun weatherBackground(sky: Sky, isDay: Boolean): List<Color> = when {
    !isDay -> when (sky) {
        Sky.CLEAR, Sky.PARTLY -> listOf(Color(0xFF0B1430), Color(0xFF1E2C58))
        else -> listOf(Color(0xFF15181F), Color(0xFF2B3140))
    }
    sky == Sky.CLEAR || sky == Sky.PARTLY -> listOf(Color(0xFF2A6CD0), Color(0xFF5DA3EC))
    sky == Sky.SNOW -> listOf(Color(0xFF6A84A8), Color(0xFFA8BBD6))
    sky == Sky.CLOUDY || sky == Sky.FOG -> listOf(Color(0xFF55657B), Color(0xFF8796AB))
    else -> listOf(Color(0xFF39465A), Color(0xFF627187))
}

private fun hourLabel(hour: Int, h24: Boolean): String =
    if (h24) String.format(Locale.US, "%02d", hour)
    else "${if (hour % 12 == 0) 12 else hour % 12}${if (hour < 12) "AM" else "PM"}"

@Composable
private fun WeatherWidget(wc: WidgetContext) {
    val weather by WeatherRepository.state.collectAsStateWithLifecycle()
    val w = weather
    if (w == null) {
        CenterMessage(
            icon = { WeatherGlyph(2, true, Modifier.size(64.dp)) },
            title = T("Weather"),
            body = T("Turn on location, or pick a city, in Nightstand settings."),
            onClick = { wc.controller.openSettings() },
        )
        return
    }
    val official by app.nightstand.data.AlertRepository.alert.collectAsStateWithLifecycle()
    // Official warnings first; otherwise one worked out from the forecast (storms, heavy rain, heat).
    val alert = (official.takeIf { wc.settings.disasterAlerts }) ?: remember(w) { app.nightstand.data.AlertRepository.fromForecast(w) }
    val scene = sceneFor(w.code, w.isDay, alert)
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(weatherBackground(skyFor(w.code), w.isDay)))) {
        // Still at night, so nothing moves while you sleep (and the panel can idle).
        WeatherScene(scene, w.isDay, animate = !wc.night, modifier = Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().padding(24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    T(w.place.ifBlank { "Weather" }), color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                )
                if (wc.settings.weatherUseDeviceLocation) {
                    Spacer(Modifier.width(6.dp))
                    Glyph(GlyphType.LOCATION, Modifier.size(15.dp), Color.White)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatTemp(w.temperature), color = Color.White, fontSize = 72.sp, fontWeight = FontWeight.Light, lineHeight = 76.sp)
                Spacer(Modifier.weight(1f))
                WeatherGlyph(w.code, w.isDay, Modifier.size(68.dp))
            }
            Text(weatherLabel(w.code, w.isDay), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            Text(
                T("H:${formatTemp(w.high)}  L:${formatTemp(w.low)}"),
                color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp,
            )
            if (alert != null) {
                Spacer(Modifier.height(12.dp))
                AlertBlock(alert)
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                HourCell(T("Now"), w.code, w.isDay, w.temperature)
                w.hourly.take(5).forEach { h -> HourCell(hourLabel(h.hour, wc.h24), h.code, h.isDay, h.temp) }
            }
        }
    }
}

/** A warning on the Weather card: what it is, how far or how strong, and who says so. */
@Composable
private fun AlertBlock(a: app.nightstand.data.WeatherAlert) {
    val tint = if (a.severe) Color(0xFFFF453A) else Color(0xFFFFB020)
    Column(
        Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color.Black.copy(alpha = 0.42f))
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(GlyphType.WARNING, Modifier.size(20.dp), tint)
            Spacer(Modifier.width(8.dp))
            Text(a.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(a.detail, color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)
        Text(
            if (a.source == "Forecast") "From the forecast" else "Alert from ${a.source}",
            color = tint, fontSize = 12.sp, fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
private fun HourCell(label: String, code: Int, isDay: Boolean, temp: Double) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp, maxLines = 1)
        WeatherGlyph(code, isDay, Modifier.padding(vertical = 3.dp).size(30.dp))
        Text(formatTemp(temp), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

// ------------------------------------------------------------------------------------------------
// Photo
// ------------------------------------------------------------------------------------------------

@Composable
private fun PhotoWidget(wc: WidgetContext) {
    val ctx = LocalContext.current
    val uris by rememberPhotoUris()
    val list = uris
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(index, list, wc.settings.photoIntervalSec) {
        if (list.isNullOrEmpty()) return@LaunchedEffect
        delay(wc.settings.photoIntervalSec.coerceAtLeast(5) * 1_000L)
        index++
    }
    val uri = list?.takeIf { it.isNotEmpty() }?.let { it[index.mod(it.size)] }
    val photo by rememberPhoto(uri, 900)
    if (list != null && list.isEmpty()) {
        CenterMessage(
            icon = { Glyph(GlyphType.PHOTO, Modifier.size(52.dp), Faint) },
            title = T("No photos"),
            body = T("Choose the photos to show in Nightstand settings."),
            onClick = { wc.controller.openSettings() },
        )
        return
    }
    Crossfade(targetState = photo, animationSpec = tween(900), label = "photoWidget") { bmp ->
        if (bmp != null) {
            Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        } else {
            Box(Modifier.fillMaxSize())
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Home: your smart devices, through Google Home and the voice assistant
// ------------------------------------------------------------------------------------------------

private val HomeBlue = Color(0xFF7AB0FF)

@Composable
private fun HomeWidget(wc: WidgetContext) {
    val home by SmartHome.state.collectAsStateWithLifecycle()
    val connected = home as? HomeState.Connected
    val tiles = remember(connected, wc.settings.homeDevices) {
        connected?.let { SmartHome.pick(it.devices, wc.settings.homeDevices) }.orEmpty()
    }
    if (tiles.isNotEmpty()) HomeSwitches(wc, tiles) else HomeLaunchers(wc, home is HomeState.NotConnected)
}

/** Your devices as switches: tap to turn on or off. */
@Composable
private fun HomeSwitches(wc: WidgetContext, tiles: List<HomeTile>) {
    var voiceMissing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(start = 18.dp, end = 22.dp, top = 18.dp, bottom = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(GlyphType.HOME, Modifier.size(22.dp), HomeBlue)
            Spacer(Modifier.width(8.dp))
            Text(T("HOME"), color = HomeBlue, fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.weight(1f))
            if (voiceMissing) Text(T("No assistant"), color = Dim, fontSize = 13.sp, modifier = Modifier.padding(end = 8.dp))
            // Hey Google, for everything that isn't a switch.
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .noRippleClickable { voiceMissing = !wc.controller.startVoiceAssistant() }
                    .padding(10.dp),
            ) { Glyph(GlyphType.MIC, Modifier.fillMaxSize(), Color(0xFF2B3D66)) }
        }
        Spacer(Modifier.height(12.dp))
        val cells: List<HomeTile?> = tiles.take(5) + listOf(null) // last cell: all devices
        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            cells.chunked(3).forEach { row ->
                Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { t ->
                        val m = Modifier.weight(1f).fillMaxHeight()
                        if (t != null) DeviceSwitch(wc, t, m) else AllDevicesTile(wc, m)
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            if (cells.size <= 3) Spacer(Modifier.weight(1f))
        }
    }
}

private fun deviceLook(kind: DeviceKind): Pair<GlyphType, Color> = when (kind) {
    DeviceKind.LIGHT -> GlyphType.BULB to Color(0xFFFFC94D)
    DeviceKind.PLUG -> GlyphType.PLUG to Color(0xFF4ADE80)
    DeviceKind.FAN -> GlyphType.FAN to Color(0xFF5EEAD4)
    DeviceKind.AIR -> GlyphType.THERMOSTAT to Color(0xFFFF9F6B)
    DeviceKind.TV -> GlyphType.TV to HomeBlue
    DeviceKind.SPEAKER -> GlyphType.SPEAKER to HomeBlue
    DeviceKind.OTHER -> GlyphType.POWER to Color(0xFFB79CFF)
}

@Composable
private fun DeviceSwitch(wc: WidgetContext, t: HomeTile, modifier: Modifier) {
    val (glyph, tint) = deviceLook(t.kind)
    val on = t.on == true && t.online
    val bg by androidx.compose.animation.animateColorAsState(if (on) Color(0xFFF2F2F5) else Color(0xFF26262C), tween(250), label = "tileBg")
    Column(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(bg)
            .noRippleClickable { if (t.online) wc.controller.toggleHome(t, wc.settings.homeSwitchesLocked) }
            .padding(12.dp),
    ) {
        Box(
            Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(if (on) tint else Color.White.copy(alpha = 0.10f))
                .padding(9.dp),
        ) { Glyph(glyph, Modifier.fillMaxSize(), if (on) Color(0xFF1C1C1E) else Color.White.copy(alpha = if (t.online) 0.85f else 0.35f)) }
        Spacer(Modifier.weight(1f))
        Text(
            t.name, color = if (on) Color(0xFF1C1C1E) else Color.White.copy(alpha = if (t.online) 1f else 0.5f),
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp,
        )
        Text(
            when {
                !t.online -> T("Offline")
                t.on == null -> "—"
                on -> T("On")
                else -> T("Off")
            },
            color = if (on) Color(0xFF55555C) else Dim, fontSize = 13.sp, maxLines = 1,
        )
    }
}

@Composable
private fun AllDevicesTile(wc: WidgetContext, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xFF1C2333))
            .noRippleClickable { wc.controller.openGoogleHome() }
            .padding(12.dp),
    ) {
        Box(Modifier.size(38.dp).clip(CircleShape).background(HomeBlue.copy(alpha = 0.18f)).padding(9.dp)) {
            Glyph(GlyphType.HOME, Modifier.fillMaxSize(), HomeBlue)
        }
        Spacer(Modifier.weight(1f))
        Text(T("All devices"), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
        Text(T("Google Home"), color = Dim, fontSize = 13.sp, maxLines = 1)
    }
}

/** Before Google Home is connected: open Google Home, or ask Google by voice. */
@Composable
private fun HomeLaunchers(wc: WidgetContext, canConnect: Boolean) {
    val hasApp = remember { wc.controller.hasGoogleHome() }
    var voiceMissing by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(GlyphType.HOME, Modifier.size(22.dp), HomeBlue)
            Spacer(Modifier.width(8.dp))
            Text(T("HOME"), color = HomeBlue, fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            if (canConnect) {
                Spacer(Modifier.weight(1f))
                Text(
                    T("Add switches"),
                    color = HomeBlue, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(HomeBlue.copy(alpha = 0.15f))
                        .noRippleClickable { wc.controller.openSettings() }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            // Devices: opens Google Home, where every light, plug and speaker is one tap away.
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF232329))
                    .noRippleClickable { wc.controller.openGoogleHome() }
                    .padding(18.dp),
            ) {
                val devices = listOf(
                    GlyphType.BULB to Color(0xFFFFC94D),
                    GlyphType.PLUG to Color(0xFF4ADE80),
                    GlyphType.THERMOSTAT to Color(0xFFFF9F6B),
                    GlyphType.SPEAKER to HomeBlue,
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    devices.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { (glyph, tint) ->
                                Box(
                                    Modifier.size(46.dp).clip(CircleShape).background(tint.copy(alpha = 0.16f)).padding(11.dp),
                                ) { Glyph(glyph, Modifier.fillMaxSize(), tint) }
                            }
                        }
                    }
                }
                Spacer(Modifier.weight(1f))
                Text(T("Devices"), color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (hasApp) T("Open Google Home") else T("Get Google Home"),
                    color = Dim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            // Voice: "Hey Google, turn off the bedroom light."
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF2B3D66), Color(0xFF1C2333))))
                    .noRippleClickable { voiceMissing = !wc.controller.startVoiceAssistant() }
                    .padding(18.dp),
            ) {
                Box(Modifier.size(56.dp).clip(CircleShape).background(Color.White).padding(14.dp)) {
                    Glyph(GlyphType.MIC, Modifier.fillMaxSize(), Color(0xFF2B3D66))
                }
                Spacer(Modifier.weight(1f))
                Text(T("Hey Google"), color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    if (voiceMissing) T("No voice assistant found") else T("“Turn off the lights”"),
                    color = Color.White.copy(alpha = 0.65f), fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Battery
// ------------------------------------------------------------------------------------------------

@Composable
private fun BatteryWidget(wc: WidgetContext) {
    val ctx = LocalContext.current
    val b by StandbyRuntime.battery.collectAsStateWithLifecycle()
    val green = Color(0xFF4ADE80)
    val color = when {
        b.plugged -> green
        b.percent in 0..20 -> Red
        else -> Color.White
    }
    // When it'll be full (refreshed as the level changes, and every few minutes).
    val fullAt by produceState(0L, b) {
        while (true) {
            value = app.nightstand.core.ChargeEstimate.fullAt(ctx, b)
            kotlinx.coroutines.delay(5 * 60_000L)
        }
    }
    val status = when {
        b.plugged && b.full -> T("Fully charged")
        b.charging && b.wireless -> T("Charging wirelessly")
        b.charging -> T("Charging")
        b.plugged -> T("Plugged in")
        else -> T("On battery")
    }
    val fraction = b.percent.coerceIn(0, 100) / 100f
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = size.minDimension * 0.085f
                val d = size.minDimension - stroke
                val tl = Offset((size.width - d) / 2f, (size.height - d) / 2f)
                drawArc(Color.White.copy(alpha = 0.12f), -90f, 360f, false, tl, Size(d, d), style = Stroke(stroke))
                if (fraction > 0f) {
                    drawArc(color, -90f, 360f * fraction, false, tl, Size(d, d), style = Stroke(stroke, cap = StrokeCap.Round))
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (b.plugged) Glyph(GlyphType.BOLT, Modifier.size(30.dp), color)
                Text(
                    if (b.percent >= 0) T("${b.percent}%") else "—",
                    color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(status, color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
        if (b.charging && !b.full && fullAt > 0) {
            val time = formatTimeOfDay(fullAt, wc.h24)
            Text(T("Full by $time"), color = Dim, fontSize = 15.sp)
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Alarm
// ------------------------------------------------------------------------------------------------

@Composable
private fun AlarmWidget(wc: WidgetContext) {
    val ctx = LocalContext.current
    val wake by rememberWakeAlarm()
    val alarm = wake?.time
    val now by rememberNow(60_000)
    // Which app set the alarm (Google Clock, Xiaomi's Clock...), so you know where to change it.
    val setBy = remember(wake) { GoogleApps.appName(ctx, wake?.pkg) }
    val hasGoogleClock = remember { GoogleApps.installed(ctx, GoogleApps.CLOCK) }
    Column(
        Modifier
            .fillMaxSize()
            .noRippleClickable {
                // The alarm's own app opens on that alarm; with no alarm, Google Clock's alarm list.
                val pi = NextAlarm.current(ctx)?.showIntent
                if (pi != null) wc.controller.openPendingIntent(pi, pi.creatorPackage)
                else wc.controller.openFirst(GoogleApps.alarms(ctx))
            }
            .padding(26.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(GlyphType.ALARM, Modifier.size(22.dp), Orange)
            Spacer(Modifier.width(8.dp))
            Text(T("ALARM"), color = Orange, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        }
        Spacer(Modifier.weight(1f))
        val t = alarm
        // Android names only one next alarm. When another app's (a Calendar reminder) is first, the
        // Google Clock alarm behind it can't be seen until that one has passed.
        val hidden = remember(wake, now.toLocalTime().hour, now.toLocalTime().minute) {
            if (wake == null && hasGoogleClock) NextAlarm.hiddenBehind(ctx) else null
        }
        if (t == null && hidden != null) {
            val hz = Instant.ofEpochMilli(hidden.time).atZone(now.zone)
            // Keep the description in English: the whole sentence is the lookup key, and the pack
            // translates this part through the group it marks in that rule.
            val whatEn = if (hidden.pkg?.contains("calendar", ignoreCase = true) == true) {
                "a Calendar reminder"
            } else {
                GoogleApps.appName(ctx, hidden.pkg)?.let { "an alarm from $it" } ?: "another app's alarm"
            }
            val at = formatClockAmPm(hz.hour, hz.minute, wc.h24)
            Text(T("Alarm hidden"), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
            Text(
                T("${whatEn.replaceFirstChar { it.uppercase() }} at $at is ahead of your Google Clock alarm. Android shares only the first one, so yours shows here after that."),
                color = Dim, fontSize = 17.sp,
            )
        } else if (t == null) {
            Text(T("No alarm"), color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
            Text(
                if (hasGoogleClock) T("Tap to set one in Google Clock.") else T("Tap to set one in your Clock app."),
                color = Dim, fontSize = 17.sp,
            )
        } else {
            val z = Instant.ofEpochMilli(t).atZone(now.zone)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(formatClock(z, wc.h24), color = Color.White, fontSize = 86.sp, fontWeight = FontWeight.Light, lineHeight = 90.sp)
                if (!wc.h24) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        amPm(z.hour), color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                }
            }
            val nowMs = now.toInstant().toEpochMilli()
            Text(
                T("${dayLabelEn(z.toLocalDate(), now.toLocalDate())} · in ${durationTextEn(t - nowMs)}"),
                color = Dim, fontSize = 18.sp,
            )
            if (setBy != null) Text(setBy, color = Faint, fontSize = 15.sp, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
    }
}

// ------------------------------------------------------------------------------------------------
// World clock: four small analog clocks
// ------------------------------------------------------------------------------------------------

@Composable
private fun WorldClockWidget(wc: WidgetContext) {
    val now by rememberNow(1_000)
    val cities = remember(wc.settings.worldCities) { wc.settings.worldCities.mapNotNull { Cities.byName(it) }.take(4) }
    if (cities.isEmpty()) {
        CenterMessage(
            icon = { Glyph(GlyphType.LOCATION, Modifier.size(44.dp), Faint) },
            title = T("World Clock"),
            body = T("Add cities in Nightstand settings."),
            onClick = { wc.controller.openSettings() },
        )
        return
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 16.dp)) {
        cities.chunked(2).forEach { pair ->
            Row(Modifier.weight(1f).fillMaxWidth()) {
                pair.forEach { city -> CityClock(city, now, Modifier.weight(1f).fillMaxHeight()) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun CityClock(city: City, now: ZonedDateTime, modifier: Modifier) {
    val t = now.withZoneSameInstant(ZoneId.of(city.zone))
    val day = t.hour in 6..17
    Column(modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        AnalogDial(
            t,
            Modifier.weight(1f),
            accent = Orange,
            showSeconds = false,
            showNumerals = false,
            face = if (day) Color(0xFFF2F2F4) else Color(0xFF1F1F25),
            ink = if (day) Color(0xFF111114) else Color.White,
            minorTicks = if (day) Color(0xFFB0B0B8) else Color(0xFF55555C),
        )
        Spacer(Modifier.height(4.dp))
        Text(city.label, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(relativeDayOffset(now, t), color = Dim, fontSize = 12.sp, maxLines = 1)
    }
}

// ------------------------------------------------------------------------------------------------
// Date & Moon
// ------------------------------------------------------------------------------------------------

@Composable
private fun DateWidget(wc: WidgetContext) {
    val now by rememberNow(60_000)
    val weather by WeatherRepository.state.collectAsStateWithLifecycle()
    val loc = remember(weather) { WeatherRepository.approxLocation() }
    val today = now.toLocalDate()
    val times = remember(today, loc) { Sun.times(today, loc.first, loc.second, now.zone) }
    val phase = remember(today, now.hour) { Sun.moonPhase(now.toInstant()) }
    val lit = ((1 - cos(2 * PI * phase)) / 2 * 100).roundToInt()
    Row(Modifier.fillMaxSize().padding(26.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                now.format(pattern("EEEE")).uppercase(),
                color = Red, fontSize = 17.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, maxLines = 1,
            )
            Text(now.dayOfMonth.toString(), color = Color.White, fontSize = 96.sp, fontWeight = FontWeight.Light, lineHeight = 100.sp)
            Text(now.format(pattern("MMMM yyyy")), color = Dim, fontSize = 18.sp)
            Spacer(Modifier.height(16.dp))
            times.sunrise?.let {
                Text(T("↑  Sunrise ${formatTimeOfDay(it, wc.h24)}"), color = Color(0xFFFFC94D), fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
            times.sunset?.let {
                Text(T("↓  Sunset ${formatTimeOfDay(it, wc.h24)}"), color = Color(0xFFFF9F6B), fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            MoonDrawing(phase, Modifier.size(124.dp))
            Spacer(Modifier.height(10.dp))
            Text(Sun.moonPhaseName(phase), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(T("$lit% lit"), color = Dim, fontSize = 14.sp)
        }
    }
}

/** The moon as it looks tonight (northern-hemisphere view). */
@Composable
private fun MoonDrawing(phase: Double, modifier: Modifier) {
    Canvas(modifier) {
        val r = size.minDimension / 2f
        val c = center
        drawCircle(Color(0xFF2B2B31), r, c)
        val k = cos(2 * PI * phase).toFloat()
        val ex = r * abs(k)
        val limb = Rect(c, r)
        val terminator = Rect(c.x - ex, c.y - r, c.x + ex, c.y + r)
        val path = Path().apply {
            if (phase < 0.5) {
                arcTo(limb, -90f, 180f, false)
                arcTo(terminator, 90f, if (k > 0) -180f else 180f, false)
            } else {
                arcTo(limb, 90f, 180f, false)
                arcTo(terminator, 270f, if (k > 0) -180f else 180f, false)
            }
            close()
        }
        drawPath(path, Color(0xFFEDEBE3))
        listOf(Triple(-0.3f, -0.25f, 0.22f), Triple(0.25f, 0.1f, 0.16f), Triple(-0.05f, 0.4f, 0.13f)).forEach { (dx, dy, rr) ->
            drawCircle(Color.Black.copy(alpha = 0.07f), r * rr, Offset(c.x + dx * r, c.y + dy * r))
        }
    }
}

// ------------------------------------------------------------------------------------------------
// Editing a stack (long-press)
// ------------------------------------------------------------------------------------------------

@Composable
private fun StackEditorOverlay(side: StackSide, settings: StandbySettings, controller: StandbyController, onDone: () -> Unit) {
    val stack = if (side == StackSide.LEFT) settings.leftStack else settings.rightStack
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .noRippleClickable(onDone),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.68f)
                .fillMaxHeight()
                .padding(vertical = 12.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(Color(0xFF17171B))
                .noRippleClickable { }
                .padding(horizontal = 20.dp, vertical = 14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (side == StackSide.LEFT) "Left stack" else "Right stack",
                    color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.weight(1f))
                Text(T("Smart Rotate"), color = Dim, fontSize = 15.sp)
                Spacer(Modifier.width(8.dp))
                NsSwitch(
                    checked = settings.smartRotate,
                    onCheckedChange = { v -> SettingsStore.update { it.copy(smartRotate = v) } },
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    T("Done"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.noRippleClickable(onDone).padding(8.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            StackEditorList(
                stack = stack,
                onChange = { list ->
                    SettingsStore.update { if (side == StackSide.LEFT) it.copy(leftStack = list) else it.copy(rightStack = list) }
                },
                modifier = Modifier.weight(1f),
            )
            Text(
                T("More settings…"),
                color = Color.White,
                fontSize = 16.sp,
                modifier = Modifier
                    .noRippleClickable {
                        onDone()
                        controller.openSettings()
                    }
                    .padding(top = 10.dp),
            )
        }
    }
}
