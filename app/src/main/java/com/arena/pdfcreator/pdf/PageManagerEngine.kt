package com.arena.pdfcreator.pdf

import com.arena.pdfcreator.core.AppErrorCode
import com.arena.pdfcreator.core.CancellationToken
import com.arena.pdfcreator.core.ProgressListener
import com.arena.pdfcreator.core.ProcessingProgress
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageTree
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDDocumentOutline
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import java.io.File

/**
 * One entry of a page plan: what the final document must contain, in order.
 *
 * The plan is a pure value the UI can mutate freely (delete, insert, reorder) and
 * only turns into bytes when the user saves, so no PDF is rewritten while the
 * user is still editing.
 */
sealed interface PagePlanEntry {
    /** A page of the document being managed, by its original 0-based index. */
    data class Source(val pageIndex: Int) : PagePlanEntry

    /** A page imported from another PDF the user picked. */
    data class Foreign(val file: File, val pageIndex: Int) : PagePlanEntry

    /** A new blank page with an explicit media box, in points. */
    data class Blank(val widthPt: Float, val heightPt: Float) : PagePlanEntry
}

/**
 * Applies a [PagePlanEntry] list to an existing PDF: deletes, inserts (blank or
 * from another document) and reordering in one pass.
 *
 * How it preserves the document:
 *
 *  * The source document is opened once and **mutated in place**, then written to
 *    a new file. Surviving pages keep their original page objects, so their
 *    content streams, resources, embedded images, fonts, annotations and page
 *    geometry are copied byte for byte — nothing is rasterized or recompressed.
 *  * Only the page **tree** is rewritten (the `/Kids` array of the root `/Pages`
 *    node), which is what expresses order and membership. Inheritable page
 *    attributes (`/MediaBox`, `/CropBox`, `/Resources`, `/Rotate`) are
 *    materialised onto each surviving page first, because re-parenting a page to
 *    the root would otherwise lose values it inherited from an intermediate node.
 *  * The document catalog is untouched, so metadata, AcroForm fields, page labels,
 *    embedded files and named destinations survive as they are.
 *  * Bookmarks survive with their exact destinations. They are only rebuilt when
 *    pages were actually deleted, and then only to drop entries whose target page
 *    no longer exists (their children are promoted, so the rest of the outline is
 *    kept). When nothing is deleted the original outline object is left alone.
 *  * Inserted pages come from another document through `importPage`, which copies
 *    the page dictionary and content stream; that source stays open until the
 *    output is written, which is the contract PDFBox requires.
 *
 * The source file on disk is never modified: callers pass an app-owned working
 * copy and a separate output path.
 */
class PageManagerEngine {

    data class Request(
        val input: File,
        val plan: List<PagePlanEntry>,
        val outputFile: File
    )

    fun apply(
        request: Request,
        progress: ProgressListener = ProgressListener { },
        cancellation: CancellationToken = CancellationToken()
    ): PdfOperationResult {
        if (request.plan.isEmpty()) {
            throw PdfFileException(AppErrorCode.NO_PAGES_SELECTED, "The page plan is empty")
        }
        val doc = PdfIo.open(request.input)
        val foreignDocs = LinkedHashMap<String, PDDocument>()
        try {
            val sourcePages = doc.pages.toList()
            val total = sourcePages.size
            if (total == 0) {
                throw PdfFileException(AppErrorCode.INVALID_PDF, "${request.input.name} has no pages")
            }
            validate(request.plan, total, request.input)

            // Room for the rewritten document plus PDFBox scratch space. A reading
            // of 0 means the platform could not answer and is treated as unknown.
            val free = PdfIo.freeSpaceBytes(request.outputFile.parentFile ?: request.input.parentFile)
            val needed = request.input.length() + 32L * 1024 * 1024
            if (free in 1 until needed) {
                throw PdfFileException(
                    AppErrorCode.INSUFFICIENT_STORAGE,
                    "Saving needs about ${needed / (1024 * 1024)} MB, only ${free / (1024 * 1024)} MB is free"
                )
            }

            val finalPages = ArrayList<PDPage>(request.plan.size)
            val usedSourcePages = HashSet<Int>()
            request.plan.forEachIndexed { position, entry ->
                cancellation.checkCancelled()
                finalPages += when (entry) {
                    is PagePlanEntry.Source -> {
                        val page = sourcePages[entry.pageIndex]
                        // A page object may appear in the tree only once, so a plan
                        // that uses the same source page twice gets a real copy.
                        if (usedSourcePages.add(entry.pageIndex)) page else doc.importPage(page)
                    }
                    is PagePlanEntry.Foreign -> {
                        val other = foreignDocs.getOrPut(entry.file.absolutePath) { PdfIo.open(entry.file) }
                        if (entry.pageIndex !in 0 until other.numberOfPages) {
                            throw PdfFileException(
                                AppErrorCode.NO_PAGES_SELECTED,
                                "${entry.file.name} has no page ${entry.pageIndex + 1}"
                            )
                        }
                        val page = other.getPage(entry.pageIndex)
                        materializeInherited(page)
                        doc.importPage(page)
                    }
                    is PagePlanEntry.Blank -> {
                        val width = entry.widthPt.takeIf { it > 0f } ?: PDRectangle.A4.width
                        val height = entry.heightPt.takeIf { it > 0f } ?: PDRectangle.A4.height
                        PDPage(PDRectangle(width, height)).also { doc.addPage(it) }
                    }
                }
                progress.onProgress(
                    ProcessingProgress(position + 1, request.plan.size, "page ${position + 1} of ${request.plan.size}")
                )
            }

            val kept = request.plan.filterIsInstance<PagePlanEntry.Source>()
                .map { sourcePages[it.pageIndex] }
                .toSet()
            val deletedCount = total - kept.size
            kept.forEach { materializeInherited(it) }
            if (deletedCount > 0) {
                pruneOutline(doc, kept.map { it.cosObject }.toSet())
            }
            rewritePageTree(doc, finalPages)

            // Foreign sources must stay open until the output has been written.
            PdfIo.saveTo(doc, request.outputFile)

            return PdfOperationResult(
                outputFiles = listOf(request.outputFile),
                pageCount = finalPages.size,
                originalSizeBytes = request.input.length(),
                outputSizeBytes = request.outputFile.length()
            )
        } finally {
            foreignDocs.values.forEach { runCatching { it.close() } }
            runCatching { doc.close() }
        }
    }

