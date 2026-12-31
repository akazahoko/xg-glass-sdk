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
    FIND_OBJECT,
    CHECK_CROSSWALK,
    CHECK_CURRENCY,
    CHECK_EXPIRY,
    IDENTIFY_ITEM,
    OBSTACLE_START,
    OBSTACLE_STOP,
    RETRY,
    REPEAT_LAST,
    FOLLOW_UP,
    HELP,
    SET_SENSITIVITY,
    SET_QUIET_MODE,
    ASK_QA,
    UNKNOWN,
}

data class ParsedIntent(
    val mode: AssistMode,
    val targetObject: String? = null,
    val sensitivity: Float? = null,
    val maxDistanceM: Float? = null,
    val rawQuery: String,
    val quietMode: Boolean? = null,
)

object IntentParser {
    fun parse(utterance: String, languageHint: String? = null): ParsedIntent {
        val text = utterance.trim()
        val lower = text.lowercase()
        val sensitivity = parseSensitivity(text, lower)
        val quietMode = parseQuietMode(text, lower)
        val mode = when {
            isPrefixedFollowUpQuery(text, lower) -> AssistMode.FOLLOW_UP
            quietMode != null -> AssistMode.SET_QUIET_MODE
            isObstacleStopQuery(text, lower) -> AssistMode.OBSTACLE_STOP
            isObstacleStartQuery(text, lower) -> AssistMode.OBSTACLE_START
            lower.contains("enlarge") || lower.contains("zoom") ||
                lower.contains("what am i pointing") || lower.contains("what is this i'm pointing") ||
                text.contains("放大") || text.contains("指住") ||
                text.contains("我指緊") || text.contains("我指") -> AssistMode.ENLARGE
            isCrosswalkQuery(text, lower) -> AssistMode.CHECK_CROSSWALK
            isCurrencyQuery(text, lower) -> AssistMode.CHECK_CURRENCY
            isExpiryQuery(text, lower) -> AssistMode.CHECK_EXPIRY
            lower.contains("read text") || lower.contains("read this") ||
                lower.contains("read sign") || text.contains("讀字") ||
                text.contains("讀文字") || text.contains("讀出") -> AssistMode.OCR
            isIdentifyItemQuery(text, lower) -> AssistMode.IDENTIFY_ITEM
            lower.contains("describe") || lower.contains("what is in front") ||
                lower.contains("what's in front") || text.contains("描述") ||
                text.contains("前面有咩") -> AssistMode.DESCRIBE_SCENE
            isFindObjectQuery(text, lower) -> AssistMode.FIND_OBJECT
            isRepeatLastQuery(text, lower) -> AssistMode.REPEAT_LAST
            isRetryQuery(text, lower) -> AssistMode.RETRY
            isFollowUpQuery(text, lower) -> AssistMode.FOLLOW_UP
            isHelpQuery(text, lower) -> AssistMode.HELP
            sensitivity != null -> AssistMode.SET_SENSITIVITY
            text.isNotBlank() -> AssistMode.ASK_QA
            else -> AssistMode.UNKNOWN
        }
        val target = when (mode) {
            AssistMode.ENLARGE -> extractEnlargeTarget(text, lower)
            AssistMode.FIND_OBJECT -> extractFindTarget(text, lower)
            AssistMode.FOLLOW_UP -> extractFollowUpTarget(text, lower)
            else -> null
        }
        return ParsedIntent(
            mode = mode,
            targetObject = target,
            sensitivity = sensitivity,
            maxDistanceM = null,
            rawQuery = text,
            quietMode = quietMode,
        )
    }

    private fun parseQuietMode(text: String, lower: String): Boolean? {
        val hasQuietTermEn = lower.contains("quiet") || lower.contains("silent") ||
            lower.contains("haptic") || lower.contains("mute")
        val hasNegationEn = lower.contains("turn off") || lower.contains("disable") ||
            lower.contains("exit") || lower.contains("stop") ||
            lower.contains("switch off") || lower.contains("end ")
        val hasQuietTermYue = text.contains("靜音") || text.contains("震動")
        val hasNegationYue = text.contains("關閉") || text.contains("熄") ||
            text.contains("唔要") || text.contains("停") || text.contains("退出")
        return when {
            lower.contains("voice alerts") || lower.contains("unmute obstacle") ||
                lower.contains("normal audio") || lower.contains("loud mode") ||
                (hasNegationEn && hasQuietTermEn) ||
                text.contains("開返語音") || text.contains("取消靜音") ||
                (hasNegationYue && hasQuietTermYue) -> false
            lower.contains("quiet mode") || lower.contains("silent mode") ||
                lower.contains("haptic only") || lower.contains("mute obstacle") ||
                lower.contains("quiet obstacle") || lower.contains("silent obstacle") ||
                text.contains("靜音模式") || text.contains("震動模式") ||
                text.contains("靜音障礙") || text.contains("震動障礙") -> true
            else -> null
        }
    }

