package app.nightstand.standby

import app.nightstand.i18n.T

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nightstand.core.BatteryInfo
import app.nightstand.core.SettingsStore
import app.nightstand.core.StandbyRuntime
import app.nightstand.media.IncomingNotification
import app.nightstand.media.NotificationFeed
import app.nightstand.media.NowPlaying
import app.nightstand.media.NowPlayingRepository
import app.nightstand.ui.Dim
import app.nightstand.ui.Glyph
import app.nightstand.ui.BurnInBleed
import app.nightstand.ui.GlyphType
import app.nightstand.ui.bleed
import app.nightstand.ui.NightstandTheme
import app.nightstand.ui.noRippleClickable
import app.nightstand.ui.rememberIs24h
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlin.random.Random

/** The three StandBy views, left to right. */
private enum class StandbyPage { WIDGETS, PHOTOS, CLOCK }

@Composable
fun StandbyRoot(controller: StandbyController) {
    NightstandTheme {
        val settings by SettingsStore.flow.collectAsStateWithLifecycle()
        val night by controller.night.collectAsStateWithLifecycle()
        val playing by NowPlayingRepository.state.collectAsStateWithLifecycle()
        val nowPlayingOpen by controller.nowPlayingOpen.collectAsStateWithLifecycle()
        val battery by StandbyRuntime.battery.collectAsStateWithLifecycle()
        val sunrise by controller.sunrise.collectAsStateWithLifecycle()
        val h24 = rememberIs24h(settings.timeFormat)

        AutoNowPlaying(controller, playing, nowPlayingOpen)

        val pages = StandbyPage.entries
        val pager = rememberPagerState(initialPage = settings.lastPage.coerceIn(0, pages.lastIndex)) { pages.size }
        LaunchedEffect(pager) {
            snapshotFlow { pager.settledPage }.drop(1).collect { p ->
                SettingsStore.update { it.copy(lastPage = p) }
            }
        }
        val shift by rememberBurnInShift(settings.burnInProtection)
        // True while a Smart Stack is showing the music widget (then the bubble below isn't needed).
        var musicWidgetShowing by remember { mutableStateOf(false) }

        Box(Modifier.fillMaxSize().background(Color.Black)) {
            // Laid out a little bigger than the screen, so the burn-in shift never uncovers a black edge.
            // Each view keeps its own content inside the screen (BurnInBleed padding).
            Box(Modifier.fillMaxSize().bleed(BurnInBleed).offset { shift }) {
                // What's playing, as a quiet line of text in the bottom-left corner while another view shows.
                val musicOnScreen = pages[pager.currentPage] == StandbyPage.WIDGETS && musicWidgetShowing
                val musicRecent by rememberMusicRecent(playing)
                val lastPlaying = rememberLastNonNull(playing)
                val songLine = playing?.title?.isNotBlank() == true && !nowPlayingOpen && !musicOnScreen && musicRecent
                // Views with text along the bottom (the Solar clock) move it up while the line shows.
                val songLineLift = animateDpAsState(if (songLine) SongLineHeight else 0.dp, tween(400), label = "songLine")
                CompositionLocalProvider(LocalSongLineLift provides songLineLift) {
                HorizontalPager(
                    state = pager,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 0,
                    key = { pages[it].name },
                ) { page ->
                    when (pages[page]) {
                        StandbyPage.WIDGETS -> Box(Modifier.fillMaxSize().padding(BurnInBleed)) {
                            WidgetsPage(settings, h24, night, controller) { musicWidgetShowing = it }
                        }
                        StandbyPage.PHOTOS -> PhotosPage(settings, h24, controller)
                        StandbyPage.CLOCK -> ClockPage(settings, h24, night)
                    }
                }
                }

                // Inside the shifted box, so it moves with the burn-in shift like everything else.
                AnimatedVisibility(
                    visible = songLine,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = BurnInBleed + 30.dp, bottom = BurnInBleed + 2.dp),
                    enter = fadeIn(tween(400)),
                    exit = fadeOut(tween(400)),
                ) {
                    lastPlaying?.let { NowPlayingLine(it) { controller.nowPlayingOpen.value = true } }
                }

                // Full-screen Now Playing (opens by itself when music starts).
                AnimatedVisibility(
                    visible = nowPlayingOpen && playing != null,
                    enter = fadeIn(tween(350)) + scaleIn(tween(350), initialScale = 0.94f),
                    exit = fadeOut(tween(250)) + scaleOut(tween(250), targetScale = 0.94f),
                ) {
                    NowPlayingScreen(controller, h24, night)
                }
            }

            // Sunrise wake: warm light over everything in the minutes before an alarm.
            SunriseGlow(sunrise)

            HorizontalDots(
                count = pages.size,
                current = pager.currentPage,
                scrolling = pager.isScrollInProgress,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
            )

            ChargingBadge(battery, Modifier.align(Alignment.TopEnd).padding(top = 10.dp, end = 14.dp))

            // A running timer's countdown; notification banners slide in over it for a moment.
            TimerLayer(controller)

            NotificationLayer(
                previews = settings.notificationPreviews && !night,
                enabled = settings.showNotifications,
                onOpen = { n -> controller.openPendingIntent(n.contentIntent, n.packageName) },
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 10.dp),
            )

            // Bedtime mode: black but for a small clock, over everything but alarms and calls.
            BedtimeLayer(controller, h24)

            // A ringing alarm or timer, then calls on top of everything.
            AlarmLayer(controller, h24)
            CallLayer(controller)
        }
    }
}

