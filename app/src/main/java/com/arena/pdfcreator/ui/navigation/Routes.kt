package com.arena.pdfcreator.ui.navigation

object Routes {
    const val SPLASH = "splash"
    const val DASHBOARD = "dashboard"
    const val RECENT = "recent"
    const val FAVORITES = "favorites"
    const val MORE = "more"
    const val FILE_MANAGER = "file_manager"
    const val SETTINGS = "settings"
    const val LANGUAGE = "settings/language"
    const val APPEARANCE = "settings/appearance"
    const val ABOUT = "settings/about"
    const val PRIVACY = "settings/privacy"
    const val TOOL_DIRECTORY = "tools"

    // Create
    const val ImagesToPdf = "tool/images_to_pdf"
    const val ImagesToPdfSettings = "tool/images_to_pdf/settings"
    const val ImagesToPdfSuccess = "tool/images_to_pdf/success/{docId}"
    const val TextToPdf = "tool/text_to_pdf"

    // Organize
    const val MergePdf = "tool/merge"
    const val SplitPdf = "tool/split"
    const val PageOrganizer = "tool/pages"
    const val ManagePages = "tool/manage_pages"
    const val RotatePages = "tool/rotate"
    const val InsertPages = "tool/insert"
    const val DuplicatePages = "tool/duplicate"
    const val PageSize = "tool/page_size"

    // Optimize
    const val CompressPdf = "tool/compress"
    const val OptimizePdf = "tool/optimize"
    const val FlattenPdf = "tool/flatten"

    // Edit
    const val EditPdf = "tool/edit"
    const val EditWorkspace = "tool/edit/{docId}"
    const val AddText = "tool/edit/add_text"
    const val AddImage = "tool/edit/add_image"
    const val Watermark = "tool/edit/watermark"
    const val SignPdf = "tool/edit/sign"
    const val PageNumbers = "tool/edit/page_numbers"
    const val HeaderFooter = "tool/edit/header_footer"
    const val Redact = "tool/edit/redact"
    const val Crop = "tool/edit/crop"

    // Convert
    const val PdfToImages = "tool/pdf_to_images"
    const val PdfToText = "tool/pdf_to_text"
    const val ExtractImages = "tool/extract_images"

    // Secure
    const val ProtectPdf = "tool/protect"
    const val UnlockPdf = "tool/unlock"
    const val Metadata = "tool/metadata"
    const val RemoveMetadata = "tool/remove_metadata"

    // Advanced
    const val PdfInfo = "tool/pdf_info"
    const val Bookmarks = "tool/bookmarks"
    const val Compare = "tool/compare"
    const val Linearize = "tool/linearize"
    const val FormFill = "tool/form_fill"
    const val Overlay = "tool/overlay"

    // Shared
    const val Preview = "preview/{docId}"
    const val PREVIEW_ROUTE = "preview/{docId}"
    const val Result = "result/{sessionId}"

    fun imagesToPdfSuccess(docId: Long) = "tool/images_to_pdf/success/$docId"
    fun editWorkspace(docId: Long) = "tool/edit/$docId"
    fun preview(docId: Long) = "preview/$docId"
    fun result(sessionId: String) = "result/$sessionId"
}
