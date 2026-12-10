package com.learn.deutsch.features.conversation.exam

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import java.io.File

/** What goes into the PDF marksheet, in order (the texts already translated by the screen). */
sealed interface PdfBlock {
    data class Title(val text: String) : PdfBlock
    data class Heading(val text: String) : PdfBlock
    data class Line(val text: String, val bold: Boolean = false, val small: Boolean = false) : PdfBlock
    /** A section score: its label and a bar filled to [percent]. */
    data class Bar(val label: String, val percent: Int) : PdfBlock
}

/**
 * Writes [blocks] as an A4 PDF to the app's cache (exports/[fileName]); long texts wrap and new
 * pages start as needed. Android's own PdfDocument, so no library is needed.
 */
internal fun writePdf(context: Context, blocks: List<PdfBlock>, fileName: String): File {
    val doc = PdfDocument()
    val width = 595 // A4 in points
    val height = 842
    val margin = 40f
    val textWidth = (width - 2 * margin).toInt()
    var pageNumber = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, pageNumber).create())
    var y = margin

    fun ensure(space: Float) {
        if (y + space <= height - margin) return
        doc.finishPage(page)
        page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, ++pageNumber).create())
        y = margin
    }

    fun text(value: String, size: Float, bold: Boolean = false, color: Int = Color.BLACK) {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            typeface = Typeface.create(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
        val layout = StaticLayout.Builder.obtain(value, 0, value.length, paint, textWidth).build()
        ensure(layout.height.toFloat())
        page.canvas.save()
        page.canvas.translate(margin, y)
        layout.draw(page.canvas)
        page.canvas.restore()
        y += layout.height + 4
    }

    val accent = Color.rgb(0x41, 0x5F, 0x91) // the app's primary colour
    blocks.forEach { block ->
        when (block) {
            is PdfBlock.Title -> text(block.text, 20f, bold = true, color = accent)
            is PdfBlock.Heading -> {
                y += 10
                text(block.text, 14f, bold = true, color = accent)
            }
            is PdfBlock.Line -> text(block.text, if (block.small) 9f else 11f, block.bold, if (block.small) Color.DKGRAY else Color.BLACK)
            is PdfBlock.Bar -> {
                text("${block.label}: ${block.percent} %", 11f)
                ensure(12f)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                paint.color = Color.rgb(0xE0, 0xE2, 0xEC)
                page.canvas.drawRect(margin, y, margin + textWidth, y + 8, paint)
                paint.color = when {
                    block.percent >= 75 -> accent
                    block.percent >= 60 -> Color.rgb(0x70, 0x55, 0x75)
                    else -> Color.rgb(0xBA, 0x1A, 0x1A)
                }
                page.canvas.drawRect(margin, y, margin + textWidth * block.percent.coerceIn(0, 100) / 100f, y + 8, paint)
                y += 16
            }
        }
    }
    doc.finishPage(page)
    val file = File(File(context.cacheDir, "exports").apply { mkdirs() }, fileName)
    file.outputStream().use(doc::writeTo)
    doc.close()
    return file
}

/** Opens Android's share menu for [file]: save to Files, print, email, … */
internal fun sharePdf(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/pdf")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, file.name))
}