    private fun validate(plan: List<PagePlanEntry>, total: Int, input: File) {
        plan.forEach { entry ->
            when (entry) {
                is PagePlanEntry.Source -> if (entry.pageIndex !in 0 until total) {
                    throw PdfFileException(
                        AppErrorCode.NO_PAGES_SELECTED,
                        "${input.name} has no page ${entry.pageIndex + 1} (it has $total)"
                    )
                }
                is PagePlanEntry.Foreign -> {
                    if (!entry.file.isFile) {
                        throw PdfFileException(AppErrorCode.FILE_NOT_FOUND, entry.file.name)
                    }
                    if (!PdfIo.looksLikePdf(entry.file)) {
                        throw PdfFileException(AppErrorCode.INVALID_PDF, entry.file.name)
                    }
                }
                is PagePlanEntry.Blank -> {
                    if (entry.widthPt <= 0f || entry.heightPt <= 0f) {
                        throw PdfFileException(
                            AppErrorCode.UNSUPPORTED_FORMAT,
                            "Blank page size must be positive (${entry.widthPt}×${entry.heightPt} pt)"
                        )
                    }
                }
            }
        }
    }

    /** Page attributes that a page may inherit from an intermediate tree node. */
    private val inheritableAttributes = listOf(COSName.MEDIA_BOX, COSName.CROP_BOX, COSName.RESOURCES, COSName.ROTATE)

    /**
     * Copies inherited attributes onto the page dictionary itself. Required before
     * a page is re-parented to the root node, otherwise a page that inherited its
     * `/MediaBox` or `/Resources` would lose them and render blank or wrong-sized.
     */
    private fun materializeInherited(page: PDPage) {
        val node = page.cosObject
        inheritableAttributes.forEach { key ->
            if (!node.containsKey(key)) {
                val inherited = runCatching { PDPageTree.getInheritableAttribute(node, key) }.getOrNull()
                if (inherited != null) node.setItem(key, inherited)
            }
        }
    }

    /** Replaces the page tree with a flat node holding [pages] in order. */
    private fun rewritePageTree(doc: PDDocument, pages: List<PDPage>) {
        val tree = doc.pages
        val root = tree.cosObject
        val kids = COSArray()
        pages.forEach { page ->
            val node = page.cosObject
            node.setItem(COSName.PARENT, root)
            kids.add(node)
        }
        root.setItem(COSName.KIDS, kids)
        root.setInt(COSName.COUNT, pages.size)
    }

    /**
     * Rebuilds the outline without entries that pointed at deleted pages.
     *
     * [kept] holds the COS dictionaries of the surviving pages; comparison is by
     * dictionary identity, which is how PDFBox itself identifies pages within one
     * parsed document. Children of a dropped entry are promoted to its parent so
     * the remaining structure survives.
     */
    private fun pruneOutline(doc: PDDocument, kept: Set<COSDictionary>) {
        val outline = runCatching { doc.documentCatalog.documentOutline }.getOrNull() ?: return
        val rebuilt = PDDocumentOutline()
        var copied = 0

        fun copyChildren(from: PDOutlineNode, to: PDOutlineNode) {
            val children = runCatching { from.children().toList() }.getOrDefault(emptyList())
            children.forEach { item ->
                val page = runCatching { item.findDestinationPage(doc) }.getOrNull()
                if (page == null || kept.contains(page.cosObject)) {
                    val copy = PDOutlineItem()
                    copy.title = runCatching { item.title }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Bookmark"
                    val original = runCatching { item.destination }.getOrNull()
                    when {
                        // Keep the original destination (zoom / fit type) when it exists.
                        original != null -> copy.destination = original
                        page != null -> copy.setDestination(page)
                        else -> runCatching { item.action?.let { copy.action = it } }
                    }
                    to.addLast(copy)
                    copied++
                    copyChildren(item, copy)
                } else {
                    copyChildren(item, to)
                }
            }
        }

        copyChildren(outline, rebuilt)
        if (copied == 0) {
            runCatching { doc.documentCatalog.documentOutline = null }
        } else {
            runCatching { doc.documentCatalog.documentOutline = rebuilt }
        }
    }
}
