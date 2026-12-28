package com.xgglass.core

enum class AssistMode {
    DESCRIBE_SCENE,
    OCR,
    ENLARGE,
    OBSTACLE_START,
    OBSTACLE_STOP,
    ASK_QA,
    UNKNOWN,
}

data class ParsedIntent(
    val mode: AssistMode,
    val targetObject: String? = null,
    val sensitivity: Float? = null,
    val maxDistanceM: Float? = null,
    val rawQuery: String,
)

object IntentParser {
    fun parse(utterance: String, languageHint: String? = null): ParsedIntent {
        val text = utterance.trim()
        val lower = text.lowercase()
        val mode = when {
            lower.contains("stop obstacle") || lower.contains("stop warning") ||
                text.contains("停止障礙") || text.contains("停障礙") ||
                text.contains("關閉障礙") -> AssistMode.OBSTACLE_STOP
            lower.contains("start obstacle") || lower.contains("obstacle mode") ||
                text.contains("開障礙") || text.contains("障礙物偵測") -> AssistMode.OBSTACLE_START
            lower.contains("read text") || lower.contains("read this") ||
                lower.contains("read sign") || text.contains("讀字") ||
                text.contains("讀文字") || text.contains("讀出") -> AssistMode.OCR
            lower.contains("enlarge") || lower.contains("zoom") ||
                lower.contains("what am i pointing") || lower.contains("what is this i'm pointing") ||
                text.contains("放大") || text.contains("指住") ||
                text.contains("我指緊") || text.contains("我指") -> AssistMode.ENLARGE
            lower.contains("describe") || lower.contains("what is in front") ||
                lower.contains("what's in front") || text.contains("描述") ||
                text.contains("前面有咩") -> AssistMode.DESCRIBE_SCENE
            text.isNotBlank() -> AssistMode.ASK_QA
            else -> AssistMode.UNKNOWN
        }
        val sensitivity = if (lower.contains("sensitive") || text.contains("敏感")) 1.25f else null
        val target = if (mode == AssistMode.ENLARGE) {
            extractEnlargeTarget(text, lower)
        } else null
        return ParsedIntent(mode, target, sensitivity, null, text)
    }

    fun isPointingQuery(query: String?): Boolean {
        val q = query?.trim()?.lowercase().orEmpty()
        if (q.isEmpty()) return false
        return q.contains("point") ||
            q.contains("what am i pointing") ||
            q.contains("指住") ||
            q.contains("指緊") ||
            q.contains("我指")
    }

    private fun extractEnlargeTarget(text: String, lower: String): String? {
        val raw = when {
            text.contains("放大") -> text.substringAfter("放大", missingDelimiterValue = "")
            lower.contains("zoom in on") -> text.substringAfter("zoom in on", missingDelimiterValue = "")
                .ifEmpty { lower.substringAfter("zoom in on", missingDelimiterValue = "") }
            lower.contains("zoom in") -> text.substringAfter("zoom in", missingDelimiterValue = "")
                .ifEmpty { lower.substringAfter("zoom in", missingDelimiterValue = "") }
            lower.contains("enlarge") -> {
                val idx = lower.indexOf("enlarge")
                if (idx >= 0) text.substring(idx + "enlarge".length) else ""
            }
            lower.contains("zoom") -> {
                val idx = lower.indexOf("zoom")
                if (idx >= 0) text.substring(idx + "zoom".length) else ""
            }
            isPointingQuery(text) -> "pointing"
            else -> ""
        }
        return raw.trim().trimStart(':', ',', '.', '。', '，').ifBlank { null }
    }
}