/** Keeps the last non-null value so exit animations still have something to draw. */
@Composable
internal fun <T : Any> rememberLastNonNull(value: T?): T? {
    val holder = remember { arrayOfNulls<Any>(1) }
    if (value != null) holder[0] = value
    @Suppress("UNCHECKED_CAST")
    return holder[0] as T?
}

/** True while music plays and for a while after it pauses; false for a song paused long ago. */
@Composable
private fun rememberMusicRecent(np: NowPlaying?): State<Boolean> {
    val recent = remember { mutableStateOf(false) }
    LaunchedEffect(np != null, np?.isPlaying, np?.stoppedAt) {
        if (np == null) {
            recent.value = false
            return@LaunchedEffect
        }
        recent.value = np.isRecent()
        if (!np.isPlaying && recent.value) {
            delay(NowPlaying.RECENT_MS - (SystemClock.elapsedRealtime() - np.stoppedAt))
            recent.value = false
        }
    }
    return recent
}

/** Opens Now Playing when music starts, and closes it when the music app goes away. */
@Composable
private fun AutoNowPlaying(controller: StandbyController, playing: NowPlaying?, open: Boolean) {
    val isPlaying = playing?.isPlaying == true
    val hasSession = playing != null
    // When playback last stopped (Long.MAX_VALUE while playing). Short pauses between
    // tracks don't count, so closing Now Playing sticks until the music really stops.
    val stoppedAt = remember { longArrayOf(Long.MIN_VALUE / 2) }
    LaunchedEffect(isPlaying) {
        val now = SystemClock.elapsedRealtime()
        if (isPlaying) {
            if (stoppedAt[0] != Long.MAX_VALUE && now - stoppedAt[0] > 5_000 && SettingsStore.current.autoNowPlaying) {
                controller.nowPlayingOpen.value = true
            }
            stoppedAt[0] = Long.MAX_VALUE
        } else if (stoppedAt[0] == Long.MAX_VALUE) {
            stoppedAt[0] = now
        }
    }
    LaunchedEffect(hasSession) {
        if (!hasSession) controller.nowPlayingOpen.value = false
    }
    // Paused for a long time: go back to the clock.
    LaunchedEffect(isPlaying, open) {
        if (open && !isPlaying) {
            delay(10 * 60_000L)
            controller.nowPlayingOpen.value = false
        }
    }
}

/** Moves everything by a few pixels now and then so nothing burns into the screen overnight. */
@Composable
private fun rememberBurnInShift(enabled: Boolean): State<IntOffset> {
    val maxPx = with(LocalDensity.current) { 6.dp.roundToPx() }
    var target by remember { mutableStateOf(IntOffset.Zero) }
    LaunchedEffect(enabled, maxPx) {
        if (!enabled) {
            target = IntOffset.Zero
            return@LaunchedEffect
        }
        while (true) {
            delay(75_000)
            target = IntOffset(Random.nextInt(-maxPx, maxPx + 1), Random.nextInt(-maxPx, maxPx + 1))
        }
    }
    return animateIntOffsetAsState(target, tween(3_000), label = "burnIn")
}

