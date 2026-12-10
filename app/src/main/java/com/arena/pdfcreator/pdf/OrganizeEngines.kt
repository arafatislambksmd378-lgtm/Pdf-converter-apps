package com.arena.pdfcreator.pdf

import com.arena.pdfcreator.core.CancellationToken
import com.arena.pdfcreator.core.ProgressListener
import com.arena.pdfcreator.core.ProcessingProgress
import com.arena.pdfcreator.core.pdf.PageRange
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import java.io.File

/** Merge several PDFs, preserving original page content byte for byte. */
class MergePdfEngine {
    data class Request(
        val inputs: List<File>,
        val outputFile: File,
        val createBookmarks: Boolean = false
    )

    fun merge(
        request: Request,
        progress: ProgressListener = ProgressListener { },
        cancellation: CancellationToken = CancellationToken()
    ): PdfOperationResult {
        require(request.inputs.isNotEmpty()) { "No PDF selected" }
        request.inputs.forEach { file ->
            if (!PdfIo.looksLikePdf(file)) {
                throw PdfFileException(com.arena.pdfcreator.core.AppErrorCode.INVALID_PDF, file.name)
            }
        }
        val output = request.outputFile
        output.parentFile?.mkdirs()
        val merger = PDFMergerUtility()
        merger.destinationFileName = output.absolutePath
        request.inputs.forEachIndexed { index, file ->
            cancellation.checkCancelled()
            merger.addSource(file)
            progress.onProgress(ProcessingProgress(index + 1, request.inputs.size, "merge ${index + 1}"))
        }
        merger.mergeDocuments(PdfIo.memoryUsage())
        if (!output.exists() || output.length() == 0L) {
            throw PdfFileException(com.arena.pdfcreator.core.AppErrorCode.OUTPUT_WRITE_FAILED, output.name)
        }

        var totalPages = 0
        if (request.createBookmarks) {
            totalPages = addBookmarks(output, request.inputs)
        } else {
            totalPages = PdfIo.pageCount(output)
        }

        return PdfOperationResult(
            outputFiles = listOf(output),
            pageCount = totalPages,
            originalSizeBytes = request.inputs.sumOf { it.length() },
            outputSizeBytes = output.length()
        )
    }

    /** Rebuilds a document with a bookmark per source file. */
    private fun addBookmarks(merged: File, inputs: List<File>): Int {
        val doc = PdfIo.open(merged)
        try {
            val outline = PDDocumentOutline()
            doc.documentCatalog.documentOutline = outline
            var pageIndex = 0
            inputs.forEachIndexed { i, src ->
                val srcPages = runCatching { PdfIo.pageCount(src) }.getOrDefault(0)
                val item = PDOutlineItem()
                item.title = src.nameWithoutExtension.ifBlank { "Part ${i + 1}" }
                if (pageIndex < doc.numberOfPages) {
                    val dest = com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageFitDestination()
                    dest.page = doc.getPage(pageIndex)
                    item.destination = dest
                }
                outline.addLast(item)
                pageIndex += srcPages
            }
            PdfIo.saveTo(doc, merged)
            return doc.numberOfPages
        } finally {
            runCatching { doc.close() }
        }
    }
}

/** Split / extract pages. Produces real documents on disk. */
class SplitPdfEngine {
    enum class Mode {
        EVERY_PAGE,
        AFTER_SELECTED,
        CUSTOM_RANGES,
        EVERY_N,
        EXTRACT_SELECTED,
        EXTRACT_ODD,
        EXTRACT_EVEN,
        EQUAL_PARTS
    }

    data class Request(
        val input: File,
        val outputDir: File,
        val mode: Mode,
        val pageCount: Int = 0,
        val chunkSize: Int = 1,
        val equalParts: Int = 2,
        val selectedPages: List<Int> = emptyList(),
        val rangeSpec: String = "",
        val baseName: String = ""
    )

