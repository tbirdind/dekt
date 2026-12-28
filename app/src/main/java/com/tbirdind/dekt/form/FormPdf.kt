package com.tbirdind.dekt.form

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.tbirdind.dekt.core.Align
import com.tbirdind.dekt.core.Deck
import com.tbirdind.dekt.core.DeckFormat
import com.tbirdind.dekt.core.FormLayout
import com.tbirdind.dekt.core.Mark
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream

object FormPdf {
    private fun textPaint(size: Float, bold: Boolean) =
        Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG).apply {
            color = Color.BLACK
            textSize = size
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

    private fun pages(deck: Deck, official: Boolean) =
        FormLayout { text, size, bold -> textPaint(size, bold).measureText(text) }.pages(deck, official)

    /** The blank official sheet (300 dots per inch), or null when the app's own layout is used. */
    private fun sheet(context: Context, deck: Deck, official: Boolean, shrink: Int): Bitmap? {
        if (!official || deck.format != DeckFormat.SIXTY) return null
        val options = BitmapFactory.Options().apply { inSampleSize = shrink }
        return context.assets.open("official_sheet.png").use { BitmapFactory.decodeStream(it, null, options) }
    }

    fun bytes(context: Context, deck: Deck, official: Boolean): ByteArray {
        val pdf = PdfDocument()
        val sheet = sheet(context, deck, official, 1)
        try {
            pages(deck, official).forEachIndexed { i, marks ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(FormLayout.PAGE_W, FormLayout.PAGE_H, i + 1).create())
                draw(page.canvas, marks, sheet)
                pdf.finishPage(page)
            }
            return ByteArrayOutputStream().also { pdf.writeTo(it) }.toByteArray()
        } finally {
            pdf.close()
        }
    }

    fun preview(context: Context, deck: Deck, official: Boolean): List<Bitmap> {
        val sheet = sheet(context, deck, official, 2)
        return pages(deck, official).map { marks -> preview(marks, sheet) }
    }

    private fun preview(marks: List<Mark>, sheet: Bitmap?): Bitmap =
        Bitmap.createBitmap(FormLayout.PAGE_W * 2, FormLayout.PAGE_H * 2, Bitmap.Config.ARGB_8888).also { bitmap ->
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            canvas.scale(2f, 2f)
            draw(canvas, marks, sheet)
        }

    /** [activity] must be the activity on screen; Android's print window attaches to it. */
    fun print(activity: Context, deck: Deck, official: Boolean, jobName: String) {
        val data = bytes(activity, deck, official)
        val pageCount = pages(deck, official).size
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                old: PrintAttributes?, new: PrintAttributes?, cancel: CancellationSignal?, callback: PrintDocumentAdapter.LayoutResultCallback, extras: Bundle?
            ) {
                if (cancel?.isCanceled == true) { callback.onLayoutCancelled(); return }
                val info = PrintDocumentInfo.Builder("$jobName.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT).setPageCount(pageCount).build()
                callback.onLayoutFinished(info, old != new)
            }

            override fun onWrite(
                ranges: Array<out PageRange>?, destination: ParcelFileDescriptor, cancel: CancellationSignal?, callback: PrintDocumentAdapter.WriteResultCallback
            ) {
                try {
                    FileOutputStream(destination.fileDescriptor).use { it.write(data) }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        val paper = PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.NA_LETTER).build()
        (activity.getSystemService(Context.PRINT_SERVICE) as PrintManager).print(jobName, adapter, paper)
    }

    private fun draw(canvas: Canvas, marks: List<Mark>, sheet: Bitmap?) {
        sheet?.let {
            canvas.drawBitmap(it, null, RectF(0f, 0f, FormLayout.PAGE_W.toFloat(), FormLayout.PAGE_H.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        }
        val shape = Paint(Paint.ANTI_ALIAS_FLAG)
        for (m in marks) when (m) {
            is Mark.Text -> {
                val paint = textPaint(m.size, m.bold)
                paint.textAlign = when (m.align) {
                    Align.LEFT -> Paint.Align.LEFT
                    Align.CENTER -> Paint.Align.CENTER
                    Align.RIGHT -> Paint.Align.RIGHT
                }
                canvas.save()
                if (m.upward) canvas.rotate(-90f, m.x, m.y)
                canvas.drawText(m.text, m.x, m.y, paint)
                canvas.restore()
            }
            is Mark.Line -> {
                shape.style = Paint.Style.STROKE; shape.color = Color.BLACK; shape.strokeWidth = m.width
                canvas.drawLine(m.x1, m.y1, m.x2, m.y2, shape)
            }
            is Mark.Box -> {
                shape.style = if (m.shaded) Paint.Style.FILL else Paint.Style.STROKE
                shape.color = if (m.shaded) Color.rgb(225, 225, 225) else Color.BLACK
                shape.strokeWidth = 0.8f
                canvas.drawRect(m.x, m.y, m.x + m.w, m.y + m.h, shape)
            }
        }
    }
}