    private fun isObstacleStopQuery(text: String, lower: String): Boolean =
        lower.contains("stop obstacle") || lower.contains("stop warning") ||
            lower.contains("turn off obstacle") || lower.contains("disable obstacle") ||
            lower.contains("switch off obstacle") || lower.contains("shut off obstacle") ||
            lower.contains("cancel obstacle") || lower.contains("exit obstacle") ||
            lower.contains("end obstacle") || lower.contains("obstacle mode off") ||
            lower.contains("obstacle off") ||
            text.contains("停止障礙") || text.contains("停障礙") ||
            text.contains("關閉障礙") || text.contains("閂障礙") ||
            text.contains("熄障礙") || text.contains("停用障礙") ||
            text.contains("退出障礙") || text.contains("取消障礙") ||
            text.contains("唔要障礙") || text.contains("唔好開障礙") ||
            text.contains("停止避障") || text.contains("停避障") ||
            text.contains("關閉避障") || text.contains("熄避障") ||
            text.contains("停用避障") || text.contains("退出避障") ||
            text.contains("取消避障") || text.contains("唔要避障")

    private fun isObstacleStartQuery(text: String, lower: String): Boolean =
        lower.contains("start obstacle") || lower.contains("obstacle mode") ||
            lower.contains("obstacle detection") || lower.contains("switch to obstacle") ||
            lower.contains("switch to walk") || lower.contains("go to obstacle") ||
            lower.contains("change to obstacle") || lower.contains("enter obstacle") ||
            lower.contains("turn on obstacle") || lower.contains("enable obstacle") ||
            lower.contains("walking mode") || lower.contains("walk mode") ||
            lower.contains("navigation mode") ||
            text.contains("開障礙") || text.contains("障礙物偵測") ||
            text.contains("障礙物模式") || text.contains("障礙模式") ||
            text.contains("避障模式") || text.contains("轉去障礙") ||
            text.contains("轉去避障") || text.contains("轉為障礙") ||
            text.contains("轉做障礙") || text.contains("切換到障礙") ||
            text.contains("切換去障礙") || text.contains("切換至障礙") ||
            text.contains("切換障礙") || text.contains("切換到避障") ||
            text.contains("切換去避障") || text.contains("進入障礙") ||
            text.contains("入障礙") || text.contains("開啟障礙") ||
            text.contains("打開障礙") || text.contains("啟動障礙") ||
            text.contains("用障礙") || text.contains("開始障礙") ||
            text.contains("開始避障") || text.contains("啟動避障") ||
            text.contains("行路模式") || text.contains("步行模式") ||
            text.contains("走路模式") || text.contains("導航模式")

    private fun isCrosswalkQuery(text: String, lower: String): Boolean =
        lower.contains("traffic light") || lower.contains("crosswalk") ||
            lower.contains("crossing") || lower.contains("can i cross") ||
            lower.contains("green man") || lower.contains("red light") ||
            text.contains("紅綠燈") || text.contains("過馬路") ||
            text.contains("斑馬線") || text.contains("綠公仔") ||
            text.contains("紅公仔")

    private fun isCurrencyQuery(text: String, lower: String): Boolean =
        lower.contains("banknote") || lower.contains("what bill") ||
            lower.contains("what note") || lower.contains("check money") ||
            lower.contains("how much money") || lower.contains("currency") ||
            lower.contains("hkd") || lower.contains("octopus") ||
            lower.contains("price tag") || lower.contains("check price") ||
            text.contains("銀紙") || text.contains("紙幣") ||
            text.contains("八達通") || text.contains("睇價錢") ||
            text.contains("咩價錢") || text.contains("幾多錢一張")

    private fun isExpiryQuery(text: String, lower: String): Boolean =
        lower.contains("expiry") || lower.contains("expiration") ||
            lower.contains("expire") || lower.contains("best before") ||
            lower.contains("use by") || lower.contains("medicine") ||
            lower.contains("dosage") || text.contains("到期") ||
            text.contains("過期") || text.contains("食用日期") ||
            text.contains("食藥") || text.contains("藥樽") ||
            text.contains("藥袋")

    private fun isFindObjectQuery(text: String, lower: String): Boolean =
        lower.contains("find ") || lower == "find" ||
            lower.contains("where is ") || lower.contains("locate ") ||
            lower.contains("search for ") || lower.contains("look for ") ||
            text.contains("幫我搵") || text.contains("邊度有") ||
            text.contains("同我搵") || text.contains("想搵") ||
            (text.startsWith("搵") && text.length > 1) ||
            text == "搵"

    private fun isIdentifyItemQuery(text: String, lower: String): Boolean =
        lower.contains("what color") ||
            lower.contains("what colour") ||
            lower.contains("what am i holding") ||
            lower.contains("identify this") ||
            lower.contains("identify item") ||
            text.contains("咩色") ||
            text.contains("咩顏色") ||
            text.contains("我揸住咩") ||
            text.contains("呢個係咩")

    private fun isHelpQuery(text: String, lower: String): Boolean {
        val normalized = lower.trimEnd('.', '?', '!', '。', '？', '！', ',', '，').trim()
        return lower.contains("what can you do") ||
            lower.contains("what can i say") ||
            lower.contains("voice commands") ||
            normalized == "help" ||
            normalized == "help me" ||
            normalized == "i need help" ||
            normalized == "need help" ||
            normalized == "show help" ||
            text.contains("有咩功能") ||
            text.contains("點用") ||
            text.contains("功能清單")
    }

