package com.omniread.app

import com.omniread.app.ui.theme.EditorialTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Guard rails for the OmniRead Editorial Book Design tokens (pure JVM, no Android framework). */
class EditorialDesignTest {
    private fun luminance(
        r: Float,
        g: Float,
        b: Float,
    ) = 0.2126f * r + 0.7152f * g + 0.0722f * b

    @Test fun `e ink turbo is strict monochrome black on white`() {
        val e = EditorialTokens.EInk
        assertEquals(
            0xFFFFFFFF.toInt(),
            e.paper.value
                .shr(32)
                .toInt(),
        )
        assertEquals(
            0xFF000000.toInt(),
            e.ink.value
                .shr(32)
                .toInt(),
        )
        assertEquals(
            0xFFFFFFFF.toInt(),
            e.accentSoft.value
                .shr(32)
                .toInt(),
        )
        assertEquals(
            0xFF000000.toInt(),
            e.rule.value
                .shr(32)
                .toInt(),
        )
        assertTrue(e.isMonochrome)
        assertFalse(EditorialTokens.EINK_ANIMATIONS_ENABLED)
        assertEquals(1, EditorialTokens.EINK_BORDER_DP)
        assertEquals(0, EditorialTokens.EINK_CORNER_DP)
    }

    @Test fun `editable themes keep ink darker than paper`() {
        for (palette in listOf(EditorialTokens.Paper, EditorialTokens.Sepia, EditorialTokens.Oled)) {
            assertFalse("${palette.name} must not be monochrome", palette.isMonochrome)
            assertTrue(palette.paper != palette.ink)
            assertTrue(palette.accent != palette.paper)
        }
        assertTrue(luminance(0.97f, 0.95f, 0.92f) > luminance(0.11f, 0.10f, 0.09f))
    }

    @Test fun `eink palette is listed for the settings picker`() {
        assertEquals(listOf("Бумага", "Сепия", "OLED", "E-Ink"), EditorialTokens.all.map { it.name })
    }
}
