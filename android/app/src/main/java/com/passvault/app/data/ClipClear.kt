package com.passvault.app.data

/**
 * 敏感剪贴板定时清除的纯逻辑（可单测）：
 * - 触发时刻按单调时钟 elapsedRealtime 计算，不受系统墙钟调整影响
 * - 只清除自己写入的内容（label 匹配），用户后来复制了别的东西时不覆盖
 */
object ClipClear {
    const val LABEL = "PassVault"
    const val DEFAULT_SEC = 45

    fun clearSec(sec: Int): Int = if (sec in Prefs.CLIP_CLEAR_OPTIONS) sec else DEFAULT_SEC

    fun triggerAt(elapsedNow: Long, sec: Int): Long = elapsedNow + clearSec(sec) * 1000L

    fun shouldClear(label: CharSequence?): Boolean = label?.toString() == LABEL

    /**
     * 回前台兜底判断（用户在「设置 → 强行停止」会取消 AlarmManager，剪贴板明文不再被清除）：
     * pendingUntil 是 copySensitive 记下的单调时钟触发时刻（0=没有待清除记录）。
     * 返回 -1：无记录；0：已到期应立即清除；>0：剩余毫秒（重新排程 Handler + Alarm）。
     * 设备重启后单调时钟回绕或异常大值一律视为到期立即清除，避免明文长期残留。
     */
    fun pendingAction(pendingUntil: Long, elapsedNow: Long, maxSec: Int = 24 * 3600): Long {
        if (pendingUntil <= 0L) return -1L
        val remain = pendingUntil - elapsedNow
        return when {
            remain <= 0L -> 0L
            remain > maxSec * 1000L -> 0L
            else -> remain
        }
    }

    enum class ClipPendingDecision { NONE, CLEAR, DROP, REARM, WAIT }

    /**
     * 回前台兜底的最终决策：到期且读不到剪贴板（onStart 时窗口还没焦点，系统拒绝访问 primaryClip=null）
     * 必须保留记录等解锁后再试，不能把记录清零让明文永久残留。
     */
    fun pendingDecision(
        pendingUntil: Long,
        elapsedNow: Long,
        hasClip: Boolean,
        labelMatches: Boolean,
        maxSec: Int = 24 * 3600,
    ): ClipPendingDecision {
        val action = pendingAction(pendingUntil, elapsedNow, maxSec)
        return when {
            action < 0L -> ClipPendingDecision.NONE
            action > 0L -> ClipPendingDecision.REARM
            !hasClip -> ClipPendingDecision.WAIT
            labelMatches -> ClipPendingDecision.CLEAR
            else -> ClipPendingDecision.DROP
        }
    }
}
