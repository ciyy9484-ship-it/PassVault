package com.passvault.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import com.passvault.app.data.KdbxVault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {

    private fun ms(block: () -> Unit): Long {
        val t0 = System.nanoTime()
        block()
        return (System.nanoTime() - t0) / 1_000_000
    }

    @Test
    fun `plain strips markdown markers`() {
        assertEquals("粗 *斜* 删 码", Md.plain("**粗** *斜* ~~删~~ `码`"))
        assertEquals("标题\n○ 任务\n· 项\n引", Md.plain("# 标题\n- [x] 任务\n- 项\n> 引"))
        assertEquals("图 后 链", Md.plain("![图](https://x) 后 [链](https://a)"))
        assertEquals("code", Md.plain("---\n```\ncode\n```"))
    }

    @Test
    fun `plain handles many unmatched brackets quickly`() {
        val input = "[".repeat(100_000)
        var out = ""
        val elapsed = ms { out = Md.plain(input) }
        assertEquals(input, out)
        assertTrue("Md.plain took ${elapsed}ms", elapsed < 1000)

        val hostile = "![".repeat(50_000)
        val elapsed2 = ms { out = Md.plain(hostile) }
        assertEquals(hostile, out)
        assertTrue("Md.plain took ${elapsed2}ms", elapsed2 < 1000)
    }

    @Test
    fun `extractImageIds finds ids and handles many unmatched refs quickly`() {
        assertEquals(
            listOf("abc", "def"),
            KdbxVault.extractImageIds("正文 ![](monica-image://abc) 和 ![alt](monica-image://def) ![](monica-image://abc)"),
        )
        var ids: List<String> = emptyList()
        val hostile = "![".repeat(50_000)
        val elapsed = ms { ids = KdbxVault.extractImageIds(hostile) }
        assertTrue(ids.isEmpty())
        assertTrue("extractImageIds took ${elapsed}ms", elapsed < 1000)
    }

    @Test
    fun `task checkbox state only looks at the leading marker`() {
        val rendered = Md.build("- [ ] 看 [x] 文件\n- [x] 完成\n- [X] 大写", Color.Black, Color.Blue, Color.Gray)
        assertEquals("☐ 看 [x] 文件\n☑ 完成\n☑ 大写", rendered.text)
    }

    @Test
    fun `build renders inline markers and survives many of them`() {
        val rendered = Md.build("**粗** [链](https://a) `码` ~~删~~", Color.Black, Color.Blue, Color.Gray)
        assertEquals("粗 链 码 删", rendered.text)

        val many = "**a** ".repeat(3_000)
        var out: AnnotatedString? = null
        val elapsed = ms { out = Md.build(many, Color.Black, Color.Blue, Color.Gray) }
        assertEquals("a ".repeat(3_000).trimEnd(), out!!.text)
        assertTrue("Md.build took ${elapsed}ms", elapsed < 10_000)
    }
}
