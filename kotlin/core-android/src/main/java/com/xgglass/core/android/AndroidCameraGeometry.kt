package com.xgglass.core.android

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.SystemClock
import com.xgglass.core.CameraGeometry
import com.xgglass.core.CameraPosition
import com.xgglass.core.DEFAULT_PITCH_PRIOR_GLASSES_DEG
import com.xgglass.core.DEFAULT_PITCH_PRIOR_PHONE_CHEST_DEG
import com.xgglass.core.DepthCalibrator
import com.xgglass.core.MotionSensorLocation
import com.xgglass.core.NO_SENSOR_PITCH_HALF_WIDTH_DEG
import com.xgglass.core.cameraHeightFor
import com.xgglass.core.pitchDownFromGravityDeg
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan

/**
 * Provides runtime [CameraGeometry] (height, vertical FOV, gravity-derived pitch) and owns the
 * shared [DepthCalibrator] used by [AndroidDepthEstimator].
 */
object AndroidCameraGeometry {
    private const val FALLBACK_PORTRAIT_VFOV_DEG = 60f
    private const val FALLBACK_LANDSCAPE_VFOV_DEG = 40f
    private const val GRAVITY_STALE_MS = 3_000L

    @Volatile
    var userHeightCm: Int = 170

    @Volatile
    var position: CameraPosition = CameraPosition.PHONE_CHEST

    @Volatile
    var motionSource: MotionSensorLocation = MotionSensorLocation.NONE

    @Volatile
    var pitchOffsetDeg: Float = 0f

    @Volatile
    var overrideGeometry: CameraGeometry? = null

    val calibrator: DepthCalibrator = DepthCalibrator()

    @Volatile
    private var sensorLongFovDeg: Float? = null

    @Volatile
    private var sensorShortFovDeg: Float? = null

    @Volatile
    private var lastPitchDownDeg: Float? = null

    @Volatile
    private var lastPitchAtMs: Long = 0L

    private var gx = 0f
    private var gy = 0f
    private var gz = 0f
    private var gravityInit = false

    fun init(context: Context) {
        runCatching {
            val mgr = context.applicationContext.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return
            for (id in mgr.cameraIdList) {
                val chars = mgr.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                if (facing != CameraCharacteristics.LENS_FACING_BACK) continue
                val focals = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                val size = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                if (focals != null && focals.isNotEmpty() && size != null && size.width > 0f && size.height > 0f) {
                    val f = focals[0].toDouble()
                    if (f > 0.1) {
                        val longSide = maxOf(size.width, size.height).toDouble()
                        val shortSide = minOf(size.width, size.height).toDouble()
                        sensorLongFovDeg = (2.0 * atan(longSide / (2.0 * f)) * 180.0 / PI).toFloat()
                        sensorShortFovDeg = (2.0 * atan(shortSide / (2.0 * f)) * 180.0 / PI).toFloat()
                        break
                    }
                }
            }
        }
    }

    fun resetCalibrator() {
        calibrator.reset()
    }

    fun onAcceleration(ax: Float, ay: Float, az: Float, nowMs: Long = SystemClock.elapsedRealtime()) {
        val alpha = 0.2f
        if (!gravityInit) {
            gx = ax; gy = ay; gz = az
            gravityInit = true
        } else {
            gx = alpha * ax + (1f - alpha) * gx
            gy = alpha * ay + (1f - alpha) * gy
            gz = alpha * az + (1f - alpha) * gz
        }
        val pitchDeg = pitchDownFromGravityDeg(gx, gy, gz) ?: return
        lastPitchDownDeg = pitchDeg
        lastPitchAtMs = nowMs
    }

    fun clearPitch() {
        gravityInit = false
        lastPitchDownDeg = null
        lastPitchAtMs = 0L
    }

    fun defaultPitchPriorDeg(pos: CameraPosition = position): Float = when (pos) {
        CameraPosition.GLASSES -> DEFAULT_PITCH_PRIOR_GLASSES_DEG
        CameraPosition.PHONE_CHEST -> DEFAULT_PITCH_PRIOR_PHONE_CHEST_DEG
    }

    fun current(frameW: Int, frameH: Int, nowMs: Long = SystemClock.elapsedRealtime()): CameraGeometry {
        overrideGeometry?.let { return it }
        val isPortrait = frameH > frameW
        val vFov = if (isPortrait) {
            sensorLongFovDeg ?: FALLBACK_PORTRAIT_VFOV_DEG
        } else {
            sensorShortFovDeg ?: FALLBACK_LANDSCAPE_VFOV_DEG
        }
        val freshSensorPitch = if (motionSource == MotionSensorLocation.HOST_DEVICE) {
            lastPitchDownDeg
                ?.takeIf { (nowMs - lastPitchAtMs) <= GRAVITY_STALE_MS && it in -15f..60f }
        } else {
            null
        }
        val pitch: Float
        val halfWidth: Float
        if (freshSensorPitch != null) {
            pitch = (freshSensorPitch + pitchOffsetDeg.coerceIn(-30f, 30f)).coerceIn(0f, 60f)
            halfWidth = 8f
        } else {
            pitch = (defaultPitchPriorDeg(position) + pitchOffsetDeg.coerceIn(-30f, 30f)).coerceIn(0f, 45f)
            halfWidth = NO_SENSOR_PITCH_HALF_WIDTH_DEG
        }
        return CameraGeometry(
            heightM = cameraHeightFor(userHeightCm, position),
            vFovDeg = vFov,
            pitchDownDeg = pitch,
            pitchSearchHalfWidthDeg = halfWidth,
        )
    }

    fun describe(frameW: Int = 640, frameH: Int = 480): String {
        val g = current(frameW, frameH)
        return String.format(
            Locale.US,
            "source=%s pos=%s h=%.2fm vFov=%.1f° pitch=%.1f°±%.0f° offset=%.1f°",
            motionSource.name,
            position.name,
            g.heightM,
            g.vFovDeg,
            g.pitchDownDeg ?: -1f,
            g.pitchSearchHalfWidthDeg,
            pitchOffsetDeg,
        )
    }
}
