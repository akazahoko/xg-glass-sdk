package com.xgglass.core

data class ConversationTurn(
    val userPrompt: String,
    val assistantReply: String,
    val timestampMs: Long,
)

class ConversationContext(
    private val maxTurns: Int = 3,
    private val ttlMs: Long = 60_000L,
) {
    private var imageBytes: ByteArray? = null
    private val turns: MutableList<ConversationTurn> = mutableListOf()

    fun record(
        jpegBytes: ByteArray,
        userPrompt: String,
        assistantReply: String,
        nowMs: Long,
    ) {
        pruneExpired(nowMs)
        val currentImage = imageBytes
        if (currentImage == null || !currentImage.contentEquals(jpegBytes)) {
            imageBytes = jpegBytes.copyOf()
            turns.clear()
        }
        if (maxTurns <= 0) {
            turns.clear()
            return
        }
        turns.add(ConversationTurn(userPrompt = userPrompt, assistantReply = assistantReply, timestampMs = nowMs))
        while (turns.size > maxTurns) {
            turns.removeAt(0)
        }
    }

    fun activeImageBytes(nowMs: Long): ByteArray? {
        pruneExpired(nowMs)
        return imageBytes?.copyOf()
    }

    fun activeHistory(nowMs: Long): List<Pair<String, String>> {
        pruneExpired(nowMs)
        return turns.map { it.userPrompt to it.assistantReply }
    }

    fun hasActiveSession(nowMs: Long): Boolean {
        pruneExpired(nowMs)
        return imageBytes != null && turns.isNotEmpty()
    }

    fun clear() {
        imageBytes = null
        turns.clear()
    }

    private fun pruneExpired(nowMs: Long) {
        turns.removeAll { nowMs - it.timestampMs > ttlMs }
        if (turns.isEmpty()) {
            imageBytes = null
        }
    }
}
