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
    fun `moved swaps neighbours and ignores out-of-range moves`() {
        val order = listOf("a", "b", "c")
        assertEquals(listOf("b", "a", "c"), TagOrder.moved(order, "a", 1))
        assertEquals(listOf("a", "c", "b"), TagOrder.moved(order, "b", 1))
        assertEquals(order, TagOrder.moved(order, "a", -1))
        assertEquals(order, TagOrder.moved(order, "c", 1))
        assertEquals(order, TagOrder.moved(order, "zzz", 1))
    }
}