@Composable
private fun HorizontalDots(count: Int, current: Int, scrolling: Boolean, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(current, scrolling) {
        visible = true
        if (!scrolling) {
            delay(1_600)
            visible = false
        }
    }
    AnimatedVisibility(visible, modifier = modifier, enter = fadeIn(), exit = fadeOut()) {
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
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

/** Room the song line takes at the bottom of the screen. */
private val SongLineHeight = 28.dp

/** How far views should move text up from the bottom edge to clear the song line (animated). */
internal val LocalSongLineLift = compositionLocalOf<State<Dp>> { mutableStateOf(0.dp) }

/** Song and artist with small moving bars, no bubble. Tap to open Now Playing. */
@Composable
private fun NowPlayingLine(np: NowPlaying, onClick: () -> Unit) {
    Row(
        Modifier
            .noRippleClickable(onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Equalizer(np.isPlaying, np.colors?.vibrant ?: Color(0xFFFF5A6E), Modifier.size(width = 14.dp, height = 11.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            np.title,
            color = Color.White.copy(alpha = 0.8f),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 260.dp),
        )
        if (np.artist.isNotBlank()) {
            Text(
                "  ·  " + np.artist,
                color = Color.White.copy(alpha = 0.45f),
                fontSize = 13.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 200.dp),
            )
        }
    }
}

/** A green "charging" bubble shown for a few seconds when StandBy opens or the cable goes in. */
@Composable
private fun ChargingBadge(battery: BatteryInfo, modifier: Modifier = Modifier) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(battery.plugged) {
        if (battery.plugged) {
            show = true
            delay(4_000)
        }
        show = false
    }
    AnimatedVisibility(show && battery.percent >= 0, modifier = modifier, enter = fadeIn() + scaleIn(), exit = fadeOut()) {
        val green = Color(0xFF4ADE80)
        Row(
            Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0xFF12261A))
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(GlyphType.BOLT, Modifier.size(20.dp), green)
            Spacer(Modifier.width(6.dp))
            Text(T("${battery.percent}%"), color = green, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun NotificationLayer(
    previews: Boolean,
    enabled: Boolean,
    onOpen: (IncomingNotification) -> Unit,
    modifier: Modifier = Modifier,
) {
    var current by remember { mutableStateOf<IncomingNotification?>(null) }
    LaunchedEffect(Unit) {
        NotificationFeed.events.collect { n -> if (SettingsStore.current.showNotifications) current = n }
    }
    LaunchedEffect(current) {
        if (current != null) {
            delay(8_000)
            current = null
        }
    }
    val shown = rememberLastNonNull(current)
    AnimatedVisibility(
        visible = enabled && current != null,
        modifier = modifier,
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
    ) {
        shown?.let { n ->
            NotificationBanner(
                n = n,
                preview = previews,
                onOpen = {
                    current = null
                    onOpen(n)
                },
                onDismiss = { current = null },
            )
        }
    }
}

@Composable
private fun NotificationBanner(n: IncomingNotification, preview: Boolean, onOpen: () -> Unit, onDismiss: () -> Unit) {
    Row(
        Modifier
            .widthIn(min = 320.dp, max = 580.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(Color(0xFF1C1C21))
            .noRippleClickable(onOpen)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val icon = remember(n.icon) { n.icon?.asImageBitmap() }
        if (icon != null) {
            Image(icon, contentDescription = null, modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)))
        } else {
            Box(Modifier.size(46.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2A2A30)))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(n.appLabel, color = Dim, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (preview && n.title.isBlank() && n.text.isBlank()) {
                Text(T("New notification"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            } else if (preview) {
                if (n.title.isNotBlank()) {
                    Text(
                        n.title, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (n.text.isNotBlank()) {
                    Text(n.text, color = Color(0xFFD2D2D8), fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            } else {
                Text(T("Notification"), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(T("Tap to view"), color = Dim, fontSize = 15.sp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(0xFF2A2A30))
                .noRippleClickable(onDismiss)
                .padding(9.dp),
        ) {
            Glyph(GlyphType.CLOSE, Modifier.fillMaxSize(), Dim)
        }
    }
}
