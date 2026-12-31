package com.example.xgglassapp.logic

import com.xgglass.core.BoundingBoxNorm
import com.xgglass.core.DetectedItem
import com.xgglass.core.DetectionModel
import com.xgglass.core.DetectionModelSelector
import com.xgglass.core.DirectionSector
import com.xgglass.core.DistanceLevel
import com.xgglass.core.HorizontalZone
import com.xgglass.core.IntentParser
import com.xgglass.core.ObstacleNarration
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
            assertEquals("1.5", ObstacleNarration.formatSensitivity(1.5f))
            assertEquals("0.5", ObstacleNarration.formatSensitivity(0.1f))
            assertEquals("2.0", ObstacleNarration.formatSensitivity(3.2f))
        } finally {
            Locale.setDefault(prevLocale)
        }
    }

    @Test
    fun `selectLocalBackendModel preserves YOLO and honors fallback and perf modes`() {
        assertEquals(
            DetectionModel.YOLO,
            DetectionModelSelector.selectLocal(
                fallbackOfflineActive = false,
                selectedDetectionModel = DetectionModel.YOLO,
                perfMode = "balanced",
            ),
        )
        assertEquals(
            DetectionModel.YOLO,
            DetectionModelSelector.selectLocal(
                fallbackOfflineActive = false,
                selectedDetectionModel = DetectionModel.YOLO,
                perfMode = "fast_depth",
            ),
        )
        assertEquals(
            DetectionModel.MLKIT,
            DetectionModelSelector.selectLocal(
                fallbackOfflineActive = false,
                selectedDetectionModel = DetectionModel.MLKIT,
                perfMode = "high_accuracy",
            ),
        )
        assertEquals(
            DetectionModel.BALANCED_LITE2,
            DetectionModelSelector.selectLocal(
                fallbackOfflineActive = true,
                selectedDetectionModel = DetectionModel.YOLO,
                perfMode = "fast_depth",
            ),
        )
        assertEquals(
            DetectionModel.FAST_LITE,
            DetectionModelSelector.selectLocal(
                fallbackOfflineActive = false,
                selectedDetectionModel = DetectionModel.HYBRID,
                perfMode = "fast_depth",
            ),
        )
        assertEquals(
            DetectionModel.YOLO_OPEN_VOCAB,
            DetectionModelSelector.selectLocal(
                fallbackOfflineActive = false,
                selectedDetectionModel = DetectionModel.HYBRID,
                perfMode = "high_accuracy",
            ),
        )
        assertEquals(
            DetectionModel.BALANCED_LITE2,
            DetectionModelSelector.selectLocal(
                fallbackOfflineActive = false,
                selectedDetectionModel = DetectionModel.HYBRID,
                perfMode = "balanced",
            ),
        )
    }

    @Test
    fun `extractFollowUpPrompt strips bare prefix and preserves real questions`() {
        assertEquals("", IntentParser.extractFollowUpPrompt(null, "follow up"))
        assertEquals("", IntentParser.extractFollowUpPrompt(null, "Follow-up:"))
        assertEquals("", IntentParser.extractFollowUpPrompt(null, "追問："))
        assertEquals(
            "what color is it",
            IntentParser.extractFollowUpPrompt(null, "follow up: what color is it?"),
        )
        assertEquals(
            "有冇過期",
            IntentParser.extractFollowUpPrompt(null, "追問：有冇過期？"),
        )
        assertEquals(
            "the price",
            IntentParser.extractFollowUpPrompt("the price", "follow up the price"),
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
        val doorWeight = ObstacleNarration.obstaclePriorityWeight("door")
        val fridgeWeight = ObstacleNarration.obstaclePriorityWeight("refrigerator")
        assertTrue("Expected door weight > refrigerator weight", doorWeight > fridgeWeight)
        assertEquals(1.6f, doorWeight, 0.001f)
        assertEquals(1.6f, ObstacleNarration.obstaclePriorityWeight("closed door"), 0.001f)
        assertEquals(1.6f, ObstacleNarration.obstaclePriorityWeight("glass door"), 0.001f)
        assertEquals(1.6f, ObstacleNarration.obstaclePriorityWeight("stairs"), 0.001f)
        assertEquals(1.6f, ObstacleNarration.obstaclePriorityWeight("escalator"), 0.001f)
        assertEquals(1.6f, ObstacleNarration.obstaclePriorityWeight("curb"), 0.001f)
        assertEquals(1.6f, ObstacleNarration.obstaclePriorityWeight("drop_off"), 0.001f)
        assertEquals(1.6f, ObstacleNarration.obstaclePriorityWeight("pillar"), 0.001f)
        assertEquals(1.6f, ObstacleNarration.obstaclePriorityWeight("wall"), 0.001f)
        assertEquals(1.6f, ObstacleNarration.obstaclePriorityWeight("wall_or_door"), 0.001f)
        assertEquals(0.45f, fridgeWeight, 0.001f)
        assertEquals(1.0f, ObstacleNarration.obstaclePriorityWeight("person"), 0.001f)
        assertEquals(1.0f, ObstacleNarration.obstaclePriorityWeight("chair"), 0.001f)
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

        assertTrue(ObstacleNarration.shouldSuppressFridgeFalsePositive(tallLowConfFridge))
        assertFalse(ObstacleNarration.shouldSuppressFridgeFalsePositive(highConfFridge))
        assertFalse(ObstacleNarration.shouldSuppressFridgeFalsePositive(wideLowConfFridge))
        assertFalse(ObstacleNarration.shouldSuppressFridgeFalsePositive(shortLowConfFridge))
        assertFalse(ObstacleNarration.shouldSuppressFridgeFalsePositive(tallLowConfDoor))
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

        assertEquals("左前有人", ObstacleNarration.formatSpatialWarning(farPerson, cantonese = true))
        assertEquals("Person front left", ObstacleNarration.formatSpatialWarning(farPerson, cantonese = false))
        assertEquals("正前有門，1米", ObstacleNarration.formatSpatialWarning(closeDoor, cantonese = true))
        assertEquals("Door front, 1m", ObstacleNarration.formatSpatialWarning(closeDoor, cantonese = false))
        assertEquals("正前有門，1.5米", ObstacleNarration.formatSpatialWarning(nearButWithin1_5m, cantonese = true))
        assertEquals("Door front, 1.5m", ObstacleNarration.formatSpatialWarning(nearButWithin1_5m, cantonese = false))
        assertEquals("正前有落差", ObstacleNarration.formatSpatialWarning(dropOff, cantonese = true))
        assertEquals("Drop-off ahead", ObstacleNarration.formatSpatialWarning(dropOff, cantonese = false))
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

        assertEquals("正前有障礙物", ObstacleNarration.formatSpatialWarning(closeSurface, cantonese = true))
        assertEquals("Obstacle front", ObstacleNarration.formatSpatialWarning(closeSurface, cantonese = false))
        assertEquals("正前有障礙物", ObstacleNarration.formatSpatialWarning(uncertainObstacle, cantonese = true))
        assertEquals("Obstacle front", ObstacleNarration.formatSpatialWarning(uncertainObstacle, cantonese = false))
        assertEquals("正前有障礙物，1米內", ObstacleNarration.formatSpatialWarning(closeObstacle, cantonese = true))
        assertEquals("Obstacle front, under 1m", ObstacleNarration.formatSpatialWarning(closeObstacle, cantonese = false))

        val midClose = closeObstacle.copy(distanceM = 2.4f)
        assertEquals("正前有障礙物，2.5米", ObstacleNarration.formatSpatialWarning(midClose, cantonese = true))
        assertEquals("Obstacle front, 2.5m", ObstacleNarration.formatSpatialWarning(midClose, cantonese = false))

        val tooFar = closeObstacle.copy(distanceM = 8.0f)
        assertEquals("正前有障礙物", ObstacleNarration.formatSpatialWarning(tooFar, cantonese = true))
        assertEquals("Obstacle front", ObstacleNarration.formatSpatialWarning(tooFar, cantonese = false))
    }
}
