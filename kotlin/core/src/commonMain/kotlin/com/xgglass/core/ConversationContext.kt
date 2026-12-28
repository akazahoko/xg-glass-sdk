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
    private val lock = NonSuspendingLock()
    private var imageBytes: ByteArray? = null
    private val turns: MutableList<ConversationTurn> = mutableListOf()

    fun record(
        jpegBytes: ByteArray,
        userPrompt: String,
        assistantReply: String,
        nowMs: Long,
    ) = lock.withLock {
        pruneExpired(nowMs)
        val currentImage = imageBytes
        if (currentImage == null || !currentImage.contentEquals(jpegBytes)) {
            imageBytes = jpegBytes.copyOf()
            turns.clear()
        }
        if (maxTurns <= 0) {
            turns.clear()
            return@withLock
        }
        turns.add(ConversationTurn(userPrompt = userPrompt, assistantReply = assistantReply, timestampMs = nowMs))
        while (turns.size > maxTurns) {
            turns.removeAt(0)
        }
    }

    fun activeImageBytes(nowMs: Long): ByteArray? = lock.withLock {
        pruneExpired(nowMs)
        imageBytes?.copyOf()
    }

    fun activeHistory(nowMs: Long): List<Pair<String, String>> = lock.withLock {
        pruneExpired(nowMs)
        turns.map { it.userPrompt to it.assistantReply }
    }

    fun hasActiveSession(nowMs: Long): Boolean = lock.withLock {
        pruneExpired(nowMs)
        imageBytes != null && turns.isNotEmpty()
    }

    fun clear() = lock.withLock {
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
