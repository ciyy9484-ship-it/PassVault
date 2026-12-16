package com.passvault.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class AlphabetIndexTest {

    private val count = INDEX_LETTERS.length

    @Test
    fun `alphabet has 27 letters ending with hash`() {
        assertEquals(27, count)
        assertEquals("ABCDEFGHIJKLMNOPQRSTUVWXYZ#", INDEX_LETTERS)
    }

    @Test
    fun `height not ready or empty count returns -1`() {
        assertEquals(-1, indexLetterAt(10f, 0f, count))
        assertEquals(-1, indexLetterAt(10f, -5f, count))
        assertEquals(-1, indexLetterAt(10f, 100f, 0))
    }

    @Test
    fun `each letter center maps to itself`() {
        val h = 540f
        val cell = h / count
        for (i in 0 until count) {
            assertEquals(i, indexLetterAt(cell * (i + 0.5f), h, count))
        }
    }

    @Test
    fun `boundaries hit first and last letter`() {
        val h = 270f
        assertEquals(0, indexLetterAt(0f, h, count))
        assertEquals(0, indexLetterAt(-20f, h, count))
        assertEquals(count - 1, indexLetterAt(h - 0.01f, h, count))
        assertEquals(count - 1, indexLetterAt(h, h, count))
        assertEquals(count - 1, indexLetterAt(h + 100f, h, count))
    }

    @Test
    fun `letter row boundaries are contiguous`() {
        val h = 270f
        val cell = h / count
        // 每个格子右边界之前仍属于当前字母，右边界开始属于下一个字母
        for (i in 0 until count - 1) {
            assertEquals(i, indexLetterAt(cell * (i + 1) - 0.01f, h, count))
            assertEquals(i + 1, indexLetterAt(cell * (i + 1), h, count))
        }
    }
}
