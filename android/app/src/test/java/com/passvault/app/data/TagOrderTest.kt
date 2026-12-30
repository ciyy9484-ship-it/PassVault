package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TagOrderTest {
    @Test
    fun `saved order wins and unknown tags are appended`() {
        val present = listOf("支付", "主用", "邮箱", "银行")
        val saved = listOf("主用", "邮箱", "已经删掉的标签")
        val out = TagOrder.ordered(present, saved)
        assertEquals(listOf("主用", "邮箱"), out.take(2))
        assertEquals(setOf("支付", "银行"), out.drop(2).toSet())
        assertEquals(4, out.size)
    }

    @Test
    fun `without saved order tags are sorted by collation`() {
        assertEquals(listOf("a", "b", "c"), TagOrder.ordered(listOf("b", "a", "c"), emptyList()))
    }

    @Test
    fun `duplicates and blanks are dropped`() {
        assertEquals(listOf("a", "b"), TagOrder.ordered(listOf("a", " ", "b", "a"), emptyList()))
        assertEquals(listOf("a", "b"), TagOrder.ordered(listOf("a", "b"), listOf("a", "a", " ")))
    }

    @Test
    fun `parseInput splits separators and trims`() {
        assertEquals(listOf("工作", "游戏"), TagOrder.parseInput(" 工作 , 游戏 "))
        assertEquals(listOf("a", "b", "c"), TagOrder.parseInput("a，b；c"))
        assertEquals(listOf("x"), TagOrder.parseInput("x,, ,x"))
        assertEquals(emptyList<String>(), TagOrder.parseInput("   "))
        assertEquals(listOf("ab"), TagOrder.parseInput("a\u0000b"))
        assertEquals(listOf("标签"), TagOrder.parseInput("标签:标签"))
    }
}
