package app.nightstand.ui

import app.nightstand.i18n.Lang

import app.nightstand.i18n.T

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.nightstand.core.TimeFormat
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min

/** Current time, refreshed on [periodMs] boundaries (1 s for seconds, 60 s for minutes). */
@Composable
fun rememberNow(periodMs: Long = 1_000L): State<ZonedDateTime> =
    produceState(initialValue = ZonedDateTime.now(), periodMs) {
        while (true) {
            value = ZonedDateTime.now()
            val now = System.currentTimeMillis()
            delay(periodMs - now % periodMs + 5)
        }
    }

@Composable
fun rememberIs24h(format: TimeFormat): Boolean {
    val ctx = LocalContext.current
    return when (format) {
        TimeFormat.SYSTEM -> DateFormat.is24HourFormat(ctx)
        TimeFormat.H12 -> false
        TimeFormat.H24 -> true
    }
}

fun formatClock(hour: Int, minute: Int, h24: Boolean): String =
    if (h24) String.format(Locale.US, "%02d:%02d", hour, minute)
    else String.format(Locale.US, "%d:%02d", if (hour % 12 == 0) 12 else hour % 12, minute)

fun formatClock(t: ZonedDateTime, h24: Boolean): String = formatClock(t.hour, t.minute, h24)

fun amPm(hour: Int): String = if (hour < 12) T("AM") else T("PM")

/** "上午 7:10" in Chinese, "7:10 AM" in English: the marker goes in front for Chinese. */
fun formatClockAmPm(hour: Int, minute: Int, h24: Boolean): String {
    val clock = formatClock(hour, minute, h24)
    return when {
        h24 -> clock
        Lang.isZh() -> amPm(hour) + clock
        else -> clock + " " + amPm(hour)
    }
}

fun formatTimeOfDay(millis: Long, h24: Boolean): String {
    val z = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    return formatTimeOfDay(z, h24)
}

fun formatTimeOfDay(z: ZonedDateTime, h24: Boolean): String =
    formatClockAmPm(z.hour, z.minute, h24)

fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
}

fun pattern(p: String): DateTimeFormatter = DateTimeFormatter.ofPattern(Lang.pattern(p), Lang.locale())

fun formatTemp(value: Double): String = "${Math.round(value)}°"

/** Text that grows to fill the space it is given (used for the giant clocks). */
@Composable
fun FitText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    sample: String = text,
    maxSize: TextUnit = 640.sp,
    heightFactor: Float = 1f,
    alignment: Alignment = Alignment.Center,
    /** Moves the text up by this fraction of its size (for fonts with a lot of room above the digits). */
    raiseEm: Float = 0f,
) {
    BoxWithConstraints(modifier, contentAlignment = alignment) {
        val measurer = rememberTextMeasurer(cacheSize = 4)
        val maxW = constraints.maxWidth
        val maxH = constraints.maxHeight
        val boundedW = constraints.hasBoundedWidth
        val boundedH = constraints.hasBoundedHeight
        val fontSize = remember(sample, style, maxW, maxH, heightFactor) {
            val probe = measurer.measure(sample, style.copy(fontSize = 100.sp), softWrap = false, maxLines = 1)
            val sw = if (boundedW && probe.size.width > 0) maxW / probe.size.width.toFloat() else Float.MAX_VALUE
            val sh = if (boundedH && probe.size.height > 0) maxH / (probe.size.height * heightFactor) else Float.MAX_VALUE
            (100f * min(sw, sh)).coerceIn(8f, maxSize.value)
        }
        Text(
            text = text,
            style = style.copy(fontSize = fontSize.sp),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
            modifier = Modifier
                .wrapContentSize(align = alignment, unbounded = true)
                .graphicsLayer { translationY = -raiseEm * fontSize.sp.toPx() },
        )
    }
}

/**
 * How far burn-in protection can move StandBy. Its views are laid out this much bigger than the
 * screen on every side, so moving them never shows a black edge.
 */
val BurnInBleed: Dp = 8.dp

/** Lays the content out [amount] bigger than its space on every side, centred on it. */
fun Modifier.bleed(amount: Dp): Modifier = layout { measurable, constraints ->
    val px = amount.roundToPx()
    val grown = constraints.copy(
        minWidth = constraints.minWidth + 2 * px,
        maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + 2 * px else Constraints.Infinity,
        minHeight = constraints.minHeight + 2 * px,
        maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight + 2 * px else Constraints.Infinity,
    )
    val placeable = measurable.measure(grown)
    val w = (placeable.width - 2 * px).coerceIn(constraints.minWidth, constraints.maxWidth)
    val h = (placeable.height - 2 * px).coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(w, h) { placeable.place(-px, -px) }
}

private val SwitchOn = Color(0xFFF2F2F5)

/** On/off switch in the app's own style: white when on (with a black knob), grey when off. */
@Composable
fun NsSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color(0xFF0B0B0D),
            checkedTrackColor = SwitchOn,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color(0xFFB4B4BE),
            uncheckedTrackColor = Color(0xFF2C2C33),
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

/** Slider in the app's own style: thin white track and a round white knob. Tap or drag to set. */
@Composable
fun NsSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
) {
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val onChange by rememberUpdatedState(onValueChange)
    val knob = 24.dp
    Canvas(
        modifier
            .fillMaxWidth()
            .height(44.dp)
            .pointerInput(valueRange) {
                val r = knob.toPx() / 2f
                fun set(x: Float) {
                    val f = ((x - r) / (size.width - 2 * r)).coerceIn(0f, 1f)
                    onChange(valueRange.start + f * span)
                }
                awaitEachGesture {
                    val down = awaitFirstDown()
                    set(down.position.x)
                    horizontalDrag(down.id) { change ->
                        change.consume()
                        set(change.position.x)
                    }
                }
            },
    ) {
        val r = knob.toPx() / 2f
        val cy = size.height / 2f
        val x = r + (size.width - 2 * r) * fraction
        val track = 6.dp.toPx()
        drawLine(Color(0xFF2C2C33), Offset(r, cy), Offset(size.width - r, cy), track, StrokeCap.Round)
        drawLine(SwitchOn, Offset(r, cy), Offset(x, cy), track, StrokeCap.Round)
        drawCircle(Color.Black.copy(alpha = 0.35f), r + 1.dp.toPx(), Offset(x, cy + 1.dp.toPx()))
        drawCircle(Color.White, r, Offset(x, cy))
    }
}

@Composable
fun Modifier.noRippleClickable(onClick: () -> Unit): Modifier =
    this.clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
    )

/**
 * How far the selfie-camera hole reaches in from the side of the screen (on StandBy the phone is
 * sideways, so the hole is at the middle of the left or right edge). The larger side; 0 dp if none.
 */
@Composable
fun rememberSideCutout(): Dp {
    val insets = androidx.compose.foundation.layout.WindowInsets.displayCutout
    val density = androidx.compose.ui.platform.LocalDensity.current
    val dir = androidx.compose.ui.platform.LocalLayoutDirection.current
    return with(density) { maxOf(insets.getLeft(density, dir), insets.getRight(density, dir)).toDp() }
}

/** A side margin of at least [min] that also keeps content (even after the burn-in shift) off the camera hole. */
fun clearOfCamera(min: Dp, cutout: Dp): Dp = if (cutout > 0.dp) maxOf(min, cutout + 6.dp) else min