    private fun isRepeatLastQuery(text: String, lower: String): Boolean {
        val exactNormalized = lower.trimEnd('.', '?', '!', '。', '？', '！', ',', '，').trim()
        return exactNormalized == "repeat" ||
            exactNormalized == "repeat please" ||
            exactNormalized == "repeat, please" ||
            lower.contains("repeat that") ||
            lower.contains("repeat last") ||
            lower.contains("repeat answer") ||
            lower.contains("say that again") ||
            lower.contains("what did you say") ||
            text.contains("講多次") ||
            text.contains("再講一次") ||
            text.contains("重讀")
    }

    private fun isPrefixedFollowUpQuery(text: String, lower: String): Boolean =
        lower.startsWith("ask follow up") ||
            lower.startsWith("follow up") ||
            lower.startsWith("follow-up") ||
            lower.startsWith("more about that") ||
            text.startsWith("繼續問") ||
            text.startsWith("追問") ||
            text.startsWith("再問")

    private fun isFollowUpQuery(text: String, lower: String): Boolean =
        lower.contains("ask follow up") ||
            lower.contains("follow up") ||
            lower.contains("follow-up") ||
            lower.contains("more about that") ||
            text.contains("繼續問") ||
            text.contains("追問") ||
            text.contains("再問")

    private fun extractFollowUpTarget(text: String, lower: String): String? {
        val enPrefixes = listOf("ask follow up", "follow-up", "follow up", "more about that")
        val yuePrefixes = listOf("繼續問", "追問", "再問")
        val raw = when {
            yuePrefixes.any { text.contains(it) } -> {
                val hit = yuePrefixes.first { text.contains(it) }
                text.substringAfter(hit, missingDelimiterValue = "")
            }
            else -> {
                val hit = enPrefixes.firstOrNull { lower.contains(it) }
                if (hit != null) {
                    val idx = lower.indexOf(hit)
                    if (idx >= 0) text.substring(idx + hit.length) else ""
                } else {
                    ""
                }
            }
        }
        return raw.trim()
            .trimStart(':', ',', '.', '-', '—', '。', '，')
            .trim()
            .ifBlank { null }
    }

    private fun parseSensitivity(text: String, lower: String): Float? = when {
        lower.contains("less sensitive") || lower.contains("lower sensitivity") ||
            lower.contains("too sensitive") || lower.contains("not so sensitive") ||
            lower.contains("warn closer") || text.contains("唔好咁敏感") ||
            text.contains("太敏感") || text.contains("近啲先提") ||
            text.contains("降低敏感") -> 0.7f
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

    /**
     * Extracts the follow-up question text, preferring an explicit [targetObject] and
     * stripping bare "follow up" / "追問" prefixes.
     */
    fun extractFollowUpPrompt(targetObject: String?, rawQuestion: String): String {
        val candidate = targetObject?.trim()?.takeIf { it.isNotEmpty() }
            ?: rawQuestion.trim().replace(FOLLOW_UP_PREFIX_REGEX, "")
        return candidate.trim(' ', ':', '：', ',', '，', '.', '。', '?', '？')
    }

    private val FOLLOW_UP_PREFIX_REGEX =
        Regex("^(?:follow[- ]?up|ask again|追問)[\\s:：,，.。]*", RegexOption.IGNORE_CASE)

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

    private fun extractFindTarget(text: String, lower: String): String? {
        val raw = when {
            text.contains("幫我搵") -> text.substringAfter("幫我搵", missingDelimiterValue = "")
            text.contains("同我搵") -> text.substringAfter("同我搵", missingDelimiterValue = "")
            text.contains("想搵") -> text.substringAfter("想搵", missingDelimiterValue = "")
            text.contains("邊度有") -> text.substringAfter("邊度有", missingDelimiterValue = "")
            text.contains("搵") -> text.substringAfter("搵", missingDelimiterValue = "")
            else -> {
                val enPrefixes = listOf("search for ", "look for ", "where is ", "locate ", "find ")
                val hit = enPrefixes.firstOrNull { lower.contains(it) }
                if (hit != null) {
                    val idx = lower.indexOf(hit)
                    if (idx >= 0) text.substring(idx + hit.length) else ""
                } else {
                    ""
                }
            }
        }
        var cleaned = raw.trim()
            .trimStart(':', ',', '.', '。', '，')
            .trimEnd('?', '？', '.', '。', ',', '，')
            .trim()
        val leadingArticles = listOf("my ", "the ", "a ", "an ")
        for (article in leadingArticles) {
            if (cleaned.lowercase().startsWith(article)) {
                cleaned = cleaned.substring(article.length).trim()
                break
            }
        }
        val leadingClassifiers = listOf("個", "張", "支", "部", "隻")
        for (classifier in leadingClassifiers) {
            if (cleaned.startsWith(classifier)) {
                cleaned = cleaned.substring(classifier.length).trim()
                break
            }
        }
        return cleaned.ifBlank { null }
    }
}
