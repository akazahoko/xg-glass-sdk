package com.xgglass.core

import kotlinx.coroutines.test.runTest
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
    fun `intent parser hard switches to obstacle mode in english and cantonese`() {
        val englishStarts = listOf(
            "switch to obstacle mode",
            "turn on obstacle mode",
            "enter walking mode",
            "obstacle detection",
        )
        for (phrase in englishStarts) {
            assertEquals(AssistMode.OBSTACLE_START, IntentParser.parse(phrase).mode, phrase)
        }
        val cantoneseStarts = listOf(
            "轉去障礙物模式",
            "切換到障礙模式",
            "開啟障礙物模式",
            "進入避障模式",
            "用行路模式",
        )
        for (phrase in cantoneseStarts) {
            assertEquals(AssistMode.OBSTACLE_START, IntentParser.parse(phrase, "yue-Hant-HK").mode, phrase)
        }
        assertEquals(AssistMode.OBSTACLE_STOP, IntentParser.parse("turn off obstacle mode").mode)
        assertEquals(AssistMode.OBSTACLE_STOP, IntentParser.parse("obstacle mode off").mode)
        assertEquals(AssistMode.OBSTACLE_STOP, IntentParser.parse("停用障礙物模式").mode)
        assertEquals(AssistMode.OBSTACLE_STOP, IntentParser.parse("唔要障礙物模式").mode)
        assertEquals(AssistMode.OBSTACLE_STOP, IntentParser.parse("關閉避障模式").mode)
        // Quiet mode must still win over the obstacle-mode keywords.
        assertEquals(AssistMode.SET_QUIET_MODE, IntentParser.parse("quiet obstacle mode").mode)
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

    @Test
    fun `yolo decoder parses channels-first letterboxed boxes`() {
        // Output shape [1, 84, 2] for orig 640x480 letterboxed into 640x640 (scale=1, padX=0, padY=80)
        val dim1 = 84
        val dim2 = 2
        val out = FloatArray(dim1 * dim2)
        // Box 0: dining table (class 60) centered in letterbox (320, 320), 320x240 -> orig y: (200..440)-80 = 120..360 => 0.25..0.75
        out[0 * dim2 + 0] = 320f
        out[1 * dim2 + 0] = 320f
        out[2 * dim2 + 0] = 320f
        out[3 * dim2 + 0] = 240f
        out[(4 + 60) * dim2 + 0] = 0.88f

        // Box 1: chair (class 56) on left side, normalized 0..100? pixel coords in 640x640
        out[0 * dim2 + 1] = 128f
        out[1 * dim2 + 1] = 320f
        out[2 * dim2 + 1] = 128f
        out[3 * dim2 + 1] = 192f
        out[(4 + 56) * dim2 + 1] = 0.72f

        val items = YoloPostProcessor.decodeYolov8(
            output = out,
            dim1 = dim1,
            dim2 = dim2,
            inputWidth = 640,
            inputHeight = 640,
            origWidth = 640,
            origHeight = 480,
            padX = 0f,
            padY = 80f,
            scale = 1.0f,
        )
        assertEquals(2, items.size)
        assertEquals("dining table", items[0].label)
        assertEquals(0.25f, items[0].box.left, 0.01f)
        assertEquals(0.75f, items[0].box.right, 0.01f)
        assertEquals(0.25f, items[0].box.top, 0.01f)
        assertEquals(0.75f, items[0].box.bottom, 0.01f)
        assertEquals("chair", items[1].label)
        assertTrue(items[1].box.right < 0.35f)
    }

    @Test
    fun `yolo decoder parses channels-last normalized coords`() {
        val dim1 = 1
        val dim2 = 84
        val out = FloatArray(dim1 * dim2)
        // Normalized cx=0.5, cy=0.5, w=0.5, h=0.5 -> person (class 0)
        out[0] = 0.5f
        out[1] = 0.5f
        out[2] = 0.5f
        out[3] = 0.5f
        out[4 + 0] = 0.91f

        val items = YoloPostProcessor.decodeYolov8(
            output = out,
            dim1 = dim1,
            dim2 = dim2,
            inputWidth = 640,
            inputHeight = 640,
            origWidth = 640,
            origHeight = 640,
            padX = 0f,
            padY = 0f,
            scale = 1.0f,
        )
        assertEquals(1, items.size)
        assertEquals("person", items[0].label)
        assertEquals(0.25f, items[0].box.left, 0.01f)
        assertEquals(0.75f, items[0].box.right, 0.01f)
    }

    @Test
    fun `yolo decoder applies nms and filters low confidence and tiny boxes`() {
        val dim1 = 84
        val dim2 = 4
        val out = FloatArray(dim1 * dim2)
        // Box 0: high-conf person
        out[0 * dim2 + 0] = 320f; out[1 * dim2 + 0] = 320f; out[2 * dim2 + 0] = 200f; out[3 * dim2 + 0] = 300f
        out[(4 + 0) * dim2 + 0] = 0.90f
        // Box 1: heavily overlapping duplicate person (lower conf -> should be suppressed by NMS)
        out[0 * dim2 + 1] = 325f; out[1 * dim2 + 1] = 320f; out[2 * dim2 + 1] = 200f; out[3 * dim2 + 1] = 300f
        out[(4 + 0) * dim2 + 1] = 0.65f
        // Box 2: below confidence threshold
        out[0 * dim2 + 2] = 100f; out[1 * dim2 + 2] = 100f; out[2 * dim2 + 2] = 200f; out[3 * dim2 + 2] = 200f
        out[(4 + 56) * dim2 + 2] = 0.20f
        // Box 3: tiny distant object (below minAreaRatio and minHeightRatio)
        out[0 * dim2 + 3] = 550f; out[1 * dim2 + 3] = 100f; out[2 * dim2 + 3] = 20f; out[3 * dim2 + 3] = 20f
        out[(4 + 2) * dim2 + 3] = 0.95f

        val items = YoloPostProcessor.decodeYolov8(
            output = out,
            dim1 = dim1,
            dim2 = dim2,
            inputWidth = 640,
            inputHeight = 640,
            origWidth = 640,
            origHeight = 640,
            padX = 0f,
            padY = 0f,
            scale = 1.0f,
            confidenceThreshold = 0.35f,
        )
        assertEquals(1, items.size)
        assertEquals("person", items[0].label)
        assertEquals(0.90f, items[0].confidence, 0.001f)
    }

    @Test
    fun `depth analyzer detects flat close wall or door`() {
        val w = 30
        val h = 30
        val map = FloatArray(w * h) { 1150f }
        val est = DepthAnalyzer.analyzeInverseDepth(map, w, h, latencyMs = 45L)
        assertTrue(est.isFlatCloseSurface)
        assertEquals(HorizontalZone.CENTER, est.blockingZone)
        val alert = assertNotNull(DepthAnalyzer.toSpatialAlert(est))
        assertEquals("wall_or_door", alert.label)
        assertEquals(DistanceLevel.CLOSE, alert.distanceLevel)
        assertTrue(alert.isUrgent)
    }

    @Test
    fun `depth analyzer detects localized close center obstacle`() {
        val w = 30
        val h = 30
        val map = FloatArray(w * h) { idx ->
            val x = idx % w
            if (x in 11..19) 1050f else 200f
        }
        val est = DepthAnalyzer.analyzeInverseDepth(map, w, h, latencyMs = 50L)
        assertFalse(est.isFlatCloseSurface)
        assertEquals(HorizontalZone.CENTER, est.blockingZone)
        val alert = assertNotNull(DepthAnalyzer.toSpatialAlert(est))
        assertEquals("close_surface", alert.label)
        assertTrue(alert.isUrgent)
    }

    @Test
    fun `depth analyzer stays quiet on open hallway`() {
        val w = 30
        val h = 30
        val map = FloatArray(w * h) { idx ->
            val y = idx / w
            260f + (y * 11f)
        }
        val est = DepthAnalyzer.analyzeInverseDepth(map, w, h, latencyMs = 40L)
        assertFalse(est.isFlatCloseSurface)
        assertNull(est.blockingZone)
        assertNull(DepthAnalyzer.toSpatialAlert(est))
    }

    @Test
    fun `ssd decoder parses ymin xmin ymax xmax and skips placeholders`() {
        val locations = floatArrayOf(
            // 0: dining table (class 66) center
            0.25f, 0.20f, 0.75f, 0.80f,
            // 1: placeholder '???' (class 11) -> skipped
            0.10f, 0.10f, 0.80f, 0.80f,
            // 2: low confidence chair (class 61) -> filtered out
            0.20f, 0.20f, 0.70f, 0.70f,
            // 3: person (class 0) right
            0.15f, 0.55f, 0.85f, 0.90f,
        )
        val classes = floatArrayOf(66f, 11f, 61f, 0f)
        val scores = floatArrayOf(0.75f, 0.95f, 0.20f, 0.88f)
        val items = SsdPostProcessor.decodeSsd(locations, classes, scores, count = 4, confidenceThreshold = 0.35f)
        assertEquals(2, items.size)
        assertEquals("person", items[0].label)
        assertEquals(0.55f, items[0].box.left, 0.001f)
        assertEquals(0.15f, items[0].box.top, 0.001f)
        assertEquals("dining table", items[1].label)
        assertEquals(0.20f, items[1].box.left, 0.001f)
        assertEquals(0.80f, items[1].box.right, 0.001f)
    }

    @Test
    fun `raw ssd decoder applies anchors, skips background, and suppresses overlap`() {
        val locations = floatArrayOf(
            // box 0: centered prediction with zero deltas
            0f, 0f, 0f, 0f,
            // box 1: overlapping duplicate predicted at same box
            0f, 0f, 0f, 0f,
        )
        val anchors = floatArrayOf(
            // yCenter, xCenter, height, width
            0.5f, 0.5f, 0.4f, 0.4f,
            0.5f, 0.5f, 0.4f, 0.4f,
        )
        val scores = floatArrayOf(
            // background, person, chair
            0.05f, 0.10f, 0.90f,
            0.05f, 0.80f, 0.10f,
        )
        val items = SsdPostProcessor.decodeRawSsd(
            locations = locations,
            scores = scores,
            anchors = anchors,
            numBoxes = 2,
            numClasses = 3,
            confidenceThreshold = 0.35f,
            iouThreshold = 0.5f,
            minAreaRatio = 0.04f,
            minHeightRatio = 0.16f,
            maxResults = 5,
            labels = listOf("person", "chair"),
        )
        assertEquals(1, items.size)
        assertEquals("chair", items[0].label)
        assertEquals(0.90f, items[0].confidence, 0.001f)
        assertEquals(0.3f, items[0].box.left, 0.001f)
        assertEquals(0.3f, items[0].box.top, 0.001f)
        assertEquals(0.7f, items[0].box.right, 0.001f)
        assertEquals(0.7f, items[0].box.bottom, 0.001f)
    }

    @Test
    fun `spatial math marks medium distance center object as urgent near`() {
        // area = 0.37 * 0.46 = 0.1702 (>= 0.16), height = 0.46 (>= 0.45)
        val medium = DetectedItem(
            label = "chair",
            confidence = 0.8f,
            box = BoundingBoxNorm(0.315f, 0.30f, 0.685f, 0.76f),
        )
        val alert = assertNotNull(SpatialMath.toSpatialAlert(medium))
        assertEquals(HorizontalZone.CENTER, alert.zone)
        assertEquals(12, alert.clockHour)
        assertEquals(DistanceLevel.NEAR, alert.distanceLevel)
        assertTrue(alert.isUrgent)
    }

    @Test
    fun `spatial math maps 5 clock-face directions and filters high items`() {
        assertEquals(10, assertNotNull(SpatialMath.toSpatialAlert(DetectedItem("p", 0.9f, BoundingBoxNorm(0.0f, 0.2f, 0.24f, 0.85f)))).clockHour)
        assertEquals(11, assertNotNull(SpatialMath.toSpatialAlert(DetectedItem("p", 0.9f, BoundingBoxNorm(0.16f, 0.2f, 0.40f, 0.85f)))).clockHour)
        assertEquals(12, assertNotNull(SpatialMath.toSpatialAlert(DetectedItem("p", 0.9f, BoundingBoxNorm(0.38f, 0.2f, 0.62f, 0.85f)))).clockHour)
        assertEquals(1, assertNotNull(SpatialMath.toSpatialAlert(DetectedItem("p", 0.9f, BoundingBoxNorm(0.60f, 0.2f, 0.84f, 0.85f)))).clockHour)
        assertEquals(2, assertNotNull(SpatialMath.toSpatialAlert(DetectedItem("p", 0.9f, BoundingBoxNorm(0.76f, 0.2f, 1.0f, 0.85f)))).clockHour)

        // High ceiling/wall object (bottom < 0.42 and area < 0.25) should be ignored
        assertNull(SpatialMath.toSpatialAlert(DetectedItem("tv", 0.9f, BoundingBoxNorm(0.30f, 0.05f, 0.70f, 0.38f))))

        // Depth analyzer should report closest off-center sector (1 o'clock / RIGHT) instead of forcing CENTER
        val w = 100
        val h = 40
        val map = FloatArray(w * h) { idx ->
            val x = idx % w
            when {
                x in 64..76 -> 1150f // 1 o'clock (very close)
                x in 40..60 -> 800f  // 12 o'clock (further)
                else -> 250f
            }
        }
        val est = DepthAnalyzer.analyzeInverseDepth(map, w, h, latencyMs = 30L)
        assertEquals(HorizontalZone.RIGHT, est.blockingZone)
        assertEquals(1, est.blockingClockHour)
        val alert = assertNotNull(DepthAnalyzer.toSpatialAlert(est))
        assertEquals(1, alert.clockHour)
        assertTrue(alert.pan > 0f)
    }

    @Test
    fun `yolo decoder parses 601-class oiv7 labels`() {
        val labels = MutableList(601) { "class_$it" }
        labels[152] = "Door"
        labels[502] = "Stairs"
        val dim1 = 4 + labels.size // 605
        val dim2 = 2
        val out = FloatArray(dim1 * dim2)

        // Box 0: Door
        out[0 * dim2 + 0] = 320f; out[1 * dim2 + 0] = 320f; out[2 * dim2 + 0] = 220f; out[3 * dim2 + 0] = 400f
        out[(4 + 152) * dim2 + 0] = 0.86f
        // Box 1: Stairs
        out[0 * dim2 + 1] = 150f; out[1 * dim2 + 1] = 400f; out[2 * dim2 + 1] = 180f; out[3 * dim2 + 1] = 260f
        out[(4 + 502) * dim2 + 1] = 0.71f

        val items = YoloPostProcessor.decodeYolov8(
            output = out,
            dim1 = dim1,
            dim2 = dim2,
            inputWidth = 640,
            inputHeight = 640,
            origWidth = 640,
            origHeight = 640,
            padX = 0f,
            padY = 0f,
            scale = 1.0f,
            labels = labels,
        )
        assertEquals(2, items.size)
        assertEquals("Door", items[0].label)
        assertEquals("Stairs", items[1].label)
    }

    @Test
    fun `yolo end-to-end decoder parses boxes, un-maps letterbox, and filters thresholds`() {
        val labels = listOf("person", "door", "stairs")
        val stride = 6 // [x1, y1, x2, y2, score, classId]
        val out = floatArrayOf(
            // 0: door in 640x640 letterbox of 640x480 (padX=0, padY=80, scale=1) -> y: (140..440)-80 = 60..360 => 0.125..0.75
            160f, 140f, 480f, 440f, 0.82f, 1f,
            // 1: stairs on left
            20f, 200f, 220f, 440f, 0.61f, 2f,
            // 2: below confidence threshold
            100f, 100f, 300f, 400f, 0.15f, 0f,
            // 3: invalid classId
            100f, 100f, 300f, 400f, 0.90f, 99f,
        )
        val items = YoloPostProcessor.decodeEndToEnd(
            output = out,
            numDets = 4,
            stride = stride,
            inputWidth = 640,
            inputHeight = 640,
            origWidth = 640,
            origHeight = 480,
            padX = 0f,
            padY = 80f,
            scale = 1.0f,
            confidenceThreshold = 0.28f,
            labels = labels,
        )
        assertEquals(2, items.size)
        assertEquals("door", items[0].label)
        assertEquals(0.25f, items[0].box.left, 0.01f)
        assertEquals(0.75f, items[0].box.right, 0.01f)
        assertEquals(0.125f, items[0].box.top, 0.01f)
        assertEquals(0.75f, items[0].box.bottom, 0.01f)
        assertEquals("stairs", items[1].label)
    }

    @Test
    fun `spatial audio pcm pans left, right, and center accurately`() {
        fun channelEnergy(pcm: ShortArray, ch: Int): Double {
            var sum = 0.0
            var i = ch
            while (i < pcm.size) {
                val v = pcm[i].toDouble()
                sum += v * v
                i += 2
            }
            return sum
        }

        val left = SpatialAudioPcm.generateDirectionalDoubleBeep(pan = -1f, urgent = false)
        assertTrue(left.isNotEmpty() && left.size % 2 == 0)
        assertTrue(channelEnergy(left, 0) > channelEnergy(left, 1) * 100.0)

        val right = SpatialAudioPcm.generateDirectionalDoubleBeep(pan = 1f, urgent = false)
        assertTrue(channelEnergy(right, 1) > channelEnergy(right, 0) * 100.0)

        val center = SpatialAudioPcm.generateDirectionalDoubleBeep(pan = 0f, urgent = true)
        val lE = channelEnergy(center, 0)
        val rE = channelEnergy(center, 1)
        assertTrue(lE > 0.0 && rE > 0.0)
        assertEquals(1.0, lE / rE, 0.02)
    }

    @Test
    fun `yolo decoder supports seg tensors with trailing mask coefficients`() {
        val labels = List(70) { idx -> if (idx == 1) "door" else "cls_$idx" }
        val dim1 = 4 + labels.size + 32 // 106 (matches yoloe-26n-seg [1, 106, 8400])
        val dim2 = 120 // > dim1 so channels-first is unambiguous
        val out = FloatArray(dim1 * dim2)
        // Box 0: door
        out[0 * dim2 + 0] = 320f; out[1 * dim2 + 0] = 320f; out[2 * dim2 + 0] = 220f; out[3 * dim2 + 0] = 400f
        out[(4 + 1) * dim2 + 0] = 0.77f
        // Trailing mask coeff should not be mistaken for a class score
        out[(4 + 70 + 5) * dim2 + 0] = 0.99f

        val items = YoloPostProcessor.decodeYolov8(
            output = out,
            dim1 = dim1,
            dim2 = dim2,
            inputWidth = 640,
            inputHeight = 640,
            origWidth = 640,
            origHeight = 640,
            padX = 0f,
            padY = 0f,
            scale = 1.0f,
            confidenceThreshold = 0.28f,
            labels = labels,
        )
        assertEquals(1, items.size)
        assertEquals("door", items[0].label)
        assertEquals(0.77f, items[0].confidence, 0.001f)
    }

    @Test
    fun `yolo output tensor classifier distinguishes standard seg from end-to-end`() {
        assertEquals(
            YoloOutputLayout.STANDARD,
            YoloPostProcessor.classifyOutputShape(intArrayOf(1, 106, 2100), numClasses = 70),
        )
        assertEquals(
            YoloOutputLayout.STANDARD,
            YoloPostProcessor.classifyOutputShape(intArrayOf(1, 84, 8400), numClasses = 80),
        )
        assertEquals(
            YoloOutputLayout.STANDARD,
            YoloPostProcessor.classifyOutputShape(intArrayOf(1, 8400, 84), numClasses = 80),
        )
        assertEquals(
            YoloOutputLayout.STANDARD,
            YoloPostProcessor.classifyOutputShape(intArrayOf(1, 605, 8400), numClasses = 601),
        )
        assertEquals(
            YoloOutputLayout.END_TO_END,
            YoloPostProcessor.classifyOutputShape(intArrayOf(1, 300, 6), numClasses = 70),
        )
        assertEquals(
            YoloOutputLayout.END_TO_END,
            YoloPostProcessor.classifyOutputShape(intArrayOf(1, 300, 38), numClasses = 70),
        )
        assertNull(
            YoloPostProcessor.classifyOutputShape(intArrayOf(1, 32, 80, 80), numClasses = 70),
        )
        assertEquals(
            YoloTensorSelection(index = 1, layout = YoloOutputLayout.STANDARD),
            YoloPostProcessor.selectDetectionTensor(
                listOf(intArrayOf(1, 32, 80, 80), intArrayOf(1, 106, 2100)),
                numClasses = 70,
            ),
        )
        assertEquals(
            YoloTensorSelection(index = 0, layout = YoloOutputLayout.STANDARD),
            YoloPostProcessor.selectDetectionTensor(
                listOf(intArrayOf(1, 106, 2100), intArrayOf(1, 32, 80, 80)),
                numClasses = 70,
            ),
        )
    }

    @Test
    fun `spatial math maps 5 plain directions and fuses distance estimates`() {
        assertEquals(DirectionSector.LEFT, SpatialMath.toDirection(0.10f))
        assertEquals(DirectionSector.FRONT_LEFT, SpatialMath.toDirection(0.28f))
        assertEquals(DirectionSector.FRONT, SpatialMath.toDirection(0.50f))
        assertEquals(DirectionSector.FRONT_RIGHT, SpatialMath.toDirection(0.72f))
        assertEquals(DirectionSector.RIGHT, SpatialMath.toDirection(0.90f))

        // Pinhole fallback: person with height 0.60 -> (1.65 * 0.90) / 0.60 = 2.475m
        val person = DetectedItem("person", 0.9f, BoundingBoxNorm(0.35f, 0.20f, 0.65f, 0.80f))
        val pinholeDist = assertNotNull(SpatialMath.estimateDistanceMeters(person, depthEstimate = null))
        assertEquals(2.475f, pinholeDist, 0.02f)

        // Depth sector fusion: 5 sectors where FRONT (index 2) is 1.5m -> 0.6*1.5 + 0.4*2.475 = 1.89m
        val depth = DepthEstimate(
            centerDistanceM = 1.5f,
            minDistanceM = 1.2f,
            latencyMs = 40L,
            blockingZone = HorizontalZone.RIGHT,
            blockingClockHour = 1,
            blockingDirection = DirectionSector.FRONT_RIGHT,
            sectorDistancesM = listOf(3.5f, 2.5f, 1.5f, 1.2f, 4.0f),
        )
        assertEquals(1.2f, DepthAnalyzer.estimateSectorDistanceM(depth, DirectionSector.FRONT_RIGHT)!!, 0.01f)
        val fusedAlert = assertNotNull(SpatialMath.toSpatialAlert(person, depthEstimate = depth))
        assertEquals(DirectionSector.FRONT, fusedAlert.direction)
        assertEquals(1.89f, assertNotNull(fusedAlert.distanceM), 0.02f)

        // Heavily clipped box with no depth falls back to 0.6m
        val clipped = DetectedItem("door", 0.9f, BoundingBoxNorm(0.2f, 0.0f, 0.8f, 1.0f))
        assertEquals(0.6f, assertNotNull(SpatialMath.estimateDistanceMeters(clipped, depthEstimate = null)), 0.01f)

        // Depth analyzer populates blockingDirection & 5 sectorDistancesM
        val w = 100
        val h = 40
        val map = FloatArray(w * h) { idx ->
            val x = idx % w
            when {
                x in 64..76 -> 1150f // FRONT_RIGHT
                x in 40..60 -> 800f  // FRONT
                else -> 250f
            }
        }
        val est = DepthAnalyzer.analyzeInverseDepth(map, w, h, latencyMs = 30L)
        assertEquals(DirectionSector.FRONT_RIGHT, est.blockingDirection)
        assertEquals(5, est.sectorDistancesM?.size)
        val dAlert = assertNotNull(DepthAnalyzer.toSpatialAlert(est))
        assertEquals(DirectionSector.FRONT_RIGHT, dAlert.direction)
        assertEquals(assertNotNull(est.sectorDistancesM)[3], assertNotNull(dAlert.distanceM), 0.01f)
    }

    @Test
    fun `object locator parser matches english and cantonese aliases and pads box`() {
        val items = listOf(
            DetectedItem("closed door", 0.72f, BoundingBoxNorm(0.40f, 0.20f, 0.50f, 0.80f)),
            DetectedItem("wet floor sign", 0.85f, BoundingBoxNorm(0.60f, 0.50f, 0.68f, 0.58f)),
            DetectedItem("chair", 0.90f, BoundingBoxNorm(0.10f, 0.40f, 0.30f, 0.85f)),
        )
        val door = assertNotNull(ObjectLocatorParser.matchLocalItem(items, "門"))
        assertEquals("closed door", door.label)
        assertTrue(door.box.left < 0.40f && door.box.right > 0.50f)

        val sign = assertNotNull(ObjectLocatorParser.matchLocalItem(items, "exit sign"))
        assertEquals("wet floor sign", sign.label)
        // Small box padded up to at least minSpan 0.15
        assertTrue((sign.box.right - sign.box.left) >= 0.149f)
        assertTrue((sign.box.bottom - sign.box.top) >= 0.149f)

        assertNull(ObjectLocatorParser.matchLocalItem(items, "elephant"))
    }

    @Test
    fun `object locator parser handles vision ai json formats and not found`() {
        val fenced1000 = """
            ```json
            {"found": true, "label": "exit sign", "box": [100, 300, 300, 600]}
            ```
        """.trimIndent()
        val res1 = assertNotNull(ObjectLocatorParser.parseVisionAiResponse(fenced1000, "sign"))
        assertEquals("exit sign", res1.label)
        assertEquals(0.22f, res1.box.left, 0.01f)
        assertEquals(0.68f, res1.box.right, 0.01f)

        val norm01 = """{"found": true, "box": [0.2, 0.25, 0.6, 0.75]}"""
        val res2 = assertNotNull(ObjectLocatorParser.parseVisionAiResponse(norm01, "menu"))
        assertEquals("menu", res2.label)
        assertTrue(res2.box.top < 0.2f && res2.box.bottom > 0.6f)

        assertNull(ObjectLocatorParser.parseVisionAiResponse("""{"found": false}""", "menu"))
        assertNull(ObjectLocatorParser.parseVisionAiResponse("no json here", "menu"))
    }

    @Test
    fun `capture quality classifies all four outcomes`() {
        assertEquals(CaptureIssue.TOO_DARK, classifyCaptureQuality(10f, 50f).issue)
        assertFalse(classifyCaptureQuality(10f, 50f).isAcceptable)
        assertEquals(CaptureIssue.OVEREXPOSED, classifyCaptureQuality(250f, 50f).issue)
        assertEquals(CaptureIssue.TOO_BLURRY, classifyCaptureQuality(120f, 3f, lumaStdDev = 30f).issue)
        assertEquals(CaptureIssue.NO_CONTENT, classifyCaptureQuality(120f, 0f, lumaStdDev = 0f).issue)
        assertFalse(classifyCaptureQuality(120f, 0f, lumaStdDev = 0f).isAcceptable)
        val indoorSoft = classifyCaptureQuality(55f, 8f)
        assertEquals(CaptureIssue.OK, indoorSoft.issue)
        assertTrue(indoorSoft.isAcceptable)
        val ok = classifyCaptureQuality(120f, 40f)
        assertEquals(CaptureIssue.OK, ok.issue)
        assertTrue(ok.isAcceptable)
    }

    @Test
    fun `runWithRetryPrompt retries once and honors false abort`() = runTest {
        var attempts1 = 0
        var prompted = 0
        val okRes = runWithRetryPrompt(
            policy = RetryPolicy(maxRetries = 1, promptOnFailure = true),
            block = {
                attempts1 += 1
                if (attempts1 == 1) Result.failure(IllegalStateException("blur"))
                else Result.success("ok")
            },
            promptOnFailure = { _, _ ->
                prompted += 1
                true
            },
        )
        assertTrue(okRes.isSuccess)
        assertEquals("ok", okRes.getOrNull())
        assertEquals(2, attempts1)
        assertEquals(1, prompted)

        var attempts2 = 0
        val aborted = runWithRetryPrompt(
            policy = RetryPolicy(maxRetries = 1, promptOnFailure = true),
            block = {
                attempts2 += 1
                Result.failure<String>(IllegalStateException("dark"))
            },
            promptOnFailure = { _, _ -> false },
        )
        assertTrue(aborted.isFailure)
        assertEquals(1, attempts2)
    }

    @Test
    fun `hand pointer math detects pointing pose and rejects fist and open palm`() {
        fun baseHand(): MutableList<NormalizedPoint> = MutableList(21) { NormalizedPoint(0.5f, 0.8f) }.apply {
            this[0] = NormalizedPoint(0.5f, 0.85f) // WRIST
        }

        // Pointing up with index finger extended, middle/ring/pinky curled
        val pointing = baseHand().apply {
            this[5] = NormalizedPoint(0.48f, 0.65f)  // INDEX_MCP
            this[6] = NormalizedPoint(0.48f, 0.50f)  // INDEX_PIP
            this[8] = NormalizedPoint(0.48f, 0.30f)  // INDEX_TIP
            this[10] = NormalizedPoint(0.52f, 0.60f) // MIDDLE_PIP
            this[12] = NormalizedPoint(0.52f, 0.66f) // MIDDLE_TIP (curled)
            this[14] = NormalizedPoint(0.56f, 0.62f) // RING_PIP
            this[16] = NormalizedPoint(0.56f, 0.68f) // RING_TIP (curled)
            this[18] = NormalizedPoint(0.60f, 0.65f) // PINKY_PIP
            this[20] = NormalizedPoint(0.60f, 0.71f) // PINKY_TIP (curled)
        }
        val ptr = assertNotNull(HandPointerMath.analyzeLandmarks(pointing, handednessScore = 0.92f))
        assertEquals(0.48f, ptr.tipXNorm, 0.01f)
        // Projected beyond fingertip (0.30 + 0.85 * (0.30 - 0.50) = 0.13)
        assertEquals(0.13f, ptr.tipYNorm, 0.01f)
        assertEquals(0.92f, ptr.confidence, 0.001f)

        // Closed fist (index curled)
        val fist = baseHand().apply {
            this[5] = NormalizedPoint(0.48f, 0.65f)
            this[6] = NormalizedPoint(0.48f, 0.58f)
            this[8] = NormalizedPoint(0.48f, 0.66f)
        }
        assertNull(HandPointerMath.analyzeLandmarks(fist))

        // Open palm (all fingers fully extended)
        val openPalm = baseHand().apply {
            this[5] = NormalizedPoint(0.46f, 0.65f); this[6] = NormalizedPoint(0.46f, 0.50f); this[8] = NormalizedPoint(0.46f, 0.30f)
            this[10] = NormalizedPoint(0.50f, 0.48f); this[12] = NormalizedPoint(0.50f, 0.25f)
            this[14] = NormalizedPoint(0.55f, 0.50f); this[16] = NormalizedPoint(0.55f, 0.28f)
            this[18] = NormalizedPoint(0.60f, 0.54f); this[20] = NormalizedPoint(0.60f, 0.35f)
        }
        assertNull(HandPointerMath.analyzeLandmarks(openPalm))
    }

    @Test
    fun `hand pointer target crop snaps to smallest box and parses pointing intents`() {
        val ptr = HandPointerResult(tipXNorm = 0.45f, tipYNorm = 0.35f, confidence = 0.9f, timestampMs = 1L)
        val door = DetectedItem("door", 0.8f, BoundingBoxNorm(0.10f, 0.10f, 0.90f, 0.90f))
        val sign = DetectedItem("wet floor sign", 0.7f, BoundingBoxNorm(0.38f, 0.28f, 0.52f, 0.42f))
        val snapped = HandPointerMath.toTargetCropBox(ptr, listOf(door, sign))
        assertEquals("wet floor sign", snapped.label)

        val emptyFallback = HandPointerMath.toTargetCropBox(HandPointerResult(0.05f, 0.95f, 0.8f, 2L))
        assertEquals("pointed area", emptyFallback.label)
        assertTrue(emptyFallback.box.left >= 0f && emptyFallback.box.bottom <= 1f)

        val en1 = IntentParser.parse("enlarge what I'm pointing at")
        assertEquals(AssistMode.ENLARGE, en1.mode)
        assertTrue(IntentParser.isPointingQuery(en1.targetObject))

        val en2 = IntentParser.parse("what am I pointing at")
        assertEquals(AssistMode.ENLARGE, en2.mode)
        assertTrue(IntentParser.isPointingQuery(en2.targetObject))

        val yue = IntentParser.parse("放大我指住嘅嘢")
        assertEquals(AssistMode.ENLARGE, yue.mode)
        assertTrue(IntentParser.isPointingQuery(yue.targetObject))
    }

    @Test
    fun `wake word matcher handles english, cantonese, case, punctuation, and non-match`() {
        val en = assertNotNull(WakeWordMatcher.match("  HEY GLASSES, read this sign  "))
        assertEquals("hey glasses", en.wakePhrase)
        assertEquals("read this sign", en.trailingCommand)
        assertEquals("HEY GLASSES, read this sign", en.rawTranscript)

        val longest = assertNotNull(WakeWordMatcher.match("Hey blind helper: what is in front?"))
        assertEquals("hey blind helper", longest.wakePhrase)
        assertEquals("what is in front?", longest.trailingCommand)

        val yue = assertNotNull(WakeWordMatcher.match("你好眼鏡，放大門牌"))
        assertEquals("你好眼鏡", yue.wakePhrase)
        assertEquals("放大門牌", yue.trailingCommand)

        val onlyWake = assertNotNull(WakeWordMatcher.match("ok glass!"))
        assertEquals("ok glass", onlyWake.wakePhrase)
        assertNull(onlyWake.trailingCommand)

        assertNull(WakeWordMatcher.match("   "))
        assertNull(WakeWordMatcher.match("what is the weather today"))

        val any = assertNotNull(
            WakeWordMatcher.matchAny(listOf("random noise", "喂眼鏡！前面有咩", "other"))
        )
        assertEquals("喂眼鏡", any.wakePhrase)
        assertEquals("前面有咩", any.trailingCommand)
        assertNull(WakeWordMatcher.matchAny(listOf("foo", "bar")))
    }

    @Test
    fun `intent parser handles retry and sensitivity adjustments`() {
        assertEquals(AssistMode.RETRY, IntentParser.parse("try again").mode)
        assertEquals(AssistMode.RETRY, IntentParser.parse("wrong answer, retake").mode)
        assertEquals(AssistMode.RETRY, IntentParser.parse("再試一次").mode)
        assertEquals(AssistMode.RETRY, IntentParser.parse("唔啱，再影").mode)

        val lower = IntentParser.parse("be less sensitive")
        assertEquals(AssistMode.SET_SENSITIVITY, lower.mode)
        assertEquals(0.7f, assertNotNull(lower.sensitivity), 0.001f)

        val lowerYue = IntentParser.parse("近啲先提")
        assertEquals(AssistMode.SET_SENSITIVITY, lowerYue.mode)
        assertEquals(0.7f, assertNotNull(lowerYue.sensitivity), 0.001f)

        val normal = IntentParser.parse("reset sensitivity")
        assertEquals(AssistMode.SET_SENSITIVITY, normal.mode)
        assertEquals(1.0f, assertNotNull(normal.sensitivity), 0.001f)

        val higher = IntentParser.parse("warn earlier")
        assertEquals(AssistMode.SET_SENSITIVITY, higher.mode)
        assertEquals(1.5f, assertNotNull(higher.sensitivity), 0.001f)

        val higherYue = IntentParser.parse("敏感啲")
        assertEquals(AssistMode.SET_SENSITIVITY, higherYue.mode)
        assertEquals(1.5f, assertNotNull(higherYue.sensitivity), 0.001f)
    }

    @Test
    fun `parseLowVisionFilter maps all five modes and falls back to normal`() {
        assertEquals(LowVisionFilter.NORMAL, parseLowVisionFilter("normal"))
        assertEquals(LowVisionFilter.NORMAL, parseLowVisionFilter("unknown_mode"))
        assertEquals(LowVisionFilter.NORMAL, parseLowVisionFilter(null))
        assertEquals(LowVisionFilter.SHARPEN, parseLowVisionFilter("sharpen"))
        assertEquals(LowVisionFilter.SHARPEN, parseLowVisionFilter("super_res"))
        assertEquals(LowVisionFilter.HIGH_CONTRAST, parseLowVisionFilter("high-contrast"))
        assertEquals(LowVisionFilter.HIGH_CONTRAST, parseLowVisionFilter("contrast"))
        assertEquals(LowVisionFilter.INVERT, parseLowVisionFilter("negative"))
        assertEquals(LowVisionFilter.YELLOW_ON_BLACK, parseLowVisionFilter("yellow_on_black"))
        assertEquals(LowVisionFilter.YELLOW_ON_BLACK, parseLowVisionFilter("YELLOW"))
    }

    @Test
    fun `image filter math sharpens edges and keeps uniform gray unchanged`() {
        val w = 5
        val h = 5
        val gray = 0xFF808080.toInt()
        val uniform = IntArray(w * h) { gray }
        val uniformOut = ImageFilterMath.applyUnsharpMask(uniform, w, h, amount = 0.85f)
        assertTrue(uniformOut.all { it == gray })

        // Bright center pixel surrounded by darker gray creates a sharp edge
        val edge = IntArray(w * h) { 0xFF606060.toInt() }
        val centerIdx = 2 * w + 2
        edge[centerIdx] = 0xFFA0A0A0.toInt()
        val edgeOut = ImageFilterMath.applyUnsharpMask(edge, w, h, amount = 0.85f)
        val centerR = (edgeOut[centerIdx] shr 16) and 0xFF
        val origCenterR = (edge[centerIdx] shr 16) and 0xFF
        val neighborR = (edgeOut[2 * w + 1] shr 16) and 0xFF
        val origNeighborR = (edge[2 * w + 1] shr 16) and 0xFF
        assertTrue(centerR > origCenterR)
        assertTrue(neighborR < origNeighborR)
        assertEquals(0xFF, (edgeOut[centerIdx] ushr 24) and 0xFF)
    }

    @Test
    fun `image filter math yellow on black maps dark to black and bright to yellow`() {
        val dark = 0xFF141414.toInt()
        val bright = 0xFFE6E6E6.toInt()
        val out = ImageFilterMath.applyYellowOnBlack(intArrayOf(dark, dark, bright, bright))
        assertEquals(0xFF000000.toInt(), out[0])
        assertEquals(0xFF000000.toInt(), out[1])

        val fg = out[2]
        val r = (fg shr 16) and 0xFF
        val g = (fg shr 8) and 0xFF
        val b = fg and 0xFF
        assertEquals(0xFF, (fg ushr 24) and 0xFF)
        assertTrue(r > 200 && g > 200 && b < 100)
    }

    @Test
    fun `spatial audio pcm generates balanced stereo earcons for all types`() {
        for (type in EarconType.entries) {
            val pcm = SpatialAudioPcm.generateEarcon(type)
            assertTrue(pcm.isNotEmpty(), "Earcon $type should not be empty")
            assertEquals(0, pcm.size % 2, "Earcon $type should have even stereo sample count")
            var leftEnergy = 0.0
            var rightEnergy = 0.0
            var i = 0
            while (i < pcm.size) {
                val l = pcm[i].toDouble()
                val r = pcm[i + 1].toDouble()
                leftEnergy += l * l
                rightEnergy += r * r
                i += 2
            }
            assertTrue(leftEnergy > 0.0 && rightEnergy > 0.0, "Earcon $type should have non-zero energy")
            assertEquals(1.0, leftEnergy / rightEnergy, 0.01)
        }
    }

    @Test
    fun `parseResponseVerbosity handles brief, detailed, normal, and unknown values`() {
        assertEquals(ResponseVerbosity.BRIEF, parseResponseVerbosity("brief"))
        assertEquals(ResponseVerbosity.BRIEF, parseResponseVerbosity("Short"))
        assertEquals(ResponseVerbosity.BRIEF, parseResponseVerbosity(" concise "))
        assertEquals(ResponseVerbosity.DETAILED, parseResponseVerbosity("detailed"))
        assertEquals(ResponseVerbosity.DETAILED, parseResponseVerbosity("full"))
        assertEquals(ResponseVerbosity.DETAILED, parseResponseVerbosity("VERBOSE"))
        assertEquals(ResponseVerbosity.NORMAL, parseResponseVerbosity("normal"))
        assertEquals(ResponseVerbosity.NORMAL, parseResponseVerbosity(null))
        assertEquals(ResponseVerbosity.NORMAL, parseResponseVerbosity("unknown"))
    }

    @Test
    fun `approach tracker detects fast closing object at 200ms and 30fps intervals`() {
        val tracker = ApproachTracker()
        fun personAt(distM: Float, id: Int = 1) = DetectedItem(
            label = "person",
            confidence = 0.9f,
            box = BoundingBoxNorm(0.40f, 0.25f, 0.60f, 0.85f),
            trackingId = id,
            estimatedDistanceM = distM,
        )

        // 200ms+ interval: 3.0m -> 2.0m in 400ms => 2.5 m/s, TTC = 0.8s (imminent)
        assertNull(tracker.update(listOf(personAt(3.0f)), nowMs = 1_000L))
        val risk200 = assertNotNull(tracker.update(listOf(personAt(2.0f)), nowMs = 1_400L))
        assertEquals("person", risk200.label)
        assertEquals(DirectionSector.FRONT, risk200.direction)
        assertEquals(2.5f, risk200.closingSpeedMps, 0.01f)
        assertEquals(0.8f, risk200.ttcSeconds, 0.01f)
        assertTrue(risk200.isImminent)

        // 30 FPS (~33ms) interval: baseline must hold until >= 200ms elapses
        tracker.clear()
        val steps = 7 // 7 * 33ms = 231ms
        var risk30fps: ApproachRisk? = null
        for (i in 0..steps) {
            val t = 2_000L + i * 33L
            val dist = 2.8f - i * 0.1f // 2.8m -> 2.1m over 231ms (~3.03 m/s, TTC ~0.69s)
            val res = tracker.update(listOf(personAt(dist, id = 2)), nowMs = t)
            if (i < 7) {
                assertNull(res)
            } else {
                risk30fps = res
            }
        }
        val imminent = assertNotNull(risk30fps)
        assertTrue(imminent.isImminent)
        assertTrue(imminent.closingSpeedMps > 2.0f)

        // Stationary object returns null
        tracker.clear()
        assertNull(tracker.update(listOf(personAt(2.5f, id = 3)), nowMs = 5_000L))
        assertNull(tracker.update(listOf(personAt(2.5f, id = 3)), nowMs = 5_400L))

        // Receding object returns null
        tracker.clear()
        assertNull(tracker.update(listOf(personAt(1.8f, id = 4)), nowMs = 6_000L))
        assertNull(tracker.update(listOf(personAt(2.8f, id = 4)), nowMs = 6_400L))
    }

    @Test
    fun `depth analyzer detects sharp drop-off ahead and rejects flat wall and hallway`() {
        val w = 30
        val h = 30
        val dropMap = FloatArray(w * h) { idx ->
            val y = idx / w
            if (y >= 23) 900f else 250f
        }
        val dropEst = DepthAnalyzer.analyzeInverseDepth(dropMap, w, h, latencyMs = 35L)
        assertFalse(dropEst.isFlatCloseSurface)
        assertNull(dropEst.blockingZone)
        assertTrue(dropEst.hasDropOffAhead)
        assertTrue(dropEst.dropOffConfidence > 0.5f)
        val alert = assertNotNull(DepthAnalyzer.toSpatialAlert(dropEst))
        assertEquals("drop_off", alert.label)
        assertEquals(HorizontalZone.CENTER, alert.zone)
        assertEquals(DirectionSector.FRONT, alert.direction)
        assertEquals(12, alert.clockHour)
        assertEquals(DistanceLevel.CLOSE, alert.distanceLevel)
        assertTrue(alert.isUrgent)

        val flatWall = DepthAnalyzer.analyzeInverseDepth(FloatArray(w * h) { 1150f }, w, h, latencyMs = 30L)
        assertTrue(flatWall.isFlatCloseSurface)
        assertFalse(flatWall.hasDropOffAhead)
        assertEquals(0f, flatWall.dropOffConfidence)

        val hallway = DepthAnalyzer.analyzeInverseDepth(
            FloatArray(w * h) { idx -> 260f + ((idx / w) * 11f) },
            w,
            h,
            latencyMs = 30L,
        )
        assertFalse(hallway.hasDropOffAhead)
        assertEquals(0f, hallway.dropOffConfidence)
    }

    @Test
    fun `stillness detector marks steady gravity stationary after delay and resets on spike`() {
        val detector = StillnessDetector()
        assertFalse(detector.isStationary(0L))

        // First sample initializes baseline and marks motion timestamp
        assertFalse(detector.onAcceleration(0f, 0f, 9.81f, nowMs = 1_000L))
        assertFalse(detector.onAcceleration(0f, 0f, 9.81f, nowMs = 5_999L))
        assertFalse(detector.isStationary(5_999L))

        // Reaches stillness delay at 1_000 + 5_000 = 6_000ms
        assertTrue(detector.onAcceleration(0f, 0f, 9.81f, nowMs = 6_000L))
        assertTrue(detector.isStationary(6_500L))

        // Movement spike resets immediately (mag=10.594, delta~0.706 >= 0.45f)
        assertFalse(detector.onAcceleration(0f, 4.0f, 9.81f, nowMs = 7_000L))
        assertFalse(detector.isStationary(7_000L))
        assertFalse(detector.isStationary(11_999L))
        assertTrue(detector.isStationary(12_000L))

        detector.reset()
        assertFalse(detector.isStationary(20_000L))
    }

    @Test
    fun `object finder math computes guidance, pan, distance, cantonese aliases, and beep cadence`() {
        assertEquals(FinderGuidance.TURN_LEFT, ObjectFinderMath.toGuidance(0.10f))
        assertEquals(FinderGuidance.SLIGHT_LEFT, ObjectFinderMath.toGuidance(0.30f))
        assertEquals(FinderGuidance.CENTERED, ObjectFinderMath.toGuidance(0.50f))
        assertEquals(FinderGuidance.SLIGHT_RIGHT, ObjectFinderMath.toGuidance(0.70f))
        assertEquals(FinderGuidance.TURN_RIGHT, ObjectFinderMath.toGuidance(0.90f))

        assertEquals(450L, ObjectFinderMath.beepIntervalMs(FinderGuidance.CENTERED))
        assertEquals(750L, ObjectFinderMath.beepIntervalMs(FinderGuidance.SLIGHT_LEFT))
        assertEquals(750L, ObjectFinderMath.beepIntervalMs(FinderGuidance.SLIGHT_RIGHT))
        assertEquals(1_100L, ObjectFinderMath.beepIntervalMs(FinderGuidance.TURN_LEFT))
        assertEquals(1_100L, ObjectFinderMath.beepIntervalMs(FinderGuidance.TURN_RIGHT))
        assertTrue(
            ObjectFinderMath.beepIntervalMs(FinderGuidance.CENTERED) <
                ObjectFinderMath.beepIntervalMs(FinderGuidance.SLIGHT_LEFT) &&
                ObjectFinderMath.beepIntervalMs(FinderGuidance.SLIGHT_LEFT) <
                ObjectFinderMath.beepIntervalMs(FinderGuidance.TURN_LEFT),
        )

        val items = listOf(
            DetectedItem("bottle", 0.88f, BoundingBoxNorm(0.05f, 0.30f, 0.15f, 0.70f)),
            DetectedItem("toilet", 0.84f, BoundingBoxNorm(0.42f, 0.25f, 0.58f, 0.75f)),
            DetectedItem("closed door", 0.79f, BoundingBoxNorm(0.82f, 0.15f, 0.96f, 0.85f)),
        )

        val leftMatch = assertNotNull(ObjectFinderMath.locateBest(items, "water bottle"))
        assertEquals("bottle", leftMatch.label)
        assertEquals(FinderGuidance.TURN_LEFT, leftMatch.guidance)
        assertTrue(leftMatch.pan < -0.5f)
        assertNotNull(leftMatch.estimatedDistanceM)

        val centerMatch = assertNotNull(ObjectFinderMath.locateBest(items, "搵廁所"))
        assertEquals("toilet", centerMatch.label)
        assertEquals(FinderGuidance.CENTERED, centerMatch.guidance)
        assertEquals(0f, centerMatch.pan, 0.02f)

        val rightMatch = assertNotNull(ObjectFinderMath.locateBest(items, "出口"))
        assertEquals("closed door", rightMatch.label)
        assertEquals(FinderGuidance.TURN_RIGHT, rightMatch.guidance)
        assertTrue(rightMatch.pan > 0.5f)

        assertNull(ObjectFinderMath.locateBest(items, "elephant"))
    }

    @Test
    fun `intent parser handles find object, crosswalk, currency, expiry, and keeps generic price as qa`() {
        val findEn = IntentParser.parse("find my water bottle")
        assertEquals(AssistMode.FIND_OBJECT, findEn.mode)
        assertEquals("water bottle", findEn.targetObject)

        val findYue = IntentParser.parse("幫我搵出口")
        assertEquals(AssistMode.FIND_OBJECT, findYue.mode)
        assertEquals("出口", findYue.targetObject)

        val findBare = IntentParser.parse("find")
        assertEquals(AssistMode.FIND_OBJECT, findBare.mode)
        assertNull(findBare.targetObject)

        val findStripped = IntentParser.parse("where is the chair?")
        assertEquals(AssistMode.FIND_OBJECT, findStripped.mode)
        assertEquals("chair", findStripped.targetObject)

        val findClassifier = IntentParser.parse("邊度有支水樽？")
        assertEquals(AssistMode.FIND_OBJECT, findClassifier.mode)
        assertEquals("水樽", findClassifier.targetObject)

        assertEquals(AssistMode.CHECK_CROSSWALK, IntentParser.parse("check traffic light").mode)
        assertEquals(AssistMode.CHECK_CROSSWALK, IntentParser.parse("睇紅綠燈").mode)

        assertEquals(AssistMode.CHECK_CURRENCY, IntentParser.parse("what banknote is this").mode)
        assertEquals(AssistMode.CHECK_CURRENCY, IntentParser.parse("八達通餘額").mode)
        assertEquals(AssistMode.CHECK_CURRENCY, IntentParser.parse("check price tag").mode)

        assertEquals(AssistMode.CHECK_EXPIRY, IntentParser.parse("check expiry date").mode)
        assertEquals(AssistMode.CHECK_EXPIRY, IntentParser.parse("睇到期日").mode)

        assertEquals(AssistMode.ASK_QA, IntentParser.parse("what is the price of set A?").mode)
    }

    @Test
    fun `intent parser handles repeat last, follow up, help, quiet mode, and identify item`() {
        // REPEAT_LAST
        assertEquals(AssistMode.REPEAT_LAST, IntentParser.parse("repeat last").mode)
        assertEquals(AssistMode.REPEAT_LAST, IntentParser.parse("repeat answer").mode)
        assertEquals(AssistMode.REPEAT_LAST, IntentParser.parse("say that again").mode)
        assertEquals(AssistMode.REPEAT_LAST, IntentParser.parse("what did you say").mode)
        assertEquals(AssistMode.REPEAT_LAST, IntentParser.parse("repeat").mode)
        assertEquals(AssistMode.REPEAT_LAST, IntentParser.parse("Repeat please.").mode)
        assertEquals(AssistMode.REPEAT_LAST, IntentParser.parse("講多次").mode)
        assertEquals(AssistMode.REPEAT_LAST, IntentParser.parse("再講一次").mode)
        assertEquals(AssistMode.REPEAT_LAST, IntentParser.parse("重讀").mode)
        assertEquals(AssistMode.REPEAT_LAST, IntentParser.parse("repeat that").mode)
        // Existing RETRY behavior preserved
        assertEquals(AssistMode.RETRY, IntentParser.parse("try again").mode)
        assertEquals(AssistMode.RETRY, IntentParser.parse("wrong answer, retake").mode)

        // FOLLOW_UP
        val fuEn = IntentParser.parse("follow up: is it spicy?")
        assertEquals(AssistMode.FOLLOW_UP, fuEn.mode)
        assertEquals("is it spicy?", fuEn.targetObject)

        val fuHyphen = IntentParser.parse("follow-up what is the calorie count")
        assertEquals(AssistMode.FOLLOW_UP, fuHyphen.mode)
        assertEquals("what is the calorie count", fuHyphen.targetObject)

        val fuAsk = IntentParser.parse("ask follow up")
        assertEquals(AssistMode.FOLLOW_UP, fuAsk.mode)
        assertNull(fuAsk.targetObject)

        val fuMore = IntentParser.parse("more about that")
        assertEquals(AssistMode.FOLLOW_UP, fuMore.mode)
        assertNull(fuMore.targetObject)

        val fuYue = IntentParser.parse("繼續問，有幾多卡路里？")
        assertEquals(AssistMode.FOLLOW_UP, fuYue.mode)
        assertEquals("有幾多卡路里？", fuYue.targetObject)

        assertEquals(AssistMode.FOLLOW_UP, IntentParser.parse("追問").mode)
        assertEquals(AssistMode.FOLLOW_UP, IntentParser.parse("再問").mode)

        // HELP
        assertEquals(AssistMode.HELP, IntentParser.parse("help").mode)
        assertEquals(AssistMode.HELP, IntentParser.parse("what can you do?").mode)
        assertEquals(AssistMode.HELP, IntentParser.parse("what can i say").mode)
        assertEquals(AssistMode.HELP, IntentParser.parse("voice commands").mode)
        assertEquals(AssistMode.HELP, IntentParser.parse("有咩功能").mode)
        assertEquals(AssistMode.HELP, IntentParser.parse("點用").mode)
        assertEquals(AssistMode.HELP, IntentParser.parse("功能清單").mode)
        // "help me find ..." still routes to FIND_OBJECT
        assertEquals(AssistMode.FIND_OBJECT, IntentParser.parse("help me find keys").mode)

        // SET_QUIET_MODE
        for (phrase in listOf("quiet mode", "silent mode", "haptic only", "mute obstacle", "靜音模式", "震動模式")) {
            val parsed = IntentParser.parse(phrase)
            assertEquals(AssistMode.SET_QUIET_MODE, parsed.mode, "Expected SET_QUIET_MODE for '$phrase'")
            assertEquals(true, parsed.quietMode, "Expected quietMode=true for '$phrase'")
        }
        for (phrase in listOf("voice alerts", "unmute obstacle", "normal audio", "loud mode", "開返語音", "取消靜音")) {
            val parsed = IntentParser.parse(phrase)
            assertEquals(AssistMode.SET_QUIET_MODE, parsed.mode, "Expected SET_QUIET_MODE for '$phrase'")
            assertEquals(false, parsed.quietMode, "Expected quietMode=false for '$phrase'")
        }

        // IDENTIFY_ITEM
        for (phrase in listOf("what color is this", "what colour is my shirt", "what am i holding", "identify this", "identify item", "咩色", "咩顏色", "我揸住咩", "呢個係咩")) {
            assertEquals(AssistMode.IDENTIFY_ITEM, IntentParser.parse(phrase).mode, "Expected IDENTIFY_ITEM for '$phrase'")
        }
        // Pointing check stays ENLARGE (checked before IDENTIFY_ITEM)
        assertEquals(AssistMode.ENLARGE, IntentParser.parse("what am i pointing at").mode)
        // Default QA preserved
        assertEquals(AssistMode.ASK_QA, IntentParser.parse("what is the price of set A?").mode)
        assertNull(IntentParser.parse("what is the price of set A?").quietMode)
    }

    @Test
    fun `conversation context handles defensive copies, image switch, turn cap, ttl, and clear`() {
        val ctx = ConversationContext(maxTurns = 3, ttlMs = 60_000L)
        assertFalse(ctx.hasActiveSession(0L))
        assertNull(ctx.activeImageBytes(0L))
        assertTrue(ctx.activeHistory(0L).isEmpty())

        val img1 = byteArrayOf(1, 2, 3, 4)
        ctx.record(img1, "q1", "a1", nowMs = 1_000L)
        // Mutating caller array must not affect stored bytes
        img1[0] = 99
        assertTrue(ctx.hasActiveSession(1_000L))
        assertEquals(1, assertNotNull(ctx.activeImageBytes(1_000L))[0].toInt())
        assertEquals(listOf("q1" to "a1"), ctx.activeHistory(1_000L))

        val img1Same = byteArrayOf(1, 2, 3, 4)
        ctx.record(img1Same, "q2", "a2", nowMs = 20_000L)
        ctx.record(img1Same, "q3", "a3", nowMs = 40_000L)
        ctx.record(img1Same, "q4", "a4", nowMs = 50_000L)
        // Capped at maxTurns = 3 (q1 evicted)
        assertEquals(listOf("q2" to "a2", "q3" to "a3", "q4" to "a4"), ctx.activeHistory(50_000L))

        // At t = 85_000: q2 (age 65_000 > 60_000) expires; q3 and q4 remain
        assertTrue(ctx.hasActiveSession(85_000L))
        assertEquals(listOf("q3" to "a3", "q4" to "a4"), ctx.activeHistory(85_000L))
        assertNotNull(ctx.activeImageBytes(85_000L))

        // Recording a different image resets turns
        val img2 = byteArrayOf(5, 6, 7, 8)
        ctx.record(img2, "newQ", "newA", nowMs = 90_000L)
        assertEquals(listOf("newQ" to "newA"), ctx.activeHistory(90_000L))
        assertEquals(5, assertNotNull(ctx.activeImageBytes(90_000L))[0].toInt())

        // Exactly at TTL boundary (age == 60_000) still active; past TTL (60_001) expires completely
        assertTrue(ctx.hasActiveSession(150_000L))
        assertFalse(ctx.hasActiveSession(150_001L))
        assertNull(ctx.activeImageBytes(150_001L))
        assertTrue(ctx.activeHistory(150_001L).isEmpty())

        // Manual clear
        ctx.record(img2, "q", "a", nowMs = 200_000L)
        assertTrue(ctx.hasActiveSession(200_000L))
        ctx.clear()
        assertFalse(ctx.hasActiveSession(200_000L))
        assertNull(ctx.activeImageBytes(200_000L))
        assertTrue(ctx.activeHistory(200_000L).isEmpty())
    }

    @Test
    fun `document framing math classifies all directions and blur`() {
        val noText = DocumentFramingMath.assess(emptyList())
        assertEquals(FramingDirection.NO_TEXT, noText.direction)
        assertFalse(noText.isReady)
        assertEquals(0, noText.textBoxCount)
        assertNull(noText.unionBox)

        // Too wide (>= 0.94)
        assertEquals(
            FramingDirection.MOVE_BACK,
            DocumentFramingMath.assess(listOf(BoundingBoxNorm(0.03f, 0.25f, 0.97f, 0.75f))).direction,
        )
        // Too tall (>= 0.94)
        assertEquals(
            FramingDirection.MOVE_BACK,
            DocumentFramingMath.assess(listOf(BoundingBoxNorm(0.25f, 0.03f, 0.75f, 0.97f))).direction,
        )
        // Touching edge while spanning wide
        assertEquals(
            FramingDirection.MOVE_BACK,
            DocumentFramingMath.assess(listOf(BoundingBoxNorm(0.01f, 0.30f, 0.75f, 0.70f))).direction,
        )
        // Too small (max(w, h) < 0.25)
        assertEquals(
            FramingDirection.MOVE_CLOSER,
            DocumentFramingMath.assess(listOf(BoundingBoxNorm(0.42f, 0.42f, 0.58f, 0.58f))).direction,
        )
        // Off-center left (narrow box near edge should MOVE_LEFT, not MOVE_BACK)
        assertEquals(
            FramingDirection.MOVE_LEFT,
            DocumentFramingMath.assess(listOf(BoundingBoxNorm(0.01f, 0.30f, 0.29f, 0.70f))).direction,
        )
        // Off-center right
        assertEquals(
            FramingDirection.MOVE_RIGHT,
            DocumentFramingMath.assess(listOf(BoundingBoxNorm(0.70f, 0.30f, 0.95f, 0.70f))).direction,
        )
        // Off-center up
        assertEquals(
            FramingDirection.MOVE_UP,
            DocumentFramingMath.assess(listOf(BoundingBoxNorm(0.30f, 0.05f, 0.70f, 0.35f))).direction,
        )
        // Off-center down
        assertEquals(
            FramingDirection.MOVE_DOWN,
            DocumentFramingMath.assess(listOf(BoundingBoxNorm(0.30f, 0.65f, 0.70f, 0.95f))).direction,
        )
        // Centered but blurry
        val blurry = DocumentFramingMath.assess(
            listOf(BoundingBoxNorm(0.20f, 0.25f, 0.80f, 0.75f)),
            sharpnessScore = 3f,
        )
        assertEquals(FramingDirection.HOLD_STEADY, blurry.direction)
        assertFalse(blurry.isReady)

        // Centered, crisp, multiple boxes -> union box computed and READY
        val ready = DocumentFramingMath.assess(
            listOf(
                BoundingBoxNorm(0.22f, 0.25f, 0.55f, 0.45f),
                BoundingBoxNorm(0.30f, 0.50f, 0.78f, 0.75f),
            ),
            sharpnessScore = 40f,
        )
        assertEquals(FramingDirection.READY, ready.direction)
        assertTrue(ready.isReady)
        assertEquals(2, ready.textBoxCount)
        assertEquals(BoundingBoxNorm(0.22f, 0.25f, 0.78f, 0.75f), ready.unionBox)
    }

    @Test
    fun `color identifier math maps 12 colors, ignores border and transparency, and guards inputs`() {
        assertNull(ColorIdentifierMath.identifyFromArgbPixels(IntArray(0), 0, 0))
        assertNull(ColorIdentifierMath.identifyFromArgbPixels(IntArray(4), 3, 3))
        assertNull(ColorIdentifierMath.identifyFromArgbPixels(IntArray(100) { 0x00FF0000 }, 10, 10))

        fun solidImage(argb: Int, w: Int = 10, h: Int = 10): IntArray = IntArray(w * h) { argb }

        val cases = listOf(
            Triple(0xFF000000.toInt(), "black", "黑色"),
            Triple(0xFFFFFFFF.toInt(), "white", "白色"),
            Triple(0xFF808080.toInt(), "gray", "灰色"),
            Triple(0xFFFF0000.toInt(), "red", "紅色"),
            Triple(0xFFFFA500.toInt(), "orange", "橙色"),
            Triple(0xFFFFFF00.toInt(), "yellow", "黃色"),
            Triple(0xFF00C800.toInt(), "green", "綠色"),
            Triple(0xFF00FFFF.toInt(), "cyan", "淺藍色"),
            Triple(0xFF0000FF.toInt(), "blue", "藍色"),
            Triple(0xFF800080.toInt(), "purple", "紫色"),
            Triple(0xFFFFC0CB.toInt(), "pink", "粉紅色"),
            Triple(0xFF8B4513.toInt(), "brown", "啡色"),
        )
        for ((argb, en, yue) in cases) {
            val res = assertNotNull(ColorIdentifierMath.identifyFromArgbPixels(solidImage(argb), 10, 10), "Null for $en")
            assertEquals(en, res.englishName, "Expected $en for 0x${argb.toUInt().toString(16)}")
            assertEquals(yue, res.cantoneseName, "Expected $yue for 0x${argb.toUInt().toString(16)}")
            assertTrue(res.hexApprox.startsWith("#") && res.hexApprox.length == 7)
        }

        val black = assertNotNull(ColorIdentifierMath.identifyFromArgbPixels(solidImage(0xFF000000.toInt()), 10, 10))
        assertTrue(black.isDark)
        assertFalse(black.isLight)
        assertEquals("#000000", black.hexApprox)

        val white = assertNotNull(ColorIdentifierMath.identifyFromArgbPixels(solidImage(0xFFFFFFFF.toInt()), 10, 10))
        assertFalse(white.isDark)
        assertTrue(white.isLight)
        assertEquals("#FFFFFF", white.hexApprox)

        // Outer border is red, center 36%x36% is blue (with some transparent center pixels ignored)
        val w = 10
        val h = 10
        val mixed = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            when {
                x in 3..6 && y in 3..6 && (x + y) % 2 == 0 -> 0x0000FF00 // transparent green
                x in 3..6 && y in 3..6 -> 0xFF0000FF.toInt() // blue
                else -> 0xFFFF0000.toInt() // red border
            }
        }
        val mixedRes = assertNotNull(ColorIdentifierMath.identifyFromArgbPixels(mixed, w, h))
        assertEquals("blue", mixedRes.englishName)
        assertEquals("#0000FF", mixedRes.hexApprox)
    }

    @Test
    fun `intent parser handles quiet mode negations without enabling quiet mode`() {
        for (phrase in listOf(
            "turn off quiet mode",
            "disable silent mode",
            "exit quiet mode",
            "stop haptic only",
            "關閉靜音模式",
            "熄靜音模式",
            "唔要震動模式",
            "停震動模式",
        )) {
            val parsed = IntentParser.parse(phrase)
            assertEquals(AssistMode.SET_QUIET_MODE, parsed.mode, "Expected SET_QUIET_MODE for '$phrase'")
            assertEquals(false, parsed.quietMode, "Expected quietMode=false for '$phrase'")
        }
        val quietObstacle = IntentParser.parse("quiet obstacle mode")
        assertEquals(AssistMode.SET_QUIET_MODE, quietObstacle.mode)
        assertEquals(true, quietObstacle.quietMode)
    }

    @Test
    fun `intent parser avoids shadowing across domain, follow up, sensitivity, and help queries`() {
        assertEquals(AssistMode.REPEAT_LAST, IntentParser.parse("repeat that").mode)
        assertEquals(AssistMode.CHECK_EXPIRY, IntentParser.parse("read this medicine label").mode)
        assertEquals(AssistMode.CHECK_EXPIRY, IntentParser.parse("讀出到期日").mode)
        assertEquals(AssistMode.CHECK_EXPIRY, IntentParser.parse("描述藥樽").mode)
        assertEquals(AssistMode.CHECK_CURRENCY, IntentParser.parse("read this price tag").mode)
        assertEquals(AssistMode.CHECK_CURRENCY, IntentParser.parse("讀出銀紙").mode)
        assertEquals(AssistMode.CHECK_CURRENCY, IntentParser.parse("呢個係咩價錢").mode)
        assertEquals(AssistMode.CHECK_CROSSWALK, IntentParser.parse("describe the traffic light").mode)
        assertEquals(AssistMode.CHECK_CROSSWALK, IntentParser.parse("what color is this traffic light?").mode)

        val followUpColor = IntentParser.parse("follow up: what color is it?")
        assertEquals(AssistMode.FOLLOW_UP, followUpColor.mode)
        assertEquals("what color is it?", followUpColor.targetObject)

        val followUpDoor = IntentParser.parse("follow up: where is the door?")
        assertEquals(AssistMode.FOLLOW_UP, followUpDoor.mode)
        assertEquals("where is the door?", followUpDoor.targetObject)

        val followUpYue = IntentParser.parse("追問有冇過期？")
        assertEquals(AssistMode.FOLLOW_UP, followUpYue.mode)
        assertEquals("有冇過期？", followUpYue.targetObject)

        val followUpYueFind = IntentParser.parse("追問你搵到咩")
        assertEquals(AssistMode.FOLLOW_UP, followUpYueFind.mode)
        assertEquals("你搵到咩", followUpYueFind.targetObject)

        val tooSensitive = IntentParser.parse("too sensitive")
        assertEquals(AssistMode.SET_SENSITIVITY, tooSensitive.mode)
        assertEquals(0.7f, assertNotNull(tooSensitive.sensitivity), 0.001f)

        val helpCross = IntentParser.parse("can you help me cross?")
        assertEquals(AssistMode.ASK_QA, helpCross.mode)

        // Single-char 搵 inside unrelated Cantonese sentence must not falsely trigger FIND_OBJECT
        assertEquals(AssistMode.ASK_QA, IntentParser.parse("你搵到咩").mode)
    }

    @Test
    fun `object locator parser avoids substring false match between cart and car`() {
        val carOnly = listOf(DetectedItem("car", 0.9f, BoundingBoxNorm(0.20f, 0.30f, 0.60f, 0.80f)))
        assertNull(ObjectLocatorParser.matchLocalItem(carOnly, "cart"))

        val cartOnly = listOf(DetectedItem("cart", 0.9f, BoundingBoxNorm(0.20f, 0.30f, 0.60f, 0.80f)))
        assertNull(ObjectLocatorParser.matchLocalItem(cartOnly, "car"))

        val both = listOf(
            DetectedItem("car", 0.95f, BoundingBoxNorm(0.10f, 0.20f, 0.40f, 0.70f)),
            DetectedItem("cart", 0.70f, BoundingBoxNorm(0.50f, 0.30f, 0.80f, 0.80f)),
        )
        assertEquals("cart", assertNotNull(ObjectLocatorParser.matchLocalItem(both, "cart")).label)
        assertEquals("car", assertNotNull(ObjectLocatorParser.matchLocalItem(both, "car")).label)
    }

    @Test
    fun `yolo decoder merges closed door into door without fridge bias`() {
        val labels = listOf("person", "door", "closed door", "glass door", "refrigerator")
        val dim1 = 4 + labels.size
        val dim2 = 2
        val out = FloatArray(dim1 * dim2)

        // Box 0: closed door = 0.50f, door = 0.30f -> single detection labeled "door" at 0.50f
        out[0 * dim2 + 0] = 320f; out[1 * dim2 + 0] = 320f; out[2 * dim2 + 0] = 220f; out[3 * dim2 + 0] = 420f
        out[(4 + 1) * dim2 + 0] = 0.30f // door
        out[(4 + 2) * dim2 + 0] = 0.50f // closed door

        // Box 1: refrigerator = 0.65f, closed door = 0.35f -> no hard-coded bias, stays refrigerator
        out[0 * dim2 + 1] = 100f; out[1 * dim2 + 1] = 320f; out[2 * dim2 + 1] = 160f; out[3 * dim2 + 1] = 380f
        out[(4 + 2) * dim2 + 1] = 0.35f // closed door
        out[(4 + 4) * dim2 + 1] = 0.65f // refrigerator

        val items = YoloPostProcessor.decodeYolov8(
            output = out,
            dim1 = dim1,
            dim2 = dim2,
            inputWidth = 640,
            inputHeight = 640,
            origWidth = 640,
            origHeight = 640,
            padX = 0f,
            padY = 0f,
            scale = 1.0f,
            confidenceThreshold = 0.35f,
            labels = labels,
        )
        assertEquals(2, items.size)
        assertEquals("refrigerator", items[0].label)
        assertEquals(0.65f, items[0].confidence, 0.001f)
        assertEquals("door", items[1].label)
        assertEquals(0.50f, items[1].confidence, 0.001f)
    }

    @Test
    fun `approach tracker ignores far side passersby and enforces min speed`() {
        val tracker = ApproachTracker()
        fun personAt(left: Float, right: Float, distM: Float, id: Int) = DetectedItem(
            label = "person",
            confidence = 0.9f,
            box = BoundingBoxNorm(left, 0.25f, right, 0.85f),
            trackingId = id,
            estimatedDistanceM = distM,
        )

        // Far LEFT passerby approaching fast -> ignored
        assertNull(tracker.update(listOf(personAt(0.02f, 0.14f, 3.0f, id = 10)), nowMs = 1_000L))
        assertNull(tracker.update(listOf(personAt(0.02f, 0.14f, 1.5f, id = 10)), nowMs = 1_400L))

        // Far RIGHT passerby approaching fast -> ignored
        assertNull(tracker.update(listOf(personAt(0.86f, 0.98f, 3.0f, id = 11)), nowMs = 2_000L))
        assertNull(tracker.update(listOf(personAt(0.86f, 0.98f, 1.5f, id = 11)), nowMs = 2_400L))

        // FRONT person closing below new 0.95 m/s threshold (0.85 m/s) -> ignored
        assertNull(tracker.update(listOf(personAt(0.40f, 0.60f, 3.0f, id = 12)), nowMs = 3_000L))
        assertNull(tracker.update(listOf(personAt(0.40f, 0.60f, 2.66f, id = 12)), nowMs = 3_400L))

        // FRONT person closing fast (2.5 m/s) -> detected
        assertNull(tracker.update(listOf(personAt(0.40f, 0.60f, 3.0f, id = 13)), nowMs = 4_000L))
        val risk = assertNotNull(tracker.update(listOf(personAt(0.40f, 0.60f, 2.0f, id = 13)), nowMs = 4_400L))
        assertEquals(DirectionSector.FRONT, risk.direction)
        assertTrue(risk.isImminent)
    }

    @Test
    fun `obstacle policy filters non-blocking and small side items and keeps real blockers`() {
        assertEquals(ObstacleCategory.HAZARD, ObstaclePolicy.classifyLabel("person"))
        assertEquals(ObstacleCategory.HAZARD, ObstaclePolicy.classifyLabel("Wet Floor Sign"))
        assertEquals(ObstacleCategory.BLOCKING, ObstaclePolicy.classifyLabel("table"))
        assertEquals(ObstacleCategory.BLOCKING, ObstaclePolicy.classifyLabel("wall_or_door"))
        assertEquals(ObstacleCategory.NON_BLOCKING, ObstaclePolicy.classifyLabel("tv"))
        assertEquals(ObstacleCategory.NON_BLOCKING, ObstaclePolicy.classifyLabel("laptop"))

        // Non-blocking items that do not dominate the center path are filtered out
        val tv = DetectedItem("tv", 0.90f, BoundingBoxNorm(0.30f, 0.20f, 0.70f, 0.65f))
        assertNull(ObstaclePolicy.evaluateForObstacleAlert(tv))
        val laptop = DetectedItem("laptop", 0.92f, BoundingBoxNorm(0.35f, 0.45f, 0.65f, 0.70f))
        assertNull(ObstaclePolicy.evaluateForObstacleAlert(laptop))

        // Small side chair is ignored
        val smallSideChair = DetectedItem("chair", 0.85f, BoundingBoxNorm(0.02f, 0.45f, 0.25f, 0.80f))
        assertNull(ObstaclePolicy.evaluateForObstacleAlert(smallSideChair))

        // High ceiling/wall object is ignored
        val highWall = DetectedItem("wall", 0.90f, BoundingBoxNorm(0.20f, 0.05f, 0.80f, 0.35f))
        assertNull(ObstaclePolicy.evaluateForObstacleAlert(highWall))

        // Large center-blocking table, wall, and person are kept with exact spoken labels
        val table = DetectedItem("table", 0.75f, BoundingBoxNorm(0.20f, 0.40f, 0.80f, 0.85f))
        val tableRes = assertNotNull(ObstaclePolicy.evaluateForObstacleAlert(table))
        assertEquals(ObstacleCategory.BLOCKING, tableRes.category)
        assertEquals("table", tableRes.spokenLabel)
        assertEquals("table", tableRes.item.label)
        assertFalse(tableRes.isUncertain)

        val wall = DetectedItem("wall", 0.65f, BoundingBoxNorm(0.15f, 0.15f, 0.85f, 0.85f))
        val wallRes = assertNotNull(ObstaclePolicy.evaluateForObstacleAlert(wall))
        assertEquals(ObstacleCategory.BLOCKING, wallRes.category)
        assertEquals("wall", wallRes.spokenLabel)
        assertFalse(wallRes.isUncertain)

        val person = DetectedItem("person", 0.50f, BoundingBoxNorm(0.35f, 0.25f, 0.65f, 0.75f))
        val personRes = assertNotNull(ObstaclePolicy.evaluateForObstacleAlert(person))
        assertEquals(ObstacleCategory.HAZARD, personRes.category)
        assertEquals("person", personRes.spokenLabel)
        assertFalse(personRes.isUncertain)
    }

    @Test
    fun `obstacle policy downgrades uncertain labels and huge non-blocking blockers to obstacle`() {
        // Chair at 0.38 confidence is below 0.52 non-core threshold -> kept as uncertain "obstacle"
        val uncertainChair = DetectedItem("chair", 0.38f, BoundingBoxNorm(0.25f, 0.20f, 0.75f, 0.80f))
        val chairRes = assertNotNull(ObstaclePolicy.evaluateForObstacleAlert(uncertainChair))
        assertEquals(ObstacleCategory.BLOCKING, chairRes.category)
        assertEquals("obstacle", chairRes.spokenLabel)
        assertEquals("obstacle", chairRes.item.label)
        assertTrue(chairRes.isUncertain)

        // close_surface and object always downgrade to "obstacle"
        val closeSurface = DetectedItem("close_surface", 0.90f, BoundingBoxNorm(0.20f, 0.20f, 0.80f, 0.80f))
        val surfaceRes = assertNotNull(ObstaclePolicy.evaluateForObstacleAlert(closeSurface))
        assertEquals("obstacle", surfaceRes.spokenLabel)
        assertEquals("obstacle", surfaceRes.item.label)
        assertTrue(surfaceRes.isUncertain)

        // Huge center-blocking refrigerator / tv pass the emergency gate as uncertain "obstacle"
        val hugeFridge = DetectedItem("refrigerator", 0.88f, BoundingBoxNorm(0.20f, 0.15f, 0.80f, 0.90f))
        val fridgeRes = assertNotNull(ObstaclePolicy.evaluateForObstacleAlert(hugeFridge))
        assertEquals(ObstacleCategory.NON_BLOCKING, fridgeRes.category)
        assertEquals("obstacle", fridgeRes.spokenLabel)
        assertEquals("obstacle", fridgeRes.item.label)
        assertTrue(fridgeRes.isUncertain)

        val hugeTv = DetectedItem("tv", 0.92f, BoundingBoxNorm(0.25f, 0.20f, 0.75f, 0.90f))
        val tvRes = assertNotNull(ObstaclePolicy.evaluateForObstacleAlert(hugeTv))
        assertEquals(ObstacleCategory.NON_BLOCKING, tvRes.category)
        assertEquals("obstacle", tvRes.spokenLabel)
        assertTrue(tvRes.isUncertain)
    }

    @Test
    fun `obstacle policy parses cloud json fenced json and plain text responses`() {
        val safeJson = ObstaclePolicy.parseCloudObstacleResponse("""{"safe":true}""")
        assertTrue(safeJson.isSafe)

        val json1000 = ObstaclePolicy.parseCloudObstacleResponse(
            """{"safe":false,"msg":"正前有門","dir":"front","box":[200,300,850,700]}""",
        )
        assertFalse(json1000.isSafe)
        assertEquals("正前有門", json1000.message)
        assertEquals(DirectionSector.FRONT, json1000.direction)
        assertFalse(json1000.isDropOff)
        assertEquals(0.30f, json1000.box.left, 0.001f)
        assertEquals(0.20f, json1000.box.top, 0.001f)
        assertEquals(0.70f, json1000.box.right, 0.001f)
        assertEquals(0.85f, json1000.box.bottom, 0.001f)

        val fenced01 = ObstaclePolicy.parseCloudObstacleResponse(
            """
            ```json
            {"safe":false,"msg":"右前有落樓梯","dir":"front_right","box":[0.5,0.6,0.9,0.95]}
            ```
            """.trimIndent(),
        )
        assertFalse(fenced01.isSafe)
        assertEquals("右前有落樓梯", fenced01.message)
        assertEquals(DirectionSector.FRONT_RIGHT, fenced01.direction)
        assertTrue(fenced01.isDropOff)
        assertEquals(0.60f, fenced01.box.left, 0.001f)
        assertEquals(0.50f, fenced01.box.top, 0.001f)
        assertEquals(0.95f, fenced01.box.right, 0.001f)
        assertEquals(0.90f, fenced01.box.bottom, 0.001f)

        // Invalid box falls back to sector alert box; tiny valid box clamps to >= 0.08
        val badBox = ObstaclePolicy.parseCloudObstacleResponse(
            """{"safe":false,"msg":"小心落差","dir":"front","box":[800,700,200,300]}""",
        )
        assertTrue(badBox.isDropOff)
        assertEquals(ObstaclePolicy.sectorAlertBox(DirectionSector.FRONT, isDropOff = true), badBox.box)

        val tinyBox = ObstaclePolicy.parseCloudObstacleResponse(
            """{"safe":false,"msg":"left pole","dir":"left","box":[500,500,510,510]}""",
        )
        assertTrue((tinyBox.box.right - tinyBox.box.left) >= 0.079f)
        assertTrue((tinyBox.box.bottom - tinyBox.box.top) >= 0.079f)

        // Plain text fallbacks
        assertTrue(ObstaclePolicy.parseCloudObstacleResponse("SAFE").isSafe)
        assertTrue(ObstaclePolicy.parseCloudObstacleResponse("安全").isSafe)

        val plainFront = ObstaclePolicy.parseCloudObstacleResponse("正前有障礙物")
        assertFalse(plainFront.isSafe)
        assertEquals("正前有障礙物", plainFront.message)
        assertEquals(DirectionSector.FRONT, plainFront.direction)
        assertEquals(ObstaclePolicy.sectorAlertBox(DirectionSector.FRONT), plainFront.box)

        val plainLeft = ObstaclePolicy.parseCloudObstacleResponse("左前有椅子")
        assertEquals(DirectionSector.FRONT_LEFT, plainLeft.direction)
        assertEquals(ObstaclePolicy.sectorAlertBox(DirectionSector.FRONT_LEFT), plainLeft.box)
    }

    @Test
    fun `obstacle policy parses cloud fork fields in string and array forms`() {
        val stringBranches = ObstaclePolicy.parseCloudObstacleResponse(
            """{"safe":true,"fork":true,"branches":"left,right","fork_conf":0.82}""",
        )
        assertTrue(stringBranches.isSafe)
        assertTrue(stringBranches.isFork)
        assertEquals(listOf(DirectionSector.LEFT, DirectionSector.RIGHT), stringBranches.forkBranches)
        assertEquals(0.82f, stringBranches.forkConfidence, 0.001f)

        val arrayBranches = ObstaclePolicy.parseCloudObstacleResponse(
            """{"safe":true,"fork":true,"branches":["front_left","front_right"],"fork_conf":1.4}""",
        )
        assertTrue(arrayBranches.isSafe)
        assertTrue(arrayBranches.isFork)
        assertEquals(
            listOf(DirectionSector.FRONT_LEFT, DirectionSector.FRONT_RIGHT),
            arrayBranches.forkBranches,
        )
        assertEquals(1f, arrayBranches.forkConfidence, 0.001f)

        val nonFork = ObstaclePolicy.parseCloudObstacleResponse("""{"safe":true,"fork":false}""")
        assertFalse(nonFork.isFork)
        assertTrue(nonFork.forkBranches.isEmpty())
    }

    @Test
    fun `depth calibrator recovers pitch and metric distance from synthetic floor`() {
        val w = 64
        val h = 64
        val camH = 1.29
        val pitchDeg = 15.0
        val vFovDeg = 40.0
        val scale = 500.0
        val shift = 20.0
        val tanHalf = kotlin.math.tan((vFovDeg * 0.5) * kotlin.math.PI / 180.0)
        val pitchRad = pitchDeg * kotlin.math.PI / 180.0
        val map = FloatArray(w * h)
        for (y in 0 until h) {
            val v = (y + 0.5) / h.toDouble()
            val alpha = kotlin.math.atan((v - 0.5) * 2.0 * tanHalf)
            val ray = pitchRad + alpha
            val inv = if (ray > 3.0 * kotlin.math.PI / 180.0) {
                val d = camH / kotlin.math.tan(ray)
                (scale / d + shift).toFloat()
            } else {
                shift.toFloat()
            }
            for (x in 0 until w) {
                map[y * w + x] = inv
            }
        }
        val geom = CameraGeometry(heightM = camH.toFloat(), vFovDeg = vFovDeg.toFloat(), pitchDownDeg = null)
        val res = DepthCalibrator().calibrate(map, w, h, geom)
        assertTrue(res.valid)
        assertTrue(kotlin.math.abs(res.pitchDownDeg - 15f) <= 2f)

        val vTest = 0.80
        val alphaTest = kotlin.math.atan((vTest - 0.5) * 2.0 * tanHalf)
        val dTrue = camH / kotlin.math.tan(pitchRad + alphaTest)
        val invTest = (scale / dTrue + shift).toFloat()
        val dEst = res.toMetricDepth(invTest)
        assertTrue(kotlin.math.abs(dEst - dTrue) / dTrue <= 0.10)
    }

    @Test
    fun `depth analyzer calibrated wall rule detects 1m wall and stays quiet on corridor`() {
        val w = 64
        val h = 64
        val camH = 1.29
        val pitchRad = 15.0 * kotlin.math.PI / 180.0
        val tanHalf = kotlin.math.tan(20.0 * kotlin.math.PI / 180.0)
        val scale = 500.0
        val shift = 20.0
        val geom = CameraGeometry(heightM = camH.toFloat(), vFovDeg = 40f, pitchDownDeg = 15f)

        // Floor rows calibrated; upper rows = flat wall at 1.0 m.
        val wallMap = FloatArray(w * h)
        val corridorMap = FloatArray(w * h)
        for (y in 0 until h) {
            val v = (y + 0.5) / h.toDouble()
            val alpha = kotlin.math.atan((v - 0.5) * 2.0 * tanHalf)
            val floorRay = pitchRad + alpha
            val floorInv = if (floorRay > 3.0 * kotlin.math.PI / 180.0) {
                (scale / (camH / kotlin.math.tan(floorRay)) + shift).toFloat()
            } else {
                shift.toFloat()
            }
            for (x in 0 until w) {
                wallMap[y * w + x] = if (y < (h * 0.62f).toInt()) (scale / 1.0 + shift).toFloat() else floorInv
                // Corridor: centre far (5m+), side walls sloping closer toward edges.
                val xNorm = (x + 0.5) / w.toDouble()
                val edgeDist = kotlin.math.abs(xNorm - 0.5) * 2.0 // 0 center, 1 edge
                val corrD = (6.0 - 4.0 * edgeDist).coerceAtLeast(1.8)
                corridorMap[y * w + x] = if (y < (h * 0.62f).toInt()) (scale / corrD + shift).toFloat() else floorInv
            }
        }
        val wallEst = DepthAnalyzer.analyzeInverseDepth(
            wallMap, w, h, latencyMs = 10L, sensitivity = 1.0f, geometry = geom, calibrator = DepthCalibrator(),
        )
        assertTrue(wallEst.calibrated)
        assertTrue(wallEst.wallAhead)
        val wallAlert = assertNotNull(DepthAnalyzer.toSpatialAlert(wallEst))
        assertEquals("wall", wallAlert.label)
        assertEquals(DirectionSector.FRONT, wallAlert.direction)

        val corrEst = DepthAnalyzer.analyzeInverseDepth(
            corridorMap, w, h, latencyMs = 10L, sensitivity = 1.0f, geometry = geom, calibrator = DepthCalibrator(),
        )
        assertTrue(corrEst.calibrated)
        assertFalse(corrEst.wallAhead)
    }

    @Test
    fun `spatial math ground contact distance matches geometry`() {
        val geom = CameraGeometry(heightM = 1.29f, vFovDeg = 40f, pitchDownDeg = 15f)
        val tanHalf = kotlin.math.tan(20.0 * kotlin.math.PI / 180.0)
        val pitchRad = 15.0 * kotlin.math.PI / 180.0
        val bottom = 0.80f
        val alphaBottom = kotlin.math.atan((bottom - 0.5) * 2.0 * tanHalf)
        val dGeom = (1.29 / kotlin.math.tan(pitchRad + alphaBottom)).toFloat()
        val metricGrid = FloatArray(32 * 32) { dGeom }
        val depth = DepthEstimate(
            latencyMs = 5L,
            metricGrid = metricGrid,
            calibrated = true,
            calibScale = 500f,
            calibShift = 20f,
            pitchDownDeg = 15f,
        )
        val person = DetectedItem("person", 0.9f, BoundingBoxNorm(0.40f, 0.25f, 0.60f, bottom))
        val est = assertNotNull(SpatialMath.estimateDistanceMeters(person, depth, geom))
        assertTrue(kotlin.math.abs(est - dGeom) / dGeom <= 0.15f)
    }

    @Test
    fun `obstacle tracker votes labels and gates sudden distance jumps`() {
        val box = BoundingBoxNorm(0.35f, 0.20f, 0.65f, 0.85f)
        val voteTracker = ObstacleTracker()
        // Alternating door / refrigerator at equal confidence -> uncertain "obstacle"
        voteTracker.update(listOf(DetectedItem("door", 0.6f, box, estimatedDistanceM = 2.0f)), 0L)
        val flipped = voteTracker.update(listOf(DetectedItem("refrigerator", 0.6f, box, estimatedDistanceM = 2.0f)), 500L)
        assertEquals("obstacle", flipped[0].label)

        // Consistent door & closed door -> merged "door"
        val doorTracker = ObstacleTracker()
        doorTracker.update(listOf(DetectedItem("closed door", 0.6f, box, estimatedDistanceM = 2.0f)), 0L)
        val doorOut = doorTracker.update(listOf(DetectedItem("door", 0.7f, box, estimatedDistanceM = 2.0f)), 500L)
        assertEquals("door", doorOut[0].label)

        // Distance smoother: single >40% jump rejected, repeated jump accepted toward target
        val distTracker = ObstacleTracker()
        val r1 = distTracker.update(listOf(DetectedItem("person", 0.9f, box, estimatedDistanceM = 2.0f)), 0L)
        assertEquals(2.0f, assertNotNull(r1[0].estimatedDistanceM), 0.01f)
        val r2 = distTracker.update(listOf(DetectedItem("person", 0.9f, box, estimatedDistanceM = 2.0f)), 500L)
        assertEquals(2.0f, assertNotNull(r2[0].estimatedDistanceM), 0.01f)
        val r3 = distTracker.update(listOf(DetectedItem("person", 0.9f, box, estimatedDistanceM = 4.0f)), 1000L)
        assertEquals(2.0f, assertNotNull(r3[0].estimatedDistanceM), 0.01f)
        val r4 = distTracker.update(listOf(DetectedItem("person", 0.9f, box, estimatedDistanceM = 4.0f)), 1500L)
        assertTrue(assertNotNull(r4[0].estimatedDistanceM) > 2.5f)
    }

    @Test
    fun `calibrated spatial alert derives level from metres and guards huge contradicting boxes`() {
        val calibrated = DepthEstimate(
            latencyMs = 5L,
            metricGrid = FloatArray(32 * 32) { 2.0f },
            calibrated = true,
            calibScale = 500f,
            calibShift = 20f,
            pitchDownDeg = 12f,
        )
        // Normal box at explicit 1.0 m -> CLOSE
        val closeItem = DetectedItem("person", 0.9f, BoundingBoxNorm(0.40f, 0.30f, 0.60f, 0.70f), estimatedDistanceM = 1.0f)
        val closeAlert = assertNotNull(SpatialMath.toSpatialAlert(closeItem, sensitivity = 1.0f, depthEstimate = calibrated))
        assertEquals(DistanceLevel.CLOSE, closeAlert.distanceLevel)
        assertEquals(1.0f, assertNotNull(closeAlert.distanceM), 0.01f)

        // Normal box at explicit 2.0 m -> NEAR
        val nearItem = closeItem.copy(estimatedDistanceM = 2.0f)
        val nearAlert = assertNotNull(SpatialMath.toSpatialAlert(nearItem, sensitivity = 1.0f, depthEstimate = calibrated))
        assertEquals(DistanceLevel.NEAR, nearAlert.distanceLevel)

        // Normal box at explicit 4.0 m -> FAR (filtered out)
        val farItem = closeItem.copy(estimatedDistanceM = 4.0f)
        assertNull(SpatialMath.toSpatialAlert(farItem, sensitivity = 1.0f, depthEstimate = calibrated))

        // Huge box (height >= 0.62) contradicting far distance (8.0 m) -> keep CLOSE, null out distanceM
        val hugeContradiction = DetectedItem("obstacle", 0.8f, BoundingBoxNorm(0.30f, 0.10f, 0.70f, 0.90f), estimatedDistanceM = 8.0f)
        val hugeAlert = assertNotNull(SpatialMath.toSpatialAlert(hugeContradiction, sensitivity = 1.0f, depthEstimate = calibrated))
        assertEquals(DistanceLevel.CLOSE, hugeAlert.distanceLevel)
        assertNull(hugeAlert.distanceM)
    }

    @Test
    fun `pitchDownFromGravityDeg and calibrator prior half-width work as expected`() {
        assertEquals(0f, assertNotNull(pitchDownFromGravityDeg(0f, 9.8f, 0f)), 0.1f)
        assertEquals(90f, assertNotNull(pitchDownFromGravityDeg(0f, 0f, 9.8f)), 0.1f)
        assertEquals(45f, assertNotNull(pitchDownFromGravityDeg(0f, 6.93f, 6.93f)), 0.5f)
        assertNull(pitchDownFromGravityDeg(0f, 0f, 0.2f))

        // Synthetic floor at 15 deg with prior 12 +- 12 deg
        val w = 64
        val h = 64
        val camH = 1.29
        val pitchRad = 15.0 * kotlin.math.PI / 180.0
        val tanHalf = kotlin.math.tan(20.0 * kotlin.math.PI / 180.0)
        val map = FloatArray(w * h)
        for (y in 0 until h) {
            val v = (y + 0.5) / h.toDouble()
            val alpha = kotlin.math.atan((v - 0.5) * 2.0 * tanHalf)
            val ray = pitchRad + alpha
            val inv = if (ray > 3.0 * kotlin.math.PI / 180.0) (500.0 / (camH / kotlin.math.tan(ray)) + 20.0).toFloat() else 20f
            for (x in 0 until w) map[y * w + x] = inv
        }
        val geom = CameraGeometry(
            heightM = camH.toFloat(),
            vFovDeg = 40f,
            pitchDownDeg = DEFAULT_PITCH_PRIOR_PHONE_CHEST_DEG,
            pitchSearchHalfWidthDeg = NO_SENSOR_PITCH_HALF_WIDTH_DEG,
        )
        val res = DepthCalibrator().calibrate(map, w, h, geom)
        assertTrue(res.valid)
        assertTrue(kotlin.math.abs(res.pitchDownDeg - 15f) <= 2f)
    }

    @Test
    fun `passive voice gate calibrates, requires sustained speech, and re-arms`() {
        val gate = PassiveVoiceGate(
            PassiveListeningConfig(
                frameDurationMs = 20,
                calibrationMs = 100L,
                minSpeechMs = 100L,
            )
        )
        val quiet = ShortArray(320) { 100 }
        val loud = ShortArray(320) { 2500 }
        repeat(5) {
            assertFalse(gate.processSamples(quiet))
        }
        assertTrue(gate.isCalibrated)
        assertTrue(gate.currentThresholdRms >= 0.008f)

        // A short burst shorter than minSpeechMs does not wake the recognizer.
        repeat(3) {
            assertFalse(gate.processSamples(loud))
        }
        repeat(5) {
            assertFalse(gate.processSamples(quiet))
        }

        // Five loud frames (100 ms) trigger exactly once.
        repeat(4) {
            assertFalse(gate.processSamples(loud))
        }
        assertTrue(gate.processSamples(loud))
        assertTrue(gate.isTriggered)
        assertFalse(gate.processSamples(loud))

        gate.onSpeechHandled()
        assertFalse(gate.isTriggered)
        repeat(4) {
            assertFalse(gate.processSamples(loud))
        }
        assertTrue(gate.processSamples(loud))
    }

    @Test
    fun `passive voice gate adapts threshold to loud ambient noise`() {
        val gate = PassiveVoiceGate(
            PassiveListeningConfig(
                frameDurationMs = 20,
                calibrationMs = 100L,
                minSpeechMs = 60L,
                speechThresholdMultiplier = 3.0f,
            )
        )
        // Calibrate in a noisy environment (RMS ~0.061).
        val noise = ShortArray(320) { 2000 }
        repeat(5) {
            assertFalse(gate.processSamples(noise))
        }
        assertTrue(gate.isCalibrated)
        assertTrue(gate.currentThresholdRms > 0.15f)

        // Speech-level signal below the noisy threshold should not trigger.
        val moderate = ShortArray(320) { 3000 }
        repeat(6) {
            assertFalse(gate.processSamples(moderate))
        }

        // Clearly louder speech triggers.
        val loud = ShortArray(320) { 9000 }
        assertFalse(gate.processSamples(loud))
        assertFalse(gate.processSamples(loud))
        assertTrue(gate.processSamples(loud))
    }

    @Test
    fun `wake word config exposes passive listening mode without breaking defaults`() {
        val defaults = WakeWordConfig()
        assertEquals(WakeWordListeningMode.ACTIVE, defaults.mode)
        assertFalse(defaults.preferOffline)
        val passive = defaults.copy(
            mode = WakeWordListeningMode.IDLE_PASSIVE,
            preferOffline = true,
        )
        assertEquals(WakeWordListeningMode.IDLE_PASSIVE, passive.mode)
        assertEquals(16_000, passive.passive.sampleRateHz)
    }
}
