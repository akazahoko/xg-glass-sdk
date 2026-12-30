package com.xgglass.core

/**
 * Risk assessment for a detected object closing in on the user.
 */
data class ApproachRisk(
    val label: String,
    val direction: DirectionSector,
    val distanceM: Float,
    val closingSpeedMps: Float,
    val ttcSeconds: Float,
    val pan: Float,
    val isImminent: Boolean,
)

/**
 * Tracks per-object distance baselines across frames to estimate closing speed and time-to-collision (TTC).
 *
 * Baselines are intentionally held for at least [minDeltaTimeMs] unless the object moves farther away,
 * so high-FPS streams (e.g. 30 FPS / 33 ms frames) accumulate a reliable delta instead of resetting every frame.
 */
class ApproachTracker(
    private val minDeltaTimeMs: Long = 200L,
    private val maxSampleAgeMs: Long = 1_600L,
) {
    private data class Baseline(
        val timestampMs: Long,
        val distanceM: Float,
    )

    private val baselines = HashMap<String, Baseline>()

    fun update(
        items: List<DetectedItem>,
        nowMs: Long,
        sensitivity: Float = 1.0f,
    ): ApproachRisk? {
        val iterator = baselines.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (nowMs - entry.value.timestampMs > maxSampleAgeMs) {
                iterator.remove()
            }
        }

        val sens = sensitivity.coerceIn(0.5f, 2.0f)
        val minSpeed = (0.95f / sens).coerceIn(0.55f, 1.5f)
        val maxTtc = (2.8f * sens).coerceIn(1.8f, 4.5f)

        var best: ApproachRisk? = null

        for (item in items) {
            val currDist = item.estimatedDistanceM ?: continue
            if (!currDist.isFinite() || currDist !in 0.35f..6.0f) continue

            val area = ((item.box.right - item.box.left) * (item.box.bottom - item.box.top))
                .coerceAtLeast(0f)
            if (item.box.bottom < 0.42f && area < 0.25f) continue

            val cx = (item.box.left + item.box.right) * 0.5f
            val direction = SpatialMath.toDirection(cx)
            if (direction == DirectionSector.LEFT || direction == DirectionSector.RIGHT) continue
            val key = item.trackingId?.let { "id:$it" } ?: "${item.label.lowercase()}:${direction.name}"

            val prev = baselines[key]
            if (prev != null) {
                val dtMs = nowMs - prev.timestampMs
                if (dtMs in minDeltaTimeMs..maxSampleAgeMs) {
                    val closingSpeedMps = (prev.distanceM - currDist) / (dtMs / 1000f)
                    if (closingSpeedMps >= minSpeed && currDist <= 4.0f) {
                        val ttc = currDist / closingSpeedMps
                        if (ttc <= maxTtc) {
                            val candidate = ApproachRisk(
                                label = item.label,
                                direction = direction,
                                distanceM = currDist,
                                closingSpeedMps = closingSpeedMps,
                                ttcSeconds = ttc,
                                pan = (cx * 2f - 1f).coerceIn(-1f, 1f),
                                isImminent = ttc <= 1.6f || currDist <= 1.2f,
                            )
                            if (best == null ||
                                (candidate.isImminent && !best.isImminent) ||
                                (candidate.isImminent == best.isImminent && candidate.ttcSeconds < best.ttcSeconds)
                            ) {
                                best = candidate
                            }
                        }
                    }
                }
                if (dtMs >= minDeltaTimeMs || currDist > prev.distanceM) {
                    baselines[key] = Baseline(nowMs, currDist)
                }
            } else {
                baselines[key] = Baseline(nowMs, currDist)
            }
        }

        return best
    }

    fun clear() {
        baselines.clear()
    }
}
