package com.example.xgglassapp.logic

import com.xgglass.core.DetectionModel
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
}
