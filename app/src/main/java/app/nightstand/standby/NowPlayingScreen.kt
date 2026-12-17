package app.nightstand.standby

import app.nightstand.i18n.T

import android.graphics.Bitmap
import android.media.AudioManager
import android.os.SystemClock
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nightstand.media.NowPlaying
import app.nightstand.media.NowPlayingRepository
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import app.nightstand.core.SettingsStore
import app.nightstand.media.LyricLine
import app.nightstand.media.LyricsRepository
import app.nightstand.media.LyricsState
import app.nightstand.ui.BurnInBleed
import app.nightstand.ui.clearOfCamera
import app.nightstand.ui.rememberSideCutout
import app.nightstand.ui.Dim
import app.nightstand.ui.Glyph
import app.nightstand.ui.GlyphType
import app.nightstand.ui.formatClock
import app.nightstand.ui.formatDuration
import app.nightstand.ui.noRippleClickable
import app.nightstand.ui.rememberNow
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** Full-screen music view: big album art, track, scrubber, controls and volume. */
@Composable
fun NowPlayingScreen(controller: StandbyController, h24: Boolean, night: Boolean) {
    val state by NowPlayingRepository.state.collectAsStateWithLifecycle()
    val np = rememberLastNonNull(state) ?: return
    val art = remember(np.art) { np.art?.asImageBitmap() }
    val close = { controller.nowPlayingOpen.value = false }
    val now by rememberNow(1_000)
    val settings by SettingsStore.flow.collectAsStateWithLifecycle()
    val lyrics by LyricsRepository.state.collectAsStateWithLifecycle()
    val showLyrics = settings.lyrics && settings.lyricsOpen && lyrics is LyricsState.Ready

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = { if (total > 90.dp.toPx()) close() },
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        total += amount
                    },
                )
            },
    ) {
        // Soft, blurred copy of the cover behind everything.
        if (art != null && !night) {
            Image(
                art,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().blur(70.dp).graphicsLayer { alpha = 0.55f },
            )
        } else {
            val base = np.colors?.dark ?: Color(0xFF16161A)
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(base, Color.Black))))
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.30f), Color.Black.copy(alpha = 0.78f)))),
        )

        val header: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    np.appLabel, color = Dim, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                Text(formatClock(now, h24), color = Color.White.copy(alpha = 0.85f), fontSize = 22.sp, fontWeight = FontWeight.Medium)
                if (settings.lyrics) {
                    Spacer(Modifier.width(14.dp))
                    LyricsButton(lyrics, showLyrics)
                }
                Spacer(Modifier.width(10.dp))
                RoundButton(GlyphType.CHEVRON_DOWN, onClick = close)
            }
        }

        val ready = lyrics as? LyricsState.Ready
        if (showLyrics && ready != null) {
            LyricsLayout(np, ready, header, onArt = { controller.openMusicApp() })
        } else Row(
            Modifier.fillMaxSize().padding(BurnInBleed).padding(horizontal = clearOfCamera(36.dp, rememberSideCutout()), vertical = 26.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AlbumArt(
                np.art,
                Modifier
                    .fillMaxHeight()
                    .aspectRatio(1f)
                    .shadow(28.dp, RoundedCornerShape(24.dp))
                    .noRippleClickable { controller.openMusicApp() },
                corner = 24.dp,
            )
            Spacer(Modifier.width(40.dp))
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                header()
                Column {
                    Text(
                        np.title.ifBlank { T("Not playing") },
                        color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 38.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    val sub = listOf(np.artist, np.album).filter { it.isNotBlank() }.joinToString(" — ")
                    if (sub.isNotBlank()) {
                        Text(
                            sub, color = Color.White.copy(alpha = 0.7f), fontSize = 21.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                ScrubBar(np)
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppActionButton(np.actions.getOrNull(0), 34.dp)
                    TransportButton(GlyphType.PREVIOUS, 42.dp) { NowPlayingRepository.previous() }
                    TransportButton(if (np.isPlaying) GlyphType.PAUSE else GlyphType.PLAY, 60.dp) { NowPlayingRepository.playPause() }
                    TransportButton(GlyphType.NEXT, 42.dp) { NowPlayingRepository.next() }
                    AppActionButton(np.actions.getOrNull(1), 34.dp)
                }
                VolumeBar()
            }
        }
    }
}

/**
 * One of the music app's own buttons (Spotify's Liked Songs heart, shuffle...), drawn with the
 * app's icon in white. Nothing when the app has no such button there.
 */
@Composable
private fun AppActionButton(action: app.nightstand.media.MediaAction?, size: Dp) {
    val icon = action?.icon ?: return
    val img = remember(icon) { icon.asImageBitmap() }
    Image(
        img,
        contentDescription = action.name,
        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(Color.White.copy(alpha = 0.9f)),
        modifier = Modifier
            .size(size + 16.dp)
            .clip(CircleShape)
            .noRippleClickable { NowPlayingRepository.sendAction(action.id) }
            .padding(8.dp),
    )
}

/** Small round button used in the Now Playing header. */
@Composable
private fun RoundButton(type: GlyphType, active: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (active) Color.White else Color.White.copy(alpha = 0.12f))
            .noRippleClickable { if (enabled) onClick() }
            .padding(9.dp),
    ) {
        Glyph(
            type, Modifier.fillMaxSize(),
            when {
                active -> Color.Black
                enabled -> Color.White
                else -> Color.White.copy(alpha = 0.35f)
            },
        )
    }
}

