package com.xgglass.core.android

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import com.xgglass.core.StillnessDetector

/**
 * Monitors device accelerometer activity to report whether the user is currently stationary.
 */
object AndroidMotionMonitor {
    private val lock = Any()
    private val detector = StillnessDetector()

    @Volatile
    private var sensorManager: SensorManager? = null

    @Volatile
    private var registered = false

    internal var clockMs: () -> Long = { SystemClock.elapsedRealtime() }

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event == null || event.sensor.type != Sensor.TYPE_ACCELEROMETER || event.values.size < 3) {
                return
            }
            onAcceleration(event.values[0], event.values[1], event.values[2])
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    internal fun onAcceleration(ax: Float, ay: Float, az: Float) {
        val nowMs = clockMs()
        AndroidCameraGeometry.onAcceleration(ax, ay, az, nowMs)
        synchronized(lock) {
            detector.onAcceleration(ax, ay, az, nowMs)
        }
    }

    fun init(context: Context) {
        sensorManager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    }

    fun start() {
        synchronized(lock) {
            if (registered) return
            val mgr = sensorManager ?: return
            val accelerometer = mgr.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
            detector.reset()
            registered = mgr.registerListener(listener, accelerometer, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    fun stop() {
        synchronized(lock) {
            if (registered) {
                try {
                    sensorManager?.unregisterListener(listener)
                } catch (_: Exception) {
                }
                registered = false
            }
            detector.reset()
        }
    }

    fun isStationary(): Boolean {
        val nowMs = clockMs()
        synchronized(lock) {
            if (!registered) return false
            return detector.isStationary(nowMs)
        }
    }
}
