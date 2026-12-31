package com.example.xgglassapp.logic

import com.xgglass.core.BoundingBoxNorm
import com.xgglass.core.DetectedItem
import com.xgglass.core.DetectionModel
import com.xgglass.core.DirectionSector
import com.xgglass.core.DistanceLevel
import com.xgglass.core.HorizontalZone
import com.xgglass.core.SpatialAlert
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BlindHelperLogicTest {
    @Test
    fun `userSettings includes detection model with hybrid default`() {
        val field = BlindHelperEntry().userSettings()
            .find { it.key == BlindHelperEntry.KEY_DETECTION_MODEL }
        assertNotNull("Expected KEY_DETECTION_MODEL in userSettings()", field)
        assertEquals("hybrid", field?.defaultValue)
    }

    @Test
    fun `formatSensitivity always uses US decimal dot and clamps range`() {
        val prevLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            assertEquals("1.5", BlindHelperEntry.formatSensitivity(1.5f))
            assertEquals("0.5", BlindHelperEntry.formatSensitivity(0.1f))
            assertEquals("2.0", BlindHelperEntry.formatSensitivity(3.2f))
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun `selectLocalBackendModel preserves YOLO and honors fallback and perf modes`() {
        assertEquals(
            DetectionModel.YOLO,
            BlindHelperEntry.selectLocalBackendModel(
                fallbackOfflineActive = false,
                selectedDetectionModel = DetectionModel.YOLO,
                perfMode = "balanced",
            ),
        )
        assertEquals(
            DetectionModel.YOLO,
            BlindHelperEntry.selectLocalBackendModel(
                fallbackOfflineActive = false,
                selectedDetectionModel = DetectionModel.YOLO,
                perfMode = "fast_depth",
            ),
        )
        assertEquals(
            DetectionModel.MLKIT,
            BlindHelperEntry.selectLocalBackendModel(
                fallbackOfflineActive = false,
                selectedDetectionModel = DetectionModel.MLKIT,
                perfMode = "high_accuracy",
            ),
        )
        assertEquals(
            DetectionModel.BALANCED_LITE2,
            BlindHelperEntry.selectLocalBackendModel(
                fallbackOfflineActive = true,
                selectedDetectionModel = DetectionModel.YOLO,
                perfMode = "fast_depth",
            ),
        )
        assertEquals(
            DetectionModel.FAST_LITE,
            BlindHelperEntry.selectLocalBackendModel(
                fallbackOfflineActive = false,
                selectedDetectionModel = DetectionModel.HYBRID,
                perfMode = "fast_depth",
            ),
        )
        assertEquals(
            DetectionModel.YOLO_OPEN_VOCAB,
            BlindHelperEntry.selectLocalBackendModel(
                fallbackOfflineActive = false,
                selectedDetectionModel = DetectionModel.HYBRID,
                perfMode = "high_accuracy",
            ),
        )
        assertEquals(
            DetectionModel.BALANCED_LITE2,
            BlindHelperEntry.selectLocalBackendModel(
                fallbackOfflineActive = false,
                selectedDetectionModel = DetectionModel.HYBRID,
                perfMode = "balanced",
            ),
        )
    }

    @Test
    fun `extractFollowUpPrompt strips bare prefix and preserves real questions`() {
        assertEquals("", BlindHelperEntry.extractFollowUpPrompt(null, "follow up"))
        assertEquals("", BlindHelperEntry.extractFollowUpPrompt(null, "Follow-up:"))
        assertEquals("", BlindHelperEntry.extractFollowUpPrompt(null, "追問："))
        assertEquals(
            "what color is it",
            BlindHelperEntry.extractFollowUpPrompt(null, "follow up: what color is it?"),
        )
        assertEquals(
            "有冇過期",
            BlindHelperEntry.extractFollowUpPrompt(null, "追問：有冇過期？"),
        )
        assertEquals(
            "the price",
            BlindHelperEntry.extractFollowUpPrompt("the price", "follow up the price"),
        )
    }

    @Test
    fun `userSettings includes UI language with en default`() {
        val field = BlindHelperEntry().userSettings()
            .find { it.key == BlindHelperEntry.KEY_UI_LANGUAGE }
        assertNotNull("Expected KEY_UI_LANGUAGE in userSettings()", field)
        assertEquals("blind_helper_ui_language", field?.key)
        assertEquals("en", field?.defaultValue)
    }

    @Test
    fun `obstaclePriorityWeight prioritizes doors and hazards over refrigerator`() {
        val doorWeight = BlindHelperEntry.obstaclePriorityWeight("door")
        val fridgeWeight = BlindHelperEntry.obstaclePriorityWeight("refrigerator")
        assertTrue("Expected door weight > refrigerator weight", doorWeight > fridgeWeight)
        assertEquals(1.6f, doorWeight, 0.001f)
        assertEquals(1.6f, BlindHelperEntry.obstaclePriorityWeight("closed door"), 0.001f)
        assertEquals(1.6f, BlindHelperEntry.obstaclePriorityWeight("glass door"), 0.001f)
        assertEquals(1.6f, BlindHelperEntry.obstaclePriorityWeight("stairs"), 0.001f)
        assertEquals(1.6f, BlindHelperEntry.obstaclePriorityWeight("escalator"), 0.001f)
        assertEquals(1.6f, BlindHelperEntry.obstaclePriorityWeight("curb"), 0.001f)
        assertEquals(1.6f, BlindHelperEntry.obstaclePriorityWeight("drop_off"), 0.001f)
        assertEquals(1.6f, BlindHelperEntry.obstaclePriorityWeight("pillar"), 0.001f)
        assertEquals(1.6f, BlindHelperEntry.obstaclePriorityWeight("wall"), 0.001f)
        assertEquals(1.6f, BlindHelperEntry.obstaclePriorityWeight("wall_or_door"), 0.001f)
        assertEquals(0.45f, fridgeWeight, 0.001f)
        assertEquals(1.0f, BlindHelperEntry.obstaclePriorityWeight("person"), 0.001f)
        assertEquals(1.0f, BlindHelperEntry.obstaclePriorityWeight("chair"), 0.001f)
    }

    @Test
    fun `shouldSuppressFridgeFalsePositive filters low-confidence tall doorway-like fridges only`() {
        val tallLowConfFridge = DetectedItem(
            label = "refrigerator",
            confidence = 0.50f,
            box = BoundingBoxNorm(left = 0.30f, top = 0.15f, right = 0.60f, bottom = 0.75f),
        )
        val highConfFridge = tallLowConfFridge.copy(confidence = 0.75f)
        val wideLowConfFridge = DetectedItem(
            label = "refrigerator",
            confidence = 0.48f,
            box = BoundingBoxNorm(left = 0.15f, top = 0.25f, right = 0.75f, bottom = 0.75f),
        )
        val shortLowConfFridge = DetectedItem(
            label = "refrigerator",
            confidence = 0.45f,
            box = BoundingBoxNorm(left = 0.40f, top = 0.40f, right = 0.60f, bottom = 0.75f),
        )
        val tallLowConfDoor = tallLowConfFridge.copy(label = "door")

        assertTrue(BlindHelperEntry.shouldSuppressFridgeFalsePositive(tallLowConfFridge))
        assertFalse(BlindHelperEntry.shouldSuppressFridgeFalsePositive(highConfFridge))
        assertFalse(BlindHelperEntry.shouldSuppressFridgeFalsePositive(wideLowConfFridge))
        assertFalse(BlindHelperEntry.shouldSuppressFridgeFalsePositive(shortLowConfFridge))
        assertFalse(BlindHelperEntry.shouldSuppressFridgeFalsePositive(tallLowConfDoor))
    }

    @Test
    fun `formatSpatialWarning stays concise and includes distance only when close`() {
        val farPerson = SpatialAlert(
            label = "person",
            zone = HorizontalZone.LEFT,
            azimuthDeg = -15f,
            distanceLevel = DistanceLevel.NEAR,
            distanceM = 2.2f,
            pan = -0.4f,
            isUrgent = true,
            direction = DirectionSector.FRONT_LEFT,
        )
        val closeDoor = SpatialAlert(
            label = "door",
            zone = HorizontalZone.CENTER,
            azimuthDeg = 0f,
            distanceLevel = DistanceLevel.CLOSE,
            distanceM = 1.0f,
            pan = 0f,
            isUrgent = true,
            direction = DirectionSector.FRONT,
        )
        val nearButWithin1_5m = closeDoor.copy(
            distanceLevel = DistanceLevel.NEAR,
            distanceM = 1.4f,
        )
        val dropOff = closeDoor.copy(label = "drop_off")

        assertEquals("左前有人", BlindHelperEntry.formatSpatialWarning(farPerson, cantonese = true))
        assertEquals("Person front left", BlindHelperEntry.formatSpatialWarning(farPerson, cantonese = false))
        assertEquals("正前有門，1米", BlindHelperEntry.formatSpatialWarning(closeDoor, cantonese = true))
        assertEquals("Door front, 1m", BlindHelperEntry.formatSpatialWarning(closeDoor, cantonese = false))
        assertEquals("正前有門，1.5米", BlindHelperEntry.formatSpatialWarning(nearButWithin1_5m, cantonese = true))
        assertEquals("Door front, 1.5m", BlindHelperEntry.formatSpatialWarning(nearButWithin1_5m, cantonese = false))
        assertEquals("正前有落差", BlindHelperEntry.formatSpatialWarning(dropOff, cantonese = true))
        assertEquals("Drop-off ahead", BlindHelperEntry.formatSpatialWarning(dropOff, cantonese = false))
    }

    @Test
    fun `formatSpatialWarning maps close_surface and obstacle to concise obstacle noun`() {
        val closeSurface = SpatialAlert(
            label = "close_surface",
            zone = HorizontalZone.CENTER,
            azimuthDeg = 0f,
            distanceLevel = DistanceLevel.NEAR,
            distanceM = 2.0f,
            pan = 0f,
            isUrgent = true,
            direction = DirectionSector.FRONT,
        )
        val uncertainObstacle = closeSurface.copy(label = "obstacle")
        val closeObstacle = closeSurface.copy(
            label = "obstacle",
            distanceLevel = DistanceLevel.CLOSE,
            distanceM = 0.8f,
        )

        assertEquals("正前有障礙物", BlindHelperEntry.formatSpatialWarning(closeSurface, cantonese = true))
        assertEquals("Obstacle front", BlindHelperEntry.formatSpatialWarning(closeSurface, cantonese = false))
        assertEquals("正前有障礙物", BlindHelperEntry.formatSpatialWarning(uncertainObstacle, cantonese = true))
        assertEquals("Obstacle front", BlindHelperEntry.formatSpatialWarning(uncertainObstacle, cantonese = false))
        assertEquals("正前有障礙物，1米內", BlindHelperEntry.formatSpatialWarning(closeObstacle, cantonese = true))
        assertEquals("Obstacle front, under 1m", BlindHelperEntry.formatSpatialWarning(closeObstacle, cantonese = false))

        val midClose = closeObstacle.copy(distanceM = 2.4f)
        assertEquals("正前有障礙物，2.5米", BlindHelperEntry.formatSpatialWarning(midClose, cantonese = true))
        assertEquals("Obstacle front, 2.5m", BlindHelperEntry.formatSpatialWarning(midClose, cantonese = false))

        val tooFar = closeObstacle.copy(distanceM = 8.0f)
        assertEquals("正前有障礙物", BlindHelperEntry.formatSpatialWarning(tooFar, cantonese = true))
        assertEquals("Obstacle front", BlindHelperEntry.formatSpatialWarning(tooFar, cantonese = false))
    }
}
