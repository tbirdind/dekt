package com.tbirdind.dekt.scan

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tbirdind.dekt.core.TextLine
import kotlinx.coroutines.tasks.await

/** Reads all the text in a photo, on the phone. */
class PhoneScanner {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /** Reads the whole photo, then overlapping close-ups so small titles in spreads and binder pages are legible. */
    suspend fun read(photo: Bitmap): List<TextLine> {
        val lines = ArrayList(readPart(photo, 0, 0))
        if (maxOf(photo.width, photo.height) < 1600) return lines
        val across = if (photo.width >= photo.height) 3 else 2
        val down = if (photo.width >= photo.height) 2 else 3
        val w = (photo.width / across * 1.3f).toInt().coerceAtMost(photo.width)
        val h = (photo.height / down * 1.3f).toInt().coerceAtMost(photo.height)
        for (row in 0 until down) for (col in 0 until across) {
            val x = (photo.width - w) * col / (across - 1)
            val y = (photo.height - h) * row / (down - 1)
            val tile = Bitmap.createBitmap(photo, x, y, w, h)
            lines += readPart(tile, x, y)
            if (tile !== photo) tile.recycle()
        }
        return lines
    }

    private suspend fun readPart(bitmap: Bitmap, dx: Int, dy: Int): List<TextLine> =
        recognizer.process(InputImage.fromBitmap(bitmap, 0)).await().textBlocks.flatMap { it.lines }.mapNotNull { line ->
            line.boundingBox?.let { TextLine(line.text, it.left + dx, it.top + dy, it.right + dx, it.bottom + dy) }
        }
}
