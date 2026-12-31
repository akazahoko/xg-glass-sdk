package com.xgglass.core

import kotlin.math.abs

enum class ObstacleCategory {
    HAZARD,
    BLOCKING,
    NON_BLOCKING,
}

data class FilteredObstacle(
    val item: DetectedItem,
    val category: ObstacleCategory,
    val spokenLabel: String,
    val isUncertain: Boolean,
)

data class CloudObstacleParsed(
    val isSafe: Boolean,
    val message: String,
    val direction: DirectionSector,
    val box: BoundingBoxNorm,
    val isDropOff: Boolean,
    val isFork: Boolean = false,
    val forkBranches: List<DirectionSector> = emptyList(),
    val forkConfidence: Float = 0f,
)

/**
 * Pure-Kotlin obstacle alert policy shared by on-device filtering and cloud fallback parsing.
 */
object ObstaclePolicy {
    private const val MIN_BOX_SPAN = 0.08f
    private const val CORE_CONFIDENCE_THRESHOLD = 0.40f
    private const val OTHER_CONFIDENCE_THRESHOLD = 0.52f
    private const val MAX_PLAIN_MESSAGE_LEN = 80

    private val HAZARD_LABELS: Set<String> = setOf(
        "person",
        "car",
        "vehicle",
        "bus",
        "truck",
        "taxi",
        "van",
        "bicycle",
        "bike",
        "motorcycle",
        "scooter",
        "stairs",
        "escalator",
        "curb",
        "drop_off",
        "wet floor sign",
        "puddle",
        "traffic cone",
        "barrier",
        "ladder",
        "wheelchair",
        "stroller",
        "cart",
        "shopping cart",
        "luggage cart",
        "dog",
    )

    private val BLOCKING_LABELS: Set<String> = setOf(
        "wall",
        "wall_or_door",
        "close_surface",
        "door",
        "closed door",
        "glass door",
        "elevator",
        "gate",
        "turnstile",
        "fence",
        "railing",
        "pillar",
        "pole",
        "bollard",
        "table",
        "dining table",
        "desk",
        "chair",
        "couch",
        "bench",
        "counter",
        "cabinet",
        "shelf",
        "wardrobe",
        "trash can",
        "box",
        "cardboard box",
        "crate",
        "suitcase",
        "luggage",
        "tree",
        "street lamp",
        "vending machine",
    )

    private val CORE_LABELS: Set<String> = setOf(
        "person",
        "car",
        "vehicle",
        "bus",
        "truck",
        "bicycle",
        "motorcycle",
        "stairs",
        "escalator",
        "door",
        "closed door",
        "glass door",
        "wall",
        "wall_or_door",
        "drop_off",
    )

    private val DROP_OFF_KEYWORDS: List<String> = listOf(
        "落差",
        "落樓梯",
        "drop",
        "step down",
        "stairs",
    )

    private val FENCE_REGEX = Regex("""```(?:[a-zA-Z0-9_-]+)?\s*([\s\S]*?)\s*```""")

    fun classifyLabel(label: String): ObstacleCategory {
        val normalized = label.trim().lowercase()
        return when {
            normalized in HAZARD_LABELS -> ObstacleCategory.HAZARD
            normalized in BLOCKING_LABELS -> ObstacleCategory.BLOCKING
            else -> ObstacleCategory.NON_BLOCKING
        }
    }

    fun evaluateForObstacleAlert(
        item: DetectedItem,
        sensitivity: Float = 1.0f,
    ): FilteredObstacle? {
        val w = (item.box.right - item.box.left).coerceAtLeast(0f)
        val h = (item.box.bottom - item.box.top).coerceAtLeast(0f)
        val area = w * h
        val overlapsCenter = item.box.left < 0.68f && item.box.right > 0.32f
        val factor = 1f / sensitivity.coerceIn(0.5f, 2.0f)

        // Ignore high ceiling/wall items outside the walking path.
        if (item.box.bottom < 0.42f && area < 0.25f) return null

        val normalized = item.label.trim().lowercase()
        val category = classifyLabel(normalized)

        val keep = when (category) {
            ObstacleCategory.HAZARD ->
                (overlapsCenter && (area >= 0.14f * factor || h >= 0.42f * factor)) ||
                    (area >= 0.26f * factor || h >= 0.60f * factor)

            ObstacleCategory.BLOCKING ->
                (overlapsCenter && (area >= 0.24f * factor || h >= 0.56f * factor || w >= 0.48f * factor)) ||
                    (area >= 0.34f * factor || h >= 0.68f * factor)

            ObstacleCategory.NON_BLOCKING ->
                overlapsCenter && (area >= 0.32f * factor || h >= 0.68f * factor)
        }
        if (!keep) return null

        val spokenLabel: String
        val isUncertain: Boolean
        when {
            category == ObstacleCategory.NON_BLOCKING -> {
                spokenLabel = "obstacle"
                isUncertain = true
            }

            normalized.isEmpty() || normalized == "close_surface" || normalized == "object" -> {
                spokenLabel = "obstacle"
                isUncertain = true
            }

            else -> {
                val threshold = if (normalized in CORE_LABELS) {
                    CORE_CONFIDENCE_THRESHOLD
                } else {
                    OTHER_CONFIDENCE_THRESHOLD
                }
                if (item.confidence < threshold) {
                    spokenLabel = "obstacle"
                    isUncertain = true
                } else {
                    spokenLabel = item.label.trim()
                    isUncertain = false
                }
            }
        }

        return FilteredObstacle(
            item = item.copy(label = spokenLabel),
            category = category,
            spokenLabel = spokenLabel,
            isUncertain = isUncertain,
        )
    }

