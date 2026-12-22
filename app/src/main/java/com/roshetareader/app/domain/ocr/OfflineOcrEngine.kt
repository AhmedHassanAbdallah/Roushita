package com.roshetareader.app.domain.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * 100% Offline On-Device OCR using bundled Google ML Kit Text Recognition v2.
 * Extracts text lines from both the original and contrast-enhanced image and merges
 * candidate drug lines for the offline SQLite matching engine.
 */
class OfflineOcrEngine {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    suspend fun extractLinesOffline(bitmap: Bitmap): List<String> = withContext(Dispatchers.Default) {
        val enhanced = ImagePreprocessor.enhanceForOcr(bitmap)
        try {
            val rawResult = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
            val enhResult = recognizer.process(InputImage.fromBitmap(enhanced, 0)).await()

            val lines = LinkedHashSet<String>()
            val allBlocks = rawResult.textBlocks + enhResult.textBlocks
            for (block in allBlocks) {
                for (line in block.lines) {
                    val text = line.text.trim()
                    if (isPlausibleDrugLine(text)) {
                        lines.add(text)
                    }
                }
            }
            lines.toList()
        } finally {
            enhanced.recycle()
        }
    }

    private fun isPlausibleDrugLine(text: String): Boolean {
        if (text.length < 3) return false
        val letters = text.count { it.isLetter() }
        if (letters < 3) return false
        val lower = text.lowercase()
        // Filter common printed clinic header / footer noise
        val ignoreNoise = listOf("clinic", "whatsapp", "tel:", "phone", "address", "dr.", "rx/", "date:")
        if (ignoreNoise.any { lower == it || lower.startsWith("010") || lower.startsWith("011") || lower.startsWith("012") }) {
            return false
        }
        return true
    }

    fun close() {
        recognizer.close()
    }
}
