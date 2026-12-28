package com.xgglass.core

enum class ResponseVerbosity {
    BRIEF,
    NORMAL,
    DETAILED,
}

fun parseResponseVerbosity(raw: String?): ResponseVerbosity = when (raw?.trim()?.lowercase()) {
    "brief", "short", "concise" -> ResponseVerbosity.BRIEF
    "detailed", "detail", "full", "verbose" -> ResponseVerbosity.DETAILED
    else -> ResponseVerbosity.NORMAL
}

enum class AssistMode {
    DESCRIBE_SCENE,
    OCR,
    ENLARGE,
    OBSTACLE_START,
    OBSTACLE_STOP,
    RETRY,
    SET_SENSITIVITY,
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
        val sensitivity = parseSensitivity(text, lower)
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
            isRetryQuery(text, lower) -> AssistMode.RETRY
            sensitivity != null -> AssistMode.SET_SENSITIVITY
            text.isNotBlank() -> AssistMode.ASK_QA
            else -> AssistMode.UNKNOWN
        }
        val target = if (mode == AssistMode.ENLARGE) {
            extractEnlargeTarget(text, lower)
        } else null
        return ParsedIntent(mode, target, sensitivity, null, text)
    }

    private fun parseSensitivity(text: String, lower: String): Float? = when {
        lower.contains("less sensitive") || lower.contains("lower sensitivity") ||
            lower.contains("warn closer") || text.contains("唔好咁敏感") ||
            text.contains("近啲先提") || text.contains("降低敏感") -> 0.7f
        lower.contains("normal sensitivity") || lower.contains("reset sensitivity") ||
            lower.contains("default sensitivity") || text.contains("正常敏感") ||
            text.contains("重設敏感") -> 1.0f
        lower.contains("more sensitive") || lower.contains("higher sensitivity") ||
            lower.contains("warn earlier") || text.contains("敏感啲") ||
            text.contains("早啲提") || text.contains("提高敏感") -> 1.5f
        lower.contains("sensitive") || text.contains("敏感") -> 1.25f
        else -> null
    }

    private fun isRetryQuery(text: String, lower: String): Boolean =
        lower.contains("try again") ||
            lower.contains("retry") ||
            lower.contains("retake") ||
            lower.contains("redo") ||
            lower.contains("do that again") ||
            lower.contains("repeat that") ||
            lower.contains("scan again") ||
            lower.contains("wrong answer") ||
            lower.contains("not right") ||
            text.contains("再試") ||
            text.contains("再嚟") ||
            text.contains("再影") ||
            text.contains("重做") ||
            text.contains("重試") ||
            text.contains("唔啱") ||
            text.contains("答錯") ||
            text.contains("再睇")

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
