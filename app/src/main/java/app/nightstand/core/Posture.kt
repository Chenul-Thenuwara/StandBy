package app.nightstand.core

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

enum class Posture { UNKNOWN, PORTRAIT, LANDSCAPE, FLAT }

data class PostureState(
    val posture: Posture = Posture.UNKNOWN,
    /** elapsedRealtime when [posture] was first seen. */
    val since: Long = 0L,
    /** elapsedRealtime of the last jolt (the phone being moved). */
    val lastMotionAt: Long = 0L,
    /** elapsedRealtime of the last accelerometer sample. */
    val lastSampleAt: Long = 0L,
    /**
     * Which long edge is down while on its side: +1 when the top of the phone points left (the
     * screen's usual ROTATION_90), -1 when it points right (ROTATION_270), 0 when not known.
     */
    val side: Int = 0,
    /** Lying (or leaning back) with the screen facing up, as on a flat wireless charger. */
    val faceUp: Boolean = false,
)

/**
 * Works out whether the phone is standing on its side (landscape), upright (portrait) or lying flat,
 * from the accelerometer. Shared by the background service and the StandBy screen (ref-counted).
 */
object PostureMonitor : SensorEventListener {
    private val holders = HashSet<String>()
    private var sensorManager: SensorManager? = null
    private val handler = Handler(Looper.getMainLooper())
    private val gravity = FloatArray(3)
    private var primed = false
    private val _state = MutableStateFlow(PostureState())
    val state: StateFlow<PostureState> = _state.asStateFlow()

    @Synchronized
    fun acquire(context: Context, tag: String) {
        val wasEmpty = holders.isEmpty()
        if (holders.add(tag) && wasEmpty) start(context.applicationContext)
    }

    @Synchronized
    fun release(tag: String) {
        if (holders.remove(tag) && holders.isEmpty()) stop()
    }

    private fun start(context: Context) {
        val sm = context.getSystemService(SensorManager::class.java) ?: return
        val accel = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        sensorManager = sm
        primed = false
        sm.registerListener(this, accel, 200_000, handler)
    }

    private fun stop() {
        sensorManager?.unregisterListener(this)
        sensorManager = null
        _state.value = PostureState()
    }

    override fun onSensorChanged(event: SensorEvent) {
        val now = SystemClock.elapsedRealtime()
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val magnitude = sqrt(x * x + y * y + z * z)
        var jolt = abs(magnitude - SensorManager.GRAVITY_EARTH) > 1.6f
        if (!primed) {
            gravity[0] = x; gravity[1] = y; gravity[2] = z
            primed = true
        } else {
            jolt = jolt || abs(x - gravity[0]) + abs(y - gravity[1]) + abs(z - gravity[2]) > 3.0f
            val a = 0.7f
            gravity[0] = a * gravity[0] + (1 - a) * x
            gravity[1] = a * gravity[1] + (1 - a) * y
            gravity[2] = a * gravity[2] + (1 - a) * z
        }
        val gx = gravity[0]
        val gy = gravity[1]
        // Gravity in the plane of the screen: small when the phone lies flat on a table.
        val planar = sqrt(gx * gx + gy * gy)
        val current = _state.value
        val posture = when {
            planar < 3.6f -> Posture.FLAT
            planar < 4.6f && current.posture == Posture.FLAT -> Posture.FLAT
            else -> {
                // 0° = upright portrait, ±90° = on its side, 180° = upside down.
                val angle = abs(Math.toDegrees(atan2(gx.toDouble(), gy.toDouble())))
                when {
                    angle in 58.0..122.0 -> Posture.LANDSCAPE
                    angle <= 32.0 || angle >= 148.0 -> Posture.PORTRAIT
                    current.posture == Posture.LANDSCAPE || current.posture == Posture.PORTRAIT -> current.posture
                    else -> Posture.PORTRAIT
                }
            }
        }
        _state.value = PostureState(
            posture = posture,
            since = if (posture != current.posture) now else current.since,
            lastMotionAt = if (jolt) now else current.lastMotionAt,
            lastSampleAt = now,
            side = when {
                gx > 3f -> 1
                gx < -3f -> -1
                else -> current.side
            },
            faceUp = gravity[2] > 7f,
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
