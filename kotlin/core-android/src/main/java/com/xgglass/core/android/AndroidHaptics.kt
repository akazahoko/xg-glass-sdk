package com.xgglass.core.android

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.xgglass.core.HapticPattern

object AndroidHaptics {
    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun trigger(pattern: HapticPattern): Result<Unit> {
        val ctx = appContext
            ?: return Result.failure(IllegalStateException("AndroidHaptics.init(context) was not called"))
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return Result.failure(IllegalStateException("Vibrator unavailable"))
        if (!vibrator.hasVibrator()) {
            return Result.failure(IllegalStateException("Vibrator unavailable"))
        }
        return try {
            val effect = when (pattern) {
                HapticPattern.SHORT_TAP -> VibrationEffect.createOneShot(80L, 120)
                HapticPattern.WARNING -> VibrationEffect.createOneShot(140L, VibrationEffect.DEFAULT_AMPLITUDE)
                HapticPattern.URGENT_DOUBLE ->
                    VibrationEffect.createWaveform(longArrayOf(0, 140, 100, 140), intArrayOf(0, 255, 0, 255), -1)
            }
            vibrator.vibrate(effect)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
