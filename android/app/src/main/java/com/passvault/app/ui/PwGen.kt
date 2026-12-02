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
        var pool = ""
        if (opt.upper) pool += upper
        if (opt.lower) pool += lower
        if (opt.digits) pool += digits
        if (opt.symbols) pool += SYMBOLS
        if (pool.isEmpty()) pool = lower + digits
        return buildString { repeat(len.coerceIn(1, 256)) { append(pool[rnd.nextInt(pool.length)]) } }
    }
}
