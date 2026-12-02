package com.passvault.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PwGenTest {

    private fun many(opt: PwGen.Opt, rounds: Int = 120, len: Int = 32): String =
        buildString { repeat(rounds) { append(PwGen.gen(len, opt)) } }

    @Test
    fun `default excludes confusable characters`() {
        val out = many(PwGen.Opt())
        assertTrue(out.none { it in "01IOlo" })
    }

    @Test
    fun `confusable toggle allows 0 1 I O l o`() {
        val out = many(PwGen.Opt(includeConfusable = true))
        assertTrue(out.any { it in "01IOlo" })
    }

    @Test
    fun `symbols pool matches generator set`() {
        val out = many(PwGen.Opt(upper = false, lower = false, digits = false, symbols = true))
        assertTrue(out.all { it in PwGen.SYMBOLS })
    }

    @Test
    fun `digits use 2 to 9 by default`() {
        val out = many(PwGen.Opt(upper = false, lower = false, digits = true))
        assertTrue(out.all { it in "23456789" })
        assertEquals(32 * 120, out.length)
    }

    @Test
    fun `length is honoured`() {
        assertEquals(10, PwGen.gen(10, PwGen.Opt()).length)
    }
}