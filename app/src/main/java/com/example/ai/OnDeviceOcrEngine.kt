package com.example.ai

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.Closeable
import kotlin.coroutines.resume

data class OcrExtractionResult(
    val extractedText: String,
    val latencyMs: Long,
    val succeeded: Boolean
)

/**
 * 100% offline, bundled on-device OCR using Google ML Kit Text Recognition v2
 * (Latin + Devanagari scripts) with zero cloud uploads.
 */
class OnDeviceOcrEngine : Closeable {

    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val devanagariRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    suspend fun recognizeText(bitmap: Bitmap, includeDevanagari: Boolean = true): OcrExtractionResult {
        val startNs = System.nanoTime()
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val latinText = runRecognizer(latinRecognizer, image)
            val devText = if (includeDevanagari) {
                runRecognizer(devanagariRecognizer, image)
            } else {
                ""
            }
            val combined = buildString {
                if (latinText.isNotBlank()) append(latinText.trim())
                if (devText.isNotBlank() && devText.trim() != latinText.trim()) {
                    if (isNotEmpty()) append('\n')
                    append(devText.trim())
                }
            }
            OcrExtractionResult(
                extractedText = combined,
                latencyMs = (System.nanoTime() - startNs) / 1_000_000L,
                succeeded = true
            )
        } catch (_: Throwable) {
            OcrExtractionResult(
                extractedText = "",
                latencyMs = (System.nanoTime() - startNs) / 1_000_000L,
                succeeded = false
            )
        }
    }

    private suspend fun runRecognizer(
        recognizer: com.google.mlkit.vision.text.TextRecognizer,
        image: InputImage
    ): String = suspendCancellableCoroutine { cont ->
        recognizer.process(image)
            .addOnSuccessListener { result ->
                if (cont.isActive) cont.resume(result.text.orEmpty())
            }
            .addOnFailureListener {
                if (cont.isActive) cont.resume("")
            }
    }

    override fun close() {
        runCatching { latinRecognizer.close() }
        runCatching { devanagariRecognizer.close() }
    }
}