    fun sectorAlertBox(
        direction: DirectionSector,
        isDropOff: Boolean = false,
    ): BoundingBoxNorm {
        if (isDropOff) {
            return BoundingBoxNorm(0.22f, 0.56f, 0.78f, 0.95f)
        }
        return when (direction) {
            DirectionSector.LEFT -> BoundingBoxNorm(0.03f, 0.24f, 0.34f, 0.84f)
            DirectionSector.FRONT_LEFT -> BoundingBoxNorm(0.10f, 0.24f, 0.52f, 0.84f)
            DirectionSector.FRONT -> BoundingBoxNorm(0.26f, 0.22f, 0.74f, 0.84f)
            DirectionSector.FRONT_RIGHT -> BoundingBoxNorm(0.48f, 0.24f, 0.90f, 0.84f)
            DirectionSector.RIGHT -> BoundingBoxNorm(0.66f, 0.24f, 0.97f, 0.84f)
        }
    }

    fun inferDirectionFromText(text: String): DirectionSector {
        val t = text.trim().lowercase()
        return when {
            t.contains("左前") ||
                t.contains("front left") ||
                t.contains("front-left") ||
                t.contains("front_left") -> DirectionSector.FRONT_LEFT

            t.contains("右前") ||
                t.contains("front right") ||
                t.contains("front-right") ||
                t.contains("front_right") -> DirectionSector.FRONT_RIGHT

            t.contains("左邊") ||
                t.contains("左") ||
                containsAsciiWord(t, "left") -> DirectionSector.LEFT

            t.contains("右邊") ||
                t.contains("右") ||
                containsAsciiWord(t, "right") -> DirectionSector.RIGHT

            else -> DirectionSector.FRONT
        }
    }

    fun parseCloudObstacleResponse(rawText: String): CloudObstacleParsed {
        val stripped = stripCodeFence(rawText)
        val jsonCandidate = extractJsonObject(stripped)
        if (jsonCandidate != null) {
            parseJsonObstacleObject(jsonCandidate)?.let { return it }
        }

        val normalizedPlain = stripped
            .replace(Regex("""\s+"""), " ")
            .trim()
        val safeToken = normalizedPlain
            .trimEnd('.', '!', ',', '。', '！', '，', ':', '：')
            .lowercase()
        if (safeToken.isEmpty() || safeToken == "safe" || safeToken == "安全") {
            return CloudObstacleParsed(
                isSafe = true,
                message = "",
                direction = DirectionSector.FRONT,
                box = sectorAlertBox(DirectionSector.FRONT, isDropOff = false),
                isDropOff = false,
            )
        }

        val shortMessage = if (normalizedPlain.length > MAX_PLAIN_MESSAGE_LEN) {
            normalizedPlain.substring(0, MAX_PLAIN_MESSAGE_LEN).trimEnd()
        } else {
            normalizedPlain
        }
        val isDropOff = hasDropOffKeyword(shortMessage)
        val direction = inferDirectionFromText(shortMessage)
        return CloudObstacleParsed(
            isSafe = false,
            message = shortMessage,
            direction = direction,
            box = sectorAlertBox(direction, isDropOff = isDropOff),
            isDropOff = isDropOff,
        )
    }

