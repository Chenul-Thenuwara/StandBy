package app.nightstand.standby

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.withFrameMillis
import app.nightstand.data.AlertKind
import app.nightstand.data.WeatherAlert
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin

/** Everything the Weather card can look like: the sky for each kind of weather, and each warning. */
enum class Scene {
    CLEAR_DAY, CLEAR_NIGHT, PARTLY_DAY, PARTLY_NIGHT, CLOUDY, FOG, DRIZZLE, RAIN, FREEZING, SNOW, STORM, HAIL,
    TSUNAMI, CYCLONE, EARTHQUAKE, VOLCANO, WILDFIRE, FLOOD, LANDSLIDE, HURRICANE_WIND, BLIZZARD, HEAT, COLD, GALE,
}

/** The scene for a WMO weather code (Open-Meteo), unless a warning takes over. */
fun sceneFor(code: Int, isDay: Boolean, alert: WeatherAlert?): Scene {
    alert?.let {
        return when (it.kind) {
            AlertKind.TSUNAMI -> Scene.TSUNAMI
            AlertKind.CYCLONE -> Scene.CYCLONE
            AlertKind.EARTHQUAKE -> Scene.EARTHQUAKE
            AlertKind.VOLCANO -> Scene.VOLCANO
            AlertKind.WILDFIRE -> Scene.WILDFIRE
            AlertKind.FLOOD -> Scene.FLOOD
            AlertKind.LANDSLIDE -> Scene.LANDSLIDE
            AlertKind.HURRICANE_WIND -> Scene.HURRICANE_WIND
            AlertKind.BLIZZARD -> Scene.BLIZZARD
            AlertKind.HEAT -> Scene.HEAT
            AlertKind.COLD -> Scene.COLD
            AlertKind.GALE -> Scene.GALE
        }
    }
    return when (code) {
        0, 1 -> if (isDay) Scene.CLEAR_DAY else Scene.CLEAR_NIGHT
        2 -> if (isDay) Scene.PARTLY_DAY else Scene.PARTLY_NIGHT
        3 -> Scene.CLOUDY
        45, 48 -> Scene.FOG
        51, 53, 55 -> Scene.DRIZZLE
        56, 57, 66, 67 -> Scene.FREEZING
        in 61..65, in 80..82 -> Scene.RAIN
        in 71..77, 85, 86 -> Scene.SNOW
        95 -> Scene.STORM
        96, 99 -> Scene.HAIL
        else -> Scene.CLOUDY
    }
}

/**
 * The Weather card's background: a sky drawn for [scene], gently moving. With [animate] off (at
 * night, when the screen should stay still) it's drawn once, as a still picture.
 */
@Composable
fun WeatherScene(scene: Scene, isDay: Boolean, animate: Boolean, modifier: Modifier = Modifier) {
    val time by produceState(12.5f, animate) {
        if (!animate) return@produceState
        val start = withFrameMillis { it }
        while (true) {
            withFrameMillis { value = 12.5f + (it - start) / 1000f }
        }
    }
    Canvas(modifier) {
        drawScene(scene, isDay, time)
        // Darker at the top and bottom, so white text reads on any sky.
        drawRect(
            Brush.verticalGradient(
                0f to Color.Black.copy(alpha = 0.22f), 0.35f to Color.Transparent,
                0.7f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.34f),
            ),
        )
    }
}

// --- Drawing ------------------------------------------------------------------------------------

/** A steady pseudo-random number in 0..1 for item [i], property [k]. */
private fun rnd(i: Int, k: Int = 0): Float {
    val v = sin(i * 12.9898f + k * 78.233f) * 43758.547f
    return v - floor(v)
}

private fun wrap(v: Float, max: Float): Float = ((v % max) + max) % max

private fun DrawScope.sky(top: Color, middle: Color, bottom: Color) = drawRect(Brush.verticalGradient(listOf(top, middle, bottom)))

