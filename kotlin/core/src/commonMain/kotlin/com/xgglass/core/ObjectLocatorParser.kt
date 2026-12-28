package com.xgglass.core

/**
 * Pure-Kotlin helper for locating a user-requested object (e.g., "enlarge exit sign",
 * "放大門牌") from either local detections or a Vision AI JSON bounding-box response.
 */
object ObjectLocatorParser {
    private val ALIASES: List<Pair<List<String>, List<String>>> = listOf(
        listOf("門", "門口", "出口", "door", "exit") to listOf("door", "closed door", "glass door"),
        listOf("樓梯", "stair", "stairs", "step") to listOf("stairs"),
        listOf("電梯", "升降機", "扶手電梯", "lift", "elevator", "escalator") to listOf("elevator", "escalator"),
        listOf("牌", "sign", "exit sign", "notice", "門牌") to listOf("traffic sign", "stop sign", "wet floor sign"),
        listOf("檯", "桌", "書檯", "table", "desk") to listOf("table", "dining table", "desk"),
        listOf("椅", "凳", "長凳", "chair", "stool", "bench") to listOf("chair", "stool", "bench"),
        listOf("人", "person", "people", "pedestrian") to listOf("person"),
        listOf("車", "car", "vehicle", "bus", "truck", "taxi", "van") to listOf("car", "bus", "truck", "taxi", "van"),
        listOf("袋", "背囊", "行李", "bag", "backpack", "suitcase", "luggage") to listOf("bag", "backpack", "handbag", "suitcase", "luggage"),
        listOf("柱", "pillar", "pole", "bollard") to listOf("pillar", "pole", "bollard"),
        listOf("櫃", "衣櫃", "櫃檯", "架", "cabinet", "wardrobe", "counter", "shelf") to listOf("cabinet", "wardrobe", "counter", "shelf"),
        listOf("垃圾桶", "trash", "bin") to listOf("trash can"),
        listOf("電腦", "螢幕", "mon", "monitor", "screen", "laptop", "tv") to listOf("monitor", "computer monitor", "laptop", "tv"),
        listOf("杯", "樽", "水樽", "cup", "bottle", "water bottle") to listOf("cup", "bottle"),
        listOf("廁所", "洗手間", "toilet", "washroom", "restroom") to listOf("toilet", "sink", "door"),
        listOf("販賣機", "自動販賣機", "vending", "vending machine") to listOf("vending machine"),
    )

