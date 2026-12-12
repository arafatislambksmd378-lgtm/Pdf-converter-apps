package com.arena.pdfcreator

import android.app.Application
import com.arena.pdfcreator.file.FileStore
import com.arena.pdfcreator.pdf.PdfIo
import com.arena.pdfcreator.pdf.UnicodeFontProvider
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class PdfCreatorApp : Application() {

    @Inject
    lateinit var fileStore: FileStore

    /** Housekeeping scope: survives as long as the process, never cancels work. */
    private val maintenanceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        // PDF engines can run before MainActivity, including on a cold start.
        PDFBoxResourceLoader.init(this)
        // Load the bundled OFL Noto fonts once so every text tool (Add Text,
        // Watermark, Header/Footer, Page Numbers, Text-to-PDF) can embed
        // Bengali / Arabic / Latin glyphs instead of falling back to '?'.
        UnicodeFontProvider.init(this)

        // PDFBox stream buffers above the memory budget spill into this directory
        // instead of the Java heap. This is what keeps a 500-image export and a
        // large document rewrite inside the memory of a low-end device.
        PdfIo.initScratch(fileStore.scratchDir)

        // Remove work files left behind by an interrupted or finished run so
        // temporary data cannot accumulate. Off the main thread: it walks the cache.
        maintenanceScope.launch { runCatching { fileStore.clearStaleWorkFiles() } }
    }
}
