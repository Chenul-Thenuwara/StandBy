package app.nightstand.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate

enum class GlyphType {
    PLAY, PAUSE, NEXT, PREVIOUS, BOLT, ALARM, NOTE, VOLUME_LOW, VOLUME_HIGH,
    CHEVRON_DOWN, LOCATION, CHECK, CALENDAR, PHOTO, MOON, CLOSE,
    LYRICS, HOME, MIC, BULB, PLUG, POWER, THERMOSTAT, FAN, LOCK, BLINDS, SPEAKER, TV,
    PHONE, PHONE_DOWN, TIMER, WARNING,
}

/** Small icons drawn in code (24×24 grid), so the app ships no third-party artwork. */
@Composable
fun Glyph(type: GlyphType, modifier: Modifier = Modifier, color: Color = Color.White) {
    Canvas(modifier) { drawGlyph(type, color) }
}

fun DrawScope.drawGlyph(type: GlyphType, color: Color) {
    val s = size.minDimension / 24f
    val ox = (size.width - 24f * s) / 2f
    val oy = (size.height - 24f * s) / 2f
    fun pt(x: Float, y: Float) = Offset(ox + x * s, oy + y * s)
    fun poly(vararg xy: Float): Path = Path().apply {
        moveTo(ox + xy[0] * s, oy + xy[1] * s)
        var i = 2
        while (i < xy.size) {
            lineTo(ox + xy[i] * s, oy + xy[i + 1] * s)
            i += 2
        }
        close()
    }
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float = 2f) =
        drawLine(color, pt(x1, y1), pt(x2, y2), strokeWidth = w * s, cap = StrokeCap.Round)
    val soft = Stroke(width = 1.6f * s, join = StrokeJoin.Round)

    when (type) {
        GlyphType.PLAY -> {
            val p = poly(7.5f, 5f, 19.5f, 12f, 7.5f, 19f)
            drawPath(p, color, style = Fill)
            drawPath(p, color, style = soft)
        }
        GlyphType.PAUSE -> {
            drawRoundRect(color, pt(6.5f, 5f), Size(4f * s, 14f * s), CornerRadius(1.3f * s))
            drawRoundRect(color, pt(13.5f, 5f), Size(4f * s, 14f * s), CornerRadius(1.3f * s))
        }
        GlyphType.NEXT -> {
            listOf(poly(3.5f, 6.5f, 12f, 12f, 3.5f, 17.5f), poly(12f, 6.5f, 20.5f, 12f, 12f, 17.5f)).forEach {
                drawPath(it, color, style = Fill)
                drawPath(it, color, style = soft)
            }
        }
        GlyphType.PREVIOUS -> {
            listOf(poly(20.5f, 6.5f, 12f, 12f, 20.5f, 17.5f), poly(12f, 6.5f, 3.5f, 12f, 12f, 17.5f)).forEach {
                drawPath(it, color, style = Fill)
                drawPath(it, color, style = soft)
            }
        }
        GlyphType.BOLT -> {
            val p = poly(13.5f, 2f, 4.5f, 13.5f, 11f, 13.5f, 10f, 22f, 19.5f, 10f, 13f, 10f)
            drawPath(p, color, style = Fill)
        }
        GlyphType.ALARM -> {
            drawCircle(color, 7.2f * s, pt(12f, 13f), style = Stroke(2f * s))
            line(12f, 13f, 12f, 9.2f)
            line(12f, 13f, 14.6f, 14.6f)
            line(3.6f, 6.4f, 6.6f, 3.6f)
            line(20.4f, 6.4f, 17.4f, 3.6f)
            line(7.2f, 20f, 6f, 21.6f)
            line(16.8f, 20f, 18f, 21.6f)
        }
        GlyphType.WARNING -> {
            drawPath(poly(12f, 3f, 22f, 20.5f, 2f, 20.5f), color)
            drawRoundRect(Color.Black.copy(alpha = 0.85f), pt(11f, 8.6f), Size(2f * s, 6.6f * s), CornerRadius(1f * s))
            drawCircle(Color.Black.copy(alpha = 0.85f), 1.2f * s, pt(12f, 17.6f))
        }
        GlyphType.TIMER -> {
            drawCircle(color, 7.6f * s, pt(12f, 13.4f), style = Stroke(2f * s))
            line(12f, 13.4f, 12f, 9f)
            line(9.6f, 2.8f, 14.4f, 2.8f)
            line(12f, 2.8f, 12f, 5.4f)
            line(18.2f, 6.2f, 19.6f, 4.8f)
        }
        GlyphType.NOTE -> {
            drawCircle(color, 3f * s, pt(8f, 17.5f))
            drawRect(color, pt(9.6f, 4.5f), Size(1.8f * s, 13f * s))
            drawPath(poly(9.6f, 4.5f, 19f, 2.5f, 19f, 6.2f, 11.4f, 7.9f), color)
            drawCircle(color, 3f * s, pt(17.2f, 15.5f))
            drawRect(color, pt(17.2f, 3f), Size(1.8f * s, 12.5f * s))
        }
        GlyphType.VOLUME_LOW, GlyphType.VOLUME_HIGH -> {
            drawPath(poly(3f, 9.5f, 7f, 9.5f, 12f, 5f, 12f, 19f, 7f, 14.5f, 3f, 14.5f), color)
            drawArc(color, -50f, 100f, false, pt(9.5f, 8.5f), Size(7f * s, 7f * s), style = Stroke(2f * s, cap = StrokeCap.Round))
            if (type == GlyphType.VOLUME_HIGH) {
                drawArc(color, -50f, 100f, false, pt(7f, 5f), Size(14f * s, 14f * s), style = Stroke(2f * s, cap = StrokeCap.Round))
            }
        }
        GlyphType.CHEVRON_DOWN -> {
            line(5.5f, 9f, 12f, 15.5f, 2.6f)
            line(12f, 15.5f, 18.5f, 9f, 2.6f)
        }
        GlyphType.PHONE, GlyphType.PHONE_DOWN -> {
            // A handset: drawn level with its ear and mouth pieces up, then turned (tilted for a
            // call, upside down for hanging up).
            rotate(if (type == GlyphType.PHONE) 45f else 180f, pt(12f, 12f)) {
                val arch = Path().apply {
                    moveTo(ox + 4.6f * s, oy + 13.2f * s)
                    quadraticTo(ox + 12f * s, oy + 18.6f * s, ox + 19.4f * s, oy + 13.2f * s)
                }
                drawPath(arch, color, style = Stroke(3.4f * s, cap = StrokeCap.Round))
                drawRoundRect(color, pt(2.6f, 8.4f), Size(5.2f * s, 6f * s), CornerRadius(1.8f * s))
                drawRoundRect(color, pt(16.2f, 8.4f), Size(5.2f * s, 6f * s), CornerRadius(1.8f * s))
            }
        }
        GlyphType.CLOSE -> {
            line(6f, 6f, 18f, 18f, 2.4f)
            line(18f, 6f, 6f, 18f, 2.4f)
        }
        GlyphType.LOCATION -> drawPath(poly(20f, 4f, 4f, 11f, 11f, 13f, 13f, 20f), color)
        GlyphType.CHECK -> {
            line(5f, 12.5f, 10f, 17.5f, 2.6f)
            line(10f, 17.5f, 19f, 7f, 2.6f)
        }
        GlyphType.CALENDAR -> {
            drawRoundRect(color, pt(3.5f, 5f), Size(17f * s, 15.5f * s), CornerRadius(3f * s), style = Stroke(1.9f * s))
            line(3.5f, 9.5f, 20.5f, 9.5f, 1.9f)
            line(8f, 3f, 8f, 6.5f)
            line(16f, 3f, 16f, 6.5f)
        }
        GlyphType.PHOTO -> {
            drawRoundRect(color, pt(3f, 5f), Size(18f * s, 14f * s), CornerRadius(3f * s), style = Stroke(1.9f * s))
            drawPath(poly(5.5f, 17f, 10f, 11.5f, 13.5f, 15f, 15.5f, 13f, 18.5f, 17f), color)
            drawCircle(color, 1.6f * s, pt(16f, 8.8f))
        }
        GlyphType.MOON -> {
            val outer = Path().apply { addOval(androidx.compose.ui.geometry.Rect(pt(12f, 12f), 8.5f * s)) }
            val cut = Path().apply { addOval(androidx.compose.ui.geometry.Rect(pt(16.5f, 8f), 7.5f * s)) }
            drawPath(Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, outer, cut), color)
        }
        GlyphType.LYRICS -> {
            // A speech bubble with two lines of text.
            drawRoundRect(color, pt(3f, 4f), Size(18f * s, 13f * s), CornerRadius(4f * s), style = Stroke(1.9f * s))
            drawPath(poly(7f, 16.5f, 7f, 21f, 12f, 16.5f), color)
            line(7f, 9f, 17f, 9f, 1.9f)
            line(7f, 12.5f, 13.5f, 12.5f, 1.9f)
        }
        GlyphType.HOME -> {
            val roof = Path().apply {
                moveTo(ox + 3f * s, oy + 11.5f * s); lineTo(ox + 12f * s, oy + 3.5f * s); lineTo(ox + 21f * s, oy + 11.5f * s)
            }
            drawPath(roof, color, style = Stroke(2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
            val body = Path().apply {
                moveTo(ox + 5.5f * s, oy + 9.5f * s); lineTo(ox + 5.5f * s, oy + 20f * s); lineTo(ox + 18.5f * s, oy + 20f * s)
                lineTo(ox + 18.5f * s, oy + 9.5f * s)
            }
            drawPath(body, color, style = Stroke(2f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawRoundRect(color, pt(10f, 13.5f), Size(4f * s, 6.5f * s), CornerRadius(1f * s))
        }
        GlyphType.MIC -> {
            drawRoundRect(color, pt(8.5f, 2.5f), Size(7f * s, 12f * s), CornerRadius(3.5f * s))
            drawArc(color, 0f, 180f, false, pt(5f, 6.5f), Size(14f * s, 11.5f * s), style = Stroke(2f * s, cap = StrokeCap.Round))
            line(12f, 18.2f, 12f, 21.5f, 2f)
            line(8.5f, 21.5f, 15.5f, 21.5f, 2f)
        }
        GlyphType.BULB -> {
            drawCircle(color, 6.2f * s, pt(12f, 9.5f), style = Stroke(1.9f * s))
            drawPath(poly(8.8f, 14.5f, 15.2f, 14.5f, 14.4f, 17f, 9.6f, 17f), color)
            line(9.6f, 19f, 14.4f, 19f, 1.9f)
            line(10.6f, 21.2f, 13.4f, 21.2f, 1.9f)
        }
        GlyphType.PLUG -> {
            drawRoundRect(color, pt(6f, 7.5f), Size(12f * s, 8.5f * s), CornerRadius(3f * s), style = Stroke(1.9f * s))
            line(9.5f, 3f, 9.5f, 7.5f, 1.9f)
            line(14.5f, 3f, 14.5f, 7.5f, 1.9f)
            line(12f, 16f, 12f, 21f, 1.9f)
        }
        GlyphType.POWER -> {
            drawArc(color, -60f, 300f, false, pt(4.5f, 5f), Size(15f * s, 15f * s), style = Stroke(2.2f * s, cap = StrokeCap.Round))
            line(12f, 3f, 12f, 11f, 2.2f)
        }
        GlyphType.THERMOSTAT -> {
            drawRoundRect(color, pt(9.5f, 2.5f), Size(5f * s, 12.5f * s), CornerRadius(2.5f * s), style = Stroke(1.8f * s))
            drawCircle(color, 4.2f * s, pt(12f, 17.5f), style = Stroke(1.8f * s))
            drawCircle(color, 2.2f * s, pt(12f, 17.5f))
            line(12f, 8f, 12f, 15f, 1.8f)
        }
        GlyphType.FAN -> {
            for (k in 0 until 3) {
                val a = Math.toRadians(k * 120.0 - 90.0)
                val c = pt(12f + 4.6f * kotlin.math.cos(a).toFloat(), 12f + 4.6f * kotlin.math.sin(a).toFloat())
                drawCircle(color, 3.6f * s, c)
            }
        }
        GlyphType.LOCK -> {
            drawRoundRect(color, pt(5f, 10.5f), Size(14f * s, 10.5f * s), CornerRadius(2.5f * s))
            drawArc(color, 180f, 180f, false, pt(7.8f, 3.5f), Size(8.4f * s, 9f * s), style = Stroke(2f * s))
            line(7.8f, 8f, 7.8f, 10.5f, 2f)
            line(16.2f, 8f, 16.2f, 10.5f, 2f)
        }
        GlyphType.BLINDS -> {
            line(3.5f, 4f, 20.5f, 4f, 2.2f)
            for (y in listOf(7.5f, 10.5f, 13.5f, 16.5f)) line(5f, y, 19f, y, 1.7f)
            line(12f, 16.5f, 12f, 20.5f, 1.5f)
        }
        GlyphType.SPEAKER -> {
            drawRoundRect(color, pt(6f, 2.5f), Size(12f * s, 19f * s), CornerRadius(3f * s), style = Stroke(1.9f * s))
            drawCircle(color, 3.4f * s, pt(12f, 14.5f), style = Stroke(1.8f * s))
            drawCircle(color, 1.2f * s, pt(12f, 7f))
        }
        GlyphType.TV -> {
            drawRoundRect(color, pt(2.5f, 5f), Size(19f * s, 12.5f * s), CornerRadius(2.5f * s), style = Stroke(1.9f * s))
            line(8f, 20.5f, 16f, 20.5f, 1.9f)
        }
    }
}