private fun DrawScope.drawScene(scene: Scene, isDay: Boolean, t: Float) {
    val w = size.width
    val h = size.height
    when (scene) {
        Scene.CLEAR_DAY -> {
            sky(Color(0xFF1C5FC4), Color(0xFF4A93E6), Color(0xFF8CC4F5))
            sun(Offset(w * 0.8f, h * 0.2f), h * 0.11f, t)
            clouds(t, count = 2, y = 0.62f, scale = 0.7f, color = Color.White.copy(alpha = 0.35f), speed = 6f)
        }
        Scene.CLEAR_NIGHT -> {
            sky(Color(0xFF050B1F), Color(0xFF0E1A3D), Color(0xFF1E2C58))
            stars(t, 60)
            moon(Offset(w * 0.8f, h * 0.2f), h * 0.085f)
        }
        Scene.PARTLY_DAY -> {
            sky(Color(0xFF2A6CD0), Color(0xFF5DA3EC), Color(0xFF9BCBF2))
            sun(Offset(w * 0.78f, h * 0.2f), h * 0.1f, t)
            clouds(t, count = 4, y = 0.3f, scale = 1f, color = Color.White.copy(alpha = 0.9f), speed = 9f)
        }
        Scene.PARTLY_NIGHT -> {
            sky(Color(0xFF070E26), Color(0xFF132048), Color(0xFF26335E))
            stars(t, 40)
            moon(Offset(w * 0.78f, h * 0.2f), h * 0.08f)
            clouds(t, count = 4, y = 0.3f, scale = 1f, color = Color(0xFF8E9AB8).copy(alpha = 0.55f), speed = 7f)
        }
        Scene.CLOUDY -> {
            sky(Color(0xFF4F5D72), Color(0xFF7787A0), Color(0xFF97A5B9))
            clouds(t, count = 5, y = 0.15f, scale = 1.3f, color = Color(0xFFB6C0CF).copy(alpha = 0.7f), speed = 5f, seed = 3)
            clouds(t, count = 4, y = 0.4f, scale = 1.1f, color = Color(0xFFDDE3EC).copy(alpha = 0.6f), speed = 9f, seed = 9)
        }
        Scene.FOG -> {
            sky(Color(0xFF6E7884), Color(0xFF9AA3AD), Color(0xFFC3C9CF))
            fog(t)
        }
        Scene.DRIZZLE -> {
            sky(Color(0xFF465568), Color(0xFF6B7B90), Color(0xFF8C9AAD))
            clouds(t, count = 5, y = 0.12f, scale = 1.2f, color = Color(0xFFA9B4C4).copy(alpha = 0.7f), speed = 6f)
            rain(t, count = 45, speed = 0.55f, length = 0.025f, slant = 0.05f, color = Color(0xFFCFE3FF).copy(alpha = 0.5f), width = 1.6f)
        }
        Scene.RAIN -> {
            sky(Color(0xFF2B3646), Color(0xFF465568), Color(0xFF63738A))
            clouds(t, count = 5, y = 0.08f, scale = 1.4f, color = Color(0xFF7C889A).copy(alpha = 0.8f), speed = 7f)
            rain(t, count = 90, speed = 1.3f, length = 0.07f, slant = 0.12f, color = Color(0xFFB9D6FF).copy(alpha = 0.55f), width = 2f)
            splashes(t, 14)
        }
        Scene.FREEZING -> {
            sky(Color(0xFF3B5368), Color(0xFF6C8CA6), Color(0xFFA9C4D8))
            clouds(t, count = 5, y = 0.1f, scale = 1.3f, color = Color(0xFFC7D7E4).copy(alpha = 0.65f), speed = 6f)
            rain(t, count = 70, speed = 1.1f, length = 0.05f, slant = 0.1f, color = Color(0xFFE6F4FF).copy(alpha = 0.6f), width = 1.8f)
            ice(t)
        }
        Scene.SNOW -> {
            sky(Color(0xFF5B7193), Color(0xFF8DA2C2), Color(0xFFC7D4E6))
            clouds(t, count = 4, y = 0.1f, scale = 1.3f, color = Color.White.copy(alpha = 0.45f), speed = 5f)
            snow(t, count = 70, speed = 0.16f, sway = 0.03f, windX = 0.02f)
        }
        Scene.STORM, Scene.HAIL -> {
            sky(Color(0xFF15121F), Color(0xFF2A2540), Color(0xFF433C5C))
            lightning(t, period = 6.5f)
            clouds(t, count = 6, y = 0.05f, scale = 1.5f, color = Color(0xFF5A5372).copy(alpha = 0.85f), speed = 10f)
            rain(t, count = 100, speed = 1.6f, length = 0.08f, slant = 0.18f, color = Color(0xFFC3C8F0).copy(alpha = 0.5f), width = 2f)
            if (scene == Scene.HAIL) hail(t)
        }
        Scene.TSUNAMI -> tsunami(t)
        Scene.CYCLONE -> cyclone(t)
        Scene.EARTHQUAKE -> earthquake(t)
        Scene.VOLCANO -> volcano(t)
        Scene.WILDFIRE -> wildfire(t)
        Scene.FLOOD -> {
            sky(Color(0xFF26323F), Color(0xFF3E4F61), Color(0xFF586A7E))
            clouds(t, count = 5, y = 0.06f, scale = 1.4f, color = Color(0xFF6D7C8E).copy(alpha = 0.8f), speed = 7f)
            rain(t, count = 80, speed = 1.4f, length = 0.07f, slant = 0.1f, color = Color(0xFFB9D6FF).copy(alpha = 0.5f), width = 2f)
            house(Offset(w * 0.68f, h * 0.62f), h * 0.2f)
            water(t, level = 0.6f, color = Color(0xFF5E6B5C), crest = Color(0xFFC9D2C0))
            debris(t)
        }
        Scene.LANDSLIDE -> landslide(t)
        Scene.HURRICANE_WIND -> {
            sky(Color(0xFF1E2A33), Color(0xFF34444F), Color(0xFF51626C))
            clouds(t, count = 6, y = 0.08f, scale = 1.3f, color = Color(0xFF5E6E79).copy(alpha = 0.9f), speed = 55f)
            rain(t, count = 90, speed = 1.5f, length = 0.06f, slant = 0.9f, color = Color(0xFFCFE0EA).copy(alpha = 0.45f), width = 1.8f)
            wind(t, count = 14, speed = 1.4f, color = Color.White.copy(alpha = 0.55f))
            leaves(t, 10, 1.5f)
        }
        Scene.GALE -> {
            sky(Color(0xFF3F5466), Color(0xFF627A8E), Color(0xFF8CA2B3))
            clouds(t, count = 5, y = 0.12f, scale = 1.1f, color = Color(0xFFC9D3DC).copy(alpha = 0.6f), speed = 35f)
            wind(t, count = 10, speed = 0.9f, color = Color.White.copy(alpha = 0.6f))
            leaves(t, 8, 1f)
        }
        Scene.BLIZZARD -> {
            sky(Color(0xFF8193A8), Color(0xFFB7C4D3), Color(0xFFE3E9F0))
            snow(t, count = 140, speed = 0.35f, sway = 0.01f, windX = 0.6f)
            wind(t, count = 8, speed = 1.2f, color = Color.White.copy(alpha = 0.5f))
        }
        Scene.HEAT -> heat(t)
        Scene.COLD -> cold(t)
    }
}