    fun split(
        request: Request,
        progress: ProgressListener = ProgressListener { },
        cancellation: CancellationToken = CancellationToken()
    ): PdfOperationResult {
        val doc = PdfIo.open(request.input)
        try {
            val total = doc.numberOfPages
            require(total > 0) { "Empty PDF" }
            val base = request.baseName.ifBlank { request.input.nameWithoutExtension }
            val groups: List<Pair<String, List<Int>>> = when (request.mode) {
                Mode.EVERY_PAGE -> PageRange.all(total).map { listOf(it) }.mapIndexed { i, pages -> "page_${i + 1}" to pages }
                Mode.EVERY_N -> PageRange.chunks(total, request.chunkSize.coerceAtLeast(1))
                    .mapIndexed { i, pages -> "part_${i + 1}" to pages }
                Mode.EQUAL_PARTS -> PageRange.equalParts(total, request.equalParts.coerceAtLeast(1))
                    .mapIndexed { i, pages -> "part_${i + 1}" to pages }
                Mode.EXTRACT_SELECTED -> listOf("extract" to request.selectedPages.sorted().distinct())
                Mode.EXTRACT_ODD -> listOf("odd_pages" to PageRange.odd(total))
                Mode.EXTRACT_EVEN -> listOf("even_pages" to PageRange.even(total))
                Mode.CUSTOM_RANGES -> parseNamedRanges(request.rangeSpec, total)
                Mode.AFTER_SELECTED -> splitAfterSelected(request.selectedPages.sorted().distinct(), total)
            }
            require(groups.isNotEmpty()) { "No pages selected" }
            groups.forEach { it.second.forEach { p -> require(p in 0 until total) { "Page $p out of range" } }; require(it.second.isNotEmpty()) }

            val outputs = mutableListOf<File>()
            groups.forEachIndexed { index, (name, pages) ->
                cancellation.checkCancelled()
                val target = OutputNaming.uniqueFile(request.outputDir, "${base}_$name")
                PdfIo.newDocument().use { out ->
                    pages.forEach { pageIndex -> out.importPage(doc.getPage(pageIndex)) }
                    PdfIo.saveTo(out, target)
                }
                outputs.add(target)
                progress.onProgress(ProcessingProgress(index + 1, groups.size, "part ${index + 1}"))
            }
            val pageTotal = groups.sumOf { it.second.size }
            return PdfOperationResult(
                outputFiles = outputs,
                pageCount = pageTotal,
                originalSizeBytes = request.input.length(),
                outputSizeBytes = outputs.sumOf { it.length() }
            )
        } finally {
            runCatching { doc.close() }
        }
    }

    private fun splitAfterSelected(selected: List<Int>, total: Int): List<Pair<String, List<Int>>> {
        val cuts = selected.map { it + 1 }.filter { it in 1 until total }.toSet()
        val result = mutableListOf<Pair<String, List<Int>>>()
        var start = 0
        for (cut in (cuts.toList() + total).sorted()) {
            if (cut > start) {
                result.add("part_${result.size + 1}" to (start until cut).toList())
            }
            start = cut
        }
        return result
    }

    private fun parseNamedRanges(spec: String, total: Int): List<Pair<String, List<Int>>> {
        if (spec.isBlank()) return emptyList()
        return spec.split(',', ';').mapNotNull { token ->
            val t = token.trim()
            if (t.isEmpty()) null else {
                val pages = PageRange.parse(t, total)
                if (pages.isEmpty()) null else "range_" to pages
            }
        }.mapIndexed { index, pair -> "range_${index + 1}" to pair.second }
    }
}

/** Remove, rearrange, extract, rotate, duplicate, insert pages. */
class PageOpsEngine {
    enum class Op { REMOVE, REORDER, EXTRACT, ROTATE, DUPLICATE, INSERT_BLANK, INSERT_FROM_PDF }

    data class Request(
        val input: File,
        val outputFile: File,
        val op: Op,
        val pages: List<Int> = emptyList(),
        val rotateDegrees: Int = 90,
        val blankCount: Int = 1,
        val blankAfterPage: Int = -1,
        val secondInput: File? = null,
        val insertAt: Int = -1,
        val secondPages: List<Int> = emptyList()
    )

