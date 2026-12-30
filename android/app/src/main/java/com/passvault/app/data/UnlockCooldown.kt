package com.passvault.app.data

/**
 * 解锁失败冷却时间计算（第 5 次失败起冷却 30 秒）。
 * 一律基于单调时钟（SystemClock.elapsedRealtime）：系统墙钟往前/往后调整不能绕过或延长冷却。
 */
object UnlockCooldown {
    const val DURATION_MS = 30_000L
    const val MAX_MS = 60_000L

    /** 失败达到阈值后的冷却截止（单调时钟毫秒） */
    fun untilAfterFail(nowMono: Long): Long = nowMono + DURATION_MS

    /** 剩余冷却毫秒（夹紧到 0..MAX_MS，防止损坏值造成超长冷却） */
    fun remaining(untilMono: Long, nowMono: Long): Long = (untilMono - nowMono).coerceIn(0L, MAX_MS)

    /**
     * 旧版按墙钟记录的截止时间 → 单调时钟截止时间。
     * 只接受剩余 1..MAX_MS 的合理值（升级后仍冷却剩余时长），其余（墙钟被调过、已过期、损坏）一律丢弃返回 0。
     */
    fun migrateLegacy(legacyWallUntil: Long, wallNow: Long, monoNow: Long): Long {
        if (legacyWallUntil <= 0L) return 0L
        val remain = legacyWallUntil - wallNow
        if (remain !in 1..MAX_MS) return 0L
        return monoNow + remain
    }
}
