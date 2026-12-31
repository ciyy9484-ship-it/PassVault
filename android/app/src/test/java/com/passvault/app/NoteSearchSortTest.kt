package com.passvault.app

import com.passvault.app.data.NoteSort
import com.passvault.app.data.VaultItem
import com.passvault.app.ui.noteMatchesQuery
import org.junit.Assert.assertEquals
import org.junit.Test
import java.text.Collator
import java.util.Locale

/**
 * 笔记列表的排序与搜索规则应与扩展端（vaultops listItems / types noteSortComparator / matchQuery）一致。
 */
class NoteSearchSortTest {

    private fun note(id: String, title: String, content: String = "", extra: Map<String, String> = emptyMap()) =
        VaultItem(
            id = id,
            type = "note",
            title = title,
            fields = (mapOf("content" to content, "isMarkdown" to "1") + extra).toMutableMap(),
        )

    @Test
    fun `note title sort uses chinese collator like password page and extension`() {
        val notes = listOf(note("n1", "测试"), note("n2", "Alpha"), note("n3", "中文"), note("n4", "10 条"))
        val ordered = notes.sortedWith(NoteSort.Title.comparator(false)).map { it.title }
        val collator = Collator.getInstance(Locale.CHINA)
        val expected = notes.sortedWith(compareBy(collator) { it.title }).map { it.title }
        assertEquals(expected, ordered)
    }

    @Test
    fun `note search matches plain text and ignores internal fields like extension`() {
        val notes = listOf(
            note("n1", "测试", "# 标题\n正文关键字"),
            note("n2", "Alpha", "alpha body"),
            note("n3", "中文", "中文正文"),
            note("n4", "10 条", "十条"),
        )
        fun titles(q: String) = notes.filter { noteMatchesQuery(it, q) }.map { it.title }
        // 与扩展 r17-probe（ext-probe.txt）逐条一致
        assertEquals(listOf("10 条"), titles("1"))
        assertEquals(listOf("测试"), titles("# 标题"))
        assertEquals(listOf("测试"), titles("标题"))
        assertEquals(listOf("测试"), titles("正文关键字"))
        assertEquals(emptyList<String>(), titles("isMarkdown"))
        assertEquals(listOf("10 条"), titles("十条"))
        assertEquals(notes.map { it.title }, titles(""))
    }
}
