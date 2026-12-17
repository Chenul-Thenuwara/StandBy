package app.nightstand.standby

import app.nightstand.i18n.T

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nightstand.media.TimerFeed
import app.nightstand.ui.noRippleClickable
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.random.Random

/**
 * Bedtime mode: a black screen with a small, dim clock that drifts to a new spot every few minutes
 * (so nothing burns in). The first tap only wakes StandBy; it doesn't reach what's underneath.
 * A running timer keeps its bar on screen instead.
 */
@Composable
fun BedtimeLayer(controller: StandbyController, h24: Boolean, modifier: Modifier = Modifier) {
    val bedtime by controller.bedtime.collectAsStateWithLifecycle()
    val timer by TimerFeed.timer.collectAsStateWithLifecycle()
    AnimatedVisibility(
        visible = bedtime && timer == null,
        modifier = modifier,
        enter = fadeIn(tween(2_500)),
        exit = fadeOut(tween(300)),
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .noRippleClickable { controller.onTouch() },
        ) {
            val time by produceState(LocalTime.now()) {
                while (true) {
                    value = LocalTime.now()
                    delay(1_000)
                }
            }
            val density = LocalDensity.current
            val rangeX = with(density) { (maxWidth / 2 - 120.dp).roundToPx() }.coerceAtLeast(0)
            val rangeY = with(density) { (maxHeight / 2 - 60.dp).roundToPx() }.coerceAtLeast(0)
            var spot by remember { mutableStateOf(IntOffset.Zero) }
            LaunchedEffect(rangeX, rangeY) {
                while (true) {
                    delay(3 * 60_000L)
                    spot = IntOffset(Random.nextInt(-rangeX, rangeX + 1), Random.nextInt(-rangeY, rangeY + 1))
                }
            }
            val drift by animateIntOffsetAsState(spot, tween(4_000), label = "bedtimeDrift")
            Text(
                time.format(DateTimeFormatter.ofPattern(if (h24) "HH:mm" else "h:mm")),
                color = Color.White.copy(alpha = 0.32f),
                fontSize = 46.sp,
                fontWeight = FontWeight.Light,
                modifier = Modifier.align(Alignment.Center).offset { drift },
            )
        }
    }
}