    private val JSON_FOUND_FALSE_REGEX = Regex(""""found"\s*:\s*false""", RegexOption.IGNORE_CASE)
    private val JSON_LABEL_REGEX = Regex(""""label"\s*:\s*"([^"]+)"""", RegexOption.IGNORE_CASE)
    private val JSON_BOX_REGEX = Regex(
        """"box"\s*:\s*\[\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*,\s*(-?\d+(?:\.\d+)?)\s*]""",
        RegexOption.IGNORE_CASE,
    )

    fun padBox(
        box: BoundingBoxNorm,
        margin: Float = 0.08f,
        minSpan: Float = 0.15f,
    ): BoundingBoxNorm {
        val m = margin.coerceAtLeast(0f)
        val targetMin = minSpan.coerceIn(0.05f, 1f)
        var left = (box.left - m).coerceIn(0f, 1f)
        var top = (box.top - m).coerceIn(0f, 1f)
        var right = (box.right + m).coerceIn(0f, 1f)
        var bottom = (box.bottom + m).coerceIn(0f, 1f)

        val curW = right - left
        if (curW < targetMin) {
            val cx = (left + right) * 0.5f
            left = (cx - targetMin * 0.5f).coerceIn(0f, 1f - targetMin)
            right = (left + targetMin).coerceIn(left, 1f)
        }
        val curH = bottom - top
        if (curH < targetMin) {
            val cy = (top + bottom) * 0.5f
            top = (cy - targetMin * 0.5f).coerceIn(0f, 1f - targetMin)
            bottom = (top + targetMin).coerceIn(top, 1f)
        }
        return BoundingBoxNorm(left = left, top = top, right = right, bottom = bottom)
    }

    fun matchLocalItem(items: List<DetectedItem>, query: String): PointedObjectResult? {
        val q = query.trim().lowercase()
        if (q.isEmpty() || items.isEmpty()) return null

        val expandedTargets = LinkedHashSet<String>()
        expandedTargets.add(q)
        val matchedAliases = ALIASES.mapNotNull { (keys, labels) ->
            val longestKeyLen = keys
                .map { it.lowercase() }
                .filter { k -> matchesTerm(q, k) }
                .maxOfOrNull { it.length }
            if (longestKeyLen != null) longestKeyLen to labels else null
        }
        val bestKeyLen = matchedAliases.maxOfOrNull { it.first }
        if (bestKeyLen != null) {
            matchedAliases
                .filter { it.first == bestKeyLen }
                .forEach { (_, labels) ->
                    expandedTargets.addAll(labels.map { it.lowercase() })
                }
        }

        val best = items
            .mapNotNull { item ->
                val label = item.label.trim().lowercase()
                if (label.isEmpty()) return@mapNotNull null
                val scoreTier = when {
                    label == q -> 3
                    expandedTargets.any { target -> label == target } -> 2
                    expandedTargets.any { target ->
                        matchesTerm(label, target) || matchesTerm(target, label)
                    } -> 1
                    else -> 0
                }
                if (scoreTier > 0) item to scoreTier else null
            }
            .maxWithOrNull(compareBy<Pair<DetectedItem, Int>>({ it.second }, { it.first.confidence }))
            ?.first
            ?: return null

        val padded = padBox(best.box)
        return PointedObjectResult(
            label = best.label,
            box = padded,
            centerXNorm = (padded.left + padded.right) * 0.5f,
            centerYNorm = (padded.top + padded.bottom) * 0.5f,
            confidence = best.confidence,
        )
    }

    private fun matchesTerm(haystack: String, needle: String): Boolean {
        if (needle.isEmpty()) return false
        if (haystack == needle) return true
        val isAscii = needle.all { it.code < 128 }
        return if (isAscii) containsWord(haystack, needle) else haystack.contains(needle)
    }

    private fun containsWord(haystack: String, needle: String): Boolean {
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

    fun parseVisionAiResponse(rawText: String, fallbackLabel: String): PointedObjectResult? {
        val cleaned = rawText
            .trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        if (cleaned.isEmpty()) return null
        if (JSON_FOUND_FALSE_REGEX.containsMatchIn(cleaned)) return null

        val boxMatch = JSON_BOX_REGEX.find(cleaned) ?: return null
        val nums = (1..4).map { idx -> boxMatch.groupValues[idx].toFloatOrNull() ?: return null }
        val maxVal = nums.maxOf { kotlin.math.abs(it) }
        val scale = if (maxVal > 1.05f) 1000f else 1f

        val y1 = (nums[0] / scale).coerceIn(0f, 1f)
        val x1 = (nums[1] / scale).coerceIn(0f, 1f)
        val y2 = (nums[2] / scale).coerceIn(0f, 1f)
        val x2 = (nums[3] / scale).coerceIn(0f, 1f)
        if (x2 <= x1 || y2 <= y1) return null

        val parsedLabel = JSON_LABEL_REGEX.find(cleaned)?.groupValues?.getOrNull(1)?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: fallbackLabel.trim().ifEmpty { "object" }

        val padded = padBox(BoundingBoxNorm(left = x1, top = y1, right = x2, bottom = y2))
        return PointedObjectResult(
            label = parsedLabel,
            box = padded,
            centerXNorm = (padded.left + padded.right) * 0.5f,
            centerYNorm = (padded.top + padded.bottom) * 0.5f,
            confidence = 0.85f,
        )
    }
}
