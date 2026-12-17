package app.nightstand.standby

import app.nightstand.i18n.T

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Path
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.annotation.RequiresApi
import app.nightstand.data.Sun
import java.time.Instant
import kotlin.math.cos
import kotlin.math.sin

/**
 * The World clock's globe drawn on the GPU (Android 13+), so it stays fully sharp at every frame
 * while it's dragged and springing back. Each pixel works out which point of the Earth it shows,
 * reads the day and night maps there, and lights it with the real sun: the same picture as
 * [renderEarth], which older phones still use.
 */
@RequiresApi(33)
internal class GlobeShader private constructor(day: Bitmap, night: Bitmap) {
    val shader = RuntimeShader(SKSL).apply {
        setInputShader("day", day.asTexture())
        setInputShader("night", night.asTexture())
        setFloatUniform("texSize", day.width.toFloat(), day.height.toFloat())
    }

    /** Points the globe at [lat0], [lon0] (degrees), drawn at [cx], [cy] with radius [r], lit as at [instant]. */
    fun update(cx: Float, cy: Float, r: Float, lat0: Double, lon0: Double, instant: Instant) {
        val (sLatD, sLonD) = Sun.subsolarPoint(instant)
        val sLat = Math.toRadians(sLatD)
        val sLon = Math.toRadians(sLonD)
        val phi0 = Math.toRadians(lat0)
        shader.setFloatUniform("center", cx, cy)
        shader.setFloatUniform("radius", r)
        shader.setFloatUniform("view", sin(phi0).toFloat(), cos(phi0).toFloat(), wrapRadians(Math.toRadians(lon0)))
        shader.setFloatUniform(
            "sun",
            (cos(sLat) * cos(sLon)).toFloat(),
            (cos(sLat) * sin(sLon)).toFloat(),
            sin(sLat).toFloat(),
        )
    }

    companion object {
        @Volatile private var cached: GlobeShader? = null

        /** Loads the maps once (a few MB) and builds the shader; null if that fails. Call off the main thread. */
        fun load(ctx: Context): GlobeShader? = cached ?: synchronized(this) {
            cached ?: runCatching {
                val day = bitmap(ctx, "earth/day.jpg") ?: return null
                val night = bitmap(ctx, "earth/night.jpg") ?: return null
                GlobeShader(day, night)
            }.getOrNull().also { cached = it }
        }

        private fun bitmap(ctx: Context, name: String): Bitmap? =
            ctx.assets.open(name).use { BitmapFactory.decodeStream(it) }?.apply { prepareToDraw() }

        private fun Bitmap.asTexture() = BitmapShader(this, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP).apply {
            filterMode = BitmapShader.FILTER_MODE_LINEAR
        }

        /** Keeps the longitude near 0, so the GPU's 32-bit floats stay precise after many spins. */
        private fun wrapRadians(a: Double): Float {
            val twoPi = 2 * Math.PI
            return (a - twoPi * Math.floor((a + Math.PI) / twoPi)).toFloat()
        }

        private const val SKSL = """
uniform shader day;
uniform shader night;
uniform float2 texSize;
uniform float2 center;
uniform float radius;
uniform float3 view;   // sin(lat0), cos(lat0), lon0 in radians
uniform float3 sun;    // unit vector towards the sun, Earth-fixed

const float PI = 3.14159265;

half4 main(float2 p) {
    float x = (p.x - center.x) / radius;
    float y = (center.y - p.y) / radius;
    float rho2 = x * x + y * y;
    if (rho2 > 1.0) return half4(0);
    float z = sqrt(1.0 - rho2);
    float sinLat = clamp(z * view.x + y * view.y, -1.0, 1.0);
    float lat = asin(sinLat);
    float lon = view.z + atan(x, z * view.y - y * view.x);
    float cl = cos(lat);
    float sunDot = cl * cos(lon) * sun.x + cl * sin(lon) * sun.y + sinLat * sun.z;

    // Equirectangular maps, -180 degrees at the left edge.
    float2 tc = float2(fract(lon / (2.0 * PI) + 0.5) * texSize.x, (0.5 - lat / PI) * texSize.y);
    float3 rgb = float3(day.eval(tc).rgb);
    float3 lights = float3(night.eval(tc).rgb);

    // 0 = night, 1 = day, with a soft twilight band. Daylight is a little brighter near noon.
    float t = clamp((sunDot + 0.10) / 0.22, 0.0, 1.0);
    float d = t * t * (3.0 - 2.0 * t);
    float sunLight = 0.78 + 0.22 * clamp(sunDot, 0.0, 1.0);
    // Night side: land and sea very dark, the city lights glowing warm.
    float3 c = rgb * (d * sunLight + (1.0 - d) * 0.07) + lights * (1.0 - d) * float3(1.15, 1.0, 0.8);
    // A faint warm edge along sunrise and sunset.
    float tw = clamp(1.0 - abs(sunDot) / 0.10, 0.0, 1.0) * 0.28;
    c.r += (1.0 - c.r) * tw * 0.55;
    c.g += max(0.588 - c.g, 0.0) * tw * 0.3;
    // Thin blue atmosphere towards the rim, and a little limb darkening.
    float rim = (1.0 - z) * (1.0 - z);
    c = c * (0.82 + 0.18 * z) + float3(0.157, 0.353, 0.784) * rim * (0.35 + 0.65 * d);
    c = clamp(c, 0.0, 1.0);

    // Smooth, one-pixel edge.
    float a = clamp((1.0 - sqrt(rho2)) * radius, 0.0, 1.0);
    return half4(half3(c * a), half(a));
}
"""
    }
}