// --- Sky pieces -----------------------------------------------------------------------------------

private fun DrawScope.sun(at: Offset, r: Float, t: Float) {
    drawCircle(Brush.radialGradient(listOf(Color(0x66FFE7A0), Color.Transparent), at, r * 4f), r * 4f, at)
    rotate(t * 4f, at) {
        for (i in 0 until 12) {
            val a = i * (PI.toFloat() / 6f)
            val d = Offset(cos(a), sin(a))
            drawLine(Color(0x55FFE9A8), at + d * (r * 1.35f), at + d * (r * 2.1f), strokeWidth = r * 0.16f, cap = StrokeCap.Round)
        }
    }
    drawCircle(Brush.radialGradient(listOf(Color(0xFFFFF4C2), Color(0xFFFFC94D)), at, r), r, at)
}

private fun DrawScope.moon(at: Offset, r: Float) {
    drawCircle(Brush.radialGradient(listOf(Color(0x44E9E6F5), Color.Transparent), at, r * 3.2f), r * 3.2f, at)
    val disc = Path().apply { addOval(Rect(at, r)) }
    val cut = Path().apply { addOval(Rect(at + Offset(r * 0.5f, -r * 0.4f), r * 0.85f)) }
    drawPath(Path.combine(PathOperation.Difference, disc, cut), Color(0xFFF1EEFA))
}

private fun DrawScope.stars(t: Float, count: Int) {
    for (i in 0 until count) {
        val p = Offset(rnd(i, 1) * size.width, rnd(i, 2) * size.height * 0.75f)
        val twinkle = 0.45f + 0.55f * (0.5f + 0.5f * sin(t * (0.8f + rnd(i, 3) * 1.6f) + i))
        drawCircle(Color.White.copy(alpha = 0.85f * twinkle), 0.8f + rnd(i, 4) * 1.6f, p)
    }
}

/**
 * A soft cloud: a row of puffs on a rounded base, as one shape, so a see-through cloud is evenly
 * see-through rather than darker where the puffs overlap.
 */
private fun DrawScope.cloud(at: Offset, width: Float, color: Color) {
    val hgt = width * 0.42f
    val shape = Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                Rect(Offset(at.x - width / 2, at.y), Size(width, hgt * 0.45f)), CornerRadius(hgt * 0.22f),
            ),
        )
        addOval(Rect(Offset(at.x - width * 0.22f, at.y + hgt * 0.06f), width * 0.2f))
        addOval(Rect(Offset(at.x + width * 0.02f, at.y - hgt * 0.06f), width * 0.27f))
        addOval(Rect(Offset(at.x + width * 0.27f, at.y + hgt * 0.1f), width * 0.17f))
    }
    drawPath(shape, color)
}

private fun DrawScope.clouds(t: Float, count: Int, y: Float, scale: Float, color: Color, speed: Float, seed: Int = 0) {
    val w = size.width
    for (i in 0 until count) {
        val cw = w * (0.32f + rnd(i + seed, 5) * 0.25f) * scale
        val span = w + cw * 2
        val x = wrap(rnd(i + seed, 6) * span + t * speed * (0.6f + rnd(i + seed, 7) * 0.8f) * density, span) - cw
        val cy = size.height * (y + rnd(i + seed, 8) * 0.22f)
        cloud(Offset(x, cy), cw, color)
    }
}

private fun DrawScope.rain(t: Float, count: Int, speed: Float, length: Float, slant: Float, color: Color, width: Float) {
    val w = size.width
    val h = size.height
    for (i in 0 until count) {
        val fall = speed * h * (0.8f + rnd(i, 9) * 0.4f)
        val y = wrap(rnd(i, 10) * h + t * fall, h * 1.1f) - h * 0.05f
        val x = wrap(rnd(i, 11) * w + y * slant, w)
        val len = h * length
        drawLine(color, Offset(x, y), Offset(x - len * slant, y - len), strokeWidth = width * density / 2f, cap = StrokeCap.Round)
    }
}

private fun DrawScope.splashes(t: Float, count: Int) {
    for (i in 0 until count) {
        val phase = wrap(t * 1.4f + rnd(i, 12), 1f)
        val x = rnd(i, 13) * size.width
        val y = size.height * (0.9f + rnd(i, 14) * 0.08f)
        drawOval(
            Color.White.copy(alpha = 0.35f * (1 - phase)),
            Offset(x - phase * 10f * density, y - phase * 2f * density),
            Size(phase * 20f * density, phase * 4f * density),
            style = Stroke(density),
        )
    }
}

