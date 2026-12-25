package com.oddshot.camera.engine

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.atan2
import kotlin.math.sqrt

data class TiltState(
    val x: Float = 0f,             // -1..1 left-right tilt for specular sheen
    val y: Float = 0f,             // -1..1 up-down tilt for specular sheen
    val rollDegrees: Float = 0f,   // horizon roll angle (-45..45)
    val pitchDegrees: Float = 0f,  // forward/backward pitch angle (-45..45)
    val isFlat: Boolean = false    // true when phone faces straight up/down (suppress erratic roll)
)

/**
 * Low-pass filtered accelerometer listener driving (Not Boring) Camera's
 * dynamic real-time specular lighting and the viewfinder spirit horizon level.
 */
class TiltSensorEngine(context: Context) : SensorEventListener {
    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val _state = MutableStateFlow(TiltState())
    val state: StateFlow<TiltState> = _state.asStateFlow()

    private var smoothX = 0f
    private var smoothY = 0f
    private var smoothRoll = 0f
    private var smoothPitch = 0f

    fun start() {
        accelerometer?.let {
            sensorManager?.registerListener(this, it, SensorManager.SENSOR_DELAY_UI)
        }
    }

    fun stop() {
        sensorManager?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val gx = event.values[0] / SensorManager.GRAVITY_EARTH
        val gy = event.values[1] / SensorManager.GRAVITY_EARTH
        val gz = event.values[2] / SensorManager.GRAVITY_EARTH

        val targetX = (-gx).coerceIn(-1f, 1f)
        val targetY = (gy - 0.5f).coerceIn(-1f, 1f)

        val planarMag = sqrt(gx * gx + gy * gy)
        val flat = planarMag < 0.25f

        val targetRoll = if (flat) smoothRoll else {
            Math.toDegrees(atan2(gx.toDouble(), gy.toDouble())).toFloat().coerceIn(-45f, 45f)
        }
        val targetPitch = Math.toDegrees(atan2(gz.toDouble(), planarMag.toDouble())).toFloat().coerceIn(-45f, 45f)

        val alpha = 0.14f
        smoothX += (targetX - smoothX) * alpha
        smoothY += (targetY - smoothY) * alpha
        smoothRoll += (targetRoll - smoothRoll) * alpha
        smoothPitch += (targetPitch - smoothPitch) * alpha

        _state.value = TiltState(smoothX, smoothY, smoothRoll, smoothPitch, flat)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
