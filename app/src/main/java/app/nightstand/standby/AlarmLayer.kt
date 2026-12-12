package app.nightstand.standby

import app.nightstand.i18n.T

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nightstand.media.AlarmFeed
import app.nightstand.media.RingingAlarm
import app.nightstand.ui.Glyph
import app.nightstand.ui.GlyphType
import app.nightstand.ui.noRippleClickable
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val AlarmOrange = Color(0xFFFF9F0A)
private val StopGrey = Color(0xFF3A3A3C)

/**
 * A ringing alarm or timer on StandBy: the time, big, with large Snooze and Stop buttons that
 * press the clock app's own. Night mode lets go while it rings (see StandbyController).
 */
@Composable
fun AlarmLayer(controller: StandbyController, h24: Boolean, modifier: Modifier = Modifier) {
    val alarm by AlarmFeed.alarm.collectAsStateWithLifecycle()
    val last = rememberLastNonNull(alarm)
    AnimatedVisibility(
        visible = alarm != null,
        modifier = modifier,
        enter = fadeIn(tween(300)) + scaleIn(tween(350), initialScale = 1.04f),
        exit = fadeOut(tween(250)) + scaleOut(tween(250), targetScale = 0.97f),
    ) {
        last?.let { RingingScreen(it, controller, h24) }
    }
}

@Composable
private fun RingingScreen(alarm: RingingAlarm, controller: StandbyController, h24: Boolean) {
    val time by produceState(LocalTime.now()) {
        while (true) {
            value = LocalTime.now()
            delay(1_000)
        }
    }
    val pattern = if (h24) "HH:mm" else "h:mm"
    val glow = rememberInfiniteTransition(label = "alarm")
    val breath by glow.animateFloat(
        0f, 1f, infiniteRepeatable(tween(1_600, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath",
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            // Swallow touches so nothing underneath reacts.
            .noRippleClickable { },
    ) {
        // A warm glow rising from the bottom, breathing slowly.
        Canvas(Modifier.fillMaxSize()) {
            val c = Offset(size.width * 0.32f, size.height * 1.15f)
            drawCircle(
                Brush.radialGradient(
                    listOf(AlarmOrange.copy(alpha = 0.30f + 0.12f * breath), Color(0xFF7A2A00).copy(alpha = 0.18f), Color.Transparent),
                    center = c, radius = size.height * 1.1f,
                ),
                radius = size.height * 1.1f, center = c,
            )
        }

        // Kept in the lower part of the screen: Android may show its own alarm banner along the top.
        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 56.dp, end = 56.dp, bottom = 30.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(GlyphType.ALARM, Modifier.size(26.dp), AlarmOrange)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        when {
                            alarm.isTimer -> T("Timer · Time's up")
                            alarm.label.isNotBlank() -> alarm.label
                            else -> T("Alarm")
                        },
                        color = AlarmOrange, fontSize = 24.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    time.format(DateTimeFormatter.ofPattern(pattern)),
                    color = Color.White, fontSize = 150.sp, fontWeight = FontWeight.SemiBold,
                    lineHeight = 150.sp, maxLines = 1,
                )
            }
            Spacer(Modifier.width(32.dp))
            Column(
                Modifier.padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val snooze = alarm.snooze
                if (snooze != null) {
                    AlarmButton(T("Snooze"), AlarmOrange, Color.Black, 110.dp, Modifier.scale(1f + 0.025f * breath)) {
                        controller.sendCallAction(snooze)
                    }
                }
                when {
                    alarm.stop != null -> AlarmButton(
                        T("Stop"),
                        if (snooze != null) StopGrey else AlarmOrange,
                        if (snooze != null) Color.White else Color.Black,
                        if (snooze != null) 76.dp else 110.dp,
                    ) { controller.sendCallAction(alarm.stop) }
                    // A clock app without a Stop button in its notification: open its own alarm screen.
                    else -> AlarmButton(T("Open"), StopGrey, Color.White, 76.dp) { controller.sendCallAction(alarm.open) }
                }
                val addTime = alarm.addTime
                if (snooze == null && addTime != null) {
                    AlarmButton(T("+1 min"), StopGrey, Color.White, 76.dp) { controller.sendCallAction(addTime) }
                }
            }
        }
    }
}

@Composable
private fun AlarmButton(
    label: String,
    color: Color,
    textColor: Color,
    height: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .width(280.dp)
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(color)
            .noRippleClickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = textColor, fontSize = if (height > 90.dp) 36.sp else 28.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * Sunrise wake: a warm light rising from the bottom of the screen over the minutes before an alarm
 * ([progress] 0 → 1). It lightens what's under it, so the clock stays readable.
 */
@Composable
fun SunriseGlow(progress: Float, modifier: Modifier = Modifier) {
    val p by animateFloatAsState(progress, tween(9_000, easing = LinearEasing), label = "sunrise")
    if (p <= 0.002f) return
    // Fades in at the very start rather than appearing at once.
    val f = (p * 6f).coerceAtMost(1f)
    Canvas(modifier.fillMaxSize()) {
        val horizon = lerp(Color(0xFF5C1200), Color(0xFFFFA64D), p)
        val sky = lerp(Color(0xFF1E0400), Color(0xFF7A4A2E), p)
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent,
                (0.55f - 0.45f * p) to sky.copy(alpha = 0.6f * p * f),
                1f to horizon.copy(alpha = (0.25f + 0.65f * p) * f),
            ),
            blendMode = BlendMode.Screen,
        )
        // The sun itself, coming up at the bottom.
        val r = size.height * (0.35f + 0.55f * p)
        val c = Offset(size.width / 2f, size.height * (1.25f - 0.35f * p))
        drawCircle(
            Brush.radialGradient(
                listOf(lerp(Color(0xFFB83A00), Color(0xFFFFE0A0), p).copy(alpha = (0.35f + 0.55f * p) * f), Color.Transparent),
                center = c, radius = r,
            ),
            radius = r, center = c, blendMode = BlendMode.Screen,
        )
    }
}
