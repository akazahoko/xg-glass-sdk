package com.xgglass.core

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Pure-Kotlin stillness detector driven by tri-axial accelerometer samples.
 *
 * Uses a low-pass gravity filter on acceleration magnitude to isolate user motion
 * from gravity regardless of device orientation.
 */
class StillnessDetector(
    private val motionDeltaThreshold: Float = 0.45f,
    private val stillnessDelayMs: Long = 5_000L,
) {
    private var initialized = false
    private var gravity = 0f
    private var lastMotionAtMs = 0L

    fun onAcceleration(ax: Float, ay: Float, az: Float, nowMs: Long): Boolean {
        val mag = sqrt(ax * ax + ay * ay + az * az)
        gravity = if (initialized) 0.9f * gravity + 0.1f * mag else mag
        val delta = abs(mag - gravity)
        if (!initialized || delta >= motionDeltaThreshold) {
            lastMotionAtMs = nowMs
            initialized = true
        }
        return nowMs - lastMotionAtMs >= stillnessDelayMs
    }

    fun isStationary(nowMs: Long): Boolean {
        return initialized && (nowMs - lastMotionAtMs >= stillnessDelayMs)
    }

    fun reset() {
        initialized = false
        gravity = 0f
        lastMotionAtMs = 0L
    }
}
