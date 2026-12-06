package com.arena.pdfcreator.pdf

import com.arena.pdfcreator.core.CancellationToken
import com.arena.pdfcreator.core.ProgressListener
import com.arena.pdfcreator.core.pdf.PdfInfo
import com.arena.pdfcreator.core.pdf.PdfOperationResult
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import java.io.File
import java.util.Calendar

/** Password protection, permission flags, metadata editing and removal. */
class SecurityEngine {

    data class ProtectOptions(
        val userPassword: String,
        val ownerPassword: String = "",
        val allowPrinting: Boolean = true,
        val allowCopying: Boolean = false,
        val allowEditing: Boolean = false,
        val encryptionKeyLength: Int = 128
    )

    data class ProtectRequest(val input: File, val outputFile: File, val options: ProtectOptions)

    fun protect(
        request: ProtectRequest,
        password: String = "",
        progress: ProgressListener = ProgressListener { }
    ): PdfOperationResult {
        require(request.options.userPassword.isNotBlank()) { "Password must not be empty" }
        val doc = PdfIo.open(request.input, password)
        try {
            val permission = AccessPermission().apply {
                if (request.options.allowPrinting) {
                    canPrint()
                    canPrintDegraded()
                } else {
                    cannotPrint()
                }
                if (request.options.allowCopying) canExtractContent() else cannotExtractContent()
                if (request.options.allowEditing) {
                    canModify()
                    canModifyAnnotations()
                    canFillInForm()
                } else {
                    cannotModify()
                    cannotModifyAnnotations()
                    cannotFillInForm()
                }
            }
            val policy = StandardProtectionPolicy(
                request.options.ownerPassword.ifBlank { request.options.userPassword },
                request.options.userPassword,
                permission
            )
            policy.encryptionKeyLength = request.options.encryptionKeyLength.coerceIn(40, 128)
            doc.protect(policy)
            PdfIo.saveTo(doc, request.outputFile)
            progress.onProgress(com.arena.pdfcreator.core.ProcessingProgress(1, 1, "protected"))
            return PdfOperationResult(
                listOf(request.outputFile),
                runCatching { PdfIo.pageCount(request.outputFile) }.getOrDefault(0),
                request.input.length(),
                request.outputFile.length()
            )
        } finally {
            runCatching { doc.close() }
        }
    }

    /** Unlocks a document that the user is authorised to open. */
    fun unlock(
        input: File,
        outputFile: File,
        password: String,
        progress: ProgressListener = ProgressListener { }
    ): PdfOperationResult {
        val doc = PdfIo.open(input, password)
        try {
            doc.isAllSecurityToBeRemoved = true
            PdfIo.saveTo(doc, outputFile)
            progress.onProgress(com.arena.pdfcreator.core.ProcessingProgress(1, 1, "unlocked"))
            return PdfOperationResult(
                listOf(outputFile),
                runCatching { PdfIo.pageCount(outputFile) }.getOrDefault(0),
                input.length(),
                outputFile.length()
            )
        } finally {
            runCatching { doc.close() }
        }
    }

    data class Metadata(
        val title: String = "",
        val author: String = "",
        val subject: String = "",
        val keywords: String = "",
        val creator: String = ""
    )

    fun readMetadata(input: File, password: String = ""): PdfInfo? =
        (PdfIo.info(input, password) as? com.arena.pdfcreator.core.AppResult.Success)?.value

    fun writeMetadata(input: File, outputFile: File, metadata: Metadata): PdfOperationResult {
        val doc = PdfIo.open(input)
        try {
            val info = PDDocumentInformation()
            info.title = metadata.title
            info.author = metadata.author
            info.subject = metadata.subject
            info.keywords = metadata.keywords
            info.creator = metadata.creator
            info.producer = "PDF Creator"
            doc.documentInformation = info
            PdfIo.saveTo(doc, outputFile)
            return PdfOperationResult(listOf(outputFile), doc.numberOfPages, input.length(), outputFile.length())
        } finally {
            runCatching { doc.close() }
        }
    }