/** Shows or hides the lyrics. Dimmed while they load or when the song has none. */
@Composable
private fun LyricsButton(state: LyricsState, showing: Boolean) {
    val available = state is LyricsState.Ready
    RoundButton(GlyphType.LYRICS, active = showing, enabled = available || state == LyricsState.Offline) {
        if (state == LyricsState.Offline) {
            LyricsRepository.retry()
            SettingsStore.update { it.copy(lyricsOpen = true) }
        } else {
            SettingsStore.update { it.copy(lyricsOpen = !showing) }
        }
    }
}

/**
 * Lyrics view: the cover, song and controls on the left, and the words on the right. Timed lyrics
 * follow the song, with the line being sung lit up; tap a line to jump to it.
 */
@Composable
private fun LyricsLayout(np: NowPlaying, lyrics: LyricsState.Ready, header: @Composable () -> Unit, onArt: () -> Unit) {
    val cutout = rememberSideCutout()
    Row(
        Modifier.fillMaxSize().padding(BurnInBleed)
            .padding(start = clearOfCamera(36.dp, cutout), end = clearOfCamera(30.dp, cutout), top = 22.dp, bottom = 18.dp),
    ) {
        Column(
            Modifier.weight(0.34f).fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            AlbumArt(
                np.art,
                Modifier
                    .weight(1f, fill = false)
                    .aspectRatio(1f)
                    .shadow(20.dp, RoundedCornerShape(18.dp))
                    .noRippleClickable(onArt),
                corner = 18.dp,
            )
            Spacer(Modifier.height(12.dp))
            Text(
                np.title.ifBlank { T("Not playing") },
                color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (np.artist.isNotBlank()) {
                Text(np.artist, color = Color.White.copy(alpha = 0.7f), fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AppActionButton(np.actions.getOrNull(0), 24.dp)
                TransportButton(GlyphType.PREVIOUS, 28.dp) { NowPlayingRepository.previous() }
                TransportButton(if (np.isPlaying) GlyphType.PAUSE else GlyphType.PLAY, 38.dp) { NowPlayingRepository.playPause() }
                TransportButton(GlyphType.NEXT, 28.dp) { NowPlayingRepository.next() }
                AppActionButton(np.actions.getOrNull(1), 24.dp)
            }
        }
        Spacer(Modifier.width(36.dp))
        Column(Modifier.weight(0.66f).fillMaxHeight()) {
            header()
            LyricsText(np, lyrics, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun LyricsText(np: NowPlaying, lyrics: LyricsState.Ready, modifier: Modifier) {
    val list = rememberLazyListState()
    val autoScrolling = remember { booleanArrayOf(false) }
    val tick by produceState(SystemClock.elapsedRealtime(), np.isPlaying) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            delay(if (np.isPlaying) 150L else 2_000L)
        }
    }
    // Lyrics are timed a touch early so the line lights up as it starts, not after.
    val active = if (lyrics.synced) LyricsRepository.activeIndex(lyrics.lines, np.positionAt(tick) + 250) else -1
    var userScrolledAt by remember { mutableStateOf(0L) }
    LaunchedEffect(list.isScrollInProgress) {
        if (list.isScrollInProgress && !autoScrolling[0]) userScrolledAt = SystemClock.elapsedRealtime()
    }
    LaunchedEffect(active, lyrics) {
        // Follow the song, unless the user is reading back through the lyrics.
        if (!lyrics.synced || active < 0) return@LaunchedEffect
        if (SystemClock.elapsedRealtime() - userScrolledAt < 4_000) return@LaunchedEffect
        autoScrolling[0] = true
        try {
            list.animateScrollToItem(active)
        } finally {
            autoScrolling[0] = false
        }
    }
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val topPad = maxHeight * 0.28f
        // Size the words to the space: grow the text until the longer lines reach the right edge.
        val baseSp = if (lyrics.synced) 30f else 24f
        val widthPx = constraints.maxWidth
        val fontSp = remember(lyrics, widthPx) {
            val style = TextStyle(fontSize = baseSp.sp, fontWeight = if (lyrics.synced) FontWeight.Bold else FontWeight.SemiBold)
            val widths = lyrics.lines.mapNotNull { l ->
                l.text.takeIf { it.isNotBlank() }?.let { measurer.measure(it, style, softWrap = false, maxLines = 1).size.width }
            }.sorted()
            if (widths.isEmpty() || widthPx <= 0) baseSp
            else {
                // The longest few lines may wrap; the rest fill the width.
                val typical = widths[((widths.size - 1) * 0.92f).toInt()].coerceAtLeast(1)
                (baseSp * widthPx * 0.96f / typical).coerceIn(baseSp, baseSp * 1.45f)
            }
        }
        LazyColumn(
            state = list,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    // Fade the lines out at the top and bottom edges.
                    drawRect(
                        Brush.verticalGradient(
                            0f to Color.Transparent, 0.14f to Color.Black, 0.80f to Color.Black, 1f to Color.Transparent,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
            contentPadding = PaddingValues(top = if (lyrics.synced) topPad else 24.dp, bottom = maxHeight * 0.6f),
        ) {
            if (!lyrics.synced) {
                item {
                    Text(T("These lyrics aren't timed to the song."), color = Dim, fontSize = 14.sp, modifier = Modifier.padding(bottom = 14.dp))
                }
            }
            itemsIndexed(lyrics.lines) { i, line ->
                LyricRow(
                    line = line,
                    state = when {
                        !lyrics.synced -> 0
                        i == active -> 1
                        i < active -> -1
                        else -> 0
                    },
                    synced = lyrics.synced,
                    fontSp = fontSp,
                    onClick = {
                        if (lyrics.synced && np.canSeek) {
                            NowPlayingRepository.seekTo(line.timeMs)
                            userScrolledAt = 0L
                        }
                    },
                )
            }
            item {
                Text(T("Lyrics from LRCLIB"), color = Color.White.copy(alpha = 0.3f), fontSize = 12.sp, modifier = Modifier.padding(top = 18.dp))
            }
        }
    }
}


/** One lyric line. [state]: 1 = being sung, -1 = already sung, 0 = still to come. */
@Composable
private fun LyricRow(line: LyricLine, state: Int, synced: Boolean, fontSp: Float, onClick: () -> Unit) {
    val alpha by animateFloatAsState(
        when {
            !synced -> 0.88f
            state == 1 -> 1f
            state == -1 -> 0.28f
            else -> 0.42f
        },
        tween(350), label = "lyricAlpha",
    )
    val scale by animateFloatAsState(if (state == 1) 1f else 0.96f, tween(350), label = "lyricScale")
    val text = line.text.ifBlank { "• • •" }
    Text(
        text,
        color = Color.White,
        fontSize = fontSp.sp,
        lineHeight = (fontSp * if (synced) 1.2f else 1.3f).sp,
        fontWeight = if (synced) FontWeight.Bold else FontWeight.SemiBold,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0.5f)
            }
            .noRippleClickable(onClick)
            .padding(vertical = if (synced) 9.dp else 3.dp),
    )
}

@Composable
private fun ScrubBar(np: NowPlaying) {
    val tick by produceState(SystemClock.elapsedRealtime(), np.isPlaying) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            delay(if (np.isPlaying) 500L else 5_000L)
        }
    }
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val duration = np.durationMs
    val position = np.positionAt(tick)
    val fraction = dragFraction ?: if (duration > 0) position.toFloat() / duration else 0f
    val shownPosition = if (duration > 0) (fraction * duration).toLong() else position
    Column {
        SlimBar(
            fraction = fraction,
            enabled = np.canSeek,
            onChange = { dragFraction = it },
            onCommit = { f ->
                if (duration > 0) NowPlayingRepository.seekTo((f * duration).toLong())
                dragFraction = null
            },
        )
        Row(Modifier.fillMaxWidth()) {
            Text(formatDuration(shownPosition), color = Dim, fontSize = 14.sp)
            Spacer(Modifier.weight(1f))
            if (duration > 0) Text("-" + formatDuration(duration - shownPosition), color = Dim, fontSize = 14.sp)
        }
    }
}

@Composable
private fun VolumeBar() {
    val ctx = LocalContext.current
    val am = remember { ctx.getSystemService(AudioManager::class.java) }
    // Follows the speaker when the music is cast, otherwise the phone's media volume.
    var volume by remember { mutableFloatStateOf(NowPlayingRepository.volume(am)) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            if (!dragging) volume = NowPlayingRepository.volume(am)
        }
    }
    fun apply(f: Float) {
        volume = f
        NowPlayingRepository.setVolume(am, f)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Glyph(GlyphType.VOLUME_LOW, Modifier.size(22.dp), Dim)
        Spacer(Modifier.width(10.dp))
        SlimBar(
            fraction = volume,
            modifier = Modifier.weight(1f),
            onChange = {
                dragging = true
                apply(it)
            },
            onCommit = {
                apply(it)
                dragging = false
            },
        )
        Spacer(Modifier.width(10.dp))
        Glyph(GlyphType.VOLUME_HIGH, Modifier.size(22.dp), Dim)
    }
}

