package com.xgglass.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * Pure-Kotlin temporal tracker, label voter, and distance smoother for obstacle detections.
 *
 * - Greedy IoU >= 0.3 matching across frames, expiring tracks after 1.5 s.
 * - Confidence-weighted label voting over the last 1.5 s (`door`/`closed door` -> `door`;
 *   `glass door` retained). If a tall-rectangle class wins with < 60% vote share, emits
 *   `"obstacle"` to avoid oscillating between door/refrigerator/cabinet.
 * - Distance EMA (alpha = 0.4) that requires a > 40% jump to repeat on 2 consecutive updates
 *   before accepting it.
 */
class ObstacleTracker(
    private val iouThreshold: Float = 0.3f,
    private val trackExpiryMs: Long = 1_500L,
    private val voteWindowMs: Long = 1_500L,
    private val emaAlpha: Float = 0.4f,
    private val jumpThresholdFrac: Float = 0.40f,
    private val tallConfusionMinShare: Float = 0.60f,
) {
    private data class LabelVote(
        val timestampMs: Long,
        val label: String,
        val weight: Float,
    )

    private class Track(
        val id: Int,
        var box: BoundingBoxNorm,
        var lastSeenMs: Long,
        val votes: ArrayList<LabelVote> = ArrayList(),
        var smoothDistM: Float? = null,
        var pendingJumpDistM: Float? = null,
        var pendingJumpCount: Int = 0,
    )

    private val tracks = ArrayList<Track>()
    private var nextId = 1

    fun reset() {
        tracks.clear()
        nextId = 1
    }

    fun update(items: List<DetectedItem>, nowMs: Long): List<DetectedItem> {
        tracks.removeAll { (nowMs - it.lastSeenMs) > trackExpiryMs }
        if (items.isEmpty()) return emptyList()

        // Greedy match detections against existing tracks by highest IoU >= iouThreshold.
        val matches = IntArray(items.size) { -1 }
        val trackUsed = BooleanArray(tracks.size)
        val pairs = ArrayList<Triple<Int, Int, Float>>()
        for (i in items.indices) {
            for (t in tracks.indices) {
                val overlap = boxIou(items[i].box, tracks[t].box)
                if (overlap >= iouThreshold) {
                    pairs.add(Triple(i, t, overlap))
                }
            }
        }
        pairs.sortByDescending { it.third }
        for ((i, t, _) in pairs) {
            if (matches[i] == -1 && !trackUsed[t]) {
                matches[i] = t
                trackUsed[t] = true
            }
        }

        val out = ArrayList<DetectedItem>(items.size)
        for (i in items.indices) {
            val item = items[i]
            val track = if (matches[i] >= 0) {
                tracks[matches[i]]
            } else {
                Track(id = nextId++, box = item.box, lastSeenMs = nowMs).also { tracks.add(it) }
            }
            track.box = item.box
            track.lastSeenMs = nowMs

            // Prune expired votes and record current vote.
            track.votes.removeAll { (nowMs - it.timestampMs) > voteWindowMs }
            val normLabel = normalizeTrackLabel(item.label)
            val voteWeight = item.confidence.coerceIn(0.05f, 1.0f)
            track.votes.add(LabelVote(nowMs, normLabel, voteWeight))

            val votedLabel = pickVotedLabel(track.votes)
            val smoothedDist = updateDistance(track, item.estimatedDistanceM)

            out.add(
                item.copy(
                    label = votedLabel,
                    trackingId = track.id,
                    estimatedDistanceM = smoothedDist,
                ),
            )
        }
        return out
    }

    private fun pickVotedLabel(votes: List<LabelVote>): String {
        if (votes.isEmpty()) return "obstacle"
        val sums = LinkedHashMap<String, Float>()
        var total = 0f
        for (v in votes) {
            sums[v.label] = (sums[v.label] ?: 0f) + v.weight
            total += v.weight
        }
        var bestLabel = "obstacle"
        var bestScore = -1f
        for ((lbl, score) in sums) {
            if (score > bestScore) {
                bestScore = score
                bestLabel = lbl
            }
        }
        if (bestLabel in TALL_RECTANGLE_GROUP && total > 0f && (bestScore / total) < tallConfusionMinShare) {
            return "obstacle"
        }
        return bestLabel
    }

    private fun updateDistance(track: Track, rawDist: Float?): Float? {
        if (rawDist == null || !rawDist.isFinite() || rawDist <= 0f) {
            return track.smoothDistM
        }
        val prev = track.smoothDistM
        if (prev == null) {
            track.smoothDistM = rawDist
            track.pendingJumpDistM = null
            track.pendingJumpCount = 0
            return rawDist
        }
        val relDiff = abs(rawDist - prev) / prev.coerceAtLeast(0.1f)
        if (relDiff > jumpThresholdFrac) {
            val prevPending = track.pendingJumpDistM
            val sameDirection = prevPending != null && ((rawDist - prev) * (prevPending - prev) > 0f)
            if (sameDirection && track.pendingJumpCount >= 1) {
                // Confirmed jump on 2 consecutive updates: blend toward it.
                val next = emaAlpha * rawDist + (1f - emaAlpha) * prev
                track.smoothDistM = next
                track.pendingJumpDistM = null
                track.pendingJumpCount = 0
                return next
            } else {
                track.pendingJumpDistM = rawDist
                track.pendingJumpCount = 1
                return prev
            }
        }
        track.pendingJumpDistM = null
        track.pendingJumpCount = 0
        val next = emaAlpha * rawDist + (1f - emaAlpha) * prev
        track.smoothDistM = next
        return next
    }

    companion object {
        private val TALL_RECTANGLE_GROUP = setOf(
            "door",
            "glass door",
            "refrigerator",
            "wardrobe",
            "cabinet",
            "elevator",
            "vending machine",
        )

        fun normalizeTrackLabel(raw: String): String {
            val s = raw.trim().lowercase()
            return when (s) {
                "door", "closed door" -> "door"
                else -> s
            }
        }

        fun roundToHalfMeter(distanceM: Float?): Float? {
            if (distanceM == null || !distanceM.isFinite() || distanceM <= 0f) return null
            return (round(distanceM * 2f) / 2f).coerceAtLeast(0.5f)
        }

        private fun boxIou(a: BoundingBoxNorm, b: BoundingBoxNorm): Float {
            val il = max(a.left, b.left)
            val it = max(a.top, b.top)
            val ir = min(a.right, b.right)
            val ib = min(a.bottom, b.bottom)
            val inter = max(0f, ir - il) * max(0f, ib - it)
            if (inter <= 0f) return 0f
            val areaA = max(0f, a.right - a.left) * max(0f, a.bottom - a.top)
            val areaB = max(0f, b.right - b.left) * max(0f, b.bottom - b.top)
            val denom = areaA + areaB - inter
            return if (denom > 0f) inter / denom else 0f
        }
    }
}