private fun DrawScope.snow(t: Float, count: Int, speed: Float, sway: Float, windX: Float) {
    val w = size.width
    val h = size.height
    for (i in 0 until count) {
        val fall = speed * h * (0.6f + rnd(i, 15) * 0.8f)
        val y = wrap(rnd(i, 16) * h + t * fall, h)
        val x = wrap(rnd(i, 17) * w + t * windX * w + sin(t * (0.6f + rnd(i, 18)) + i) * sway * w, w)
        val r = (1.2f + rnd(i, 19) * 2.6f) * density
        drawCircle(Color.White.copy(alpha = 0.55f + 0.4f * rnd(i, 20)), r, Offset(x, y))
    }
}

private fun DrawScope.fog(t: Float) {
    val w = size.width
    val h = size.height
    for (i in 0 until 7) {
        val y = h * (0.15f + i * 0.12f)
        val bw = w * (0.7f + rnd(i, 21) * 0.6f)
        val x = wrap(rnd(i, 22) * w + t * (8f + rnd(i, 23) * 10f) * density * (if (i % 2 == 0) 1 else -1), w + bw) - bw
        drawRoundRect(
            Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.32f), Color.Transparent), x, x + bw),
            Offset(x, y), Size(bw, h * 0.07f), CornerRadius(h * 0.035f),
        )
    }
}

private fun DrawScope.lightning(t: Float, period: Float) {
    val p = wrap(t, period)
    val flash = when {
        p < 0.08f -> 1f
        p < 0.16f -> 0.3f
        p < 0.24f -> 0.8f
        p < 0.6f -> (0.6f - p) / 0.36f * 0.3f
        else -> 0f
    }
    if (flash <= 0f) return
    drawRect(Color(0xFFD9D4FF).copy(alpha = 0.35f * flash))
    val strike = floor(t / period).toInt()
    val x0 = size.width * (0.25f + rnd(strike, 24) * 0.5f)
    val bolt = Path().apply {
        moveTo(x0, size.height * 0.12f)
        var x = x0
        var y = size.height * 0.12f
        for (k in 1..7) {
            x += (rnd(strike * 10 + k, 25) - 0.5f) * size.width * 0.12f
            y += size.height * 0.1f
            lineTo(x, y)
        }
    }
    drawPath(bolt, Color.White.copy(alpha = flash), style = Stroke(3f * density, cap = StrokeCap.Round))
    drawPath(bolt, Color(0xFFB9B2FF).copy(alpha = 0.4f * flash), style = Stroke(9f * density, cap = StrokeCap.Round))
}

private fun DrawScope.hail(t: Float) {
    val h = size.height
    for (i in 0 until 40) {
        val y = wrap(rnd(i, 26) * h + t * h * 1.8f, h)
        val x = wrap(rnd(i, 27) * size.width + y * 0.15f, size.width)
        drawCircle(Color.White.copy(alpha = 0.85f), (2f + rnd(i, 28) * 2.2f) * density, Offset(x, y))
    }
}

private fun DrawScope.ice(t: Float) {
    // Ice forming along the bottom edge, with a few glints.
    val path = Path().apply {
        moveTo(0f, size.height)
        var x = 0f
        var i = 0
        while (x <= size.width) {
            lineTo(x, size.height * (0.94f - rnd(i, 29) * 0.04f))
            x += size.width / 18f
            i++
        }
        lineTo(size.width, size.height)
        close()
    }
    drawPath(path, Color(0xFFE6F6FF).copy(alpha = 0.55f))
    for (i in 0 until 6) {
        val a = 0.5f + 0.5f * sin(t * 2f + i * 1.7f)
        drawCircle(Color.White.copy(alpha = a * 0.8f), 2f * density, Offset(rnd(i, 30) * size.width, size.height * (0.93f + rnd(i, 31) * 0.05f)))
    }
}

private fun DrawScope.wind(t: Float, count: Int, speed: Float, color: Color) {
    val w = size.width
    val h = size.height
    for (i in 0 until count) {
        val len = w * (0.25f + rnd(i, 32) * 0.3f)
        val x = wrap(rnd(i, 33) * w + t * speed * w * (0.7f + rnd(i, 34) * 0.6f), w + len * 2) - len
        val y = h * (0.2f + rnd(i, 35) * 0.65f)
        val path = Path().apply {
            moveTo(x, y)
            cubicTo(x + len * 0.3f, y - h * 0.03f, x + len * 0.6f, y + h * 0.03f, x + len, y - h * 0.01f)
            // A curl at the end, like a gust.
            if (i % 3 == 0) cubicTo(x + len * 1.12f, y - h * 0.025f, x + len * 1.05f, y - h * 0.07f, x + len * 0.97f, y - h * 0.045f)
        }
        drawPath(path, color, style = Stroke(2f * density, cap = StrokeCap.Round))
    }
}