/** A thin, rounded progress bar you can drag or tap. */
@Composable
fun SlimBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = Color.White,
    onChange: (Float) -> Unit = {},
    onCommit: (Float) -> Unit = {},
) {
    var dragging by remember { mutableStateOf(false) }
    val barHeight by animateDpAsState(if (dragging) 12.dp else 7.dp, label = "bar")
    val change by rememberUpdatedState(onChange)
    val commit by rememberUpdatedState(onCommit)
    val start by rememberUpdatedState(fraction)
    val input = if (enabled) {
        Modifier
            .pointerInput(Unit) {
                var current = 0f
                detectHorizontalDragGestures(
                    onDragStart = {
                        dragging = true
                        current = start
                    },
                    onDragEnd = {
                        dragging = false
                        commit(current)
                    },
                    onDragCancel = {
                        dragging = false
                        commit(current)
                    },
                    onHorizontalDrag = { c, amount ->
                        c.consume()
                        current = (current + amount / size.width).coerceIn(0f, 1f)
                        change(current)
                    },
                )
            }
            .pointerInput(Unit) {
                detectTapGestures { o ->
                    val f = (o.x / size.width).coerceIn(0f, 1f)
                    change(f)
                    commit(f)
                }
            }
    } else Modifier
    Box(modifier.fillMaxWidth().height(32.dp).then(input), contentAlignment = Alignment.CenterStart) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(barHeight)
                .clip(RoundedCornerShape(50))
                .background(color.copy(alpha = 0.22f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .background(color.copy(alpha = if (enabled) 1f else 0.6f)),
            )
        }
    }
}

