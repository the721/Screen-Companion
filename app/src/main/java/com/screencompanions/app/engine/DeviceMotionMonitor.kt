package com.screencompanions.app.engine

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Battery-safe hardware motion detector that activates ONLY while Ace's biplane is airborne.
 * Combines linear acceleration (gravity removed) and gyroscope angular velocity at SENSOR_DELAY_GAME
 * (~50 Hz, zero extra permissions required) so picking up, tilting, or jostling the phone feeds
 * real-time air-pocket & buffeting impulses into CompanionRuntimeBus.
 */
class DeviceMotionMonitor(context: Context) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val linearAccelSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val gravitySensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
    private val rawAccelFallbackSensor: Sensor? = if (linearAccelSensor == null || gravitySensor == null) {
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    } else {
        null
    }
    private val gyroSensor: Sensor? = sensorManager?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    private var isRegistered: Boolean = false

    // Gravity low-pass filter state for fallback TYPE_ACCELEROMETER devices
    private var gravityInit: Boolean = false
    private var gxEst: Float = 0f
    private var gyEst: Float = 0f
    private var gzEst: Float = 0f

    // Latest sensor readings (m/s^2 and rad/s)
    private var linX: Float = 0f
    private var linY: Float = 0f
    private var linZ: Float = 0f
    private var linNorm: Float = 0f

    private var rotX: Float = 0f
    private var rotY: Float = 0f
    private var rotZ: Float = 0f
    private var gyroNorm: Float = 0f

    private var envelopeIntensity: Float = 0f
    private var lastEnvelopeMs: Long = 0L

    fun setActive(active: Boolean) {
        if (active) start() else stop()
    }

    fun start() {
        if (isRegistered) return
        val sm = sensorManager ?: return

        resetInternalState()

        var registeredAny = false
        val accelTarget = linearAccelSensor ?: rawAccelFallbackSensor
        if (accelTarget != null) {
            registeredAny = sm.registerListener(this, accelTarget, SensorManager.SENSOR_DELAY_GAME) || registeredAny
        }
        if (gravitySensor != null) {
            registeredAny = sm.registerListener(this, gravitySensor, SensorManager.SENSOR_DELAY_GAME) || registeredAny
        } else if (rawAccelFallbackSensor != null && rawAccelFallbackSensor != accelTarget) {
            registeredAny = sm.registerListener(this, rawAccelFallbackSensor, SensorManager.SENSOR_DELAY_GAME) || registeredAny
        }
        if (gyroSensor != null) {
            registeredAny = sm.registerListener(this, gyroSensor, SensorManager.SENSOR_DELAY_GAME) || registeredAny
        }
        isRegistered = registeredAny
    }

    fun stop() {
        if (isRegistered) {
            runCatching { sensorManager?.unregisterListener(this) }
            isRegistered = false
        }
        resetInternalState()
        CompanionRuntimeBus.clearMotionTurbulence()
    }

    private fun resetInternalState() {
        gravityInit = false
        gxEst = 0f
        gyEst = 0f
        gzEst = 0f
        linX = 0f
        linY = 0f
        linZ = 0f
        linNorm = 0f
        rotX = 0f
        rotY = 0f
        rotZ = 0f
        gyroNorm = 0f
        envelopeIntensity = 0f
        lastEnvelopeMs = 0L
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null || !isRegistered) return

        when (event.sensor.type) {
            Sensor.TYPE_GRAVITY -> {
                val gx = event.values[0]
                val gy = event.values[1]
                val gz = event.values[2]
                CompanionRuntimeBus.updatePhoneTilt(
                    tiltX = gx / 9.81f,
                    tiltY = gy / 9.81f,
                    tiltZ = gz / 9.81f
                )
            }
            Sensor.TYPE_LINEAR_ACCELERATION -> {
                linX = event.values[0]
                linY = event.values[1]
                linZ = event.values[2]
                val mag = sqrt((linX * linX + linY * linY + linZ * linZ).toDouble()).toFloat()
                linNorm = ((mag - LINEAR_DEADZONE) / 4.8f).coerceIn(0f, 1f)
            }
            Sensor.TYPE_ACCELEROMETER -> {
                val ax = event.values[0]
                val ay = event.values[1]
                val az = event.values[2]
                if (!gravityInit) {
                    gxEst = ax
                    gyEst = ay
                    gzEst = az
                    gravityInit = true
                } else {
                    gxEst = GRAVITY_ALPHA * gxEst + (1f - GRAVITY_ALPHA) * ax
                    gyEst = GRAVITY_ALPHA * gyEst + (1f - GRAVITY_ALPHA) * ay
                    gzEst = GRAVITY_ALPHA * gzEst + (1f - GRAVITY_ALPHA) * az
                }
                if (gravitySensor == null) {
                    CompanionRuntimeBus.updatePhoneTilt(
                        tiltX = gxEst / 9.81f,
                        tiltY = gyEst / 9.81f,
                        tiltZ = gzEst / 9.81f
                    )
                }
                if (linearAccelSensor == null) {
                    linX = ax - gxEst
                    linY = ay - gyEst
                    linZ = az - gzEst
                    val mag = sqrt((linX * linX + linY * linY + linZ * linZ).toDouble()).toFloat()
                    linNorm = ((mag - LINEAR_DEADZONE) / 4.8f).coerceIn(0f, 1f)
                }
            }
            Sensor.TYPE_GYROSCOPE -> {
                rotX = event.values[0]
                rotY = event.values[1]
                rotZ = event.values[2]
                val mag = sqrt((rotX * rotX + rotY * rotY + rotZ * rotZ).toDouble()).toFloat()
                gyroNorm = ((mag - GYRO_DEADZONE) / 3.4f).coerceIn(0f, 1f)
            }
        }

        val nowMs = SystemClock.uptimeMillis()
        val dt = if (lastEnvelopeMs == 0L) {
            0.02f
        } else {
            ((nowMs - lastEnvelopeMs) / 1000f).coerceIn(0.005f, 0.1f)
        }
        lastEnvelopeMs = nowMs

        // Picking up a phone combines lift acceleration + pitch/roll rotation: give combined motion a natural boost
        val combinedBoost = min(1f, max(linNorm, gyroNorm * 0.92f) + min(linNorm, gyroNorm) * 0.35f)
        val lambda = if (combinedBoost > envelopeIntensity) ATTACK_LAMBDA else RELEASE_LAMBDA
        val alpha = 1f - exp((-lambda * dt).toDouble()).toFloat()
        envelopeIntensity = (envelopeIntensity + (combinedBoost - envelopeIntensity) * alpha).coerceIn(0f, 1f)

        val impulseX = ((linX / 4.2f) + (rotY * 0.25f) - (rotZ * 0.20f)).coerceIn(-1f, 1f)
        // Picking phone up off a table gives strong +Z / +Y normal accel; map it to crisp vertical air-pocket impulse
        val impulseY = (((linY + linZ * 0.7f) / 4.2f) + (rotX * 0.28f)).coerceIn(-1f, 1f)
        val rollImpulse = ((rotZ * 0.45f) + (rotY * 0.30f) + (linX / 5.5f)).coerceIn(-1f, 1f)

        CompanionRuntimeBus.updateMotionTurbulence(
            intensity = if (envelopeIntensity < 0.02f) 0f else envelopeIntensity,
            impulseX = impulseX,
            impulseY = impulseY,
            rollImpulse = rollImpulse,
            linX = linX,
            linY = linY,
            linZ = linZ
        )
    }

    companion object {
        private const val GRAVITY_ALPHA = 0.84f
        private const val LINEAR_DEADZONE = 0.35f
        private const val GYRO_DEADZONE = 0.25f
        private const val ATTACK_LAMBDA = 18f
        private const val RELEASE_LAMBDA = 3.2f
    }
}
