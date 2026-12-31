package com.example.xgglassapp

import android.graphics.Color
import android.widget.TextView

/**
 * Coloured badge rendering shared by the main page and the settings page.
 *
 * Each [BadgeSpec] carries the short label, the description and the background/text colours
 * for one status line, so the same component can be reused for the object-detection backend,
 * the OCR backend and the AI-model availability indicator.
 */
data class BadgeSpec(
    val label: String,
    val hint: String,
    val color: String,
    val textColor: String,
)

/**
 * The object-detection backend used by the obstacle monitor, resolved from the raw
 * token persisted by [com.example.xgglassapp.SettingsManager].
 */
fun detectionBackend(raw: String, zh: Boolean = false): BadgeSpec = when (raw.trim().lowercase()) {
    "ai", "vision-ai", "vision_ai", "llm", "online" -> BadgeSpec(
        label = if (zh) "雲端視覺 AI" else "Cloud Vision AI",
        hint = if (zh) "物件偵測使用雲端視覺 API，需要網絡連線。" else "Object detection runs on the cloud vision API. Requires network access.",
        color = "#E3F2FD",
        textColor = "#0D47A1",
    )
    "hybrid" -> BadgeSpec(
        label = if (zh) "混合（YOLO + 深度 + AI）" else "Hybrid (YOLO + Depth + AI)",
        hint = if (zh) "裝置端 YOLO + MiDaS 深度估算 + 雲端視覺 AI。" else "On-device YOLO + MiDaS Depth + Cloud Vision AI.",
        color = "#FFF8E1",
        textColor = "#E65100",
    )
    "yolo", "yolov8", "yolov8n", "tflite" -> BadgeSpec(
        label = if (zh) "裝置端 YOLO + 深度" else "On-device YOLO + Depth",
        hint = if (zh) "離線裝置端 YOLO + MiDaS 深度估算（牆壁／門）。可在效能模式調整級別。" else "Offline on-device YOLO + MiDaS Depth (walls/doors). Tier set in Performance Mode.",
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    "mlkit" -> BadgeSpec(
        label = if (zh) "裝置端 ML Kit" else "On-device ML Kit",
        hint = if (zh) "5 類 ML Kit 偵測在裝置端離線運作。" else "5-class ML Kit detection runs offline on-device.",
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    else -> BadgeSpec(
        label = if (zh) "混合（YOLO + AI）" else "Hybrid (YOLO + AI)",
        hint = if (zh) "預設使用裝置端 YOLOv8n 配合雲端視覺 AI。" else "Defaulting to on-device YOLOv8n + Cloud Vision AI context.",
        color = "#FFF8E1",
        textColor = "#E65100",
    )
}

/**
 * Paints [spec] onto [tv] (the badge) and [tvHint] (the description below it).
 */
fun renderBadge(tv: TextView, tvHint: TextView, spec: BadgeSpec) {
    tv.apply {
        text = spec.label
        setBackgroundColor(Color.parseColor(spec.color))
        setTextColor(Color.parseColor(spec.textColor))
    }
    tvHint.text = spec.hint
}

/**
 * Renders the object-detection backend badge from the persisted [detectionModel] raw token.
 *
 * This is the same resolution [BlindHelperEntry.resolveDetectionModel] uses, so the indicator
 * always matches the backend actually selected by the obstacle monitor.
 */
fun renderDetectionBackend(
    tv: TextView,
    tvHint: TextView,
    detectionModel: String,
    zh: Boolean = false,
) {
    renderBadge(tv, tvHint, detectionBackend(detectionModel, zh))
}
