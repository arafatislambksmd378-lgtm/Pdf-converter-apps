package com.arena.pdfcreator.pdf

import com.arena.pdfcreator.core.pdf.PageRange
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PageRangeTest {

    @Test
    fun `parse single pages`() {
        assertThat(PageRange.parse("1,3,5", 10)).containsExactly(0, 2, 4).inOrder()
    }

    @Test
    fun `parse ranges and pages combined`() {
        assertThat(PageRange.parse("1-3,5,8-9", 10)).containsExactly(0, 1, 2, 4, 7, 8).inOrder()
    }

    @Test
    fun `parse ignores out of bounds pages`() {
        assertThat(PageRange.parse("2-4,12", 5)).containsExactly(1, 2, 3).inOrder()
    }

    @Test
    fun `parse deduplicates and sorts`() {
        assertThat(PageRange.parse("3,1,1,2-3", 5)).containsExactly(0, 1, 2).inOrder()
    }

    @Test
    fun `parse reversed range normalises`() {
        assertThat(PageRange.parse("5-3", 6)).containsExactly(2, 3, 4).inOrder()
    }

    @Test
    fun `odd and even selection`() {
        assertThat(PageRange.odd(7)).containsExactly(0, 2, 4, 6).inOrder()
        assertThat(PageRange.even(7)).containsExactly(1, 3, 5).inOrder()
    }

    @Test
    fun `equal parts distributes remainder`() {
        val parts = PageRange.equalParts(10, 3)
        assertThat(parts).hasSize(3)
        assertThat(parts.flatten()).hasSize(10)
        assertThat(parts[0]).hasSize(4)
    }

    @Test
    fun `chunks keep order and cover all pages`() {
        val chunks = PageRange.chunks(7, 2)
        assertThat(chunks).hasSize(4)
        assertThat(chunks.flatten()).containsExactly(0, 1, 2, 3, 4, 5, 6).inOrder()
    }

    @Test(expected = IllegalArgumentException::class)
    fun `invalid token throws`() {
        PageRange.parse("abc", 5)
    }
}
