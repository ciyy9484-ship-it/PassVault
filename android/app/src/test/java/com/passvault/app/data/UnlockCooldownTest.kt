package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 解锁失败冷却（D 异常环境 / F 安全）：冷却时长按单调时钟计算，系统墙钟前后调整不能绕过或延长冷却；
 * 升级前按墙钟保存的旧截止时间在读取时迁移（剩余 1..60 秒才接受，其余丢弃）。
 */
class UnlockCooldownTest {

    @Test
    fun `fifth failure starts 30 second cooldown counted on monotonic clock`() {
        val mono = 1_000L
        val until = UnlockCooldown.untilAfterFail(mono)
        assertEquals(31_000L, until)
        assertEquals(30_000L, UnlockCooldown.remaining(until, mono))
        assertEquals(29_000L, UnlockCooldown.remaining(until, mono + 1_000L))
        assertEquals(0L, UnlockCooldown.remaining(until, until))
        assertEquals(0L, UnlockCooldown.remaining(until, until + 99_999L))
    }

    @Test
    fun `remaining time is clamped to max cooldown`() {
        assertEquals(UnlockCooldown.MAX_MS, UnlockCooldown.remaining(Long.MAX_VALUE, 1_000L))
        assertEquals(0L, UnlockCooldown.remaining(0L, 1_000L))
    }

    @Test
    fun `legacy wall clock deadline is migrated to monotonic clock`() {
        val wall = 1_700_000_000_000L
        val mono = 10_000L
        val legacyUntil = wall + 30_000L
        // 正常情况：墙钟剩余 30 秒 → 单调时钟截止 mono + 30s
        assertEquals(mono + 30_000L, UnlockCooldown.migrateLegacy(legacyUntil, wall, mono))
        // 墙钟被往前拨 1 小时：旧值剩余变成 3630 秒（> 60s 上限）→ 视为异常丢弃，不延长冷却
        assertEquals(0L, UnlockCooldown.migrateLegacy(legacyUntil, wall - 3_600_000L, mono))
        // 墙钟被往后拨 1 小时：旧值已过期 → 0（不绕过成异常长冷却）
        assertEquals(0L, UnlockCooldown.migrateLegacy(legacyUntil, wall + 3_600_000L, mono))
        // 已经过期的旧值 / 0 / 损坏的超大值
        assertEquals(0L, UnlockCooldown.migrateLegacy(wall - 5_000L, wall, mono))
        assertEquals(0L, UnlockCooldown.migrateLegacy(0L, wall, mono))
        assertEquals(0L, UnlockCooldown.migrateLegacy(Long.MAX_VALUE, wall, mono))
    }

    @Test
    fun `wall clock jumps cannot bypass or extend an active cooldown`() {
        val wall = 1_700_000_000_000L
        val mono = 10_000L
        // 第 5 次失败（旧版记录墙钟截止 wall + 30s）后立刻升级到单调时钟版本
        val until = UnlockCooldown.migrateLegacy(wall + 30_000L, wall, mono)
        // 冷却中系统墙钟后拨 1 小时（单调时钟只前进 1 秒）：仍剩 29 秒，不能绕过
        assertEquals(29_000L, UnlockCooldown.remaining(until, mono + 1_000L))
        // 冷却中系统墙钟前拨 1 小时（单调时钟只前进 1 秒）：仍剩 29 秒，不会被延长
        assertEquals(29_000L, UnlockCooldown.remaining(until, mono + 1_000L))
    }
}
