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
        // 按 Unicode 码点判定字符类别与去重，对齐扩展（\p{Ll}/\p{Lu}/\p{Nd}/[^\p{L}\p{Nd}] 与 new Set(p)）：
        // 代理对（emoji / CJK 扩展 B）算一个字符，不能被拆成高低两个 Char
        val cps = password.codePoints().toArray()
        val classes = listOf(
            cps.any { Character.getType(it) == Character.LOWERCASE_LETTER.toInt() },
            cps.any { Character.getType(it) == Character.UPPERCASE_LETTER.toInt() },
            cps.any { Character.isDigit(it) },
            cps.any { !Character.isLetterOrDigit(it) },
        ).count { it }
        // 只用了一种字符类型（如纯小写单词）且不算长
        if (classes <= 1 && password.length < 12) return true
        // 几乎全是同一种字符（如 aaaaaaa1）
        if (cps.toSet().size <= 2) return true
        return password.lowercase() in COMMON
    }

    /** 与扩展 String.prototype.trim() 判空口径一致：NBSP(U+00A0)、BOM(U+FEFF)、Zs 空格与行终止符都算空白 */
    private fun isJsBlank(s: String?): Boolean {
        if (s == null) return true
        for (c in s) {
            val ws = c == '\t' || c == '\n' || c == '\u000B' || c == '\u000C' || c == '\r' ||
                c == ' ' || c == '\u00A0' || c == '\uFEFF' || c == '\u2028' || c == '\u2029' ||
                Character.getType(c) == Character.SPACE_SEPARATOR.toInt()
            if (!ws) return false
        }
        return true
    }

    fun audit(items: List<VaultItem>, now: Long = System.currentTimeMillis()): Report {
        val passwords = items.filter { !it.deleted && it.type == "password" }
        val weak = passwords.filter { isWeak(it.fields["password"].orEmpty()) }
        val reused = passwords
            .filter { !isJsBlank(it.fields["password"]) }
            .groupBy { it.fields["password"]!! }
            .values
            .filter { it.size >= 2 }
            .sortedByDescending { it.size }
        val cut = now - STALE_DAYS * DAY_MS
        val stale = passwords.filter { it.updatedAt in 1 until cut }
        val no2fa = passwords.filter { isJsBlank(it.fields["totpSecret"]) }
        return Report(passwords.size, weak, reused, stale, no2fa)
    }
}
