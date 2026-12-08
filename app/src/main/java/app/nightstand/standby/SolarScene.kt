package app.nightstand.standby

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** Debug builds can set a time of day (minutes after midnight) to preview the Solar scene. */
internal object SolarPreview {
    val minutes = MutableStateFlow<Int?>(null)
}

/** Everything the Solar scene needs for one frame. */
internal class SolarState(
    /** Sun height above the horizon, degrees. */
    val elevation: Double,
    /** 0..1 along today's arc (sunrise → sunset), or along the night when below the horizon. */
    val sunFraction: Float,
    val sunUp: Boolean,
    /** Moon phase, 0 = new, 0.5 = full, and where it is on its own arc (null = below the horizon). */
    val moonPhase: Double,
    val moonFraction: Float?,
    /** Seconds, for slow drifting clouds and twinkling stars. */
    val seconds: Double,
)

// --- Sky colours: zenith, middle and horizon, by sun elevation. ----------------------------------

private class Sky(val zenith: Color, val middle: Color, val horizon: Color)

private val SkyKeys: List<Pair<Double, Sky>> = listOf(
    -18.0 to Sky(Color(0xFF01030A), Color(0xFF03071A), Color(0xFF060B22)),
    -12.0 to Sky(Color(0xFF020613), Color(0xFF08112E), Color(0xFF111A40)),
    -7.0 to Sky(Color(0xFF07123A), Color(0xFF1C2660), Color(0xFF3D3470)),
    -3.0 to Sky(Color(0xFF12235A), Color(0xFF3B3F7E), Color(0xFFA15A79)),
    0.0 to Sky(Color(0xFF1C3772), Color(0xFF5D5F99), Color(0xFFF0845A)),
    4.0 to Sky(Color(0xFF2753A0), Color(0xFF8394C6), Color(0xFFFFB06E)),
    10.0 to Sky(Color(0xFF2763BE), Color(0xFF6E9FE0), Color(0xFFD6E2EC)),
    25.0 to Sky(Color(0xFF1D5CC8), Color(0xFF5797EA), Color(0xFFB5D7F8)),
    60.0 to Sky(Color(0xFF1953C2), Color(0xFF4C8FE9), Color(0xFFA6CFF8)),
)

private fun skyAt(elevation: Double): Sky {
    if (elevation <= SkyKeys.first().first) return SkyKeys.first().second
    if (elevation >= SkyKeys.last().first) return SkyKeys.last().second
    for (k in 0 until SkyKeys.lastIndex) {
        val (e0, a) = SkyKeys[k]
        val (e1, b) = SkyKeys[k + 1]
        if (elevation in e0..e1) {
            val f = ((elevation - e0) / (e1 - e0)).toFloat()
            return Sky(lerp(a.zenith, b.zenith, f), lerp(a.middle, b.middle, f), lerp(a.horizon, b.horizon, f))
        }
    }
    return SkyKeys.last().second
}

/** 0 at the horizon and below, rising to 1 by [top] degrees. */
private fun ramp(value: Double, from: Double, to: Double): Float = ((value - from) / (to - from)).coerceIn(0.0, 1.0).toFloat()

// --- Fixed scenery, made once. --------------------------------------------------------------------

private class Star(val x: Float, val y: Float, val r: Float, val bright: Float, val speed: Float, val phase: Float)

private val Stars: List<Star> = Random(11).let { rnd ->
    List(170) {
        val big = rnd.nextFloat() < 0.08f
        Star(
            x = rnd.nextFloat(),
            y = rnd.nextFloat() * rnd.nextFloat() * 0.75f, // more stars higher up
            r = if (big) 1.3f + rnd.nextFloat() * 0.6f else 0.45f + rnd.nextFloat() * 0.6f,
            bright = 0.35f + rnd.nextFloat() * 0.65f,
            speed = 0.4f + rnd.nextFloat() * 1.2f,
            phase = rnd.nextFloat() * 6.28f,
        )
    }
}

