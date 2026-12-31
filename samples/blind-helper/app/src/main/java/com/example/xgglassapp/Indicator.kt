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
fun detectionBackend(
    raw: String,
    zh: Boolean = false,
    hybridCloud: Boolean = false,
): BadgeSpec {
    val spec = when (raw.trim().lowercase()) {
    "ai", "vision-ai", "vision_ai", "llm", "online" -> BadgeSpec(
        label = if (zh) "雲端視覺 AI" else "Cloud Vision AI",
        hint = if (zh) "物件偵測使用雲端視覺 API，需要網絡連線。" else "Object detection runs on the cloud vision API. Requires network access.",
        color = "#E3F2FD",
        textColor = "#0D47A1",
    )
    "hybrid" -> BadgeSpec(
        label = if (zh) "混合（本機 + 深度 + 雲端 AI）" else "Hybrid (Local + Depth + Cloud AI)",
        hint = if (zh) "裝置端本機模型 + MiDaS 深度估算 + 雲端視覺 AI。" else "On-device local model + MiDaS Depth + Cloud Vision AI.",
        color = "#FFF8E1",
        textColor = "#E65100",
    )
    "yolo", "yolov8", "yolov8n", "tflite" -> BadgeSpec(
        label = if (zh) "裝置端 YOLOv8n + 深度" else "On-device YOLOv8n + Depth",
        hint = if (zh) "離線 YOLOv8n COCO + MiDaS 深度估算。" else "Offline YOLOv8n COCO + MiDaS Depth.",
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    "yolo11", "yolo11n", "yolo11-nano", "yolo11_nano" -> BadgeSpec(
        label = if (zh) "裝置端 YOLO11n INT8 + 深度" else "On-device YOLO11n INT8 + Depth",
        hint = if (zh) "離線 YOLO11n INT8（640px）COCO + MiDaS 深度估算，更快更省電。" else "Offline YOLO11n INT8 (640px) COCO + MiDaS Depth, faster and lighter.",
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    "ov70", "yoloe", "yoloe26", "yolo_open_vocab", "open-vocab", "open_vocab", "blind_nav" -> BadgeSpec(
        label = if (zh) "裝置端 OV70 室內障礙物 + 深度" else "On-device OV70 indoor + Depth",
        hint = if (zh) "70 類室內導航模型（門、玻璃門、柱、樓梯、電梯）＋ MiDaS 深度，適合 HKUST 室內。" else "70-class indoor navigation model (door, glass door, pillar, stairs, lift) + MiDaS Depth for HKUST interiors.",
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    "ssd", "ssdmv2", "ssdlite", "ssd_mobilenet_v2", "ssd-mobilenet-v2", "mobilenetv2" -> BadgeSpec(
        label = if (zh) "裝置端 SSD-MobileNetV2 + 深度" else "On-device SSD-MobileNetV2 + Depth",
        hint = if (zh) "MediaPipe SSD-MobileNetV2 FP16（256px）COCO + MiDaS 深度估算。" else "Offline MediaPipe SSD-MobileNetV2 FP16 (256px) COCO + MiDaS Depth.",
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    "lite0", "fast_lite", "fast-lite", "efficientdet_lite0", "efficientdet-lite0" -> BadgeSpec(
        label = if (zh) "裝置端 EfficientDet-Lite0 + 深度" else "On-device EfficientDet-Lite0 + Depth",
        hint = if (zh) "離線 EfficientDet-Lite0 INT8（320px）COCO + MiDaS 深度估算。" else "Offline EfficientDet-Lite0 INT8 (320px) COCO + MiDaS Depth.",
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    "lite2", "balanced_lite2", "balanced-lite2", "efficientdet_lite2", "efficientdet-lite2" -> BadgeSpec(
        label = if (zh) "裝置端 EfficientDet-Lite2 + 深度" else "On-device EfficientDet-Lite2 + Depth",
        hint = if (zh) "離線 EfficientDet-Lite2 INT8（448px）COCO + MiDaS 深度估算。" else "Offline EfficientDet-Lite2 INT8 (448px) COCO + MiDaS Depth.",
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
        label = if (zh) "裝置端高效能模型" else "On-device detector",
        hint = if (zh) "使用所選裝置端模型 + 深度估算。" else "Runs the selected on-device model + MiDaS Depth.",
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    }
    val isCloudOnly = raw.trim().lowercase() in setOf("ai", "vision-ai", "vision_ai", "llm", "online")
    if (!hybridCloud || isCloudOnly) return spec
    return spec.copy(
        label = spec.label + if (zh) " + 雲端 AI" else " + Cloud AI",
        hint = spec.hint + if (zh) {
            " 已開啟混合雲端輔助，會與本機模型並行分析。"
        } else {
            " Hybrid cloud assist is ON and runs in parallel with this local model."
        },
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
    hybridCloud: Boolean = false,
) {
    renderBadge(tv, tvHint, detectionBackend(detectionModel, zh, hybridCloud))
}
