package com.xgglass.core

/**
 * Pure-Kotlin heuristic for detecting a forward path fork / split (分叉路) from a calibrated
 * metric-depth grid.
 *
 * A fork is signalled when the centre of the walking corridor ahead is clearly closer (blocked /
 * raised by an island, pillar, wall end or obstacle) while both the left and right corridors stay
 * open (far) at the same forward band. This is intentionally a *low-confidence, offline* hint:
 * consumers must confirm it across several depth frames and/or back it up with a Vision-AI check
 * before telling the user, and must phrase the result cautiously (e.g. "there may be a fork").
 *
 * Requires [DepthEstimate.metricGrid] (a 32×32 grid of approximate metres, row 0 = top of frame)
 * produced by [DepthAnalyzer] when the floor-plane calibration is valid.
 */
object ForkDetector {
    private const val GRID_SIZE = 32

    data class ForkResult(
        val isFork: Boolean,
        val branches: List<DirectionSector>,
        val confidence: Float,
    )

    /**
     * @param estimate a calibrated depth estimate. Returns `null` when the grid is unavailable,
     * the scene is not calibrated, or a solid wall / drop-off is already detected ahead (those
     * are more important and should be reported instead of a fork).
     */
    fun detect(estimate: DepthEstimate?): ForkResult? {
        val grid = estimate?.metricGrid ?: return null
        if (!estimate.calibrated || grid.size != GRID_SIZE * GRID_SIZE) return null
        if (estimate.wallAhead || estimate.hasDropOffAhead) return null

        // Forward band in the lower-middle of the frame (ground a few metres ahead).
        val left = regionMedianMeters(grid, colStart = 0, colEnd = 11, rowStart = 20, rowEnd = 27)
            ?: return null
        val center = regionMedianMeters(grid, colStart = 12, colEnd = 19, rowStart = 20, rowEnd = 27)
            ?: return null
        val right = regionMedianMeters(grid, colStart = 20, colEnd = 31, rowStart = 20, rowEnd = 27)
            ?: return null

        val openLeft = left >= 2.2f
        val openRight = right >= 2.2f
        if (!openLeft && !openRight) return null

        // Centre must be near and clearly closer than at least one open branch.
        val gapLeft = if (openLeft) left - center else 0f
        val gapRight = if (openRight) right - center else 0f
        val centerBlocked = center < 2.2f && maxOf(gapLeft, gapRight) >= 0.9f
        if (!centerBlocked) return null

        val branches = ArrayList<DirectionSector>(2)
        if (openLeft) branches.add(DirectionSector.LEFT)
        if (openRight) branches.add(DirectionSector.RIGHT)

        val gap = maxOf(gapLeft, gapRight)
        val bothOpenBonus = if (openLeft && openRight) 1f else 0.6f
        val confidence = ((gap / 3f).coerceIn(0f, 1f) * bothOpenBonus)

        return ForkResult(isFork = true, branches = branches, confidence = confidence)
    }

    private fun regionMedianMeters(
        grid: FloatArray,
        colStart: Int,
        colEnd: Int,
        rowStart: Int,
        rowEnd: Int,
    ): Float? {
        val values = ArrayList<Float>((colEnd - colStart + 1) * (rowEnd - rowStart + 1))
        for (r in rowStart..rowEnd) {
            val rowOffset = r * GRID_SIZE
            for (c in colStart..colEnd) {
                val v = grid[rowOffset + c]
                if (v.isFinite() && v > 0f) values.add(v)
            }
        }
        if (values.size < 6) return null
        values.sort()
        val mid = values.size / 2
        return if (values.size % 2 == 1) {
            values[mid]
        } else {
            (values[mid - 1] + values[mid]) * 0.5f
        }
    }
}
