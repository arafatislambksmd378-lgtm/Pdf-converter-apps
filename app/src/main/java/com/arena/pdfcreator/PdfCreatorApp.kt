package com.arena.pdfcreator

import android.app.Application
import com.arena.pdfcreator.pdf.UnicodeFontProvider
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class PdfCreatorApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Load the bundled OFL Noto fonts once so every text tool (Add Text,
        // Watermark, Header/Footer, Page Numbers, Text-to-PDF) can embed
        // Bengali / Arabic / Latin glyphs instead of falling back to '?'.
        UnicodeFontProvider.init(this)
    }
}
