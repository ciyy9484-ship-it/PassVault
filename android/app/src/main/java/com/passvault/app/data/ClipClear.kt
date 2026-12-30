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
}