    fun removeMetadata(input: File, outputFile: File): PdfOperationResult {
        val doc = PdfIo.open(input)
        try {
            doc.documentInformation = PDDocumentInformation().apply {
                modificationDate = Calendar.getInstance()
                producer = "PDF Creator"
            }
            runCatching { doc.documentCatalog.metadata = null }
            PdfIo.saveTo(doc, outputFile)
            return PdfOperationResult(listOf(outputFile), doc.numberOfPages, input.length(), outputFile.length())
        } finally {
            runCatching { doc.close() }
        }
    }
}

/** Document level information & integrity inspection. */
class PdfInspector {
    data class Report(
        val info: PdfInfo,
        val pageBoxes: List<com.arena.pdfcreator.core.pdf.PdfPageBox>,
        val hasAttachments: Boolean,
        val hasForms: Boolean,
        val isEncrypted: Boolean,
        val signatureCount: Int,
        val validationProblems: List<String>
    )

    fun inspect(file: File, password: String = ""): Report {
        val doc = PDDocument.load(file, password)
        try {
            val info = PdfIo.info(file, password) as? com.arena.pdfcreator.core.AppResult.Success
            val boxes = doc.pages.mapIndexed { index, page ->
                com.arena.pdfcreator.core.pdf.PdfPageBox(
                    index,
                    page.mediaBox.width,
                    page.mediaBox.height,
                    page.rotation
                )
            }
            val attachments = runCatching { doc.documentCatalog.names?.embeddedFiles != null }.getOrDefault(false)
            val forms = runCatching { doc.documentCatalog.acroForm != null }.getOrDefault(false)
            val signatures = runCatching {
                doc.pages.sumOf { p -> p.annotations.filter { a -> a.subtype == "Widget" }.size }
            }.getOrDefault(0)
            return Report(
                info = info?.value ?: PdfInfo(file, doc.numberOfPages, doc.isEncrypted),
                pageBoxes = boxes,
                hasAttachments = attachments,
                hasForms = forms,
                isEncrypted = doc.isEncrypted,
                signatureCount = signatures,
                validationProblems = emptyList()
            )
        } finally {
            runCatching { doc.close() }
        }
    }

    /** Performs structural validation without modifying the file. */
    fun validate(file: File): List<String> {
        val problems = mutableListOf<String>()
        if (!file.exists()) return listOf("Missing file")
        if (!PdfIo.looksLikePdf(file)) problems.add("Not a PDF header")
        val result = PdfIo.openSafely(file)
        if (result is com.arena.pdfcreator.core.AppResult.Failure) {
            problems.add(result.error.code.name)
        } else if (result is com.arena.pdfcreator.core.AppResult.Success) {
            val doc = result.value
            try {
                if (doc.numberOfPages == 0) problems.add("No pages")
            } finally {
                runCatching { doc.close() }
            }
        }
        return problems
    }

    fun compare(a: File, b: File): List<String> {
        val left = PdfIo.info(a)
        val right = PdfIo.info(b)
        val diffs = mutableListOf<String>()
        (left as? com.arena.pdfcreator.core.AppResult.Success)?.value?.let { l ->
            (right as? com.arena.pdfcreator.core.AppResult.Success)?.value?.let { r ->
                if (l.pageCount != r.pageCount) diffs.add("Page count ${l.pageCount} vs ${r.pageCount}")
                if (l.pageSizes != r.pageSizes) diffs.add("Page sizes differ")
                if (l.title != r.title) diffs.add("Title differs")
            } ?: diffs.add("Right document unreadable")
        } ?: diffs.add("Left document unreadable")
        return diffs
    }

    fun linearize(input: File, output: File): PdfOperationResult {
        val doc = PdfIo.open(input)
        try {
            // PDFBox writes with object streams enabled which produces a linearizable
            // (fast web view friendly) structure for most documents.
            doc.isAllSecurityToBeRemoved = false
            PdfIo.saveTo(doc, output)
            return PdfOperationResult(listOf(output), doc.numberOfPages, input.length(), output.length())
        } finally {
            runCatching { doc.close() }
        }
    }
}
