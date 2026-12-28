package com.tbirdind.dekt.scan

import android.graphics.Bitmap
import android.graphics.Point
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tbirdind.dekt.core.TextLine
import com.tbirdind.dekt.core.TextWord
import kotlinx.coroutines.tasks.await
import kotlin.math.ceil
import kotlin.math.hypot

/** Reads all the text in a photo or camera frame, on the phone. */
class PhoneScanner {
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    /** Reads one camera frame. */
    suspend fun readFrame(frame: InputImage): List<TextLine> = lines(recognizer.process(frame).await(), 0, 0, 1f, 0)

    /**
     * Reads the whole photo, then overlapping close-ups. The smaller the titles are, the more
     * the close-ups are enlarged, because small letters are what the text reader misses most.
     */
    suspend fun read(photo: Bitmap): List<TextLine> {
        val out = ArrayList(lines(recognizer.process(InputImage.fromBitmap(photo, 0)).await(), 0, 0, 1f, 0))
        val letters = out.map { it.height }.sorted().let { if (it.isEmpty()) 14 else it[it.size / 2] }
        val zoom = (GOOD_LETTER_HEIGHT / letters).coerceIn(1f, 2.5f)
        var side = (TILE_SIZE / zoom).toInt()
        if (zoom == 1f && maxOf(photo.width, photo.height) <= side) return out

        fun count(length: Int) = if (length <= side) 1 else ceil((length - side) / (side * 0.72)).toInt() + 1
        while (count(photo.width) * count(photo.height) > MAX_TILES) side = (side * 1.1).toInt()
        val across = count(photo.width)
        val down = count(photo.height)
        val w = minOf(side, photo.width)
        val h = minOf(side, photo.height)
        var pass = 1
        for (row in 0 until down) for (col in 0 until across) {
            val x = if (across == 1) 0 else (photo.width - w) * col / (across - 1)
            val y = if (down == 1) 0 else (photo.height - h) * row / (down - 1)
            val tile = Bitmap.createBitmap(photo, x, y, w, h)
            val close = if (zoom > 1.05f) Bitmap.createScaledBitmap(tile, (w * zoom).toInt(), (h * zoom).toInt(), true) else tile
            out += lines(recognizer.process(InputImage.fromBitmap(close, 0)).await(), x, y, close.width.toFloat() / w, pass++)
            if (close !== tile) close.recycle()
            if (tile !== photo) tile.recycle()
        }
        return out
    }

    private fun lines(found: Text, dx: Int, dy: Int, zoom: Float, pass: Int): List<TextLine> {
        fun x(v: Int) = (v / zoom).toInt() + dx
        fun y(v: Int) = (v / zoom).toInt() + dy
        return found.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            val box = line.boundingBox ?: return@mapNotNull null
            val words = line.elements.mapNotNull { e -> e.boundingBox?.let { TextWord(e.text, x(it.left), y(it.top), x(it.right), y(it.bottom)) } }
            val height = (letterHeight(line.cornerPoints) ?: box.height().toFloat()) / zoom
            TextLine(line.text, x(box.left), y(box.top), x(box.right), y(box.bottom), height.toInt().coerceAtLeast(1), words, pass)
        }
    }

    /** The height of the letters themselves; a tilted line's box is much taller than that. */
    private fun letterHeight(corners: Array<Point>?): Float? {
        if (corners == null || corners.size < 4) return null
        val side = hypot((corners[3].x - corners[0].x).toFloat(), (corners[3].y - corners[0].y).toFloat())
        return side.takeIf { it > 0f }
    }

    private companion object {
        const val GOOD_LETTER_HEIGHT = 34f
        const val TILE_SIZE = 2000
        const val MAX_TILES = 30
    }
}
