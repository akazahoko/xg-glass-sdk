package com.xgglass.core

import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.math.tan

/** Where the camera is worn/held relative to the user's height. */
enum class CameraPosition(val heightRatio: Float) {
    GLASSES(0.93f),
    PHONE_CHEST(0.76f),
}

/**
 * Physical camera geometry used to convert monocular inverse depth and floor-contact
 * pixel coordinates into approximate real-world metres.
 */
data class CameraGeometry(
    val heightM: Float,
    val vFovDeg: Float,
    val pitchDownDeg: Float? = null,
    val pitchSearchHalfWidthDeg: Float = 8f,
)

const val DEFAULT_PITCH_PRIOR_PHONE_CHEST_DEG = 12f
const val DEFAULT_PITCH_PRIOR_GLASSES_DEG = 10f
const val NO_SENSOR_PITCH_HALF_WIDTH_DEG = 12f

/**
 * Estimates camera pitch-down angle (degrees) from a gravity/accelerometer vector, assuming
 * the camera looks along device `-Z` (phone back camera and Android smart glasses).
 * Returns `null` when magnitude is too small (`< 1 m/s²`).
 */
fun pitchDownFromGravityDeg(ax: Float, ay: Float, az: Float): Float? {
    val norm = sqrt((ax * ax + ay * ay + az * az).toDouble()).toFloat()
    if (!norm.isFinite() || norm < 1.0f) return null
    val sinVal = (az / norm).coerceIn(-1f, 1f)
    return (asin(sinVal.toDouble()) * 180.0 / PI).toFloat()
}

fun cameraHeightFor(userHeightCm: Int, position: CameraPosition): Float {
    val clampedCm = userHeightCm.coerceIn(100, 220)
    return (clampedCm / 100f) * position.heightRatio
}

/** Result of fitting `inv = scale * (1 / d) + shift` against visible floor rows. */
data class DepthCalibrationResult(
    val valid: Boolean,
    val scale: Float = 0f,
    val shift: Float = 0f,
    val pitchDownDeg: Float = 0f,
    val rSquared: Float = 0f,
    val binsUsed: Int = 0,
) {
    fun toMetricDepth(inverseDepth: Float): Float {
        if (!valid || !inverseDepth.isFinite()) return Float.NaN
        val denom = inverseDepth - shift
        if (denom <= 1e-4f) return MAX_METRIC_DEPTH_M
        return (scale / denom).coerceIn(MIN_METRIC_DEPTH_M, MAX_METRIC_DEPTH_M)
    }

    companion object {
        const val MIN_METRIC_DEPTH_M = 0.3f
        const val MAX_METRIC_DEPTH_M = 10.0f
    }
}

/**
 * Stateful floor-plane calibrator for relative inverse-depth maps (e.g. MiDaS-small).
 *
 * Samples the central lower band (`x = 0.30..0.70`, `y = 0.62..0.97`) in 12 row bins,
 * searches candidate camera pitch angles, and fits `inv = s * (1 / d) + t` by ordinary
 * least squares where `d = h / tan(pitch + alpha(v))`. Smooths accepted `(s, t, pitch)`
 * parameters across frames with an EMA.
 */
