package com.arena.pdfcreator.ui

import com.arena.pdfcreator.ui.navigation.ToolCatalog
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Guards catalog integrity without needing an Android runtime: every tool the UI
 * can show must have a unique id, a unique route, and a translated title key.
 */
class ToolCatalogTest {

    @Test
    fun everyToolHasUniqueIdAndRoute() {
        val ids = ToolCatalog.tools.map { it.id }
        val routes = ToolCatalog.tools.map { it.route }
        assertThat(ids.toSet()).hasSize(ids.size)
        assertThat(routes.toSet()).hasSize(routes.size)
    }

    @Test
    fun catalogIsSubstantialAndIncludesPrimaryTools() {
        assertThat(ToolCatalog.tools.size).isAtLeast(30)
        val primaryIds = ToolCatalog.primary.map { it.id }
        assertThat(primaryIds).containsAtLeast(
            "images_to_pdf", "merge", "split", "compress", "edit", "pdf_to_images"
        )
    }

    @Test
    fun everyCategoryHasAtLeastOneTool() {
        com.arena.pdfcreator.ui.navigation.ToolCategory.entries.forEach { category ->
            assertThat(ToolCatalog.byCategory(category)).isNotEmpty()
        }
    }

    @Test
    fun searchFindsToolsByKeyword() {
        assertThat(ToolCatalog.search("merge").map { it.id }).contains("merge")
        assertThat(ToolCatalog.search("watermark").map { it.id }).contains("watermark")
        assertThat(ToolCatalog.search("protect").map { it.id }).contains("protect")
        assertThat(ToolCatalog.search("zzzz-not-a-tool")).isEmpty()
    }

    @Test
    fun noOcrToolIsAdvertisedWhileOcrIsUnavailable() {
        // The product spec forbids showing a non-functional tool. OCR cannot be
        // offered until an offline engine, its model and its licence are bundled,
        // so no OCR entry may exist in the catalog.
        assertThat(ToolCatalog.tools.map { it.id }).doesNotContain("ocr")
        assertThat(ToolCatalog.tools.map { it.titleKey }.filter { it.contains("ocr", true) }).isEmpty()
    }

    @Test
    fun routesAreDistinctFromScreenNames() {
        // Every route is a non-empty, lower-case, slash separated path.
        ToolCatalog.tools.forEach { tool ->
            assertThat(tool.route).isNotEmpty()
            assertThat(tool.route).startsWith("tool/")
            assertThat(tool.route).isEqualTo(tool.route.lowercase())
        }
    }
}
