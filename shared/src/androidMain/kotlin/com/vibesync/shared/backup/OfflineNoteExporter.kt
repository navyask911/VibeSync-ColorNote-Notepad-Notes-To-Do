package com.vibesync.shared.backup

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.vibesync.shared.data.ChecklistItem
import com.vibesync.shared.data.Note
import com.vibesync.shared.data.NoteType
import java.io.ByteArrayOutputStream

/** Export helpers are deliberately local and contain no networking or upload integration. */
object OfflineNoteExporter {
    fun plainText(note: Note, items: List<ChecklistItem>): String = buildString {
        appendLine(note.title.ifBlank { "Untitled note" })
        appendLine()
        if (note.type == NoteType.CHECKLIST) {
            items.sortedBy { it.sortOrder }.forEach { item ->
                appendLine("[${if (item.isChecked) "x" else " "}] ${item.content}")
            }
            if (items.isEmpty() && note.body.isNotBlank()) append(note.body)
        } else {
            append(note.body)
        }
    }

    fun markdown(note: Note, items: List<ChecklistItem>): String = buildString {
        append("# ")
        appendLine(note.title.ifBlank { "Untitled note" })
        appendLine()
        if (note.type == NoteType.CHECKLIST) {
            items.sortedBy { it.sortOrder }.forEach { item ->
                appendLine("- [${if (item.isChecked) "x" else " "}] ${item.content}")
            }
            if (items.isEmpty() && note.body.isNotBlank()) append(note.body)
        } else {
            append(note.body)
        }
    }

    /** Premium capability marker only; Phase 4 Step 2 owns all entitlement enforcement. */
    fun pdf(note: Note, items: List<ChecklistItem>): ByteArray {
        val content = plainText(note, items)
        val document = PdfDocument()
        val output = ByteArrayOutputStream()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 44f
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val lineHeight = 17f
        val wrapped = buildList {
            content.lines().forEach { line ->
                if (line.isEmpty()) {
                    add("")
                } else {
                    var remaining = line
                    while (remaining.isNotEmpty()) {
                        var end = remaining.length
                        while (end > 1 && bodyPaint.measureText(remaining, 0, end) > pageWidth - margin * 2) end--
                        add(remaining.substring(0, end))
                        remaining = remaining.substring(end)
                    }
                }
            }
        }
        var pageNumber = 1
        var page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas = page.canvas
        var y = 58f
        var firstLine = true
        try {
            wrapped.forEach { line ->
                if (y > pageHeight - margin) {
                    document.finishPage(page)
                    pageNumber++
                    page = document.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                    canvas = page.canvas
                    y = 58f
                    firstLine = false
                }
                canvas.drawText(line, margin, y, if (firstLine) titlePaint else bodyPaint)
                y += if (firstLine) 28f else lineHeight
                if (firstLine) firstLine = false
            }
            document.finishPage(page)
            document.writeTo(output)
            return output.toByteArray()
        } finally {
            document.close()
            output.close()
        }
    }
}
