package com.passvault.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppThemeTest {

    @Test
    fun `theme ids are unique and non-empty`() {
        val ids = AppThemes.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { it.isNotBlank() })
        assertTrue(AppThemes.all.all { it.name.isNotBlank() })
    }

    @Test
    fun `default theme is the original miuix blue`() {
        val def = AppThemes.default
        assertEquals("blue", def.id)
        // 默认主题必须和旧版本完全一致：不传任何覆盖参数的原厂配色
        assertEquals(lightColorSchemePrimary(), def.light.primary)
        assertEquals(darkColorSchemePrimary(), def.dark.primary)
    }

    @Test
    fun `unknown or blank id falls back to default theme`() {
        assertEquals(AppThemes.default.id, AppThemes.of(null).id)
        assertEquals(AppThemes.default.id, AppThemes.of("").id)
        assertEquals(AppThemes.default.id, AppThemes.of("no-such-theme").id)
        assertEquals("pink", AppThemes.of("pink").id)
    }

    @Test
    fun `multiple color themes exist and each has its own accent`() {
        assertTrue("至少提供 5 套颜色主题", AppThemes.all.size >= 5)
        val primaries = AppThemes.all.map { it.light.primary.value to it.dark.primary.value }
        assertEquals("各主题主色不能重复", primaries.size, primaries.toSet().size)
        // 除默认主题外，swatch 就是该主题的浅色主色
        AppThemes.all.drop(1).forEach { t ->
            assertEquals(t.name, t.light.primary, t.swatch)
        }
    }

    @Test
    fun `custom themes keep neutral background and override accent roles`() {
        val def = AppThemes.default
        AppThemes.all.drop(1).forEach { t ->
            assertEquals(t.name, def.light.background, t.light.background)
            assertEquals(t.name, def.dark.background, t.dark.background)
            assertEquals(t.name, def.light.onSurface, t.light.onSurface)
            assertNotEquals(t.name, def.light.primary, t.light.primary)
            assertNotEquals(t.name, def.dark.primary, t.dark.primary)
            // TOTP 角标用 tertiaryContainer / onTertiaryContainer，必须跟着主题走
            assertNotEquals(t.name, def.light.tertiaryContainer, t.light.tertiaryContainer)
            assertNotEquals(t.name, def.dark.tertiaryContainer, t.dark.tertiaryContainer)
        }
    }

    @Test
    fun `theme mode ids round-trip and unknown falls back to system`() {
        assertEquals(ThemeMode.System, ThemeMode.of("system"))
        assertEquals(ThemeMode.Light, ThemeMode.of("light"))
        assertEquals(ThemeMode.Dark, ThemeMode.of("dark"))
        assertEquals(ThemeMode.System, ThemeMode.of(null))
        assertEquals(ThemeMode.System, ThemeMode.of(""))
        assertEquals(ThemeMode.System, ThemeMode.of("bogus"))
        ThemeMode.entries.forEach { assertEquals(it, ThemeMode.of(it.id)) }
    }

    private fun lightColorSchemePrimary() =
        top.yukonga.miuix.kmp.theme.lightColorScheme().primary

    private fun darkColorSchemePrimary() =
        top.yukonga.miuix.kmp.theme.darkColorScheme().primary
}
