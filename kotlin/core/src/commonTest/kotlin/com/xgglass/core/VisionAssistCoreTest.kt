package com.xgglass.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VisionAssistCoreTest {
    @Test
    fun `spatial math returns null for far object`() {
        val item = DetectedItem(
            label = "Person",
            confidence = 0.9f,
            box = BoundingBoxNorm(0.45f, 0.40f, 0.55f, 0.60f),
        )
        assertNull(SpatialMath.toSpatialAlert(item))
    }

    @Test
    fun `spatial math marks center near object as urgent`() {
        val item = DetectedItem(
            label = "Person",
            confidence = 0.9f,
            box = BoundingBoxNorm(0.30f, 0.20f, 0.70f, 0.65f),
        )
        val alert = SpatialMath.toSpatialAlert(item)
        assertNotNull(alert)
        assertEquals(HorizontalZone.CENTER, alert.zone)
        assertEquals(DistanceLevel.NEAR, alert.distanceLevel)
        assertTrue(alert.isUrgent)
    }

    @Test
    fun `spatial math pan and azimuth signs match left and right zones`() {
        val left = DetectedItem(
            label = "Chair",
            confidence = 0.8f,
            box = BoundingBoxNorm(0.0f, 0.20f, 0.30f, 0.80f),
        )
        val right = DetectedItem(
            label = "Bag",
            confidence = 0.8f,
            box = BoundingBoxNorm(0.70f, 0.20f, 1.0f, 0.80f),
        )
        val leftAlert = assertNotNull(SpatialMath.toSpatialAlert(left))
        val rightAlert = assertNotNull(SpatialMath.toSpatialAlert(right))
        assertEquals(HorizontalZone.LEFT, leftAlert.zone)
        assertTrue(leftAlert.pan < 0f && leftAlert.azimuthDeg < 0f)
        assertEquals(HorizontalZone.RIGHT, rightAlert.zone)
        assertTrue(rightAlert.pan > 0f && rightAlert.azimuthDeg > 0f)
    }

    @Test
    fun `higher sensitivity lowers distance threshold`() {
        val medium = DetectedItem(
            label = "Obstacle",
            confidence = 0.7f,
            box = BoundingBoxNorm(0.38f, 0.30f, 0.62f, 0.64f),
        )
        assertNull(SpatialMath.toSpatialAlert(medium, sensitivity = 1.0f))
        val sensitive = SpatialMath.toSpatialAlert(medium, sensitivity = 1.5f)
        assertNotNull(sensitive)
        assertEquals(DistanceLevel.NEAR, sensitive.distanceLevel)
        assertTrue(sensitive.isUrgent)
    }

    @Test
    fun `far left near object is not urgent`() {
        val item = DetectedItem(
            label = "Plant",
            confidence = 0.7f,
            box = BoundingBoxNorm(0.0f, 0.25f, 0.28f, 0.70f),
        )
        val alert = assertNotNull(SpatialMath.toSpatialAlert(item))
        assertEquals(HorizontalZone.LEFT, alert.zone)
        assertEquals(DistanceLevel.NEAR, alert.distanceLevel)
        assertFalse(alert.isUrgent)
    }

    @Test
    fun `intent parser handles english and cantonese commands`() {
        assertEquals(AssistMode.OBSTACLE_START, IntentParser.parse("start obstacle mode").mode)
        assertEquals(AssistMode.OBSTACLE_STOP, IntentParser.parse("停障礙物").mode)
        assertEquals(AssistMode.OCR, IntentParser.parse("read this").mode)
        assertEquals(AssistMode.OCR, IntentParser.parse("讀出文字").mode)
        assertEquals(AssistMode.DESCRIBE_SCENE, IntentParser.parse("what is in front of me").mode)
        assertEquals(AssistMode.DESCRIBE_SCENE, IntentParser.parse("前面有咩").mode)
        assertEquals(AssistMode.ASK_QA, IntentParser.parse("what is the price of set A?").mode)
    }

    @Test
    fun `intent parser extracts enlarge target in english and cantonese`() {
        val en = IntentParser.parse("enlarge street sign")
        assertEquals(AssistMode.ENLARGE, en.mode)
        assertEquals("street sign", en.targetObject)

        val yue = IntentParser.parse("放大門牌", languageHint = "yue-Hant-HK")
        assertEquals(AssistMode.ENLARGE, yue.mode)
        assertEquals("門牌", yue.targetObject)

        val plain = IntentParser.parse("zoom")
        assertEquals(AssistMode.ENLARGE, plain.mode)
        assertNull(plain.targetObject)
    }
}
