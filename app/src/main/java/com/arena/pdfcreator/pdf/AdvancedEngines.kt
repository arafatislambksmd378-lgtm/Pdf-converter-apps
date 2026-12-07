package com.arena.pdfcreator.pdf

import com.arena.pdfcreator.core.CancellationToken
import com.arena.pdfcreator.core.ProgressListener
import com.arena.pdfcreator.core.ProcessingProgress
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.tom_roush.pdfbox.multipdf.LayerUtility
import com.tom_roush.pdfbox.multipdf.Overlay
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDCheckBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDComboBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDListBox
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDRadioButton
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTerminalField
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDTextField
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import java.io.File

/** Writes a document outline (bookmarks) from a title/page list. */
class BookmarkEngine {

    fun writeBookmarks(input: File, output: File, entries: List<Pair<String, Int>>): PdfOperationResult {
        val doc = PdfIo.open(input)
        try {
            val outline = PDDocumentOutline()
            doc.documentCatalog.documentOutline = outline
            entries.sortedBy { it.second }.forEach { (title, pageIndex) ->
                if (pageIndex !in 0 until doc.numberOfPages) return@forEach
                val item = PDOutlineItem()
                // PDF outline titles are UTF-16 text, not glyphs, so Bengali /
                // Arabic titles survive as-is. The old Latin-1 sanitising turned
                // every non-Latin character into '?' for no reason.
                item.title = title
                val destination = PDPageFitDestination()
                destination.page = doc.getPage(pageIndex)
                item.destination = destination
                outline.addLast(item)
            }
            PdfIo.saveTo(doc, output)
            return PdfOperationResult(listOf(output), doc.numberOfPages, input.length(), output.length())
        } finally {
            runCatching { doc.close() }
        }
    }

    fun readBookmarks(input: File): List<Pair<String, Int>> {
        val doc = PdfIo.open(input)
        try {
            val outline = doc.documentCatalog.documentOutline ?: return emptyList()
            val result = mutableListOf<Pair<String, Int>>()
            var child = outline.firstChild
            while (child != null) {
                val page = runCatching { child.findDestinationPage(doc) }.getOrNull()
                val pageIndex = if (page == null) 0 else doc.pages.toList().indexOfFirst { it.cosObject == page.cosObject }
                result.add(child.title to pageIndex.coerceAtLeast(0))
                child = child.nextSibling
            }
            return result
        } finally {
            runCatching { doc.close() }
        }
    }
}

/** Overlay / watermark composition using the library's Overlay helper. */
class OverlayEngine {

    fun overlay(
        base: File,
        top: File,
        output: File,
        progress: ProgressListener = ProgressListener { },
        cancellation: CancellationToken = CancellationToken()
    ): PdfOperationResult {
        val target = PdfIo.open(base)
        val overlayDoc = PdfIo.open(top)
        try {
            val overlay = Overlay()
            overlay.setInputPDF(target)
            overlay.setDefaultOverlayPDF(overlayDoc)
            overlay.setOverlayPosition(Overlay.Position.FOREGROUND)
            progress.onProgress(ProcessingProgress(0, 1, "overlay"))
            val result = overlay.overlay(emptyMap())
            PdfIo.saveTo(result, output)
            cancellation.checkCancelled()
            progress.onProgress(ProcessingProgress(1, 1, "overlay"))
            return PdfOperationResult(listOf(output), result.numberOfPages, base.length(), output.length())
        } finally {
            runCatching { target.close() }
            runCatching { overlayDoc.close() }
        }
    }

    /** Stamps every page of [top] onto [base] page 1 (used for letterhead). */
    fun stampFirstPage(base: File, top: File, output: File): PdfOperationResult {
        val target = PdfIo.open(base)
        val source = PdfIo.open(top)
        try {
            val layer = LayerUtility(target)
            val form = layer.importPageAsForm(source, 0)
            val page = target.getPage(0)
            PDPageContentStream(target, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.saveGraphicsState()
                cs.drawForm(form)
                cs.restoreGraphicsState()
            }
            PdfIo.saveTo(target, output)
            return PdfOperationResult(listOf(output), target.numberOfPages, base.length(), output.length())
        } finally {
            runCatching { target.close() }
            runCatching { source.close() }
        }
    }
}

/** Reads and fills AcroForm fields. */
class FormEngine {

    fun fieldNames(input: File): List<String> {
        val doc = PdfIo.open(input)
        try {
            val form: PDAcroForm = doc.documentCatalog.acroForm ?: return emptyList()
            return runCatching { form.fieldTree.map { it.fullyQualifiedName } }.getOrDefault(emptyList())
        } finally {
            runCatching { doc.close() }
        }
    }

    fun fill(input: File, output: File, values: Map<String, String>): PdfOperationResult {
        val doc = PdfIo.open(input)
        try {
            val form: PDAcroForm = doc.documentCatalog.acroForm
                ?: throw PdfFileException(com.arena.pdfcreator.core.AppErrorCode.NOT_SUPPORTED, "No form")
            values.forEach { (name, value) ->
                val field: PDField? = form.getField(name)
                when (field) {
                    is PDTextField -> runCatching { field.value = value }
                    is PDCheckBox -> runCatching {
                        if (value.equals("true", true) || value == "1") field.check() else field.unCheck()
                    }
                    is PDComboBox -> runCatching { field.setValue(value) }
                    is PDListBox -> runCatching { field.setValue(listOf(value)) }
                    else -> Unit
                }
            }
            runCatching { form.refreshAppearances() }
            PdfIo.saveTo(doc, output)
            return PdfOperationResult(listOf(output), doc.numberOfPages, input.length(), output.length())
        } finally {
            runCatching { doc.close() }
        }
    }
}