private fun DrawScope.leaves(t: Float, count: Int, speed: Float) {
    val w = size.width
    val h = size.height
    for (i in 0 until count) {
        val x = wrap(rnd(i, 36) * w + t * speed * w * 0.5f, w)
        val y = h * (0.3f + rnd(i, 37) * 0.6f) + sin(t * 3f + i) * h * 0.04f
        val c = if (i % 2 == 0) Color(0xFF9CB65A) else Color(0xFFC79A3C)
        rotate(t * 220f * (if (i % 2 == 0) 1 else -1) + i * 40f, Offset(x, y)) {
            drawOval(c, Offset(x - 5f * density, y - 2.5f * density), Size(10f * density, 5f * density))
        }
    }
}

private fun DrawScope.water(t: Float, level: Float, color: Color, crest: Color) {
    val w = size.width
    val h = size.height
    for (layer in 0..2) {
        val top = h * (level + layer * 0.08f)
        val amp = h * (0.018f - layer * 0.004f)
        val path = Path().apply {
            moveTo(0f, h)
            lineTo(0f, top)
            var x = 0f
            while (x <= w) {
                lineTo(x, top + sin(x / w * 2f * PI.toFloat() * 2.5f + t * (1.2f + layer * 0.5f) * (if (layer % 2 == 0) 1 else -1)) * amp)
                x += w / 40f
            }
            lineTo(w, h)
            close()
        }
        drawPath(path, lerp(color, Color.Black, layer * 0.12f).copy(alpha = 0.9f))
        if (layer == 0) drawPath(path, crest.copy(alpha = 0.35f), style = Stroke(2f * density))
    }
}

/** A little house, its lit window just above the water. */
private fun DrawScope.house(base: Offset, size: Float) {
    val wall = Rect(Offset(base.x - size * 0.5f, base.y - size * 0.55f), Size(size, size * 0.8f))
    drawRect(Color(0xFF3C3530), wall.topLeft, wall.size)
    val roof = Path().apply {
        moveTo(wall.left - size * 0.12f, wall.top)
        lineTo(base.x, wall.top - size * 0.45f)
        lineTo(wall.right + size * 0.12f, wall.top)
        close()
    }
    drawPath(roof, Color(0xFF5A2E24))
    drawRect(Color(0xFFFFD27A).copy(alpha = 0.85f), Offset(base.x - size * 0.12f, wall.top + size * 0.12f), Size(size * 0.24f, size * 0.18f))
}

/** Branches and planks bobbing along on floodwater. */
private fun DrawScope.debris(t: Float) {
    for (i in 0 until 5) {
        val x = wrap(rnd(i, 66) * size.width + t * (12f + rnd(i, 67) * 10f) * density, size.width + 60f) - 30f
        val y = size.height * (0.66f + rnd(i, 68) * 0.25f) + sin(t * 1.5f + i) * 3f * density
        rotate(sin(t + i) * 12f, Offset(x, y)) {
            drawRoundRect(Color(0xFF6B4A2E), Offset(x - 14f * density, y - 2f * density), Size(28f * density, 4f * density), CornerRadius(2f * density))
        }
    }
}

// --- Disasters ------------------------------------------------------------------------------------

private fun DrawScope.tsunami(t: Float) {
    val w = size.width
    val h = size.height
    sky(Color(0xFF0E1A26), Color(0xFF1F3445), Color(0xFF35566A))
    clouds(t, count = 4, y = 0.05f, scale = 1.4f, color = Color(0xFF2F4656).copy(alpha = 0.9f), speed = 5f)
    // The sea, and a huge wave rearing up from the right, breathing slowly.
    water(t, level = 0.78f, color = Color(0xFF0D4A63), crest = Color(0xFF9FE3F0))
    val rise = 0.5f + 0.5f * sin(t * 0.5f)
    val lift = h * 0.03f * rise
    // The swell rises from the right; its crest curls over to the left, hollow underneath.
    val lip = Offset(w * 0.34f, h * 0.47f - lift)
    val wave = Path().apply {
        moveTo(w, h)
        lineTo(w, h * 0.36f - lift)
        cubicTo(w * 0.86f, h * 0.2f - lift, w * 0.64f, h * 0.12f - lift, w * 0.5f, h * 0.18f - lift)
        cubicTo(w * 0.4f, h * 0.22f - lift, w * 0.31f, h * 0.33f - lift, lip.x, lip.y)
        cubicTo(w * 0.4f, h * 0.38f - lift, w * 0.48f, h * 0.36f - lift, w * 0.52f, h * 0.44f - lift)
        cubicTo(w * 0.5f, h * 0.62f, w * 0.3f, h * 0.8f, 0f, h * 0.82f)
        lineTo(0f, h)
        close()
    }
    drawPath(wave, Brush.verticalGradient(listOf(Color(0xFF3BA3BD), Color(0xFF0E5670), Color(0xFF062B39)), h * 0.12f, h))
    // The hollow under the lip, darker.
    val barrel = Path().apply {
        moveTo(lip.x, lip.y)
        cubicTo(w * 0.4f, h * 0.38f - lift, w * 0.48f, h * 0.36f - lift, w * 0.52f, h * 0.44f - lift)
        cubicTo(w * 0.5f, h * 0.55f, w * 0.42f, h * 0.6f, w * 0.36f, h * 0.62f)
        cubicTo(w * 0.38f, h * 0.56f, w * 0.36f, h * 0.5f, lip.x, lip.y)
        close()
    }
    drawPath(barrel, Color(0xFF041E28).copy(alpha = 0.65f))
    // Foam along the crest.
    val foam = Path().apply {
        moveTo(w * 0.95f, h * 0.32f - lift)
        cubicTo(w * 0.84f, h * 0.2f - lift, w * 0.64f, h * 0.13f - lift, w * 0.5f, h * 0.19f - lift)
        cubicTo(w * 0.4f, h * 0.23f - lift, w * 0.32f, h * 0.34f - lift, lip.x, lip.y)
    }
    drawPath(foam, Color(0xFFE6FAFF).copy(alpha = 0.8f), style = Stroke(5f * density, cap = StrokeCap.Round))
    // Spray thrown off the lip.
    for (i in 0 until 30) {
        val p = wrap(t * 0.6f + rnd(i, 40), 1f)
        val x = lip.x + (rnd(i, 41) - 0.3f) * w * 0.22f - p * w * 0.1f
        val y = h * (0.16f + rnd(i, 42) * 0.25f) - lift - p * h * 0.1f + p * p * h * 0.22f
        drawCircle(Color.White.copy(alpha = 0.75f * (1 - p)), (1.5f + rnd(i, 43) * 2.5f) * density, Offset(x, y))
    }
}

