package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 应用图标切换：选项表与「选中哪个就只启用哪个 alias」的判定 */
class LauncherIconsTest {

    @Test
    fun `unknown or empty id falls back to the default icon`() {
        assertEquals(LauncherIcons.default, LauncherIcons.of(null))
        assertEquals(LauncherIcons.default, LauncherIcons.of(""))
        assertEquals(LauncherIcons.default, LauncherIcons.of("not-an-icon"))
        assertEquals("cards", LauncherIcons.of("cards").id)
    }

    @Test
    fun `every option has a unique id and alias`() {
        assertEquals(LauncherIcons.all.size, LauncherIcons.all.map { it.id }.toSet().size)
        assertEquals(LauncherIcons.all.size, LauncherIcons.all.map { it.alias }.toSet().size)
        assertTrue(LauncherIcons.all.all { it.name.isNotBlank() && it.alias.isNotBlank() })
    }

    @Test
    fun `selecting an icon enables only its own alias`() {
        for (selected in LauncherIcons.all) {
            for (option in LauncherIcons.all) {
                assertEquals(option.id == selected.id, LauncherIcons.shouldEnable(selected.id, option.id))
            }
        }
    }

    @Test
    fun `unknown selection behaves like the default icon`() {
        assertTrue(LauncherIcons.shouldEnable("bogus", LauncherIcons.default.id))
        assertFalse(LauncherIcons.shouldEnable("bogus", "book"))
    }
}
