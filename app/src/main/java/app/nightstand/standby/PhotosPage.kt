package app.nightstand.standby

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nightstand.core.Perms
import app.nightstand.core.StandbySettings
import app.nightstand.ui.BurnInBleed
import app.nightstand.ui.Faint
import app.nightstand.ui.Glyph
import app.nightstand.ui.GlyphType
import app.nightstand.ui.formatClock
import app.nightstand.ui.pattern
import app.nightstand.ui.rememberNow
import kotlinx.coroutines.delay

private val Shade = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), blurRadius = 14f)

/** Photo frame view: your pictures fill the screen with the time in the corner. */
@Composable
fun PhotosPage(settings: StandbySettings, h24: Boolean, controller: StandbyController) {
    val ctx = LocalContext.current
    val permitted = remember(settings.photoSource) { photosAllowed(ctx, settings) }
    if (!permitted) {
        Box(Modifier.fillMaxSize().padding(BurnInBleed)) {
            CenterMessage(
            icon = { Glyph(GlyphType.PHOTO, Modifier.size(60.dp), Color(0xFFFFD84D)) },
            title = "Show your photos here",
            body = "Allow photo access, or choose photos from Google Photos, in Nightstand settings. Tap to open them.",
            onClick = { controller.openSettings() },
            )
        }
        return
    }
    val uris by rememberPhotoUris(settings)
    val list = uris
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(index, list, settings.photoIntervalSec) {
        if (list.isNullOrEmpty()) return@LaunchedEffect
        delay(settings.photoIntervalSec.coerceAtLeast(5) * 1_000L)
        index++
    }
    val uri = list?.takeIf { it.isNotEmpty() }?.let { it[index.mod(it.size)] }
    val photo by rememberPhoto(uri, 1_800)
    val now by rememberNow(1_000)
    var showTime by remember { mutableStateOf(true) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            // Swipe up / down for the next / previous photo.
            .pointerInput(Unit) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        val threshold = 60.dp.toPx()
                        if (total < -threshold) index++ else if (total > threshold) index--
                    },
                    onVerticalDrag = { change, amount ->
                        change.consume()
                        total += amount
                    },
                )
            }
            .pointerInput(Unit) { detectTapGestures(onTap = { showTime = !showTime }) },
    ) {
        when {
            list == null -> Unit
            list.isEmpty() -> Box(Modifier.fillMaxSize().padding(BurnInBleed)) {
                CenterMessage(
                    icon = { Glyph(GlyphType.PHOTO, Modifier.size(60.dp), Faint) },
                    title = "No photos found",
                    body = if (settings.photoSource == app.nightstand.core.PhotoSource.PICKED) "Choose photos from Google Photos in Nightstand settings."
                    else "Pick albums in Nightstand settings.",
                    onClick = { controller.openSettings() },
                )
            }
            else -> Crossfade(targetState = photo, animationSpec = tween(1_200), label = "photos") { bmp ->
                if (bmp != null) DriftingImage(bmp)
            }
        }
        if (!list.isNullOrEmpty()) {
            // Keep the clock readable on bright photos.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.35f), 0.45f to Color.Transparent)),
            )
        }
        AnimatedVisibility(
            visible = showTime,
            modifier = Modifier.align(Alignment.TopStart).padding(BurnInBleed).padding(start = 30.dp, top = 20.dp),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            Column {
                Text(
                    formatClock(now, h24),
                    style = TextStyle(
                        color = Color.White, fontSize = 84.sp, fontWeight = FontWeight.SemiBold,
                        shadow = Shade, lineHeight = 88.sp, fontFeatureSettings = "tnum",
                    ),
                )
                Text(
                    now.format(pattern("EEEE, d MMMM")),
                    style = TextStyle(color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium, shadow = Shade),
                )
            }
        }
    }
}

/** Very slow zoom and drift, like a photo frame. */
@Composable
private fun DriftingImage(bmp: ImageBitmap) {
    val t = rememberInfiniteTransition(label = "drift")
    val p by t.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(30_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "driftP",
    )
    Image(
        bmp,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                // Zoomed in enough that the sideways drift never shows an edge.
                val s = 1.08f + 0.06f * p
                scaleX = s
                scaleY = s
                translationX = (p - 0.5f) * 24.dp.toPx()
            },
    )
}
