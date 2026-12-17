package app.nightstand.standby

import app.nightstand.i18n.T

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nightstand.media.AlarmFeed
import app.nightstand.media.CallFeed
import app.nightstand.media.RunningTimer
import app.nightstand.media.TimerFeed
import app.nightstand.ui.Glyph
import app.nightstand.ui.GlyphType
import app.nightstand.ui.noRippleClickable
import kotlinx.coroutines.delay

private val TimerOrange = Color(0xFFFF9F0A)
private val ButtonGrey = Color(0xFF3A3A3C)

/**
 * A clock app's timer counting down, as a bar along the top of StandBy with its time left and the
 * clock app's own Pause / Resume, +1 min and Reset. When it runs out, AlarmLayer takes over.
 */
@Composable
fun TimerLayer(controller: StandbyController, modifier: Modifier = Modifier) {
    val timer by TimerFeed.timer.collectAsStateWithLifecycle()
    val alarm by AlarmFeed.alarm.collectAsStateWithLifecycle()
    val call by CallFeed.call.collectAsStateWithLifecycle()
    val last = rememberLastNonNull(timer)
    // Below the call bar while a call is going on.
    val top by animateDpAsState(if (call?.ringing == false) 76.dp else 12.dp, label = "timerTop")

    Box(modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = timer != null && alarm == null,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = top),
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
        ) {
            last?.let { TimerBar(it, controller) }
        }
    }
}

@Composable
private fun TimerBar(t: RunningTimer, controller: StandbyController) {
    val left by produceState(t.leftAt(System.currentTimeMillis()), t) {
        while (true) {
            val now = System.currentTimeMillis()
            value = t.leftAt(now)
            if (t.paused) break
            // Tick just after each whole second, so the digits change in step with the clock app.
            delay(((value - 1) % 1000 + 1).coerceIn(50, 1000))
        }
    }
    val endingSoon = !t.paused && left <= 10_000
    Row(
        Modifier
            .widthIn(max = 600.dp)
            .clip(RoundedCornerShape(50))
            .background(Color(0xFF241A0C))
            .noRippleClickable { controller.openPendingIntent(t.open, t.packageName) }
            .padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(TimerOrange.copy(alpha = 0.18f)).padding(9.dp),
        ) {
            Glyph(GlyphType.TIMER, Modifier.fillMaxSize(), TimerOrange)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.widthIn(min = 130.dp, max = 300.dp)) {
            val name = t.label.ifBlank { T("Timer") }
            Text(
                buildString {
                    append(name)
                    if (t.paused) append(T(" · Paused"))
                    if (t.others > 0) append(T(" · ${t.others} more"))
                },
                color = TimerOrange, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                formatTimeLeft(left),
                color = if (endingSoon) TimerOrange else Color.White.copy(alpha = if (t.paused) 0.6f else 1f),
                fontSize = 34.sp, fontWeight = FontWeight.SemiBold, lineHeight = 38.sp, maxLines = 1,
                style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
            )
        }
        Spacer(Modifier.width(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val toggle = if (t.paused) t.resume else t.pause
            if (toggle != null) {
                RoundButton(if (t.paused) TimerOrange else ButtonGrey, onClick = { controller.sendCallAction(toggle) }) {
                    Glyph(
                        if (t.paused) GlyphType.PLAY else GlyphType.PAUSE, Modifier.fillMaxSize(),
                        if (t.paused) Color.Black else Color.White,
                    )
                }
            }
            val add = t.addTime
            if (!t.paused && add != null) {
                RoundButton(ButtonGrey, onClick = { controller.sendCallAction(add) }) {
                    Text("+1", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            val stop = t.stop
            if (stop != null) {
                RoundButton(ButtonGrey, onClick = { controller.sendCallAction(stop) }) {
                    Glyph(GlyphType.CLOSE, Modifier.fillMaxSize(), Color.White)
                }
            }
        }
    }
}

@Composable
private fun RoundButton(color: Color, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.size(52.dp).clip(CircleShape).background(color).noRippleClickable(onClick).padding(14.dp),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** 4:05 or 1:04:05, rounded up like a clock app's timer (it shows 0:01 until the very end). */
private fun formatTimeLeft(ms: Long): String {
    val total = (ms + 999) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
