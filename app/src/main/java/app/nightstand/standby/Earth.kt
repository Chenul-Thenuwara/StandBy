package app.nightstand.standby

import app.nightstand.i18n.T

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.Path
import app.nightstand.data.Sun
import java.io.DataInputStream
import java.time.Instant
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The real Earth for the World clock: NASA's Blue Marble by day, Black Marble city lights by night
 * (both public domain), and country outlines from Natural Earth (public domain). Files in assets/earth.
 */
internal object EarthData {
    class Texture(val w: Int, val h: Int, val px: IntArray)

    /** Country outlines: for each ring, lat/lon pairs in hundredths of a degree. */
    class Borders(val rings: List<ShortArray>)

    @Volatile private var day: Texture? = null
    @Volatile private var night: Texture? = null
    @Volatile private var borders: Borders? = null

    fun day(ctx: Context): Texture? = day ?: synchronized(this) { day ?: texture(ctx, "earth/day.jpg").also { day = it } }
    fun night(ctx: Context): Texture? = night ?: synchronized(this) { night ?: texture(ctx, "earth/night.jpg").also { night = it } }
    fun borders(ctx: Context): Borders? = borders ?: synchronized(this) { borders ?: readBorders(ctx).also { borders = it } }

    private fun texture(ctx: Context, name: String): Texture? = runCatching {
        val bmp = ctx.assets.open(name).use { BitmapFactory.decodeStream(it) } ?: return null
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        Texture(bmp.width, bmp.height, px).also { bmp.recycle() }
    }.getOrNull()

    private fun readBorders(ctx: Context): Borders? = runCatching {
        DataInputStream(ctx.assets.open("earth/borders.bin").buffered()).use { input ->
            val magic = ByteArray(4).also { input.readFully(it) }
            if (String(magic, Charsets.US_ASCII) != "NSB1") return null
            input.readInt() // ring count (informational)
            val rings = ArrayList<ShortArray>()
            while (input.available() > 0) {
                val n = input.readUnsignedShort()
                val ring = ShortArray(n * 2)
                for (i in 0 until n * 2) ring[i] = input.readShort()
                rings += ring
            }
            Borders(rings)
        }
    }.getOrNull()
}

/**
 * Draws an [n]×[n] orthographic view of the Earth centred on [lat0], [lon0], lit by the real sun at
 * [instant]: daylight colours, city lights on the night side, a soft twilight band and country lines.
 */
