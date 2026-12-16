package com.passvault.app.data

/**
 * 离线安全体检：只遍历本机已解锁的内存数据，不联网、不算哈希上传。
 * 统计密码页条目里的弱密码、重复密码、超过 [STALE_DAYS] 天未修改、未绑定两步验证的条目。
 */
object SecurityAudit {

    const val MIN_LENGTH = 8
    const val STALE_DAYS = 180L
    private const val DAY_MS = 24L * 3600 * 1000

    /** 常见弱口令（小写比较）；再配合长度 / 字符种类 / 重复度判断 */
    private val COMMON = setOf(
        "password", "password1", "12345678", "123456789", "1234567890", "qwerty123",
        "abc12345", "11111111", "66666666", "88888888", "iloveyou", "admin123", "00000000",
    )

    data class Report(
        val total: Int,
        /** 弱密码：太短、只有一种字符类型且不够长、重复字符或常见口令 */
        val weak: List<VaultItem>,
        /** 重复密码：每组共用同一密码的条目（每组 ≥ 2 条，按组大小降序） */
        val reused: List<List<VaultItem>>,
        /** 超过 [STALE_DAYS] 天没改过的密码 */
        val stale: List<VaultItem>,
        /** 没有绑定 2FA 的密码条目 */
        val no2fa: List<VaultItem>,
    ) {
        /** 需要用户动手处理的项数（弱密码 + 重复组 + 长期未改）；未开 2FA 只作提示 */
        val todoCount: Int get() = weak.size + reused.size + stale.size
    }

    fun isWeak(password: String): Boolean {
        if (password.isEmpty()) return false
        if (password.length < MIN_LENGTH) return true
        val classes = listOf(
            password.any { it.isLowerCase() },
            password.any { it.isUpperCase() },
            password.any { it.isDigit() },
            password.any { !it.isLetterOrDigit() },
        ).count { it }
        // 只用了一种字符类型（如纯小写单词）且不算长
        if (classes <= 1 && password.length < 12) return true
        // 几乎全是同一种字符（如 aaaaaaa1）
        if (password.toSet().size <= 2) return true
        return password.lowercase() in COMMON
    }

    fun audit(items: List<VaultItem>, now: Long = System.currentTimeMillis()): Report {
        val passwords = items.filter { !it.deleted && it.type == "password" }
        val weak = passwords.filter { isWeak(it.fields["password"].orEmpty()) }
        val reused = passwords
            .filter { !it.fields["password"].isNullOrBlank() }
            .groupBy { it.fields["password"]!! }
            .values
            .filter { it.size >= 2 }
            .sortedByDescending { it.size }
        val cut = now - STALE_DAYS * DAY_MS
        val stale = passwords.filter { it.updatedAt in 1 until cut }
        val no2fa = passwords.filter { it.fields["totpSecret"].isNullOrBlank() }
        return Report(passwords.size, weak, reused, stale, no2fa)
    }
}
