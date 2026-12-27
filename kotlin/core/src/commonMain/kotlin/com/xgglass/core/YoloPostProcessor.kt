package com.xgglass.core

/**
 * Pure-Kotlin post-processor for YOLOv8 TFLite detection tensors.
 *
 * Supports both channels-first (`[1, 84, N]`) and channels-last (`[1, N, 84]`) layouts,
 * normalized (`0..1`) or pixel-space (`0..inputSize`) box coordinates, letterbox un-mapping,
 * confidence & size filtering, and greedy Non-Maximum Suppression (NMS).
 */
object YoloPostProcessor {
    val COCO_LABELS: List<String> = listOf(
        "person", "bicycle", "car", "motorcycle", "airplane", "bus", "train", "truck", "boat", "traffic light",
        "fire hydrant", "stop sign", "parking meter", "bench", "bird", "cat", "dog", "horse", "sheep", "cow",
        "elephant", "bear", "zebra", "giraffe", "backpack", "umbrella", "handbag", "tie", "suitcase", "frisbee",
        "skis", "snowboard", "sports ball", "kite", "baseball bat", "baseball glove", "skateboard", "surfboard",
        "tennis racket", "bottle", "wine glass", "cup", "fork", "knife", "spoon", "bowl", "banana", "apple",
        "sandwich", "orange", "broccoli", "carrot", "hot dog", "pizza", "donut", "cake", "chair", "couch",
        "potted plant", "bed", "dining table", "toilet", "tv", "laptop", "mouse", "remote", "keyboard",
        "cell phone", "microwave", "oven", "toaster", "sink", "refrigerator", "book", "clock", "vase",
        "scissors", "teddy bear", "hair drier", "toothbrush",
    )

    private data class Candidate(
        val classId: Int,
        val label: String,
        val confidence: Float,
        val box: BoundingBoxNorm,
    )

    fun decodeYolov8(
        output: FloatArray,
        dim1: Int,
        dim2: Int,
        inputWidth: Int,
        inputHeight: Int,
        origWidth: Int,
        origHeight: Int,
        padX: Float,
        padY: Float,
        scale: Float,
        confidenceThreshold: Float = 0.35f,
        iouThreshold: Float = 0.45f,
        minAreaRatio: Float = 0.04f,
        minHeightRatio: Float = 0.16f,
        maxResults: Int = 10,
        labels: List<String> = COCO_LABELS,
    ): List<DetectedItem> {
        val numClasses = labels.size
        val numAttrs = 4 + numClasses // 84 for COCO, 605 for OIV7
        if (numClasses == 0 || dim1 <= 0 || dim2 <= 0 || scale <= 0f || origWidth <= 0 || origHeight <= 0) {
            return emptyList()
        }
        if (output.size < dim1 * dim2) return emptyList()

        val channelsFirst: Boolean
        val numBoxes: Int
        when {
            dim1 == numAttrs -> {
                channelsFirst = true
                numBoxes = dim2
            }
            dim2 == numAttrs -> {
                channelsFirst = false
                numBoxes = dim1
            }
            else -> return emptyList()
        }

        fun valueAt(attr: Int, boxIdx: Int): Float =
            if (channelsFirst) output[attr * numBoxes + boxIdx] else output[boxIdx * numAttrs + attr]

        // Detect whether model outputs normalized coordinates (<= 2.0) or pixel coordinates.
        var maxCoord = 0f
        val sampleCount = minOf(numBoxes, 32)
        for (i in 0 until sampleCount) {
            maxCoord = maxOf(
                maxCoord,
                kotlin.math.abs(valueAt(0, i)),
                kotlin.math.abs(valueAt(1, i)),
                kotlin.math.abs(valueAt(2, i)),
                kotlin.math.abs(valueAt(3, i)),
            )
        }
        val coordsNormalized = maxCoord <= 2.0f

        val candidates = ArrayList<Candidate>()
        for (i in 0 until numBoxes) {
            var bestClass = -1
            var bestScore = confidenceThreshold
            for (c in 0 until numClasses) {
                val score = valueAt(4 + c, i)
                if (score > bestScore) {
                    bestScore = score
                    bestClass = c
                }
            }
            if (bestClass < 0) continue

            var cx = valueAt(0, i)
            var cy = valueAt(1, i)
            var w = valueAt(2, i)
            var h = valueAt(3, i)
            if (coordsNormalized) {
                cx *= inputWidth
                cy *= inputHeight
                w *= inputWidth
                h *= inputHeight
            }
            if (w <= 0f || h <= 0f) continue

            val x1 = ((cx - w * 0.5f - padX) / scale / origWidth).coerceIn(0f, 1f)
            val y1 = ((cy - h * 0.5f - padY) / scale / origHeight).coerceIn(0f, 1f)
            val x2 = ((cx + w * 0.5f - padX) / scale / origWidth).coerceIn(0f, 1f)
            val y2 = ((cy + h * 0.5f - padY) / scale / origHeight).coerceIn(0f, 1f)

            val boxW = x2 - x1
            val boxH = y2 - y1
            if (boxW <= 0f || boxH <= 0f) continue

            val areaRatio = boxW * boxH
            if (areaRatio < minAreaRatio && boxH < minHeightRatio) continue

            candidates.add(
                Candidate(
                    classId = bestClass,
                    label = labels[bestClass],
                    confidence = bestScore,
                    box = BoundingBoxNorm(left = x1, top = y1, right = x2, bottom = y2),
                )
            )
        }

        if (candidates.isEmpty()) return emptyList()
        candidates.sortByDescending { it.confidence }

        val selected = ArrayList<DetectedItem>(minOf(maxResults, candidates.size))
        val selectedClasses = ArrayList<Int>(minOf(maxResults, candidates.size))

        for (cand in candidates) {
            var suppressed = false
            for (j in selected.indices) {
                val overlap = iou(cand.box, selected[j].box)
                if ((selectedClasses[j] == cand.classId && overlap >= iouThreshold) || overlap >= 0.75f) {
                    suppressed = true
                    break
                }
            }
            if (!suppressed) {
                selected.add(
                    DetectedItem(
                        label = cand.label,
                        confidence = cand.confidence,
                        box = cand.box,
                    )
                )
                selectedClasses.add(cand.classId)
                if (selected.size >= maxResults) break
            }
        }
        return selected
    }

    internal fun iou(a: BoundingBoxNorm, b: BoundingBoxNorm): Float {
        val interLeft = maxOf(a.left, b.left)
        val interTop = maxOf(a.top, b.top)
        val interRight = minOf(a.right, b.right)
        val interBottom = minOf(a.bottom, b.bottom)
        val interW = (interRight - interLeft).coerceAtLeast(0f)
        val interH = (interBottom - interTop).coerceAtLeast(0f)
        val interArea = interW * interH
        if (interArea <= 0f) return 0f
        val areaA = (a.right - a.left).coerceAtLeast(0f) * (a.bottom - a.top).coerceAtLeast(0f)
        val areaB = (b.right - b.left).coerceAtLeast(0f) * (b.bottom - b.top).coerceAtLeast(0f)
        val union = areaA + areaB - interArea
        return if (union <= 0f) 0f else interArea / union
    }
}