/**
 * Country outlines, prepared once for quick redrawing: the sine and cosine of each point's latitude
 * and longitude, so turning the globe needs no trigonometry per point, only a few multiplications.
 */
internal class BorderLines(borders: EarthData.Borders) {
    private val rings: List<FloatArray> = borders.rings.map { ring ->
        val n = ring.size / 2
        FloatArray(n * 4).also { out ->
            for (k in 0 until n) {
                val phi = Math.toRadians(ring[2 * k] / 100.0)
                val lam = Math.toRadians(ring[2 * k + 1] / 100.0)
                out[4 * k] = sin(phi).toFloat()
                out[4 * k + 1] = cos(phi).toFloat()
                out[4 * k + 2] = sin(lam).toFloat()
                out[4 * k + 3] = cos(lam).toFloat()
            }
        }
    }
    private val path = Path()
    private var key = FloatArray(5) { Float.NaN }

    /** The outlines on the visible side of a globe centred on [lat0], [lon0], at [cx], [cy] with radius [r]. */
    fun path(cx: Float, cy: Float, r: Float, lat0: Double, lon0: Double): Path {
        val k = floatArrayOf(cx, cy, r, lat0.toFloat(), lon0.toFloat())
        if (k.contentEquals(key)) return path
        key = k
        path.rewind()
        val phi0 = Math.toRadians(lat0)
        val sinPhi0 = sin(phi0).toFloat()
        val cosPhi0 = cos(phi0).toFloat()
        val lam0 = Math.toRadians(lon0)
        val sinLam0 = sin(lam0).toFloat()
        val cosLam0 = cos(lam0).toFloat()
        for (ring in rings) {
            val n = ring.size / 4
            if (n == 0) continue
            var drawing = false
            for (i in 0..n) {
                val j = (i % n) * 4 // close the ring
                val sinPhi = ring[j]
                val cosPhi = ring[j + 1]
                val sl = ring[j + 2]
                val cl = ring[j + 3]
                // cos and sin of (lam - lam0) from the angle-difference formulas.
                val cosDl = cl * cosLam0 + sl * sinLam0
                val sinDl = sl * cosLam0 - cl * sinLam0
                val cosC = sinPhi0 * sinPhi + cosPhi0 * cosPhi * cosDl
                if (cosC < 0.02f) {
                    drawing = false
                    continue
                }
                val px = cx + cosPhi * sinDl * r
                val py = cy - (cosPhi0 * sinPhi - sinPhi0 * cosPhi * cosDl) * r
                if (drawing) path.lineTo(px, py) else path.moveTo(px, py)
                drawing = true
            }
        }
        return path
    }
}