private fun DrawScope.cyclone(t: Float) {
    val w = size.width
    val h = size.height
    sky(Color(0xFF0F1A22), Color(0xFF203340), Color(0xFF34505E))
    // Spiral cloud bands wheeling round a clear eye.
    val eye = Offset(w * 0.62f, h * 0.42f)
    val maxR = maxOf(w, h) * 0.9f
    rotate(-t * 18f, eye) {
        for (arm in 0 until 4) {
            val path = Path()
            var first = true
            var a = 0f
            while (a < 2.6f * PI.toFloat()) {
                val r = h * 0.05f * exp(0.32f * a)
                if (r > maxR) break
                val ang = a + arm * (PI.toFloat() / 2f)
                val p = eye + Offset(cos(ang) * r, sin(ang) * r)
                if (first) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
                first = false
                a += 0.08f
            }
            drawPath(path, Color(0xFFCAD8E0).copy(alpha = 0.22f), style = Stroke(h * 0.09f, cap = StrokeCap.Round))
            drawPath(path, Color.White.copy(alpha = 0.18f), style = Stroke(h * 0.03f, cap = StrokeCap.Round))
        }
    }
    drawCircle(Brush.radialGradient(listOf(Color(0xFF0A1218), Color.Transparent), eye, h * 0.1f), h * 0.1f, eye)
    rain(t, count = 80, speed = 1.6f, length = 0.06f, slant = 0.6f, color = Color(0xFFD6E6EE).copy(alpha = 0.4f), width = 1.8f)
}

private fun DrawScope.earthquake(t: Float) {
    val w = size.width
    val h = size.height
    // Every few seconds the whole scene shudders.
    val p = wrap(t, 5f)
    val shake = if (p < 0.9f) sin(p * 70f) * (0.9f - p) * 6f * density else 0f
    translate(shake, shake * 0.4f) {
        sky(Color(0xFF2B1E1A), Color(0xFF4A3227), Color(0xFF6E4A36))
        // A seismograph trace across the sky.
        val trace = Path()
        var x = -10f
        val mid = h * 0.38f
        while (x <= w + 10f) {
            val local = wrap(x / w * 5f - t * 1.2f, 5f)
            val burst = if (local < 1.2f) sin(local / 1.2f * PI.toFloat()) else 0f
            val y = mid + sin(x * 0.35f + t * 30f) * (2f + burst * h * 0.13f)
            if (x <= -10f) trace.moveTo(x, y) else trace.lineTo(x, y)
            x += 3f
        }
        drawPath(trace, Color(0xFFFF9F5A).copy(alpha = 0.85f), style = Stroke(2f * density))
        // Ground, split by cracks.
        val ground = h * 0.68f
        drawRect(Brush.verticalGradient(listOf(Color(0xFF5A3B28), Color(0xFF2E1D14)), ground, h), Offset(0f, ground), Size(w, h - ground))
        for (c in 0 until 3) {
            val crack = Path()
            var cx = w * (0.18f + c * 0.3f)
            var cy = ground
            crack.moveTo(cx, cy)
            for (k in 1..6) {
                cx += (rnd(c * 10 + k, 43) - 0.5f) * w * 0.08f
                cy += (h - ground) / 6f
                crack.lineTo(cx, cy)
            }
            drawPath(crack, Color(0xFF120A06), style = Stroke((4f - c) * density, cap = StrokeCap.Round))
            drawPath(crack, Color(0xFFFF7A2E).copy(alpha = 0.25f), style = Stroke(1.2f * density))
        }
        // Dust kicked up along the ground.
        for (i in 0 until 18) {
            val q = wrap(t * 0.3f + rnd(i, 44), 1f)
            drawCircle(Color(0xFFB08A6A).copy(alpha = 0.2f * (1 - q)), (3f + q * 9f) * density, Offset(rnd(i, 45) * w, ground - q * h * 0.12f))
        }
    }
}