class DepthCalibrator(
    private val emaAlpha: Float = 0.3f,
) {
    private var hasState = false
    private var smoothScale = 0f
    private var smoothShift = 0f
    private var smoothPitchDeg = 0f

    fun reset() {
        hasState = false
        smoothScale = 0f
        smoothShift = 0f
        smoothPitchDeg = 0f
    }

    fun calibrate(
        depthMap: FloatArray,
        width: Int,
        height: Int,
        geometry: CameraGeometry,
    ): DepthCalibrationResult {
        if (width <= 0 || height <= 0 || depthMap.size < width * height) {
            return invalidFallback()
        }
        if (geometry.heightM <= 0.2f || geometry.vFovDeg !in 10f..130f) {
            return invalidFallback()
        }

        val xStart = (width * FLOOR_X_START).toInt().coerceIn(0, width - 1)
        val xEnd = (width * FLOOR_X_END).toInt().coerceIn(xStart + 1, width)
        val yStart = (height * FLOOR_Y_START).toInt().coerceIn(0, height - 1)
        val yEnd = (height * FLOOR_Y_END).toInt().coerceIn(yStart + 1, height)
        val bandH = (yEnd - yStart).coerceAtLeast(1)

        val tanHalfVFov = tan((geometry.vFovDeg * 0.5) * PI / 180.0)
        val binV = DoubleArray(NUM_BINS)
        val binAlpha = DoubleArray(NUM_BINS)
        val binInv = DoubleArray(NUM_BINS)
        val binOk = BooleanArray(NUM_BINS)
        val scratch = ArrayList<Float>((xEnd - xStart) * max(1, bandH / NUM_BINS + 1))

        for (b in 0 until NUM_BINS) {
            val by0 = yStart + (b * bandH) / NUM_BINS
            val by1 = (yStart + ((b + 1) * bandH) / NUM_BINS).coerceAtLeast(by0 + 1).coerceAtMost(yEnd)
            scratch.clear()
            for (y in by0 until by1) {
                val rowOff = y * width
                for (x in xStart until xEnd) {
                    val v = depthMap[rowOff + x]
                    if (v.isFinite()) scratch.add(v)
                }
            }
            if (scratch.size < 3) continue
            scratch.sort()
            val mid = scratch.size / 2
            val med = if (scratch.size % 2 == 1) scratch[mid] else (scratch[mid - 1] + scratch[mid]) * 0.5f
            val vCenter = ((by0 + by1) * 0.5) / height.toDouble()
            binV[b] = vCenter
            binAlpha[b] = atan((vCenter - 0.5) * 2.0 * tanHalfVFov)
            binInv[b] = med.toDouble()
            binOk[b] = true
        }

        val prior = geometry.pitchDownDeg
        val halfWidth = geometry.pitchSearchHalfWidthDeg.coerceIn(1f, 30f)
        val minPitch = if (prior != null && prior.isFinite()) {
            (prior - halfWidth).toInt().coerceIn(0, 60)
        } else {
            0
        }
        val maxPitch = if (prior != null && prior.isFinite()) {
            (prior + halfWidth).toInt().coerceIn(minPitch, 60)
        } else {
            30
        }
        val minAngleRad = 3.0 * PI / 180.0
        val h = geometry.heightM.toDouble()

        var bestValid = false
        var bestR2 = -1.0
        var bestScale = 0.0
        var bestShift = 0.0
        var bestPitchDeg = 0f
        var bestBins = 0

        for (pitchDegInt in minPitch..maxPitch) {
            val pitchRad = pitchDegInt * PI / 180.0
            var n = 0
            var sumX = 0.0
            var sumY = 0.0
            var sumXX = 0.0
            var sumXY = 0.0

            for (b in 0 until NUM_BINS) {
                if (!binOk[b]) continue
                val rayAngle = pitchRad + binAlpha[b]
                if (rayAngle <= minAngleRad) continue
                // x = 1 / d = tan(pitch + alpha) / h
                val x = tan(rayAngle) / h
                val y = binInv[b]
                n += 1
                sumX += x
                sumY += y
                sumXX += x * x
                sumXY += x * y
            }
            if (n < MIN_BINS) continue

            val meanX = sumX / n
            val meanY = sumY / n
            val varX = sumXX - n * meanX * meanX
            if (varX <= 1e-9) continue
            val covXY = sumXY - n * meanX * meanY
            val slope = covXY / varX
            if (slope <= 0.0) continue
            val intercept = meanY - slope * meanX

            var ssTot = 0.0
            var ssRes = 0.0
            for (b in 0 until NUM_BINS) {
                if (!binOk[b]) continue
                val rayAngle = pitchRad + binAlpha[b]
                if (rayAngle <= minAngleRad) continue
                val x = tan(rayAngle) / h
                val y = binInv[b]
                val pred = slope * x + intercept
                val err = y - pred
                ssRes += err * err
                val dy = y - meanY
                ssTot += dy * dy
            }
            if (ssTot <= 1e-9) continue
            val r2 = 1.0 - (ssRes / ssTot)
            if (r2 >= MIN_R2 && r2 > bestR2) {
                bestValid = true
                bestR2 = r2
                bestScale = slope
                bestShift = intercept
                bestPitchDeg = pitchDegInt.toFloat()
                bestBins = n
            }
        }

        if (!bestValid) {
            return invalidFallback()
        }

        val s = bestScale.toFloat()
        val t = bestShift.toFloat()
        if (!hasState) {
            smoothScale = s
            smoothShift = t
            smoothPitchDeg = bestPitchDeg
            hasState = true
        } else {
            val a = emaAlpha.coerceIn(0.05f, 1.0f)
            smoothScale = a * s + (1f - a) * smoothScale
            smoothShift = a * t + (1f - a) * smoothShift
            smoothPitchDeg = a * bestPitchDeg + (1f - a) * smoothPitchDeg
        }

        return DepthCalibrationResult(
            valid = true,
            scale = smoothScale,
            shift = smoothShift,
            pitchDownDeg = smoothPitchDeg,
            rSquared = bestR2.toFloat(),
            binsUsed = bestBins,
        )
    }

    private fun invalidFallback(): DepthCalibrationResult {
        return DepthCalibrationResult(valid = false)
    }

    companion object {
        private const val FLOOR_X_START = 0.30f
        private const val FLOOR_X_END = 0.70f
        private const val FLOOR_Y_START = 0.62f
        private const val FLOOR_Y_END = 0.97f
        private const val NUM_BINS = 12
        private const val MIN_BINS = 6
        private const val MIN_R2 = 0.60
    }
}
