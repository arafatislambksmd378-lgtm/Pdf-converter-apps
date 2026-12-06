package com.arena.pdfcreator.pdf

import com.arena.pdfcreator.core.CancellationToken
import com.arena.pdfcreator.core.ProgressListener
import com.arena.pdfcreator.core.ProgressListener as Listener
import com.arena.pdfcreator.core.ProcessingProgress
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.form.PDAcroForm
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File
import java.io.FileOutputStream

/** Text extraction and image extraction, both offline. */
class ExtractEngine {

    data class TextRequest(val input: File, val outputFile: File, val password: String = "")
    data class ImageRequest(val input: File, val outputDir: File, val baseName: String = "", val minBytes: Long = 1024)

    fun toText(request: TextRequest, progress: Listener = Listener { }): PdfOperationResult {
        val doc = PdfIo.open(request.input)
        try {
            val stripper = PDFTextStripper()
            val text = stripper.getText(doc)
            val file = request.outputFile
            file.parentFile?.mkdirs()
            file.writeText(text)
            return PdfOperationResult(
                outputFiles = listOf(file),
                pageCount = doc.numberOfPages,
                originalSizeBytes = request.input.length(),
                outputSizeBytes = file.length()
            )
        } finally {
            runCatching { doc.close() }
        }
    }

    fun extractImages(
        request: ImageRequest,
        progress: Listener = Listener { },
        cancellation: CancellationToken = CancellationToken()
    ): PdfOperationResult {
        val doc = PdfIo.open(request.input)
        val outputs = mutableListOf<File>()
        try {
            request.outputDir.mkdirs()
            val base = request.baseName.ifBlank { request.input.nameWithoutExtension }
            val seen = HashSet<String>()
            var pageIndex = 0
            for (page in doc.pages) {
                cancellation.checkCancelled()
                pageIndex++
                val resources: PDResources = page.resources
                val names = runCatching { resources.xObjectNames }.getOrDefault(emptySet())
                for (name: COSName in names) {
                    val xObject = runCatching {
                        if (resources.isImageXObject(name)) resources.getXObject(name) as? PDImageXObject else null
                    }.getOrNull() ?: continue
                    val stamp = "${xObject.cosObject.hashCode()}-${xObject.width}x${xObject.height}"
                    if (!seen.add(stamp)) continue
                    val ext = when {
                        xObject.suffix != null && xObject.suffix.isNotBlank() -> xObject.suffix.lowercase()
                        else -> "png"
                    }
                    if (ext !in setOf("jpg", "jpeg", "png", "tif", "tiff", "jb2", "bmp")) {
                        // Unsupported encodings are exported as PNG through lossless rendering.
                        val bmp = runCatching { xObject.image }.getOrNull() ?: continue
                        val file = OutputNaming.uniqueFile(request.outputDir, "${base}_img_${outputs.size + 1}", "png")
                        FileOutputStream(file).use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                        outputs.add(file)
                        continue
                    }
                    val file = OutputNaming.uniqueFile(request.outputDir, "${base}_img_${outputs.size + 1}", ext)
                    FileOutputStream(file).use { out ->
                        xObject.cosObject.createInputStream().use { input -> input.copyTo(out) }
                    }
                    if (file.length() < request.minBytes) {
                        file.delete()
                    } else {
                        outputs.add(file)
                    }
                }
                progress.onProgress(ProcessingProgress(pageIndex, doc.numberOfPages, "page $pageIndex"))
            }
        } finally {
            runCatching { doc.close() }
        }
        return PdfOperationResult(
            outputFiles = outputs,
            pageCount = doc.numberOfPages,
            originalSizeBytes = request.input.length(),
            outputSizeBytes = outputs.sumOf { it.length() }
        )
    }

    /** Flattens form fields so annotations become page content. */
    fun flatten(input: File, output: File): PdfOperationResult {
        val doc = PdfIo.open(input)
        try {
            val form: PDAcroForm? = doc.documentCatalog.acroForm
            form?.flatten()
            PdfIo.saveTo(doc, output)
            return PdfOperationResult(listOf(output), doc.numberOfPages, input.length(), output.length())
        } finally {
            runCatching { doc.close() }
        }
    }
}
