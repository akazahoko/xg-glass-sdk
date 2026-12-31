package com.xgglass.core

data class WakeWordConfig(
    val wakePhrases: List<String> = WakeWordMatcher.DEFAULT_WAKE_PHRASES,
    val languageTag: String = "en-US",
    val restartDelayMs: Long = 350L,
    val mode: WakeWordListeningMode = WakeWordListeningMode.ACTIVE,
    val passive: PassiveListeningConfig = PassiveListeningConfig(),
    val preferOffline: Boolean = false,
)

data class WakeWordMatch(
    val wakePhrase: String,
    val trailingCommand: String?,
    val rawTranscript: String,
)

object WakeWordMatcher {
    val DEFAULT_WAKE_PHRASES: List<String> = listOf(
        // English
        "hey blind helper",
        "hey glasses",
        "hey glass",
        "ok glass",
        "hello glass",
        "blind helper",
        "hey helper",
        // Cantonese / Traditional Chinese
        "你好眼鏡",
        "喂眼鏡",
        "眼鏡助手",
        "盲人助手",
        "小眼鏡",
        "開助手",
    )

    fun match(
        transcript: String,
        wakePhrases: List<String> = DEFAULT_WAKE_PHRASES,
    ): WakeWordMatch? {
        val trimmed = transcript.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        val sortedPhrases = wakePhrases
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .sortedByDescending { it.length }

        for (phrase in sortedPhrases) {
            val needle = phrase.lowercase()
            val idx = lower.indexOf(needle)
            if (idx >= 0) {
                val afterIdx = (idx + needle.length).coerceAtMost(trimmed.length)
                val trailing = trimmed.substring(afterIdx)
                    .trim()
                    .trimStart(':', ',', '.', '!', '?', '，', '。', '！', '？')
                    .trim()
                    .ifBlank { null }
                return WakeWordMatch(
                    wakePhrase = phrase,
                    trailingCommand = trailing,
                    rawTranscript = trimmed,
                )
            }
        }
        return null
    }

    fun matchAny(
        candidates: List<String>,
        wakePhrases: List<String> = DEFAULT_WAKE_PHRASES,
    ): WakeWordMatch? {
        for (candidate in candidates) {
            val matched = match(candidate, wakePhrases)
            if (matched != null) return matched
        }
        return null
    }
}
