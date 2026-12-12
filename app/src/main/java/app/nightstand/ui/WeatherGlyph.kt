package app.nightstand.ui

import app.nightstand.i18n.T

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class Sky { CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, SNOW, STORM }

/** WMO weather code (Open-Meteo) to a simple sky type. */
fun skyFor(code: Int): Sky = when (code) {
    0, 1 -> Sky.CLEAR
    2 -> Sky.PARTLY
    3 -> Sky.CLOUDY
    45, 48 -> Sky.FOG
    in 51..57 -> Sky.DRIZZLE
    in 61..67, in 80..82 -> Sky.RAIN
    in 71..77, 85, 86 -> Sky.SNOW
    in 95..99 -> Sky.STORM
    else -> Sky.CLOUDY
}

fun weatherLabel(code: Int, isDay: Boolean): String = T(when (skyFor(code)) {
    Sky.CLEAR -> when {
        code == 1 && isDay -> "Mostly Sunny"
        code == 1 -> "Mostly Clear"
        isDay -> "Sunny"
        else -> "Clear"
    }
    Sky.PARTLY -> "Partly Cloudy"
    Sky.CLOUDY -> "Cloudy"
    Sky.FOG -> "Fog"
    Sky.DRIZZLE -> "Drizzle"
    Sky.RAIN -> if (code in 80..82) "Showers" else "Rain"
    Sky.SNOW -> "Snow"
    Sky.STORM -> "Thunderstorms"
})

@Composable
fun WeatherGlyph(code: Int, isDay: Boolean, modifier: Modifier = Modifier) {
    Canvas(modifier) { drawWeather(skyFor(code), isDay) }
}

private val SunColor = Color(0xFFFFC94D)
private val MoonColor = Color(0xFFE9E6F5)
private val CloudColor = Color(0xFFEEF1F6)
private val CloudShade = Color(0xFFA9B0BC)
private val RainColor = Color(0xFF5BB4FF)
private val BoltColor = Color(0xFFFFD34D)

fun DrawScope.drawWeather(sky: Sky, isDay: Boolean) {
    val w = size.minDimension
    val c = center

    fun sun(at: Offset, r: Float) {
        drawCircle(SunColor, r, at)
        for (i in 0 until 8) {
            val a = i * (PI.toFloat() / 4f)
            val dir = Offset(cos(a), sin(a))
            drawLine(SunColor, at + dir * (r * 1.45f), at + dir * (r * 1.9f), strokeWidth = r * 0.28f, cap = StrokeCap.Round)
        }
    }

    fun moon(at: Offset, r: Float) {
        val disc = Path().apply { addOval(Rect(at, r)) }
        val cut = Path().apply { addOval(Rect(at + Offset(r * 0.55f, -r * 0.45f), r * 0.85f)) }
        drawPath(Path.combine(PathOperation.Difference, disc, cut), MoonColor)
    }

    fun cloud(at: Offset, width: Float, color: Color) {
        val h = width * 0.5f
        val left = at.x - width / 2f
        val bottom = at.y + h * 0.45f
        drawRoundRect(color, Offset(left, bottom - h * 0.5f), Size(width, h * 0.5f), CornerRadius(h * 0.25f))
        drawCircle(color, width * 0.22f, Offset(left + width * 0.30f, bottom - h * 0.46f))
        drawCircle(color, width * 0.28f, Offset(left + width * 0.57f, bottom - h * 0.62f))
        drawCircle(color, width * 0.17f, Offset(left + width * 0.82f, bottom - h * 0.38f))
    }

    fun skyBody(at: Offset, r: Float) = if (isDay) sun(at, r) else moon(at, r * 1.35f)

    when (sky) {
        Sky.CLEAR -> skyBody(c, w * 0.21f)
        Sky.PARTLY -> {
            skyBody(c + Offset(-w * 0.14f, -w * 0.13f), w * 0.15f)
            cloud(c + Offset(w * 0.06f, w * 0.08f), w * 0.74f, CloudColor)
        }
        Sky.CLOUDY -> {
            cloud(c + Offset(-w * 0.12f, -w * 0.12f), w * 0.56f, CloudShade)
            cloud(c + Offset(w * 0.05f, w * 0.07f), w * 0.78f, CloudColor)
        }
        Sky.FOG -> {
            cloud(c + Offset(0f, -w * 0.12f), w * 0.7f, CloudShade)
            for (i in 0..2) {
                val y = c.y + w * (0.12f + i * 0.12f)
                drawLine(CloudColor, Offset(c.x - w * 0.36f + i * w * 0.05f, y), Offset(c.x + w * 0.36f - i * w * 0.04f, y), strokeWidth = w * 0.06f, cap = StrokeCap.Round)
            }
        }
        Sky.DRIZZLE, Sky.RAIN, Sky.SNOW, Sky.STORM -> {
            cloud(c + Offset(0f, -w * 0.14f), w * 0.8f, CloudColor)
            val top = c.y + w * 0.16f
            when (sky) {
                Sky.DRIZZLE -> for (i in -1..1) drawCircle(RainColor, w * 0.035f, Offset(c.x + i * w * 0.18f, top + w * 0.1f + (i % 2) * w * 0.05f))
                Sky.RAIN -> for (i in -1..1) {
                    val x = c.x + i * w * 0.18f
                    drawLine(RainColor, Offset(x + w * 0.04f, top), Offset(x - w * 0.04f, top + w * 0.2f), strokeWidth = w * 0.055f, cap = StrokeCap.Round)
                }
                Sky.SNOW -> for (i in -1..1) {
                    val center = Offset(c.x + i * w * 0.18f, top + w * 0.12f + (i % 2) * w * 0.05f)
                    for (k in 0 until 3) {
                        val a = k * (PI.toFloat() / 3f)
                        val d = Offset(cos(a), sin(a)) * (w * 0.06f)
                        drawLine(CloudColor, center - d, center + d, strokeWidth = w * 0.025f, cap = StrokeCap.Round)
                    }
                }
                else -> {
                    val bolt = Path().apply {
                        moveTo(c.x + w * 0.04f, top - w * 0.04f)
                        lineTo(c.x - w * 0.10f, top + w * 0.14f)
                        lineTo(c.x - w * 0.01f, top + w * 0.14f)
                        lineTo(c.x - w * 0.06f, top + w * 0.30f)
                        lineTo(c.x + w * 0.11f, top + w * 0.08f)
                        lineTo(c.x + w * 0.02f, top + w * 0.08f)
                        close()
                    }
                    drawPath(bolt, BoltColor)
                }
            }
        }
    }
}
