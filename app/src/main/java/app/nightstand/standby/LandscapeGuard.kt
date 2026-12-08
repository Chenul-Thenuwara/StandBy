package app.nightstand.standby

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nightstand.core.PostureMonitor

/**
 * StandBy is always landscape. If Android lays the window out upright anyway (HyperOS sometimes
 * does, for a moment or until the screen next turns), the screen is laid out in a landscape box and
 * drawn turned a quarter, so it still reads the right way up on a phone standing on its side.
 * Touches turn with it. The tree is the same either way, so nothing on screen resets.
 */
@Composable
fun LandscapeGuard(content: @Composable () -> Unit) {
    val posture by PostureMonitor.state.collectAsStateWithLifecycle()
    // Top of the phone to the left (+1): turn clockwise; to the right (-1): anticlockwise.
    val turn = if (posture.side < 0) -90f else 90f
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val upright = constraints.hasBoundedWidth && constraints.hasBoundedHeight &&
            constraints.maxHeight > constraints.maxWidth
        Box(
            Modifier
                .layout { measurable, c ->
                    val w = c.maxWidth
                    val h = c.maxHeight
                    val placeable = measurable.measure(if (upright) Constraints.fixed(h, w) else c)
                    layout(w, h) {
                        placeable.place((w - placeable.width) / 2, (h - placeable.height) / 2)
                    }
                }
                .graphicsLayer { rotationZ = if (upright) turn else 0f },
        ) {
            content()
        }
    }
}