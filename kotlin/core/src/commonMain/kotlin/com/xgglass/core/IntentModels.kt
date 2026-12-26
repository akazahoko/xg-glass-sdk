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
        val cantonese = languageHint?.startsWith("yue") == true ||
            languageHint?.startsWith("zh") == true
        val mode = when {
            lower.contains("stop obstacle") || lower.contains("stop warning") ||
                text.contains("停止障礙") || text.contains("關閉障礙") -> AssistMode.OBSTACLE_STOP
            lower.contains("start obstacle") || lower.contains("obstacle mode") ||
                text.contains("開障礙") || text.contains("障礙物偵測") -> AssistMode.OBSTACLE_START
            lower.contains("read text") || lower.contains("read sign") ||
                text.contains("讀字") || text.contains("讀文字") -> AssistMode.OCR
            lower.contains("enlarge") || lower.contains("zoom") ||
                text.contains("放大") -> AssistMode.ENLARGE
            lower.contains("describe") || lower.contains("what is") ||
                text.contains("描述") || text.contains("前面有") -> AssistMode.DESCRIBE_SCENE
            text.isNotBlank() -> AssistMode.ASK_QA
            else -> AssistMode.UNKNOWN
        }
        val sensitivity = if (lower.contains("sensitive") || text.contains("敏感")) 1.25f else null
        val target = if (mode == AssistMode.ENLARGE) {
            text.substringAfter("放大").trim().takeIf { it.isNotBlank() && !cantonese }
                ?: lower.substringAfter("enlarge").trim().takeIf { it.isNotBlank() }
        } else null
        return ParsedIntent(mode, target, sensitivity, null, text)
    }
}
