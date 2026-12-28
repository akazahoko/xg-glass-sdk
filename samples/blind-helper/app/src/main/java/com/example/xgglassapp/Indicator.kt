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
fun detectionBackend(raw: String): BadgeSpec = when (raw.trim().lowercase()) {
    "ai", "vision-ai", "vision_ai", "llm", "online" -> BadgeSpec(
        label = "Cloud Vision AI",
        hint = "Object detection runs on the cloud vision API. Requires network access.",
        color = "#E3F2FD",
        textColor = "#0D47A1",
    )
    "hybrid" -> BadgeSpec(
        label = "Hybrid (YOLO + Depth + AI)",
        hint = "On-device YOLO + MiDaS Depth + Cloud Vision AI.",
        color = "#FFF8E1",
        textColor = "#E65100",
    )
    "yolo", "yolov8", "yolov8n", "tflite" -> BadgeSpec(
        label = "On-device YOLO + Depth",
        hint = "Offline on-device YOLO + MiDaS Depth (walls/doors). Tier set in Performance Mode.",
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    "mlkit" -> BadgeSpec(
        label = "On-device ML Kit",
        hint = "5-class ML Kit detection runs offline on-device.",
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    else -> BadgeSpec(
        label = "Hybrid (YOLO + AI)",
        hint = "Defaulting to on-device YOLOv8n + Cloud Vision AI context.",
        color = "#FFF8E1",
        textColor = "#E65100",
    )
}

/**
 * The OCR backend used by the Read Text command, resolved from the raw token
 * persisted by [com.example.xgglassapp.SettingsManager].
 */
fun ocrBackend(raw: String): BadgeSpec = when (raw.trim().lowercase()) {
    "hybrid" -> BadgeSpec(
        label = "Hybrid",
        hint = "On-device ML Kit first, upgrading to cloud vision when needed.",
        color = "#FFF8E1",
        textColor = "#E65100",
    )
    "mlkit-zh" -> BadgeSpec(
        label = "ML Kit Offline (zh)",
        hint = "Chinese and Latin text recognition runs on-device. No network needed.",
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    "mlkit-en" -> BadgeSpec(
        label = "ML Kit Offline (en)",
        hint = "Latin text recognition runs on-device. No network needed.",
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    "vision-ai" -> BadgeSpec(
        label = "Cloud Vision AI",
        hint = "Text recognition runs on the cloud vision API. Requires network access.",
        color = "#E3F2FD",
        textColor = "#0D47A1",
    )
    else -> BadgeSpec(
        label = "Hybrid",
        hint = "Unknown setting value; falling back to hybrid OCR.",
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
): BadgeSpec = when {
    url.isBlank() -> BadgeSpec(
        label = "Offline",
        hint = "No AI API base URL configured. AI commands run in demo mode.",
        color = "#FFEBEE",
        textColor = "#C62828",
    )
    !hasApiKey -> BadgeSpec(
        label = "Unavailable",
        hint = "No AI API key set. AI commands run in demo mode until a key is added.",
        color = "#FFF8E1",
        textColor = "#E65100",
    )
    online -> BadgeSpec(
        label = "Ready",
        hint = "${model.ifBlank { "AI model" }} ready (${url}).",
        color = "#E8F5E9",
        textColor = "#1B5E20",
    )
    else -> BadgeSpec(
        label = "Unavailable",
        hint = "AI API did not respond. Check your network or API settings.",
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
fun renderDetectionBackend(tv: TextView, tvHint: TextView, detectionModel: String) {
    renderBadge(tv, tvHint, detectionBackend(detectionModel))
}

/**
 * Renders the OCR backend badge from the persisted OCR-model raw token.
 */
fun renderOcrBackend(tv: TextView, tvHint: TextView, ocrModel: String) {
    renderBadge(tv, tvHint, ocrBackend(ocrModel))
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
) {
    renderBadge(tv, tvHint, aiAvailability(url, hasApiKey, online, model))
}