    private fun parseJsonObstacleObject(json: String): CloudObstacleParsed? {
        val fields = JsonObjectScanner.parse(json) ?: return null
        val isSafe = fields["safe"] as? Boolean ?: return null
        val forkInfo = parseForkInfo(fields)
        if (isSafe) {
            return CloudObstacleParsed(
                isSafe = true,
                message = "",
                direction = DirectionSector.FRONT,
                box = sectorAlertBox(DirectionSector.FRONT, isDropOff = false),
                isDropOff = false,
                isFork = forkInfo.isFork,
                forkBranches = forkInfo.branches,
                forkConfidence = forkInfo.confidence,
            )
        }

        val message = (fields["msg"] as? String)?.trim().orEmpty()
        val isDropOff = hasDropOffKeyword(message)
        val dirRaw = (fields["dir"] as? String)?.trim().orEmpty()
        val direction = if (dirRaw.isNotEmpty()) {
            inferDirectionFromText(dirRaw)
        } else {
            inferDirectionFromText(message)
        }

        @Suppress("UNCHECKED_CAST")
        val rawBox = fields["box"] as? List<Float>
        val box = parseNormalizedBox(rawBox) ?: sectorAlertBox(direction, isDropOff = isDropOff)

        return CloudObstacleParsed(
            isSafe = false,
            message = message,
            direction = direction,
            box = box,
            isDropOff = isDropOff,
            isFork = forkInfo.isFork,
            forkBranches = forkInfo.branches,
            forkConfidence = forkInfo.confidence,
        )
    }

    private data class ForkInfo(
        val isFork: Boolean = false,
        val branches: List<DirectionSector> = emptyList(),
        val confidence: Float = 0f,
    )

    private fun parseForkInfo(fields: Map<String, Any?>): ForkInfo {
        val isFork = when (val raw = fields["fork"]) {
            is Boolean -> raw
            is String -> raw.trim().equals("true", ignoreCase = true)
            else -> false
        }
        if (!isFork) return ForkInfo()
        val branchStrings: List<String> = when (val raw = fields["branches"]) {
            is String -> listOf(raw)
            is List<*> -> raw.mapNotNull { (it as? String)?.trim() }.filter { it.isNotEmpty() }
            else -> emptyList()
        }
        val confidence = (fields["fork_conf"] as? Float)
            ?: (fields["fork_confidence"] as? Float)
            ?: (fields["confidence"] as? Float)
            ?: 0f
        return ForkInfo(
            isFork = true,
            branches = branchStrings.flatMap { parseBranchList(it) }.distinct(),
            confidence = confidence.coerceIn(0f, 1f),
        )
    }

    private fun parseBranchList(raw: String): List<DirectionSector> {
        if (raw.isBlank()) return emptyList()
        return raw
            .split(',', '，', ';', '、')
            .mapNotNull { part ->
                val token = part.trim().lowercase()
                if (token.isEmpty()) null else inferDirectionFromText(token)
            }
            .distinct()
    }

    private fun parseNormalizedBox(nums: List<Float>?): BoundingBoxNorm? {
        if (nums == null || nums.size != 4) return null
        if (nums.any { !it.isFinite() }) return null

        val maxAbs = nums.maxOf { abs(it) }
        val scale = if (maxAbs > 1.05f) 1000f else 1f
        val y1 = (nums[0] / scale).coerceIn(0f, 1f)
        val x1 = (nums[1] / scale).coerceIn(0f, 1f)
        val y2 = (nums[2] / scale).coerceIn(0f, 1f)
        val x2 = (nums[3] / scale).coerceIn(0f, 1f)
        if (x2 <= x1 || y2 <= y1) return null

        var left = x1
        var right = x2
        if (right - left < MIN_BOX_SPAN) {
            val cx = (left + right) * 0.5f
            left = (cx - MIN_BOX_SPAN * 0.5f).coerceIn(0f, 1f - MIN_BOX_SPAN)
            right = left + MIN_BOX_SPAN
        }

        var top = y1
        var bottom = y2
        if (bottom - top < MIN_BOX_SPAN) {
            val cy = (top + bottom) * 0.5f
            top = (cy - MIN_BOX_SPAN * 0.5f).coerceIn(0f, 1f - MIN_BOX_SPAN)
            bottom = top + MIN_BOX_SPAN
        }

        return BoundingBoxNorm(left = left, top = top, right = right, bottom = bottom)
    }

    private fun hasDropOffKeyword(text: String): Boolean {
        val lower = text.lowercase()
        return DROP_OFF_KEYWORDS.any { lower.contains(it) }
    }

    private fun stripCodeFence(rawText: String): String {
        val trimmed = rawText.trim()
        val match = FENCE_REGEX.find(trimmed)
        return match?.groupValues?.getOrNull(1)?.trim() ?: trimmed
    }