private class Cloud(val y: Float, val width: Float, val start: Float, val periodS: Float, val puffs: List<Triple<Float, Float, Float>>)

private val Clouds: List<Cloud> = Random(5).let { rnd ->
    List(5) { i ->
        Cloud(
            y = 0.10f + i * 0.075f + rnd.nextFloat() * 0.05f,
            width = 0.16f + rnd.nextFloat() * 0.14f,
            start = rnd.nextFloat(),
            periodS = 2_400f + rnd.nextFloat() * 2_400f, // 40–80 minutes to cross the sky
            puffs = List(7) {
                val px = rnd.nextFloat() - 0.5f
                Triple(px, (rnd.nextFloat() - 0.6f) * 0.35f * (1f - abs(px)), 0.16f + rnd.nextFloat() * 0.16f)
            },
        )
    }
}

/** A ridge line: heights (0..1) at evenly spaced points, from a few smooth waves. */
private fun ridge(seed: Int, points: Int, roughness: Float): FloatArray {
    val rnd = Random(seed)
    val waves = List(5) { k ->
        Triple(1f + k * 1.7f + rnd.nextFloat(), rnd.nextFloat() * 6.28f, 1f / (1f + k * roughness))
    }
    val total = waves.sumOf { it.third.toDouble() }.toFloat()
    return FloatArray(points) { i ->
        val x = i / (points - 1f) * 2f * PI.toFloat()
        val v = waves.sumOf { (f, p, a) -> (sin(x * f + p) * a).toDouble() }.toFloat()
        (v / total + 1f) / 2f
    }
}

private val FarRidge = ridge(seed = 3, points = 160, roughness = 0.55f)
private val MidRidge = ridge(seed = 9, points = 160, roughness = 0.9f)
private val NearRidge = ridge(seed = 21, points = 160, roughness = 1.6f)

// --- Drawing --------------------------------------------------------------------------------------

/**
 * The Solar scene: sky, sun or moon and stars, drifting clouds, and three mountain ridges.
 * [horizon] is the y of the sun's horizon; the scene fills the whole draw area.
 */
