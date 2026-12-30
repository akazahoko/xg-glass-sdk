package com.xgglass.core

/**
 * Output tensor layout of a YOLO TFLite detection head.
 */
enum class YoloOutputLayout {
    STANDARD,
    END_TO_END,
}

/**
 * Selected detection output tensor index and decoded layout from a multi-output YOLO model.
 */
data class YoloTensorSelection(
    val index: Int,
    val layout: YoloOutputLayout,
)

/**
 * Pure-Kotlin post-processor for YOLOv8 TFLite detection tensors.
 *
 * Supports both channels-first (`[1, 84, N]`) and channels-last (`[1, N, 84]`) layouts,
 * normalized (`0..1`) or pixel-space (`0..inputSize`) box coordinates, letterbox un-mapping,
 * confidence & size filtering, and greedy Non-Maximum Suppression (NMS).
 */
object YoloPostProcessor {
    /**
     * Classifies a 3D YOLO output tensor shape as either standard (`[1, 4+C(+M), N]` or transposed)
     * or NMS-free end-to-end (`[1, N, K]` where `N in 1..500` and `K in 6..64`).
     *
     * Standard layout is checked first so shapes like `[1, 106, 2100]` or `[1, 84, 8400]` are never
     * misclassified as end-to-end tensors.
     */
    fun classifyOutputShape(shape: IntArray, numClasses: Int): YoloOutputLayout? {
        if (shape.size != 3 || numClasses <= 0) return null
        val dim1 = shape[1]
        val dim2 = shape[2]
        if (dim1 <= 0 || dim2 <= 0) return null

        val minAttrs = 4 + numClasses
        val maxAttrs = minAttrs + 64
        val isStandardChannelsFirst = dim1 == minAttrs || (dim1 in (minAttrs + 1)..maxAttrs && dim2 > dim1)
        val isStandardChannelsLast = dim2 == minAttrs || (dim2 in (minAttrs + 1)..maxAttrs && dim1 > dim2)
        if (isStandardChannelsFirst || isStandardChannelsLast) {
            return YoloOutputLayout.STANDARD
        }
        if (dim1 in 1..500 && dim2 in 6..64) {
            return YoloOutputLayout.END_TO_END
        }
        return null
    }

    /**
     * Returns the first output tensor matching a supported YOLO detection layout, or null.
     */
    fun selectDetectionTensor(outputShapes: List<IntArray>, numClasses: Int): YoloTensorSelection? {
        for (i in outputShapes.indices) {
            val layout = classifyOutputShape(outputShapes[i], numClasses)
            if (layout != null) {
                return YoloTensorSelection(index = i, layout = layout)
            }
        }
        return null
    }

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
        val minAttrs = 4 + numClasses // 84 for COCO, 74 for 70-class OV (+32 optional seg mask coeffs = 106)
        if (numClasses == 0 || dim1 <= 0 || dim2 <= 0 || scale <= 0f || origWidth <= 0 || origHeight <= 0) {
            return emptyList()
        }
        if (output.size < dim1 * dim2) return emptyList()

