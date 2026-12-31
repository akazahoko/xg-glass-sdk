package com.xgglass.core

import kotlin.math.exp

/**
 * Pure-Kotlin post-processor for MediaPipe EfficientDet-Lite0 / SSD TFLite models.
 *
 * Uses the exact 90-slot `labels.txt` embedded in `efficientdet_lite0_int8.tflite`
 * (including `???` placeholder slots, which are ignored during decoding).
 */
object SsdPostProcessor {
    val EFFICIENTDET_LABELS: List<String> = listOf(
        "person", "bicycle", "car", "motorcycle", "airplane", "bus", "train", "truck", "boat", "traffic light",
        "fire hydrant", "???", "stop sign", "parking meter", "bench", "bird", "cat", "dog", "horse", "sheep",
        "cow", "elephant", "bear", "zebra", "giraffe", "???", "backpack", "umbrella", "???", "???",
        "handbag", "tie", "suitcase", "frisbee", "skis", "snowboard", "sports ball", "kite", "baseball bat", "baseball glove",
        "skateboard", "surfboard", "tennis racket", "bottle", "???", "wine glass", "cup", "fork", "knife", "spoon",
        "bowl", "banana", "apple", "sandwich", "orange", "broccoli", "carrot", "hot dog", "pizza", "donut",
        "cake", "chair", "couch", "potted plant", "bed", "???", "dining table", "???", "???", "toilet",
        "???", "tv", "laptop", "mouse", "remote", "keyboard", "cell phone", "microwave", "oven", "toaster",
        "sink", "refrigerator", "???", "book", "clock", "vase", "scissors", "teddy bear", "hair drier", "toothbrush",
    )

    fun decodeSsd(
        locations: FloatArray,
        classes: FloatArray,
        scores: FloatArray,
        count: Int,
        confidenceThreshold: Float = 0.35f,
        minAreaRatio: Float = 0.04f,
        minHeightRatio: Float = 0.16f,
        maxResults: Int = 10,
        labels: List<String> = EFFICIENTDET_LABELS,
    ): List<DetectedItem> {
        val n = minOf(count.coerceAtLeast(0), classes.size, scores.size, locations.size / 4)
        if (n == 0) return emptyList()

        val items = ArrayList<DetectedItem>()
        for (i in 0 until n) {
            val score = scores[i]
            if (!score.isFinite() || score < confidenceThreshold) continue

            val classIdx = classes[i].toInt()
            if (classIdx !in labels.indices) continue
            val label = labels[classIdx]
            if (label.isBlank() || label == "???") continue

            val base = i * 4
            // TFLite detection post-process outputs [ymin, xmin, ymax, xmax] normalized 0..1
            val yMin = locations[base].coerceIn(0f, 1f)
            val xMin = locations[base + 1].coerceIn(0f, 1f)
            val yMax = locations[base + 2].coerceIn(0f, 1f)
            val xMax = locations[base + 3].coerceIn(0f, 1f)

            val w = xMax - xMin
            val h = yMax - yMin
            if (w <= 0f || h <= 0f) continue

            val area = w * h
            if (area < minAreaRatio && h < minHeightRatio) continue

            items.add(
                DetectedItem(
                    label = label,
                    confidence = score,
                    box = BoundingBoxNorm(left = xMin, top = yMin, right = xMax, bottom = yMax),
                )
            )
        }
        items.sortByDescending { it.confidence }
        return if (items.size > maxResults) items.subList(0, maxResults) else items
    }

    private data class RawCandidate(
        val label: String,
        val confidence: Float,
        val box: BoundingBoxNorm,
    )