internal fun renderEarth(ctx: Context, n: Int, lat0: Double, lon0: Double, instant: Instant): Bitmap {
    val dayTex = EarthData.day(ctx)
    val nightTex = EarthData.night(ctx)
    val pixels = IntArray(n * n)
    val (sLatD, sLonD) = Sun.subsolarPoint(instant)
    val sLat = Math.toRadians(sLatD)
    val sLon = Math.toRadians(sLonD)
    val sx = cos(sLat) * cos(sLon)
    val sy = cos(sLat) * sin(sLon)
    val sz = sin(sLat)
    val phi0 = Math.toRadians(lat0)
    val lam0 = Math.toRadians(lon0)
    val sinPhi0 = sin(phi0)
    val cosPhi0 = cos(phi0)
    val radius = n / 2.0
    val rgb = IntArray(3)
    val lights = IntArray(3)

    for (j in 0 until n) {
        val y = (radius - (j + 0.5)) / radius
        for (i in 0 until n) {
            val x = (i + 0.5 - radius) / radius
            val rho2 = x * x + y * y
            if (rho2 > 1.0) continue
            val z = sqrt(1.0 - rho2)
            val sinLat = (z * sinPhi0 + y * cosPhi0).coerceIn(-1.0, 1.0)
            val lat = asin(sinLat)
            val lon = lam0 + atan2(x, z * cosPhi0 - y * sinPhi0)
            val cl = cos(lat)
            val sunDot = cl * cos(lon) * sx + cl * sin(lon) * sy + sinLat * sz

            // Texture coordinates (equirectangular maps, -180° at the left edge).
            var u = (Math.toDegrees(lon) + 180.0) / 360.0
            u -= floor(u)
            val v = (90.0 - Math.toDegrees(lat)) / 180.0

            if (dayTex != null) sample(dayTex, u, v, rgb) else { rgb[0] = 30; rgb[1] = 80; rgb[2] = 150 }
            if (nightTex != null) sample(nightTex, u, v, lights) else { lights[0] = 0; lights[1] = 0; lights[2] = 0 }

            // 0 = night, 1 = day, with a soft twilight band. Daylight is a little brighter near noon.
            val t = ((sunDot + 0.10) / 0.22).coerceIn(0.0, 1.0)
            val day = t * t * (3 - 2 * t)
            val sunLight = 0.78 + 0.22 * sunDot.coerceIn(0.0, 1.0)
            // Night side: the land and sea very dark, the city lights glowing warm.
            val nightBase = 0.07
            var r = rgb[0] * (day * sunLight + (1 - day) * nightBase) + lights[0] * (1 - day) * 1.15
            var g = rgb[1] * (day * sunLight + (1 - day) * nightBase) + lights[1] * (1 - day) * 1.0
            var b = rgb[2] * (day * sunLight + (1 - day) * nightBase) + lights[2] * (1 - day) * 0.8
            // A faint warm edge along sunrise and sunset.
            val twilight = (1.0 - abs(sunDot) / 0.10).coerceIn(0.0, 1.0) * 0.28
            r += (255 - r) * twilight * 0.55
            g += (150 - g).coerceAtLeast(0.0) * twilight * 0.3
            // Thin blue atmosphere towards the rim, and a little limb darkening.
            val rim = (1.0 - z).let { it * it }
            r = r * (0.82 + 0.18 * z) + 40 * rim * (0.35 + 0.65 * day)
            g = g * (0.82 + 0.18 * z) + 90 * rim * (0.35 + 0.65 * day)
            b = b * (0.82 + 0.18 * z) + 200 * rim * (0.35 + 0.65 * day)

            val edge = ((1.0 - sqrt(rho2)) * radius).coerceIn(0.0, 1.0)
            val a = (edge * 255).roundToInt()
            pixels[j * n + i] = (a shl 24) or
                (r.roundToInt().coerceIn(0, 255) shl 16) or
                (g.roundToInt().coerceIn(0, 255) shl 8) or
                b.roundToInt().coerceIn(0, 255)
        }
    }
    val bmp = Bitmap.createBitmap(pixels, n, n, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
    EarthData.borders(ctx)?.let { drawBorders(bmp, it, n, sinPhi0, cosPhi0, lam0) }
    return bmp
}

/** Bilinear sample of an equirectangular texture at (u, v) in 0..1. */
private fun sample(tex: EarthData.Texture, u: Double, v: Double, out: IntArray) {
    val fx = u * tex.w - 0.5
    val fy = (v * tex.h - 0.5).coerceIn(0.0, tex.h - 1.0)
    val x0 = floor(fx).toInt()
    val y0 = floor(fy).toInt()
    val ax = fx - x0
    val ay = fy - y0
    val xa = ((x0 % tex.w) + tex.w) % tex.w
    val xb = (xa + 1) % tex.w
    val ya = y0.coerceIn(0, tex.h - 1)
    val yb = min(ya + 1, tex.h - 1)
    val p00 = tex.px[ya * tex.w + xa]
    val p10 = tex.px[ya * tex.w + xb]
    val p01 = tex.px[yb * tex.w + xa]
    val p11 = tex.px[yb * tex.w + xb]
    for (c in 0..2) {
        val shift = 16 - 8 * c
        val c00 = (p00 shr shift) and 0xFF
        val c10 = (p10 shr shift) and 0xFF
        val c01 = (p01 shr shift) and 0xFF
        val c11 = (p11 shr shift) and 0xFF
        val top = c00 + (c10 - c00) * ax
        val bottom = c01 + (c11 - c01) * ax
        out[c] = (top + (bottom - top) * ay).roundToInt()
    }
}

/** Country outlines on the visible side of the globe, as thin light lines. */
private fun drawBorders(bmp: Bitmap, borders: EarthData.Borders, n: Int, sinPhi0: Double, cosPhi0: Double, lam0: Double) {
    val canvas = android.graphics.Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = max(1f, n / 520f)
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = android.graphics.Color.argb(150, 235, 242, 255)
    }
    val r = n / 2f
    val path = Path()
    for (ring in borders.rings) {
        var drawing = false
        val count = ring.size / 2
        for (k in 0..count) {
            val idx = (k % count) * 2 // close the ring
            val phi = Math.toRadians(ring[idx] / 100.0)
            val dl = Math.toRadians(ring[idx + 1] / 100.0) - lam0
            val cosPhi = cos(phi)
            val cosC = sinPhi0 * sin(phi) + cosPhi0 * cosPhi * cos(dl)
            if (cosC < 0.02) {
                drawing = false
                continue
            }
            val px = r + (cosPhi * sin(dl) * r).toFloat()
            val py = r - ((cosPhi0 * sin(phi) - sinPhi0 * cosPhi * cos(dl)) * r).toFloat()
            if (drawing) path.lineTo(px, py) else path.moveTo(px, py)
            drawing = true
        }
    }
    canvas.drawPath(path, paint)
}