private fun DrawScope.volcano(t: Float) {
    val w = size.width
    val h = size.height
    sky(Color(0xFF120707), Color(0xFF2E0F0A), Color(0xFF5A1C0E))
    val peak = Offset(w * 0.5f, h * 0.48f)
    // Ash billowing up from the crater.
    for (i in 0 until 16) {
        val q = wrap(t * 0.08f + rnd(i, 46), 1f)
        val c = peak + Offset((rnd(i, 47) - 0.5f) * w * 0.1f + q * w * 0.15f, -q * h * 0.5f)
        drawCircle(Color(0xFF4A3A36).copy(alpha = 0.75f * (1 - q * 0.7f)), (h * 0.05f + q * h * 0.14f), c)
    }
    drawCircle(Brush.radialGradient(listOf(Color(0xAAFF5A1F), Color.Transparent), peak, h * 0.3f), h * 0.3f, peak)
    val mountain = Path().apply {
        moveTo(0f, h)
        lineTo(w * 0.1f, h * 0.85f)
        lineTo(peak.x - w * 0.07f, peak.y)
        lineTo(peak.x + w * 0.07f, peak.y)
        lineTo(w * 0.92f, h * 0.88f)
        lineTo(w, h)
        close()
    }
    drawPath(mountain, Brush.verticalGradient(listOf(Color(0xFF2A1410), Color(0xFF0E0605)), peak.y, h))
    // Lava running down the slopes.
    val glow = 0.7f + 0.3f * sin(t * 2f)
    for (side in listOf(-1f, 1f)) {
        val lava = Path().apply {
            moveTo(peak.x + side * w * 0.03f, peak.y)
            cubicTo(
                peak.x + side * w * 0.08f, peak.y + h * 0.12f,
                peak.x + side * w * 0.05f, peak.y + h * 0.25f,
                peak.x + side * w * 0.16f, peak.y + h * 0.42f,
            )
        }
        drawPath(lava, Color(0xFFFF6A1A).copy(alpha = glow), style = Stroke(4f * density, cap = StrokeCap.Round))
        drawPath(lava, Color(0xFFFFC36A).copy(alpha = glow * 0.7f), style = Stroke(1.5f * density, cap = StrokeCap.Round))
    }
    // Sparks thrown up.
    for (i in 0 until 14) {
        val q = wrap(t * 0.7f + rnd(i, 48), 1f)
        val x = peak.x + (rnd(i, 49) - 0.5f) * w * 0.25f * q
        val y = peak.y - q * h * 0.25f + q * q * h * 0.2f
        drawCircle(Color(0xFFFFB347).copy(alpha = 1 - q), 2f * density, Offset(x, y))
    }
}

private fun DrawScope.wildfire(t: Float) {
    val w = size.width
    val h = size.height
    sky(Color(0xFF2A1210), Color(0xFF6E2414), Color(0xFFC8501E))
    // Smoke drifting across the top.
    clouds(t, count = 5, y = 0.02f, scale = 1.5f, color = Color(0xFF3A2621).copy(alpha = 0.7f), speed = 6f)
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0x88FF7A1A)), h * 0.5f, h))
    // Flames along the bottom, each flickering on its own.
    val n = 14
    for (layer in 0..1) {
        for (i in 0 until n) {
            val cx = w * (i + 0.5f * layer) / (n - 1)
            val fh = h * (0.18f + 0.14f * rnd(i + layer * 20, 50)) * (0.8f + 0.2f * sin(t * (6f + rnd(i, 51) * 4f) + i))
            val fw = w / n * 1.3f
            val base = h * (1.02f - layer * 0.03f)
            val sway = sin(t * 3f + i) * fw * 0.15f
            val flame = Path().apply {
                moveTo(cx - fw / 2, base)
                quadraticTo(cx - fw / 2, base - fh * 0.6f, cx + sway, base - fh)
                quadraticTo(cx + fw / 2, base - fh * 0.6f, cx + fw / 2, base)
                close()
            }
            val colors = if (layer == 0) listOf(Color(0xFFFFE08A), Color(0xFFFF8A1F), Color(0xFFD8340F))
            else listOf(Color(0xFFFFC14D), Color(0xFFE8551A), Color(0xFF8E1F0B))
            drawPath(flame, Brush.verticalGradient(colors.reversed(), base - fh, base))
        }
    }
    // Embers rising.
    for (i in 0 until 30) {
        val q = wrap(t * (0.15f + rnd(i, 52) * 0.2f) + rnd(i, 53), 1f)
        val x = rnd(i, 54) * w + sin(t * 2f + i) * w * 0.02f
        drawCircle(Color(0xFFFFB347).copy(alpha = (1 - q) * 0.9f), (1.2f + rnd(i, 55) * 1.8f) * density, Offset(x, h * (1 - q * 0.9f)))
    }
}

