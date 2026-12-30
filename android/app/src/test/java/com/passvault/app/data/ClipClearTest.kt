package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipClearTest {

    @Test
    fun `trigger uses monotonic elapsed time and configured seconds`() {
        assertEquals(1_000_000L + 45_000L, ClipClear.triggerAt(1_000_000L, 45))
        assertEquals(1_000_000L + 15_000L, ClipClear.triggerAt(1_000_000L, 15))
        assertEquals(1_000_000L + 30_000L, ClipClear.triggerAt(1_000_000L, 30))
        assertEquals(1_000_000L + 90_000L, ClipClear.triggerAt(1_000_000L, 90))
    }

    @Test
    fun `invalid seconds fall back to 45`() {
        assertEquals(45, ClipClear.clearSec(0))
        assertEquals(45, ClipClear.clearSec(-5))
        assertEquals(45, ClipClear.clearSec(60))
        assertEquals(45, ClipClear.clearSec(45))
        assertEquals(1_000_000L + 45_000L, ClipClear.triggerAt(1_000_000L, 0))
        assertEquals(1_000_000L + 45_000L, ClipClear.triggerAt(1_000_000L, 999))
    }

    @Test
    fun `only clears clipboard labeled by passvault`() {
        assertTrue(ClipClear.shouldClear("PassVault"))
        assertFalse(ClipClear.shouldClear(null))
        assertFalse(ClipClear.shouldClear(""))
        assertFalse(ClipClear.shouldClear("其他应用"))
        assertFalse(ClipClear.shouldClear("passvault"))
    }

    @Test
    fun `trigger does not depend on wall clock`() {
        val now = 5_000L
        assertEquals(ClipClear.triggerAt(now, 45), ClipClear.triggerAt(now, 45))
        assertTrue(ClipClear.triggerAt(now + 10_000L, 45) > ClipClear.triggerAt(now, 45))
    }
}
