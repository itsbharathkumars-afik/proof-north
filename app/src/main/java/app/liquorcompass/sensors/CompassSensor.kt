package app.liquorcompass.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.emptyFlow
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * @param azimuth heading relative to MAGNETIC north, degrees [0, 360)
 * @param accuracy SensorManager.SENSOR_STATUS_*; -1 when not reported yet
 */
data class CompassReading(val azimuth: Float, val accuracy: Int)

/**
 * Heading from the fused rotation-vector sensor (accelerometer + magnetometer + gyro),
 * falling back to accelerometer + magnetometer. Purely on-device.
 *
 * Works with the phone flat (like a real compass) or held upright: when upright,
 * the heading is the direction the back camera faces.
 */
class CompassSensor(context: Context) {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val rotationSensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val accelSensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magSensor: Sensor? = sm.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

    val isAvailable: Boolean = magSensor != null && (rotationSensor != null || accelSensor != null)

    fun readings(): Flow<CompassReading> {
        if (!isAvailable) return emptyFlow()
        return callbackFlow {
            val rotation = FloatArray(9)
            val remapped = FloatArray(9)
            val orientation = FloatArray(3)
            val rv = FloatArray(4)
            val gravity = FloatArray(3)
            val geomagnetic = FloatArray(3)
            var hasGravity = false
            var hasGeomagnetic = false
            var upright = false
            var smoothSin = 0f
            var smoothCos = 0f
            var initialized = false
            var accuracy = -1

            fun publish() {
                // rotation[8] = cos(tilt). Hysteresis avoids flipping modes around 45-60 degrees.
                val flatness = abs(rotation[8])
                upright = if (upright) flatness < 0.65f else flatness < 0.5f
                val matrix = if (upright) {
                    SensorManager.remapCoordinateSystem(rotation, SensorManager.AXIS_X, SensorManager.AXIS_Z, remapped)
                    remapped
                } else {
                    rotation
                }
                SensorManager.getOrientation(matrix, orientation)
                val az = orientation[0]
                // Low-pass on the unit vector so 359 -> 0 doesn't swing the needle the long way round.
                if (!initialized) {
                    smoothSin = sin(az); smoothCos = cos(az); initialized = true
                } else {
                    smoothSin += SMOOTHING * (sin(az) - smoothSin)
                    smoothCos += SMOOTHING * (cos(az) - smoothCos)
                }
                val deg = Math.toDegrees(atan2(smoothSin, smoothCos).toDouble()).toFloat()
                trySend(CompassReading(((deg % 360f) + 360f) % 360f, accuracy))
            }

            fun lowPass(input: FloatArray, output: FloatArray, first: Boolean) {
                for (i in 0..2) output[i] = if (first) input[i] else output[i] + 0.2f * (input[i] - output[i])
            }

            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    when (event.sensor.type) {
                        Sensor.TYPE_ROTATION_VECTOR -> {
                            // Some devices send 5 values, which older getRotationMatrixFromVector rejects.
                            for (i in 0 until minOf(4, event.values.size)) rv[i] = event.values[i]
                            val values = if (event.values.size >= 4) rv else event.values
                            SensorManager.getRotationMatrixFromVector(rotation, values)
                            publish()
                        }
                        Sensor.TYPE_ACCELEROMETER -> {
                            lowPass(event.values, gravity, !hasGravity); hasGravity = true
                            if (rotationSensor == null && hasGeomagnetic &&
                                SensorManager.getRotationMatrix(rotation, null, gravity, geomagnetic)
                            ) publish()
                        }
                        Sensor.TYPE_MAGNETIC_FIELD -> {
                            accuracy = event.accuracy
                            lowPass(event.values, geomagnetic, !hasGeomagnetic); hasGeomagnetic = true
                            if (rotationSensor == null && hasGravity &&
                                SensorManager.getRotationMatrix(rotation, null, gravity, geomagnetic)
                            ) publish()
                        }
                    }
                }

                override fun onAccuracyChanged(sensor: Sensor, newAccuracy: Int) {
                    if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) accuracy = newAccuracy
                }
            }

            if (rotationSensor != null) {
                sm.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_GAME)
                // Registered only to learn the magnetometer's calibration accuracy.
                sm.registerListener(listener, magSensor, SensorManager.SENSOR_DELAY_UI)
            } else {
                sm.registerListener(listener, accelSensor, SensorManager.SENSOR_DELAY_GAME)
                sm.registerListener(listener, magSensor, SensorManager.SENSOR_DELAY_GAME)
            }
            awaitClose { sm.unregisterListener(listener) }
        }.conflate()
    }

    private companion object {
        const val SMOOTHING = 0.15f
    }
}
