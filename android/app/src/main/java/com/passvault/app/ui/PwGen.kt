package com.passvault.app.ui

import java.security.SecureRandom

object PwGen {
    private val rnd = SecureRandom()

    /** 与「账号本子」生成器一致的符号集 */
    const val SYMBOLS = "\$%&^*()[]@#_!"

    data class Opt(
        val upper: Boolean = true,
        val lower: Boolean = true,
        val digits: Boolean = true,
        val symbols: Boolean = false,
        /** 勾选后允许出现易混字符 0 1 I O l o */
        val includeConfusable: Boolean = false,
    )

    fun gen(len: Int, opt: Opt): String {
        var upper = "ABCDEFGHJKLMNPQRSTUVWXYZ"
        var lower = "abcdefghijkmnpqrstuvwxyz"
        var digits = "23456789"
        if (opt.includeConfusable) {
            upper += "IO"
            lower += "lo"
            digits += "01"
        }
        // 勾选的字符集各算一份：先保证每个勾选的类别至少出现一个字符，再随机补满
        val classes = buildList {
            if (opt.upper) add(upper)
            if (opt.lower) add(lower)
            if (opt.digits) add(digits)
            if (opt.symbols) add(SYMBOLS)
        }.ifEmpty { listOf(lower + digits) }
        val pool = classes.joinToString("")
        // 等价 JS `Math.max(1, Math.min(256, Math.floor(Number(len) || 16)))`：len=0 回退默认 16 位（扩展 pwgen.js）
        val n = if (len == 0) 16 else len.coerceIn(1, 256)
        val chars = CharArray(n)
        var pos = 0
        classes.take(n).forEach { cls -> chars[pos++] = cls[rnd.nextInt(cls.length)] }
        while (pos < n) chars[pos++] = pool[rnd.nextInt(pool.length)]
        // Fisher–Yates 洗牌，用 SecureRandom 而不是默认随机源
        for (i in n - 1 downTo 1) {
            val j = rnd.nextInt(i + 1)
            val t = chars[i]
            chars[i] = chars[j]
            chars[j] = t
        }
        return String(chars)
    }
}
