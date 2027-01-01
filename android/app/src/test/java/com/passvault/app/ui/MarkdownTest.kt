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

    @Test
    fun `unclosed image and link refs stay linear instead of quadratic`() {
        // 未闭合的引用重复出现：`[^)\s]+` / `[^)]*` 能越过下一个 `![` / `[` 一直扫到串尾，
        // 每个起点都扫一遍 → O(n²)（420KB 卡 7 秒；笔记列表预览/保存编码都会被拖死）
        val img = "![a](monica-image://x".repeat(20_000)
        var ids: List<String> = emptyList()
        val t1 = ms { ids = KdbxVault.extractImageIds(img) }
        assertTrue(ids.isEmpty())
        assertTrue("extractImageIds took ${t1}ms", t1 < 1000)

        var plainImg = ""
        val t2 = ms { plainImg = Md.plain(img) }
        assertEquals(img, plainImg)
        assertTrue("Md.plain(image) took ${t2}ms", t2 < 1000)

        val link = "[a](https://x".repeat(20_000)
        var plainLink = ""
        val t3 = ms { plainLink = Md.plain(link) }
        assertEquals(link, plainLink)
        assertTrue("Md.plain(link) took ${t3}ms", t3 < 1000)

        val t4 = ms { Md.build(img, Color.Black, Color.Blue, Color.Gray) }
        assertTrue("Md.build(image) took ${t4}ms", t4 < 1000)

        val t5 = ms { Md.build(link, Color.Black, Color.Blue, Color.Gray) }
        assertTrue("Md.build(link) took ${t5}ms", t5 < 1000)
    }

    @Test
    fun `build uses JS whitespace like extension render`() {
        // 对齐扩展 markdown.js：行 trim/判空走 JS trim（BOM/NBSP/全角空格算空白、U+001C–1F 不算），正则 \s 同 JS 空白集
        val c = Color.Black
        val p = Color.Blue
        val s = Color.Gray
        assertEquals("标题", Md.build("#\u00A0标题", c, p, s).text)
        assertEquals("☑ 任务", Md.build("-\u00A0[x]\u00A0任务", c, p, s).text)
        assertEquals("•  项", Md.build("-\u3000项", c, p, s).text)
        assertEquals("▎ 引用", Md.build(">\u00A0引用", c, p, s).text)
        assertEquals("", Md.build("\uFEFF", c, p, s).text)
        assertEquals("\u001C- 项", Md.build("\u001C- 项", c, p, s).text)
        assertEquals("标题", Md.build("\uFEFF# 标题", c, p, s).text)
        assertEquals("标题", Md.build("# 标题\uFEFF", c, p, s).text)
    }

    @Test
    fun `note markdown plain and image ids match the extension on shared cases`() {
        // G 跨端互操作：样本与期望值由扩展端 md.plain / types.extractImageIds 生成
        // （~/.capy/work/passvault-test-evidence/round-20261230-2039/interop/gen-md-cases.mjs），两端输出必须一致
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/note-markdown-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("missing resource interop/note-markdown-cases.json")
        val arr = kotlinx.serialization.json.Json.parseToJsonElement(raw).let { it as kotlinx.serialization.json.JsonArray }
        assertTrue(arr.isNotEmpty())
        for (el in arr) {
            val o = el as kotlinx.serialization.json.JsonObject
            val text = (o["text"] as kotlinx.serialization.json.JsonPrimitive).content
            val plain = (o["plain"] as kotlinx.serialization.json.JsonPrimitive).content
            val ids = (o["ids"] as kotlinx.serialization.json.JsonArray).map { (it as kotlinx.serialization.json.JsonPrimitive).content }
            assertEquals("plain for: $text", plain, Md.plain(text))
            assertEquals("ids for: $text", ids, KdbxVault.extractImageIds(text))
        }
    }

    @Test
    fun `shared note image id vector matches extension extractImageIds`() {
        // 共享向量（扩展 vault-ops.mjs 同读）：笔记图片 id 提取的 JS \s 空白集与 JS trim 两端一致
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/note-image-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("missing resource interop/note-image-cases.json")
        val arr = kotlinx.serialization.json.Json.parseToJsonElement(raw) as kotlinx.serialization.json.JsonArray
        assertTrue("cases=" + arr.size, arr.size >= 13)
        for (el in arr) {
            val o = el as kotlinx.serialization.json.JsonObject
            val name = (o["name"] as kotlinx.serialization.json.JsonPrimitive).content
            val content = (o["content"] as kotlinx.serialization.json.JsonPrimitive).content
            val ids = (o["ids"] as kotlinx.serialization.json.JsonArray).map { (it as kotlinx.serialization.json.JsonPrimitive).content }
            assertEquals(name, ids, KdbxVault.extractImageIds(content))
        }
    }
}