private fun DrawScope.landslide(t: Float) {
    val w = size.width
    val h = size.height
    sky(Color(0xFF26303A), Color(0xFF3D4A55), Color(0xFF56636D))
    clouds(t, count = 5, y = 0.04f, scale = 1.4f, color = Color(0xFF66727C).copy(alpha = 0.85f), speed = 6f)
    rain(t, count = 80, speed = 1.4f, length = 0.07f, slant = 0.12f, color = Color(0xFFB9D6FF).copy(alpha = 0.45f), width = 2f)
    // A steep hillside on the right, with a scar where it's giving way.
    val hill = Path().apply {
        moveTo(w * 0.25f, h)
        cubicTo(w * 0.45f, h * 0.85f, w * 0.6f, h * 0.35f, w, h * 0.25f)
        lineTo(w, h)
        close()
    }
    drawPath(hill, Brush.verticalGradient(listOf(Color(0xFF3F5A33), Color(0xFF263820)), h * 0.25f, h))
    val scar = Path().apply {
        moveTo(w * 0.62f, h * 0.42f)
        cubicTo(w * 0.7f, h * 0.38f, w * 0.78f, h * 0.36f, w * 0.84f, h * 0.33f)
        cubicTo(w * 0.8f, h * 0.55f, w * 0.62f, h * 0.8f, w * 0.42f, h * 0.95f)
        cubicTo(w * 0.48f, h * 0.75f, w * 0.56f, h * 0.55f, w * 0.62f, h * 0.42f)
        close()
    }
    drawPath(scar, Brush.verticalGradient(listOf(Color(0xFF7A5634), Color(0xFF4E3420)), h * 0.33f, h))
    // Mud and rocks tumbling down the scar.
    for (i in 0 until 22) {
        val q = wrap(t * (0.12f + rnd(i, 56) * 0.1f) + rnd(i, 57), 1f)
        val x = w * (0.8f - q * 0.42f) + (rnd(i, 58) - 0.5f) * w * 0.08f
        val y = h * (0.36f + q * 0.6f) + abs(sin(t * 6f + i)) * -h * 0.01f
        val r = (2.5f + rnd(i, 59) * 5f) * density
        drawCircle(if (i % 3 == 0) Color(0xFF8C8478) else Color(0xFF5C4128), r, Offset(x, y))
    }
    // Muddy water pooling at the foot.
    water(t, level = 0.9f, color = Color(0xFF6B4E2E), crest = Color(0xFFA98B66))
}

private fun DrawScope.heat(t: Float) {
    val w = size.width
    val h = size.height
    sky(Color(0xFFB8431A), Color(0xFFE5772A), Color(0xFFF5B04A))
    val at = Offset(w * 0.74f, h * 0.24f)
    val pulse = 1f + 0.06f * sin(t * 1.5f)
    drawCircle(Brush.radialGradient(listOf(Color(0xAAFFF2B0), Color(0x55FFB347), Color.Transparent), at, h * 0.55f * pulse), h * 0.55f * pulse, at)
    drawCircle(Color(0xFFFFF4C9), h * 0.1f, at)
    // Heat haze shimmering over the ground.
    for (i in 0 until 7) {
        val y = h * (0.62f + i * 0.055f)
        val path = Path()
        var x = 0f
        path.moveTo(0f, y)
        while (x <= w) {
            path.lineTo(x, y + sin(x / w * 18f + t * 3f + i) * h * 0.006f)
            x += w / 60f
        }
        drawPath(path, Color(0xFFFFE3A0).copy(alpha = 0.25f - i * 0.025f), style = Stroke(2f * density))
    }
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF8A3B12).copy(alpha = 0.7f)), h * 0.75f, h), Offset(0f, h * 0.75f), Size(w, h * 0.25f))
}

private fun DrawScope.cold(t: Float) {
    val w = size.width
    val h = size.height
    sky(Color(0xFF0E2A47), Color(0xFF2E6C99), Color(0xFF9CCDEA))
    // Frost creeping in from the corners.
    for ((i, corner) in listOf(Offset(0f, 0f), Offset(w, 0f), Offset(0f, h), Offset(w, h)).withIndex()) {
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.45f), Color.Transparent), corner, h * 0.45f), h * 0.45f, corner)
        for (k in 0 until 3) {
            val c = corner + Offset(
                (if (corner.x == 0f) 1 else -1) * (h * 0.08f + rnd(i * 3 + k, 60) * h * 0.18f),
                (if (corner.y == 0f) 1 else -1) * (h * 0.08f + rnd(i * 3 + k, 61) * h * 0.18f),
            )
            snowflake(c, h * (0.03f + rnd(i * 3 + k, 62) * 0.03f), Color.White.copy(alpha = 0.75f))
        }
    }
    // A few glints.
    for (i in 0 until 20) {
        val a = (0.5f + 0.5f * sin(t * (1f + rnd(i, 63) * 2f) + i * 2f)).let { it * it }
        drawCircle(Color.White.copy(alpha = a), 1.6f * density, Offset(rnd(i, 64) * w, rnd(i, 65) * h))
    }
}

private fun DrawScope.snowflake(at: Offset, r: Float, color: Color) {
    for (k in 0 until 6) {
        val a = k * (PI.toFloat() / 3f)
        val d = Offset(cos(a), sin(a))
        drawLine(color, at, at + d * r, strokeWidth = r * 0.12f, cap = StrokeCap.Round)
        val b = at + d * (r * 0.6f)
        for (s in listOf(-1f, 1f)) {
            val a2 = a + s * 0.6f
            drawLine(color, b, b + Offset(cos(a2), sin(a2)) * (r * 0.3f), strokeWidth = r * 0.1f, cap = StrokeCap.Round)
        }
    }
}