        val channelsFirst: Boolean
        val numBoxes: Int
        val numAttrs: Int
        when {
            dim1 == minAttrs -> {
                channelsFirst = true
                numBoxes = dim2
                numAttrs = dim1
            }
            dim2 == minAttrs -> {
                channelsFirst = false
                numBoxes = dim1
                numAttrs = dim2
            }
            dim1 in (minAttrs + 1)..(minAttrs + 64) && dim2 > dim1 -> {
                channelsFirst = true
                numBoxes = dim2
                numAttrs = dim1
            }
            dim2 in (minAttrs + 1)..(minAttrs + 64) && dim1 > dim2 -> {
                channelsFirst = false
                numBoxes = dim1
                numAttrs = dim2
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

        val lowerLabels = Array(numClasses) { labels[it].trim().lowercase() }
        val isDoorClass = BooleanArray(numClasses) {
            lowerLabels[it] == "door" || lowerLabels[it] == "closed door" || lowerLabels[it] == "glass door"
        }
        val isFridgeClass = BooleanArray(numClasses) { lowerLabels[it] == "refrigerator" }
        val applyDoorOverFridge = isDoorClass.any { it } && isFridgeClass.any { it }

        val candidates = ArrayList<Candidate>()
        for (i in 0 until numBoxes) {
            var rawBestClass = -1
            var rawBestScore = 0f
            var weightedBestClass = -1
            var weightedBestScore = 0f
            var bestDoorClass = -1
            var bestDoorRawScore = 0f

            for (c in 0 until numClasses) {
                val rawScore = valueAt(4 + c, i)
                if (rawScore > rawBestScore) {
                    rawBestScore = rawScore
                    rawBestClass = c
                }
                val weightedScore = if (applyDoorOverFridge) {
                    when {
                        isDoorClass[c] -> {
                            if (rawScore > bestDoorRawScore) {
                                bestDoorRawScore = rawScore
                                bestDoorClass = c
                            }
                            (rawScore * 1.25f).coerceAtMost(1.0f)
                        }
                        isFridgeClass[c] -> rawScore * 0.60f
                        else -> rawScore
                    }
                } else {
                    rawScore
                }
                if (weightedScore > weightedBestScore) {
                    weightedBestScore = weightedScore
                    weightedBestClass = c
                }
            }

            var bestClass = weightedBestClass
            var bestScore = weightedBestScore
            var meetsThreshold = bestClass >= 0 && bestScore > confidenceThreshold

            if (applyDoorOverFridge &&
                rawBestClass >= 0 &&
                isFridgeClass[rawBestClass] &&
                bestDoorClass >= 0 &&
                bestDoorRawScore >= 0.18f &&
                bestDoorRawScore >= 0.55f * rawBestScore
            ) {
                val boostedDoor = (bestDoorRawScore * 1.25f).coerceAtMost(1.0f)
                if (weightedBestClass < 0 || weightedBestClass == rawBestClass || isDoorClass[weightedBestClass]) {
                    bestClass = bestDoorClass
                    bestScore = boostedDoor
                    meetsThreshold = boostedDoor > confidenceThreshold || rawBestScore > confidenceThreshold
                }
            }

            if (!meetsThreshold || bestClass < 0) continue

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

    /**
     * Decodes NMS-free end-to-end YOLO26 / YOLOE detection tensors shaped `[numDets, stride]`
     * where `stride >= 6` and each row begins with `[x1, y1, x2, y2, score, classId, ...]`.
     * Automatically detects normalized (`0..1`) vs pixel-space (`0..inputSize`) coordinates.
     */
    fun decodeEndToEnd(
        output: FloatArray,
        numDets: Int,
        stride: Int,
        inputWidth: Int,
        inputHeight: Int,
        origWidth: Int,
        origHeight: Int,
        padX: Float,
        padY: Float,
        scale: Float,
        confidenceThreshold: Float = 0.28f,
        minAreaRatio: Float = 0.04f,
        minHeightRatio: Float = 0.16f,
        maxResults: Int = 10,
        labels: List<String>,
    ): List<DetectedItem> {
        if (numDets <= 0 || stride < 6 || labels.isEmpty() || scale <= 0f || origWidth <= 0 || origHeight <= 0) {
            return emptyList()
        }
        if (output.size < numDets * stride) return emptyList()

        var maxCoord = 0f
        val sampleCount = minOf(numDets, 32)
        for (i in 0 until sampleCount) {
            val base = i * stride
            maxCoord = maxOf(
                maxCoord,
                kotlin.math.abs(output[base + 0]),
                kotlin.math.abs(output[base + 1]),
                kotlin.math.abs(output[base + 2]),
                kotlin.math.abs(output[base + 3]),
            )
        }
        val coordsNormalized = maxCoord <= 2.0f

        val candidates = ArrayList<Candidate>()
        for (i in 0 until numDets) {
            val base = i * stride
            val score = output[base + 4]
            if (score < confidenceThreshold) continue
            val classId = kotlin.math.round(output[base + 5]).toInt()
            if (classId !in labels.indices) continue

            var rawX1 = output[base + 0]
            var rawY1 = output[base + 1]
            var rawX2 = output[base + 2]
            var rawY2 = output[base + 3]
            if (coordsNormalized) {
                rawX1 *= inputWidth
                rawY1 *= inputHeight
                rawX2 *= inputWidth
                rawY2 *= inputHeight
            }
            val x1 = ((minOf(rawX1, rawX2) - padX) / scale / origWidth).coerceIn(0f, 1f)
            val y1 = ((minOf(rawY1, rawY2) - padY) / scale / origHeight).coerceIn(0f, 1f)
            val x2 = ((maxOf(rawX1, rawX2) - padX) / scale / origWidth).coerceIn(0f, 1f)
            val y2 = ((maxOf(rawY1, rawY2) - padY) / scale / origHeight).coerceIn(0f, 1f)

            val boxW = x2 - x1
            val boxH = y2 - y1
            if (boxW <= 0f || boxH <= 0f) continue
            if (boxW * boxH < minAreaRatio && boxH < minHeightRatio) continue

            candidates.add(
                Candidate(
                    classId = classId,
                    label = labels[classId],
                    confidence = score,
                    box = BoundingBoxNorm(left = x1, top = y1, right = x2, bottom = y2),
                )
            )
        }

        if (candidates.isEmpty()) return emptyList()
        candidates.sortByDescending { it.confidence }

        val selected = ArrayList<DetectedItem>(minOf(maxResults, candidates.size))
        for (cand in candidates) {
            var suppressed = false
            for (kept in selected) {
                if (iou(cand.box, kept.box) >= 0.75f) {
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
