package com.passvault.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppAutoLockTest {

    @Test
    fun `zero minutes disables auto lock`() {
        assertFalse(App.shouldAutoLock(now = 10_000_000, last = 0, lockMin = 0))
    }

    @Test
    fun `locks after threshold`() {
        val last = 1_000_000L
        assertFalse(App.shouldAutoLock(now = last + 59_999, last = last, lockMin = 1))
        assertTrue(App.shouldAutoLock(now = last + 60_000, last = last, lockMin = 1))
        assertTrue(App.shouldAutoLock(now = last + 5 * 60_000, last = last, lockMin = 5))
    }
}
