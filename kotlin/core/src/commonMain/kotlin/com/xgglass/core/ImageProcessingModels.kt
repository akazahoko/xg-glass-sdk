package com.xgglass.core

data class CropUpscaleOptions(
    val box: BoundingBoxNorm? = null,
    val fallbackCenterFraction: Float = 0.45f,
    val targetWidth: Int = 640,
    val jpegQuality: Int = 88,
    val enhanceContrast: Boolean = false,
)
