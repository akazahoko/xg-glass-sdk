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
 * The OCR backend used by the Read Text command, resolved from the raw token
 * persisted by [com.example.xgglassapp.SettingsManager].
 */
fun ocrBackend(raw: String, zh: Boolean = false): BadgeSpec = when (raw.trim().lowercase()) {
    "hybrid" -> BadgeSpec(
        label = if (zh) "混合模式" else "Hybrid",
        hint = if (zh) "優先使用雲端視覺 AI 提高準確度，離線或失敗時自動退回裝置端 ML Kit。" else "Cloud Vision AI first for higher accuracy, with automatic on-device ML Kit offline fallback.",
        color = "#FFF8E1",
        textColor = "#E65100",
    )
    "mlkit-zh" -> BadgeSpec(
        label = if (zh) "ML Kit 離線（中文）" else "ML Kit Offline (zh)",
        hint = if (zh) "中文及拉丁文字辨識在裝置端離線運作，無需網絡。" else "Chinese and Latin text recognition runs on-device. No network needed.",
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    "mlkit-en" -> BadgeSpec(
        label = if (zh) "ML Kit 離線（英文）" else "ML Kit Offline (en)",
        hint = if (zh) "拉丁文字辨識在裝置端離線運作，無需網絡。" else "Latin text recognition runs on-device. No network needed.",
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    "vision-ai" -> BadgeSpec(
        label = if (zh) "雲端視覺 AI" else "Cloud Vision AI",
        hint = if (zh) "文字辨識使用雲端視覺 API，需要網絡連線。" else "Text recognition runs on the cloud vision API. Requires network access.",
        color = "#E3F2FD",
        textColor = "#0D47A1",
    )
    else -> BadgeSpec(
        label = if (zh) "混合模式" else "Hybrid",
        hint = if (zh) "未知的設定值，已改回使用混合 OCR。" else "Unknown setting value; falling back to hybrid OCR.",
        color = "#FFF8E1",
        textColor = "#E65100",
    )
}

/**
 * Whether the configured AI endpoint responds on the network.
 *
 * [online] is the result of a lightweight HTTP GET against [url]; it is probed lazily in
 * the background so the main thread is never blocked. [hasApiKey] distinguishes "the API
 * answers" from "the AI model is actually reachable", since the app falls back to demo mode
 * when no API key is configured.
 */
fun aiAvailability(
    url: String,
    hasApiKey: Boolean,
    online: Boolean,
    model: String = "",
    zh: Boolean = false,
): BadgeSpec = when {
    url.isBlank() -> BadgeSpec(
        label = if (zh) "離線" else "Offline",
        hint = if (zh) "未設定 AI API 網址，AI 功能將以示範模式運作。" else "No AI API base URL configured. AI commands run in demo mode.",
        color = "#FFEBEE",
        textColor = "#C62828",
    )
    !hasApiKey -> BadgeSpec(
        label = if (zh) "無法使用" else "Unavailable",
        hint = if (zh) "未設定 AI API 金鑰，新增金鑰前將以示範模式運作。" else "No AI API key set. AI commands run in demo mode until a key is added.",
        color = "#FFF8E1",
        textColor = "#E65100",
    )
    online -> BadgeSpec(
        label = if (zh) "就緒" else "Ready",
        hint = if (zh) {
            "${model.ifBlank { "AI 模型" }} 已就緒（${url}）。"
        } else {
            "${model.ifBlank { "AI model" }} ready (${url})."
        },
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    else -> BadgeSpec(
        label = if (zh) "無法使用" else "Unavailable",
        hint = if (zh) "AI API 沒有回應，請檢查網絡或 API 設定。" else "AI API did not respond. Check your network or API settings.",
        color = "#FFEBEE",
        textColor = "#C62828",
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

/**
 * Renders the OCR backend badge from the persisted OCR-model raw token.
 */
fun renderOcrBackend(
    tv: TextView,
    tvHint: TextView,
    ocrModel: String,
    zh: Boolean = false,
) {
    renderBadge(tv, tvHint, ocrBackend(ocrModel, zh))
}

/**
 * Renders the AI-model availability badge. [online] is the result of a background probe of
 * the configured AI API base URL; the badge is painted on the main thread from that result.
 */
fun renderAiAvailability(
    tv: TextView,
    tvHint: TextView,
    url: String,
    hasApiKey: Boolean,
    online: Boolean,
    model: String = "",
    zh: Boolean = false,
) {
    renderBadge(tv, tvHint, aiAvailability(url, hasApiKey, online, model, zh))
}