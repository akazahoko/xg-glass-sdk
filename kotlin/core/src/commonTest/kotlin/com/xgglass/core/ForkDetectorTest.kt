package com.xgglass.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ForkDetectorTest {
    private fun grid(build: (r: Int, c: Int) -> Float): FloatArray {
        val g = FloatArray(32 * 32)
        for (r in 0 until 32) {
            for (c in 0 until 32) {
                g[r * 32 + c] = build(r, c)
            }
        }
        return g
    }

    private fun estimate(metricGrid: FloatArray?): DepthEstimate = DepthEstimate(
        latencyMs = 0L,
        metricGrid = metricGrid,
        calibrated = metricGrid != null,
    )

    @Test
    fun `detects a fork with open left and right around a blocked centre`() {
        val g = grid { r, c ->
            when {
                r in 20..27 && c in 12..19 -> 1.0f // blocked centre
                r in 20..27 -> 4.0f // open sides
                else -> 3.0f
            }
        }
        val result = ForkDetector.detect(estimate(g))
        assertNotNull(result)
        assertTrue(result.isFork)
        assertEquals(setOf(DirectionSector.LEFT, DirectionSector.RIGHT), result.branches.toSet())
        assertTrue(result.confidence > 0f)
    }

    @Test
    fun `returns null for an open straight corridor`() {
        val g = grid { r, c ->
            if (r in 20..27) 4.0f else 3.0f
        }
        assertNull(ForkDetector.detect(estimate(g)))
    }

    @Test
    fun `returns null when uncalibrated or no grid`() {
        assertNull(ForkDetector.detect(DepthEstimate(latencyMs = 0L)))
        assertNull(ForkDetector.detect(DepthEstimate(latencyMs = 0L, metricGrid = FloatArray(32 * 32))))
    }

    @Test
    fun `returns null when a wall or drop-off is already detected`() {
        val g = grid { r, c ->
            when {
                r in 20..27 && c in 12..19 -> 1.0f
                r in 20..27 -> 4.0f
                else -> 3.0f
            }
        }
        val wall = estimate(g).copy(wallAhead = true, calibrated = true)
        assertNull(ForkDetector.detect(wall))

        val drop = estimate(g).copy(hasDropOffAhead = true, calibrated = true)
        assertNull(ForkDetector.detect(drop))
    }

    @Test
    fun `returns a single branch when only one side is open`() {
        val g = grid { r, c ->
            when {
                r in 20..27 && c in 12..19 -> 1.0f // blocked centre
                r in 20..27 && c in 0..11 -> 4.0f // left open
                r in 20..27 && c in 20..31 -> 1.5f // right closed
                else -> 3.0f
            }
        }
        val result = ForkDetector.detect(estimate(g))
        assertNotNull(result)
        assertTrue(result.isFork)
        assertEquals(listOf(DirectionSector.LEFT), result.branches)
        assertFalse(result.branches.contains(DirectionSector.RIGHT))
    }
}