internal fun DrawScope.drawSolarScene(s: SolarState, horizon: Float, left: Float, right: Float, arcH: Float, visibleH: Float) {
    val w = size.width
    val h = size.height
    val sky = skyAt(s.elevation)
    val day = ramp(s.elevation, -6.0, 6.0)
    val golden = (1f - ramp(abs(s.elevation - 2.0), 0.0, 10.0)) // strongest when the sun is near the horizon
    val night = 1f - ramp(s.elevation, -12.0, -4.0)

    // Sky.
    drawRect(
        Brush.verticalGradient(
            0f to sky.zenith,
            0.55f to sky.middle,
            horizon / h to sky.horizon,
            1f to sky.horizon,
        ),
    )

    // Sun position along its arc (below the horizon it sinks behind the hills).
    val f = s.sunFraction.coerceIn(0f, 1f)
    val sunX = left + (right - left) * f
    val sunY = if (s.sunUp) horizon - sin(PI * f).toFloat() * arcH else horizon + sin(PI * f).toFloat() * (visibleH - horizon) * 0.9f
    val sunColor = when {
        s.elevation < 6 -> lerp(Color(0xFFFF6A3A), Color(0xFFFFC56E), ramp(s.elevation, -1.0, 6.0))
        else -> lerp(Color(0xFFFFC56E), Color(0xFFFFF4D6), ramp(s.elevation, 6.0, 30.0))
    }

    // Warm light around the sun; when it is low it spreads along the horizon.
    val glowStrength = if (s.sunUp) 0.30f + 0.35f * golden else 0.55f * ramp(s.elevation, -9.0, 0.0)
    if (glowStrength > 0.01f) {
        val gx = sunX
        val gy = if (s.sunUp) sunY else horizon
        val big = max(w, h) * (0.55f + 0.35f * golden)
        drawRect(
            Brush.radialGradient(
                0f to sunColor.copy(alpha = glowStrength),
                0.35f to sunColor.copy(alpha = glowStrength * 0.35f),
                1f to Color.Transparent,
                center = Offset(gx, gy), radius = big,
            ),
        )
        // A band of warm light along the horizon at sunrise and sunset.
        if (golden > 0.05f) {
            drawRect(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    1f to Color(0xFFFF8A55).copy(alpha = 0.28f * golden),
                    startY = horizon - h * 0.30f, endY = horizon,
                ),
                topLeft = Offset(0f, horizon - h * 0.30f), size = Size(w, h * 0.30f),
            )
        }
    }

    // Stars, twinkling gently.
    if (night > 0.01f) {
        Stars.forEachIndexed { i, st ->
            val tw = 0.72f + 0.28f * sin(s.seconds.toFloat() * st.speed + st.phase)
            val a = (night * st.bright * tw).coerceIn(0f, 1f)
            val c = Offset(st.x * w, st.y * h)
            if (st.r > 1.2f) {
                val halo = st.r.dp.toPx() * 4f
                drawCircle(
                    Brush.radialGradient(listOf(Color(0xFFBFD4FF).copy(alpha = a * 0.30f), Color.Transparent), center = c, radius = halo),
                    radius = halo, center = c,
                )
            }
            drawCircle(Color.White.copy(alpha = a), st.r.dp.toPx(), c)
        }
    }

    // The sun's path: faint dots, and a thin line for the part of the day already gone.
    val path = Path()
    val done = Path()
    val steps = 80
    for (k in 0..steps) {
        val t = k / steps.toFloat()
        val x = left + (right - left) * t
        val y = horizon - sin(PI * t).toFloat() * arcH
        if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        if (s.sunUp && t <= f) { if (k == 0) done.moveTo(x, y) else done.lineTo(x, y) }
    }
    val pathAlpha = 0.10f + 0.16f * day
    drawPath(path, Color.White.copy(alpha = pathAlpha), style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 7.dp.toPx()))))
    if (s.sunUp) drawPath(done, Color.White.copy(alpha = pathAlpha + 0.12f), style = Stroke(1.5.dp.toPx()))

    // Moon.
    s.moonFraction?.let { mf ->
        val mx = left + (right - left) * mf
        val my = horizon - sin(PI * mf).toFloat() * arcH * 0.92f
        val mr = h * 0.042f
        // A pale ghost in daylight, bright at night.
        val vis = 0.30f + 0.70f * (1f - day)
        if (day < 0.98f || s.moonPhase in 0.3..0.7) {
            drawCircle(
                Brush.radialGradient(listOf(Color(0xFFDDE6FF).copy(alpha = 0.20f * (1f - day)), Color.Transparent), center = Offset(mx, my), radius = mr * 5f),
                radius = mr * 5f, center = Offset(mx, my),
            )
            drawMoon(Offset(mx, my), mr, s.moonPhase, vis, darkSide = night)
        }
    }

    // Sun disc with a soft bloom (drawn before the hills, so it sets behind them).
    val sunR = h * 0.05f
    if (s.elevation > -3) {
        drawCircle(
            Brush.radialGradient(listOf(sunColor.copy(alpha = 0.55f), sunColor.copy(alpha = 0f)), center = Offset(sunX, sunY), radius = sunR * 2.6f),
            radius = sunR * 2.6f, center = Offset(sunX, sunY),
        )
        drawCircle(sunColor, sunR, Offset(sunX, sunY))
        drawCircle(
            Brush.radialGradient(listOf(Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0f)), center = Offset(sunX - sunR * 0.15f, sunY - sunR * 0.15f), radius = sunR * 0.9f),
            radius = sunR * 0.9f, center = Offset(sunX - sunR * 0.15f, sunY - sunR * 0.15f),
        )
    }

    // Clouds drifting slowly to the right, lit by the sun.
    val cloudLit = lerp(Color(0xFFFFFFFF), Color(0xFFFFC7A1), golden)
    val cloudShade = lerp(Color(0xFFDDE6F2), Color(0xFFD9849B), golden)
    val cloudNight = Color(0xFF2E3852)
    val cloudAlpha = 0.04f + 0.48f * day + 0.12f * golden
    Clouds.forEach { cl ->
        val travel = ((cl.start + (s.seconds / cl.periodS).toFloat()) % 1f)
        val cw = cl.width * w
        val cx = -cw + travel * (w + 2 * cw)
        val cy = cl.y * h
        cl.puffs.forEach { (px, py, pr) ->
            val r = cw * pr
            val center = Offset(cx + px * cw, cy + py * cw)
            val top = lerp(cloudNight, cloudLit, day)
            val bottom = lerp(cloudNight, cloudShade, day)
            drawCircle(
                Brush.radialGradient(
                    0f to top.copy(alpha = cloudAlpha),
                    0.55f to bottom.copy(alpha = cloudAlpha * 0.55f),
                    1f to Color.Transparent,
                    center = center, radius = r,
                ),
                radius = r, center = center,
            )
        }
    }

    // Mountains: far ridges hazy in the sky's colour, near ones darker.
    val nearBase = lerp(Color(0xFF05070D), Color(0xFF0E1726), day)
    val farColor = lerp(lerp(sky.horizon, sky.middle, 0.45f), Color(0xFF02040A), 0.30f + 0.45f * night)
    val midColor = lerp(farColor, nearBase, 0.55f)
    drawRidge(FarRidge, base = horizon + h * 0.015f, height = h * 0.12f, color = farColor)
    drawRidge(MidRidge, base = horizon + h * 0.07f, height = h * 0.10f, color = midColor)
    drawRidge(NearRidge, base = horizon + h * 0.13f, height = h * 0.08f, color = nearBase, shadeTo = Color(0xFF020306))
}