    private fun extractJsonObject(text: String): String? {
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return text.substring(start, end + 1)
    }

    private fun containsAsciiWord(haystack: String, needle: String): Boolean {
        if (haystack.length < needle.length) return false
        var startIndex = 0
        while (startIndex <= haystack.length - needle.length) {
            val idx = haystack.indexOf(needle, startIndex)
            if (idx < 0) return false
            val beforeOk = idx == 0 || !haystack[idx - 1].isAsciiWordChar()
            val afterIdx = idx + needle.length
            val afterOk = afterIdx == haystack.length || !haystack[afterIdx].isAsciiWordChar()
            if (beforeOk && afterOk) return true
            startIndex = idx + 1
        }
        return false
    }

    private fun Char.isAsciiWordChar(): Boolean =
        this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this == '_'

    /**
     * Minimal pure-Kotlin JSON object scanner supporting strings, booleans, nulls, numbers,
     * and numeric arrays needed for cloud obstacle responses (no org.json dependency).
     */
    private class JsonObjectScanner(private val src: String) {
        private var pos = 0

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun readString(): String? {
            skipWs()
            if (pos >= src.length || src[pos] != '"') return null
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) return null
                        when (val esc = src[pos++]) {
                            '"', '\\', '/' -> sb.append(esc)
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) return null
                                val code = src.substring(pos, pos + 4).toIntOrNull(16) ?: return null
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> return null
                        }
                    }
                    else -> sb.append(c)
                }
            }
            return null
        }

        private fun readFloat(): Float? {
            skipWs()
            val start = pos
            if (pos < src.length && (src[pos] == '-' || src[pos] == '+')) pos++
            var hasDigit = false
            while (pos < src.length && src[pos] in '0'..'9') {
                hasDigit = true
                pos++
            }
            if (pos < src.length && src[pos] == '.') {
                pos++
                while (pos < src.length && src[pos] in '0'..'9') {
                    hasDigit = true
                    pos++
                }
            }
            if (!hasDigit) return null
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                pos++
                if (pos < src.length && (src[pos] == '-' || src[pos] == '+')) pos++
                var hasExpDigit = false
                while (pos < src.length && src[pos] in '0'..'9') {
                    hasExpDigit = true
                    pos++
                }
                if (!hasExpDigit) return null
            }
            return src.substring(start, pos).toFloatOrNull()
        }

        private fun readValue(): Any? {
            skipWs()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '"' -> readString()
                't' -> if (src.startsWith("true", pos)) {
                    pos += 4
                    true
                } else {
                    null
                }
                'f' -> if (src.startsWith("false", pos)) {
                    pos += 5
                    false
                } else {
                    null
                }
                'n' -> if (src.startsWith("null", pos)) {
                    pos += 4
                    NULL_SENTINEL
                } else {
                    null
                }
                '[' -> {
                    pos++
                    skipWs()
                    if (pos < src.length && src[pos] == '"') {
                        readStringArray()
                    } else {
                        pos--
                        readFloatArray()
                    }
                }
                else -> readFloat()
            }
        }

        private fun readStringArray(): List<String>? {
            val list = ArrayList<String>(4)
            skipWs()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                val value = readString() ?: return null
                list.add(value)
                skipWs()
                if (pos >= src.length) return null
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> return null
                }
            }
        }

        private fun readFloatArray(): List<Float>? {
            skipWs()
            if (pos >= src.length || src[pos] != '[') return null
            pos++
            val list = ArrayList<Float>(4)
            skipWs()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                val value = readFloat() ?: return null
                list.add(value)
                skipWs()
                if (pos >= src.length) return null
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> return null
                }
            }
        }

        private fun parseObject(): Map<String, Any?>? {
            skipWs()
            if (pos >= src.length || src[pos] != '{') return null
            pos++
            val result = LinkedHashMap<String, Any?>()
            skipWs()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return result
            }
            while (true) {
                val key = readString() ?: return null
                skipWs()
                if (pos >= src.length || src[pos] != ':') return null
                pos++
                val value = readValue() ?: return null
                result[key.lowercase()] = if (value === NULL_SENTINEL) null else value
                skipWs()
                if (pos >= src.length) return null
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return result
                    }
                    else -> return null
                }
            }
        }

        companion object {
            private val NULL_SENTINEL = Any()

            fun parse(src: String): Map<String, Any?>? {
                val scanner = JsonObjectScanner(src)
                val obj = scanner.parseObject() ?: return null
                scanner.skipWs()
                return if (scanner.pos == src.length) obj else null
            }
        }
    }
}
