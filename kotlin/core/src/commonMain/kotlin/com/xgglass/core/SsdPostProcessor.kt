package com.xgglass.core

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
}