    /**
     * Decodes raw SSD outputs from out-of-model-NMS TFLite detectors such as MediaPipe
     * SSD-MobileNet-V2: `locations` `[numBoxes * 4]` (raw `[y, x, h, w]`), `scores`
     * `[numBoxes * numClasses]` (class 0 is background) and `anchors` `[numBoxes * 4]`
     * (`[yCenter, xCenter, height, width]`).
     *
     * Matches MediaPipe `TensorsToDetectionsCalculator` options embedded in the model
     * (`box_format=YXHW`, `apply_exponential_on_box_size=true`, all scales `1.0`), then applies
     * greedy class-agnostic NMS.
     */
    fun decodeRawSsd(
        locations: FloatArray,
        scores: FloatArray,
        anchors: FloatArray,
        numBoxes: Int,
        numClasses: Int,
        confidenceThreshold: Float = 0.35f,
        iouThreshold: Float = 0.5f,
        minAreaRatio: Float = 0.04f,
        minHeightRatio: Float = 0.16f,
        maxResults: Int = 10,
        labels: List<String> = EFFICIENTDET_LABELS,
    ): List<DetectedItem> {
        if (numBoxes <= 0 || numClasses <= 1 || labels.isEmpty()) return emptyList()
        if (locations.size < numBoxes * 4 || scores.size < numBoxes * numClasses ||
            anchors.size < numBoxes * 4
        ) {
            return emptyList()
        }

        val candidates = ArrayList<RawCandidate>()
        for (i in 0 until numBoxes) {
            val scoreBase = i * numClasses
            var bestClass = -1
            var bestScore = 0f
            // Class 0 is background for MediaPipe SSD models; ignore it.
            for (c in 1 until numClasses) {
                val score = scores[scoreBase + c]
                if (score.isFinite() && score > bestScore) {
                    bestScore = score
                    bestClass = c
                }
            }
            if (bestClass <= 0 || bestScore < confidenceThreshold) continue
            val label = labels.getOrNull(bestClass - 1) ?: continue
            if (label.isBlank() || label == "???") continue

            val anchorBase = i * 4
            val aYc = anchors[anchorBase]
            val aXc = anchors[anchorBase + 1]
            val aH = anchors[anchorBase + 2]
            val aW = anchors[anchorBase + 3]
            if (aH <= 0f || aW <= 0f) continue

            val locBase = i * 4
            val rawY = locations[locBase]
            val rawX = locations[locBase + 1]
            val rawH = locations[locBase + 2]
            val rawW = locations[locBase + 3]
            if (!rawY.isFinite() || !rawX.isFinite() || !rawH.isFinite() || !rawW.isFinite()) continue

            val yCenter = rawY * aH + aYc
            val xCenter = rawX * aW + aXc
            val h = exp(rawH.coerceIn(-10f, 10f)) * aH
            val w = exp(rawW.coerceIn(-10f, 10f)) * aW
            if (!h.isFinite() || !w.isFinite() || h <= 0f || w <= 0f) continue

            val yMin = (yCenter - h * 0.5f).coerceIn(0f, 1f)
            val xMin = (xCenter - w * 0.5f).coerceIn(0f, 1f)
            val yMax = (yCenter + h * 0.5f).coerceIn(0f, 1f)
            val xMax = (xCenter + w * 0.5f).coerceIn(0f, 1f)
            val boxW = xMax - xMin
            val boxH = yMax - yMin
            if (boxW <= 0f || boxH <= 0f) continue
            val area = boxW * boxH
            if (area < minAreaRatio && boxH < minHeightRatio) continue

            candidates.add(
                RawCandidate(
                    label = label,
                    confidence = bestScore,
                    box = BoundingBoxNorm(left = xMin, top = yMin, right = xMax, bottom = yMax),
                )
            )
        }
        if (candidates.isEmpty()) return emptyList()
        candidates.sortByDescending { it.confidence }

        val selected = ArrayList<DetectedItem>(minOf(maxResults, candidates.size))
        val selectedBoxes = ArrayList<BoundingBoxNorm>(minOf(maxResults, candidates.size))
        for (cand in candidates) {
            var suppressed = false
            for (j in selectedBoxes.indices) {
                if (cand.box.iou(selectedBoxes[j]) >= iouThreshold) {
                    suppressed = true
                    break
                }
            }
            if (suppressed) continue
            selected.add(
                DetectedItem(
                    label = cand.label,
                    confidence = cand.confidence,
                    box = cand.box,
                )
            )
            selectedBoxes.add(cand.box)
            if (selected.size >= maxResults) break
        }
        return selected
    }
}
