package com.passvault.app.ui

import java.security.SecureRandom
import kotlin.math.roundToInt

object PwGen {
    private val rnd = SecureRandom()

    data class Opt(
        val upper: Boolean = true,
        val lower: Boolean = true,
        val digits: Boolean = true,
        val symbols: Boolean = false,
        val excludeConfusable: Boolean = true,
    )

    fun gen(len: Int, opt: Opt): String {
        var upper = "ABCDEFGHJKLMNPQRSTUVWXYZ"
        var lower = "abcdefghijkmnpqrstuvwxyz"
        var digits = "23456789"
        if (!opt.excludeConfusable) {
            upper += "IO"
            lower += "lo"
            digits += "01"
        }
        var pool = ""
        if (opt.upper) pool += upper
        if (opt.lower) pool += lower
        if (opt.digits) pool += digits
        if (opt.symbols) pool += "!@#$%^&*()-_=+[]{};:,.?"
        if (pool.isEmpty()) pool = lower + digits
        return buildString { repeat(len) { append(pool[rnd.nextInt(pool.length)]) } }
    }
}
