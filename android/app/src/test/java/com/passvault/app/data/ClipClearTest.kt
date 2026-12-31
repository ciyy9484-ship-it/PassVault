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
    fun `pending clipboard action after force stop restart`() {
        // 没有待清除记录：不动作
        assertEquals(-1L, ClipClear.pendingAction(0L, 1_000_000L))
        assertEquals(-1L, ClipClear.pendingAction(-5L, 1_000_000L))
        // 已到期（force-stop 取消了 alarm，期间到点）：立即清除
        assertEquals(0L, ClipClear.pendingAction(1_045_000L, 1_045_000L))
        assertEquals(0L, ClipClear.pendingAction(1_045_000L, 1_200_000L))
        // 未到期：按剩余毫秒重排 Handler + Alarm
        assertEquals(20_000L, ClipClear.pendingAction(1_045_000L, 1_025_000L))
        // 设备重启后单调时钟回绕（旧 uptime 数天留下的记录，剩余 > 24h）/ 异常大值：视为到期立即清除
        assertEquals(0L, ClipClear.pendingAction(100_000_000L, 10_000L))
        assertEquals(0L, ClipClear.pendingAction(Long.MAX_VALUE, 1_000_000L))
    }

    @Test
    fun `trigger does not depend on wall clock`() {
        val now = 5_000L
        assertEquals(ClipClear.triggerAt(now, 45), ClipClear.triggerAt(now, 45))
        assertTrue(ClipClear.triggerAt(now + 10_000L, 45) > ClipClear.triggerAt(now, 45))
    }
}
