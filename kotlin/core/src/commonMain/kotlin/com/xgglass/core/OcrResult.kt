package com.xgglass.core

/**
 * Result of optical character recognition.
 *
 * @param text Extracted text content
 * @param language Detected language (ISO 639-1 or ISO 639-2 code)
 */
data class OcrResult(
    val text: String,
    val language: String
)