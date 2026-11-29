package com.universalai.agentbuilder

import androidx.compose.ui.graphics.toArgb
import com.universalai.agentbuilder.ui.theme.UaColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Reference-image lock: the green identity is not negotiable. These values come from the
 * supplied reference screens and must not drift.
 */
class DesignTokensTest {
    private fun argb(color: androidx.compose.ui.graphics.Color): Long = color.toArgb().toLong() and 0xFFFFFFFFL

    @Test
    fun primaryGreenMatchesReference() {
        assertEquals(0xFF168B35L, argb(UaColors.Primary))
        assertEquals(0xFF086D27L, argb(UaColors.PrimaryDeep))
        assertEquals(0xFFE9F7E8L, argb(UaColors.LightGreen))
        assertEquals(0xFFFFF6C9L, argb(UaColors.SoftYellow))
        assertEquals(0xFFFFFFFFL, argb(UaColors.Surface))
        assertEquals(0xFFF8FBF5L, argb(UaColors.Background))
        assertEquals(0xFFE3EAE1L, argb(UaColors.Border))
        assertEquals(0xFF18251BL, argb(UaColors.MainText))
        assertEquals(0xFF718074L, argb(UaColors.SecondaryText))
    }

    @Test
    fun darkSchemeIsPreparedButDistinct() {
        assertNotEquals(UaColors.Primary, UaColors.DarkPrimary)
        assertNotEquals(UaColors.Background, UaColors.DarkBackground)
    }
}
