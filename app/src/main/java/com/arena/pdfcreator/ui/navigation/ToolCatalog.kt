package com.arena.pdfcreator.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.CopyAll
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FilterFrames
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.Pageview
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PostAdd
import androidx.compose.material.icons.filled.Rotate90DegreesCw
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Splitscreen
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.Wysiwyg
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.arena.pdfcreator.ui.theme.AccentCompress
import com.arena.pdfcreator.ui.theme.AccentConvert
import com.arena.pdfcreator.ui.theme.AccentCreate
import com.arena.pdfcreator.ui.theme.AccentEdit
import com.arena.pdfcreator.ui.theme.AccentImages
import com.arena.pdfcreator.ui.theme.AccentImagesOut
import com.arena.pdfcreator.ui.theme.AccentMerge
import com.arena.pdfcreator.ui.theme.AccentMetadata
import com.arena.pdfcreator.ui.theme.AccentOrganize
import com.arena.pdfcreator.ui.theme.AccentSecure
import com.arena.pdfcreator.ui.theme.AccentSplit

enum class ToolCategory(val key: String) {
    CREATE("create"),
    ORGANIZE("organize"),
    OPTIMIZE("optimize"),
    EDIT("edit"),
    CONVERT("convert"),
    SECURE("secure"),
    ADVANCED("advanced")
}

enum class ToolStatus { AVAILABLE, PARTIAL }

/**
 * Every tool reachable from the dashboard. [route] must exist in the nav graph;
 * tools whose engine is not implemented are simply not listed here.
 */
data class Tool(
    val id: String,
    val route: String,
    val titleKey: String,
    val icon: ImageVector,
    val accent: Color,
    val category: ToolCategory,
    val isPrimary: Boolean = false,
    val status: ToolStatus = ToolStatus.AVAILABLE
)

object ToolCatalog {

