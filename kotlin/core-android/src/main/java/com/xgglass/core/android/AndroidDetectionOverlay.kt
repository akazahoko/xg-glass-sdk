package com.xgglass.core.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import com.xgglass.core.DetectedItem
import java.util.Locale

/**
 * Renders frame-synced vision detections onto a preview bitmap.
 *
 * Used by the Blind Helper camera and debug previews so both pages share one overlay style
 * (green bounding boxes with `<label> <confidence>% · <distance>m` pills).
 */
object AndroidDetectionOverlay {
    fun drawDetectionBoxes(source: Bitmap, items: List<DetectedItem>): Bitmap {
        val mutable = if (source.isMutable) source else source.copy(Bitmap.Config.ARGB_8888, true)
        val w = mutable.width.toFloat()
        val h = mutable.height.toFloat()
        if (w <= 0f || h <= 0f) return mutable

        val canvas = Canvas(mutable)
        val strokeW = (minOf(w, h) * 0.008f).coerceIn(3f, 8f)
        val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#00E676")
            strokeWidth = strokeW
        }
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.argb(205, 27, 94, 32)
        }
        val textSizePx = (minOf(w, h) * 0.038f).coerceIn(14f, 28f)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = textSizePx
            typeface = Typeface.DEFAULT_BOLD
        }
        val padH = textSizePx * 0.35f
        val padV = textSizePx * 0.22f
        val fm = textPaint.fontMetrics
        val textH = fm.descent - fm.ascent

        for (item in items) {
            val left = (item.box.left * w).coerceIn(0f, w)
            val top = (item.box.top * h).coerceIn(0f, h)
            val right = (item.box.right * w).coerceIn(left, w)
            val bottom = (item.box.bottom * h).coerceIn(top, h)
            if (right - left < 2f || bottom - top < 2f) continue

            canvas.drawRect(left, top, right, bottom, boxPaint)

            val confPct = (item.confidence * 100f).toInt().coerceIn(0, 100)
            val distSuffix = item.estimatedDistanceM
                ?.takeIf { it.isFinite() && it in 0.2f..5.0f }
                ?.let { " · ${"%.1f".format(Locale.US, it)}m" }
                ?: ""
            val labelText = "${item.label} $confPct%$distSuffix"
            val pillW = textPaint.measureText(labelText) + padH * 2f
            val pillH = textH + padV * 2f
            val pillLeft = left.coerceIn(0f, (w - pillW).coerceAtLeast(0f))
            val pillTop = if (top >= pillH) top - pillH else top.coerceIn(0f, (h - pillH).coerceAtLeast(0f))
            val pillRect = RectF(
                pillLeft,
                pillTop,
                (pillLeft + pillW).coerceAtMost(w),
                (pillTop + pillH).coerceAtMost(h),
            )
            canvas.drawRoundRect(pillRect, 4f, 4f, pillPaint)
            canvas.drawText(labelText, pillRect.left + padH, pillRect.top + padV - fm.ascent, textPaint)
        }
        return mutable
    }
}
