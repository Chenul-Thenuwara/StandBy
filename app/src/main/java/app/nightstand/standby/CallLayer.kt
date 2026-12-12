package app.nightstand.standby

import app.nightstand.i18n.T

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nightstand.media.CallFeed
import app.nightstand.media.PhoneCall
import app.nightstand.ui.Dim
import app.nightstand.ui.Glyph
import app.nightstand.ui.GlyphType
import app.nightstand.ui.noRippleClickable
import kotlinx.coroutines.delay

private val AnswerGreen = Color(0xFF34C759)
private val DeclineRed = Color(0xFFFF3B30)

/**
 * Calls on the StandBy screen: a full-screen card while a call rings (with the call app's own
 * Answer and Decline), and a small bar with the caller, a timer and Hang up while it's going on.
 * Night mode's red filter covers this too, like everything on StandBy.
 */
@Composable
fun CallLayer(controller: StandbyController, modifier: Modifier = Modifier) {
    val call by CallFeed.call.collectAsStateWithLifecycle()
    val ringing = call?.takeIf { it.ringing }
    val ongoing = call?.takeIf { !it.ringing }
    val lastRinging = rememberLastNonNull(ringing)
    val lastOngoing = rememberLastNonNull(ongoing)

    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = ongoing != null,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 12.dp),
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
        ) {
            lastOngoing?.let { c -> OngoingCallBar(c, controller) }
        }
        AnimatedVisibility(
            visible = ringing != null,
            enter = fadeIn(tween(250)) + scaleIn(tween(300), initialScale = 1.04f),
            exit = fadeOut(tween(250)) + scaleOut(tween(250), targetScale = 0.97f),
        ) {
            lastRinging?.let { c -> IncomingCall(c, controller) }
        }
    }
}

@Composable
private fun IncomingCall(call: PhoneCall, controller: StandbyController) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF0E1A12), Color.Black)))
            // Swallow touches so nothing underneath reacts.
            .noRippleClickable { },
    ) {
        // Kept in the lower part of the screen: Android shows its own call banner along the top.
        Row(
            Modifier.align(Alignment.BottomCenter).padding(start = 56.dp, end = 56.dp, bottom = 34.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CallerPicture(call, 140.dp, pulse = true)
            Spacer(Modifier.width(44.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    call.appIcon?.let { icon ->
                        val img = remember(icon) { icon.asImageBitmap() }
                        Image(img, null, Modifier.size(22.dp).clip(RoundedCornerShape(6.dp)))
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(T("${call.appLabel} · Incoming call"), color = Dim, fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    call.caller.ifBlank { T("Incoming call") },
                    color = Color.White, fontSize = 52.sp, fontWeight = FontWeight.SemiBold,
                    lineHeight = 56.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(32.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(36.dp), verticalAlignment = Alignment.CenterVertically) {
                if (call.decline != null) {
                    CallButton(GlyphType.PHONE_DOWN, DeclineRed, T("Decline"), 84.dp) { controller.sendCallAction(call.decline) }
                }
                if (call.answer != null) {
                    CallButton(GlyphType.PHONE, AnswerGreen, T("Answer"), 84.dp) { controller.sendCallAction(call.answer) }
                } else {
                    // A call app without buttons in its notification: open its own call screen.
                    CallButton(GlyphType.PHONE, AnswerGreen, T("Open"), 84.dp) { controller.sendCallAction(call.open) }
                }
            }
        }
    }
}

@Composable
private fun OngoingCallBar(call: PhoneCall, controller: StandbyController) {
    val elapsed by produceState(0L, call.startedAt) {
        while (call.startedAt > 0) {
            value = (System.currentTimeMillis() - call.startedAt).coerceAtLeast(0)
            delay(1_000)
        }
    }
    Row(
        Modifier
            .widthIn(max = 560.dp)
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF15241A))
            .noRippleClickable { controller.sendCallAction(call.open) }
            .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CallerPicture(call, 40.dp, pulse = false)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.widthIn(min = 120.dp, max = 360.dp)) {
            Text(
                call.caller.ifBlank { call.appLabel }, color = Color.White, fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (call.startedAt > 0) formatCallTime(elapsed) else T("${call.appLabel} call"),
                color = AnswerGreen, fontSize = 14.sp, maxLines = 1,
            )
        }
        Spacer(Modifier.width(16.dp))
        val hangUp = call.hangUp
        if (hangUp != null) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(DeclineRed)
                    .noRippleClickable { controller.sendCallAction(hangUp) }
                    .padding(10.dp),
            ) {
                Glyph(GlyphType.PHONE_DOWN, Modifier.fillMaxSize(), Color.White)
            }
        }
    }
}

/** The caller's photo, or their initial, with soft rings spreading out while it rings. */
@Composable
private fun CallerPicture(call: PhoneCall, size: Dp, pulse: Boolean) {
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        if (pulse) {
            val t = rememberInfiniteTransition(label = "ring")
            val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1_800, easing = LinearEasing), RepeatMode.Restart), label = "p")
            Canvas(Modifier.size(size)) {
                for (i in 0..1) {
                    val f = (p + i * 0.5f) % 1f
                    val r = this.size.minDimension / 2f * (0.62f + 0.38f * f)
                    drawCircle(AnswerGreen.copy(alpha = 0.45f * (1f - f)), r, style = Stroke(3.dp.toPx()))
                }
            }
        }
        val inner = if (pulse) size * 0.62f else size
        val photo = call.photo
        if (photo != null) {
            val img = remember(photo) { photo.asImageBitmap() }
            Image(img, null, Modifier.size(inner).clip(CircleShape), contentScale = ContentScale.Crop)
        } else {
            Box(
                Modifier.size(inner).clip(CircleShape).background(Color(0xFF2B3A30)),
                contentAlignment = Alignment.Center,
            ) {
                val initial = call.caller.trim().firstOrNull()?.takeIf { it.isLetter() }?.uppercase()
                if (initial != null) {
                    Text(initial, color = Color.White, fontSize = (inner.value * 0.42f).sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
                } else {
                    Glyph(GlyphType.PHONE, Modifier.size(inner * 0.5f), Color.White)
                }
            }
        }
    }
}

@Composable
private fun CallButton(icon: GlyphType, color: Color, label: String, size: Dp, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(color)
                .noRippleClickable(onClick)
                .padding(size * 0.25f),
        ) {
            Glyph(icon, Modifier.fillMaxSize(), Color.White)
        }
        Spacer(Modifier.height(8.dp))
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp)
    }
}

private fun formatCallTime(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