    fun execute(
        request: Request,
        progress: ProgressListener = ProgressListener { },
        cancellation: CancellationToken = CancellationToken()
    ): PdfOperationResult {
        val doc = PdfIo.open(request.input)
        try {
            val total = doc.numberOfPages
            when (request.op) {
                Op.REMOVE -> {
                    val toRemove = request.pages.filter { it in 0 until total }.sortedDescending()
                    require(toRemove.size < total) { "Cannot remove every page" }
                    toRemove.forEach { doc.removePage(it) }
                    PdfIo.saveTo(doc, request.outputFile)
                    return result(request, doc.numberOfPages)
                }
                Op.REORDER -> {
                    val order = request.pages.filter { it in 0 until total }
                    require(order.isNotEmpty()) { "No pages selected" }
                    PdfIo.newDocument().use { out ->
                        order.forEach { out.importPage(doc.getPage(it)) }
                        PdfIo.saveTo(out, request.outputFile)
                    }
                    return result(request, order.size)
                }
                Op.EXTRACT -> {
                    val pages = request.pages.filter { it in 0 until total }
                    require(pages.isNotEmpty()) { "No pages selected" }
                    PdfIo.newDocument().use { out ->
                        pages.forEach { out.importPage(doc.getPage(it)) }
                        PdfIo.saveTo(out, request.outputFile)
                    }
                    return result(request, pages.size)
                }
                Op.ROTATE -> {
                    val targets = request.pages.ifEmpty { PageRange.all(total) }
                    targets.filter { it in 0 until total }.forEach {
                        PdfIo.rotatePage(doc.getPage(it), request.rotateDegrees)
                    }
                    PdfIo.saveTo(doc, request.outputFile)
                    return result(request, doc.numberOfPages)
                }
                Op.DUPLICATE -> {
                    val targets = request.pages.ifEmpty { PageRange.all(total) }
                    targets.filter { it in 0 until total }.forEach { index ->
                        cancellation.checkCancelled()
                        // importPage already appends the copy to the page tree; calling
                        // addPage again would leave the same page in the tree twice and
                        // grow the document by two pages per duplicate.
                        doc.importPage(doc.getPage(index))
                    }
                    PdfIo.saveTo(doc, request.outputFile)
                    return result(request, doc.numberOfPages)
                }
                Op.INSERT_BLANK -> {
                    val at = request.blankAfterPage.coerceIn(0, total)
                    val template = if (total > 0) doc.getPage((at - 1).coerceAtLeast(0)) else null
                    val box = template?.mediaBox ?: PDRectangle(PDRectangle.A4.width, PDRectangle.A4.height)
                    repeat(request.blankCount.coerceAtLeast(1)) { offset ->
                        val blank = PDPage(PDRectangle(box.width, box.height))
                        insertPage(doc, blank, at + offset)
                    }
                    PdfIo.saveTo(doc, request.outputFile)
                    return result(request, doc.numberOfPages)
                }
                Op.INSERT_FROM_PDF -> {
                    val second = request.secondInput ?: throw IllegalArgumentException("No second document")
                    val other = PdfIo.open(second)
                    try {
                        val at = request.insertAt.coerceIn(0, total)
                        val source = request.secondPages.ifEmpty { PageRange.all(other.numberOfPages) }
                        var cursor = at
                        source.filter { it in 0 until other.numberOfPages }.forEach { index ->
                            cancellation.checkCancelled()
                            importPageAt(doc, other.getPage(index), cursor)
                            cursor++
                        }
                        PdfIo.saveTo(doc, request.outputFile)
                        return result(request, doc.numberOfPages)
                    } finally {
                        runCatching { other.close() }
                    }
                }
            }
        } finally {
            runCatching { doc.close() }
        }
    }

    private fun insertPage(doc: PDDocument, page: PDPage, index: Int) {
        val tree = doc.pages
        if (index >= tree.count) tree.add(page) else tree.insertBefore(page, tree[index])
    }

    /**
     * Copies a page from another document into [doc] and leaves it at [index].
     *
     * `importPage` appends the new page to the page tree itself, so passing its
     * result straight to `insertBefore` would put the same page node in the tree
     * twice — once at the requested position and once at the end. The appended
     * node is detached first, then inserted where the caller wants it.
     */
    private fun importPageAt(doc: PDDocument, page: PDPage, index: Int): PDPage {
        val imported = doc.importPage(page)
        doc.pages.remove(imported)
        insertPage(doc, imported, index)
        return imported
    }

    private fun result(request: Request, pages: Int) = PdfOperationResult(
        outputFiles = listOf(request.outputFile),
        pageCount = pages,
        originalSizeBytes = request.input.length(),
        outputSizeBytes = request.outputFile.length()
    )
}
