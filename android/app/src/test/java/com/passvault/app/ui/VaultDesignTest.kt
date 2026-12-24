package com.passvault.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultDesignTest {
    private fun readable(label: String, ink: Color, surface: Color) {
        val light = maxOf(ink.luminance(), surface.luminance()) + 0.05f
        val dark = minOf(ink.luminance(), surface.luminance()) + 0.05f
        assertTrue("$label: ${light / dark}", light / dark >= 4.5f)
    }

    @Test
    fun `all themes keep legible labels and filled controls in both modes`() {
        for (theme in AppThemes.all) {
            for (dark in listOf(false, true)) {
                val scheme = if (dark) theme.dark else theme.light
                val c = vaultColors(scheme.primary, dark)
                val mode = "${theme.id}, dark=$dark"
                readable("$mode button", c.onAccent, c.accent)
                readable("$mode selection", c.accent, c.soft)
                for (surface in listOf(c.card, c.background, c.field)) {
                    readable("$mode label", c.text, surface)
                    readable("$mode caption", c.muted, surface)
                    readable("$mode danger", c.danger, surface)
                }
            }
        }
    }

    @Test
    fun `entry types have distinct glyphs with a stable fallback`() {
        val glyphs = listOf("password", "card", "bank", "identity").map(::typeGlyph)
        assertEquals(4, glyphs.distinct().size)
        assertEquals(VaultIcon.Box, typeGlyph("unknown"))
    }
}