    val tools: List<Tool> = listOf(
        // Primary (dashboard grid)
        Tool("images_to_pdf", Routes.ImagesToPdf, "tool_images_to_pdf", Icons.Filled.Image, AccentImages, ToolCategory.CREATE, isPrimary = true),
        Tool("merge", Routes.MergePdf, "tool_merge", Icons.Filled.Merge, AccentMerge, ToolCategory.ORGANIZE, isPrimary = true),
        Tool("split", Routes.SplitPdf, "tool_split", Icons.Filled.Splitscreen, AccentSplit, ToolCategory.ORGANIZE, isPrimary = true),
        Tool("compress", Routes.CompressPdf, "tool_compress", Icons.Filled.Compress, AccentCompress, ToolCategory.OPTIMIZE, isPrimary = true),
        Tool("edit", Routes.EditPdf, "tool_edit", Icons.Filled.Edit, AccentEdit, ToolCategory.EDIT, isPrimary = true),
        Tool("pdf_to_images", Routes.PdfToImages, "tool_pdf_to_images", Icons.Filled.Image, AccentImagesOut, ToolCategory.CONVERT, isPrimary = true),

        // Create
        Tool("text_to_pdf", Routes.TextToPdf, "tool_text_to_pdf", Icons.Filled.TextSnippet, AccentCreate, ToolCategory.CREATE),

        // Organize
        Tool("manage_pages", Routes.ManagePages, "tool_manage_pages", Icons.Filled.ViewAgenda, AccentOrganize, ToolCategory.ORGANIZE),
        Tool("reorder_pages", Routes.PageOrganizer, "tool_reorder_pages", Icons.Filled.Wysiwyg, AccentOrganize, ToolCategory.ORGANIZE),
        Tool("rotate_pages", Routes.RotatePages, "tool_rotate_pages", Icons.Filled.Rotate90DegreesCw, AccentOrganize, ToolCategory.ORGANIZE),
        Tool("insert_pages", Routes.InsertPages, "tool_insert_pages", Icons.Filled.PostAdd, AccentOrganize, ToolCategory.ORGANIZE),

        // Optimize
        Tool("optimize", Routes.OptimizePdf, "tool_optimize", Icons.Filled.Tune, AccentCompress, ToolCategory.OPTIMIZE),
        Tool("flatten", Routes.FlattenPdf, "tool_flatten", Icons.Filled.Layers, AccentCompress, ToolCategory.OPTIMIZE),

        // Edit
        Tool("add_text", Routes.AddText, "tool_add_text", Icons.Filled.TextFields, AccentEdit, ToolCategory.EDIT),
        Tool("add_image", Routes.AddImage, "tool_add_image", Icons.Filled.Pageview, AccentEdit, ToolCategory.EDIT),
        Tool("watermark", Routes.Watermark, "tool_watermark", Icons.Filled.Opacity, AccentEdit, ToolCategory.EDIT),
        Tool("sign", Routes.SignPdf, "tool_sign", Icons.Filled.Draw, AccentEdit, ToolCategory.EDIT),
        Tool("page_numbers", Routes.PageNumbers, "tool_page_numbers", Icons.Filled.FormatListNumbered, AccentEdit, ToolCategory.EDIT),
        Tool("header_footer", Routes.HeaderFooter, "tool_header_footer", Icons.Filled.Notes, AccentEdit, ToolCategory.EDIT),
        Tool("redact", Routes.Redact, "tool_redact", Icons.Filled.AutoFixHigh, AccentEdit, ToolCategory.EDIT),

        // Convert
        Tool("pdf_to_text", Routes.PdfToText, "tool_pdf_to_text", Icons.Filled.Description, AccentConvert, ToolCategory.CONVERT),
        Tool("extract_images", Routes.ExtractImages, "tool_extract_images", Icons.Filled.FilterFrames, AccentConvert, ToolCategory.CONVERT),

        // Secure
        Tool("protect", Routes.ProtectPdf, "tool_protect", Icons.Filled.Lock, AccentSecure, ToolCategory.SECURE),
        Tool("unlock", Routes.UnlockPdf, "tool_unlock", Icons.Filled.LockOpen, AccentSecure, ToolCategory.SECURE),
        Tool("metadata", Routes.Metadata, "tool_metadata", Icons.Filled.Info, AccentMetadata, ToolCategory.SECURE),
        Tool("remove_metadata", Routes.RemoveMetadata, "tool_remove_metadata", Icons.Filled.Security, AccentMetadata, ToolCategory.SECURE),

        // Advanced
        Tool("pdf_info", Routes.PdfInfo, "tool_pdf_info", Icons.Filled.FindInPage, AccentMetadata, ToolCategory.ADVANCED),
        Tool("bookmarks", Routes.Bookmarks, "tool_bookmarks", Icons.Filled.Bookmarks, AccentMetadata, ToolCategory.ADVANCED),
        Tool("compare", Routes.Compare, "tool_compare", Icons.Filled.Compare, AccentMetadata, ToolCategory.ADVANCED),
        Tool("linearize", Routes.Linearize, "tool_linearize", Icons.Filled.LinearScale, AccentCompress, ToolCategory.ADVANCED),
        Tool("form_fill", Routes.FormFill, "tool_form_fill", Icons.Filled.TableChart, AccentOrganize, ToolCategory.ADVANCED),
        Tool("overlay", Routes.Overlay, "tool_overlay", Icons.Filled.ContentCopy, AccentOrganize, ToolCategory.ADVANCED),
        Tool("crop", Routes.Crop, "tool_crop", Icons.Filled.Crop, AccentEdit, ToolCategory.EDIT),
        Tool("page_size", Routes.PageSize, "tool_page_size", Icons.Filled.AspectRatio, AccentOrganize, ToolCategory.ORGANIZE),
        Tool("duplicate_pages", Routes.DuplicatePages, "tool_duplicate_pages", Icons.Filled.CopyAll, AccentOrganize, ToolCategory.ORGANIZE),

        // OCR is deliberately absent. No offline OCR engine with a redistributable
        // model (and Bengali coverage) is bundled yet, so listing the tool would show
        // users a button that cannot work. The rule is: never surface a
        // non-functional tool. Re-add this entry only together with the engine, its
        // licence and real Bengali/English OCR tests.
        
    )

    val primary: List<Tool> = tools.filter { it.isPrimary }

    fun byId(id: String): Tool? = tools.firstOrNull { it.id == id }
    fun byCategory(category: ToolCategory): List<Tool> = tools.filter { it.category == category }
    fun search(query: String): List<Tool> {
        if (query.isBlank()) return tools
        val q = query.trim().lowercase()
        return tools.filter { it.titleKey.removePrefix("tool_").replace('_', ' ').contains(q) || it.id.contains(q) }
    }
}