@Composable
fun TransportButton(type: GlyphType, size: Dp, color: Color = Color.White, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.86f else 1f, label = "press")
    Box(
        Modifier
            .size(size * 1.6f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(if (pressed) Color.White.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(interactionSource = source, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(type, Modifier.size(size), color)
    }
}

@Composable
fun AlbumArt(art: Bitmap?, modifier: Modifier = Modifier, corner: Dp = 14.dp) {
    val img = remember(art) { art?.asImageBitmap() }
    val shape = RoundedCornerShape(corner)
    if (img != null) {
        Image(img, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.clip(shape))
    } else {
        Box(
            modifier
                .clip(shape)
                .background(Brush.linearGradient(listOf(Color(0xFF3A3A42), Color(0xFF1E1E23)))),
            contentAlignment = Alignment.Center,
        ) {
            Glyph(GlyphType.NOTE, Modifier.fillMaxSize(0.42f), Color(0xFF8A8A94))
        }
    }
}

/** Little bouncing bars that show music is playing. */
@Composable
fun Equalizer(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    if (playing) {
        val t = rememberInfiniteTransition(label = "eq")
        val phase by t.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1_100, easing = LinearEasing)),
            label = "eqPhase",
        )
        Canvas(modifier) { drawBars(color) { i -> 0.3f + 0.7f * abs(sin(phase + i * 1.3f)) } }
    } else {
        Canvas(modifier) { drawBars(color) { 0.22f } }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawBars(color: Color, height: (Int) -> Float) {
    val bars = 4
    val gap = size.width * 0.12f
    val w = (size.width - gap * (bars - 1)) / bars
    for (i in 0 until bars) {
        val bh = size.height * height(i)
        drawRoundRect(color, Offset(i * (w + gap), size.height - bh), Size(w, bh), CornerRadius(w / 2))
    }
}