private fun DrawScope.drawRidge(heights: FloatArray, base: Float, height: Float, color: Color, shadeTo: Color? = null) {
    val w = size.width
    val p = Path().apply {
        moveTo(0f, size.height)
        heights.forEachIndexed { i, v ->
            lineTo(i / (heights.size - 1f) * w, base - v * height)
        }
        lineTo(w, size.height)
        close()
    }
    if (shadeTo == null) {
        drawPath(p, color)
    } else {
        drawPath(p, Brush.verticalGradient(listOf(color, shadeTo), startY = base - height, endY = size.height))
    }
}

/** The moon in its real phase (northern-hemisphere view), with a faint dark side. */
private fun DrawScope.drawMoon(c: Offset, r: Float, phase: Double, alpha: Float, darkSide: Float) {
    if (darkSide > 0.01f) drawCircle(Color(0xFF1A2033).copy(alpha = 0.45f * darkSide), r, c)
    val k = cos(2 * PI * phase).toFloat()
    val ex = r * abs(k)
    val limb = Rect(c, r)
    val terminator = Rect(c.x - ex, c.y - r, c.x + ex, c.y + r)
    val lit = Path().apply {
        if (phase < 0.5) {
            arcTo(limb, -90f, 180f, false)
            arcTo(terminator, 90f, if (k > 0) -180f else 180f, false)
        } else {
            arcTo(limb, 90f, 180f, false)
            arcTo(terminator, 270f, if (k > 0) -180f else 180f, false)
        }
        close()
    }
    drawPath(lit, Color(0xFFF1EEE4).copy(alpha = alpha))
    clipPath(lit) {
        listOf(Triple(-0.3f, -0.25f, 0.22f), Triple(0.25f, 0.1f, 0.16f), Triple(-0.05f, 0.4f, 0.13f)).forEach { (dx, dy, rr) ->
            drawCircle(Color.Black.copy(alpha = 0.06f * alpha), r * rr, Offset(c.x + dx * r, c.y + dy * r))
        }
    }
}
