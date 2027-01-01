package com.passvault.app.data

/**
 * 与浏览器扩展 JS String.prototype.trim / trimStart 相同的空白集（WhiteSpace + LineTerminator）：
 * TAB/LF/VT/FF/CR/空格、NBSP(U+00A0)、BOM(U+FEFF)、U+2028、U+2029 与 Zs 空格。
 * Kotlin isBlank/trim 用 Character.isWhitespace ∪ isSpaceChar：不把 BOM 当空白，却把 U+001C–U+001F 当空白，
 * 与 JS 相反；跨端导入/导出/匹配的判空口径必须统一走这里。
 */
internal object JsText {
    fun isBlank(s: String?): Boolean {
        if (s == null) return true
        for (c in s) if (!isWs(c)) return false
        return true
    }

    fun trim(s: String): String = s.trim { isWs(it) }

    fun trimStart(s: String): String = s.trimStart { isWs(it) }

    /** 等价 JS `s.replace(/\s+$/, '')` */
    fun trimEnd(s: String): String = s.trimEnd { isWs(it) }

    /** 去掉字符串里所有 JS 空白（等价 JS `s.replace(/\s+/g, '')`） */
    fun removeWhitespace(s: String): String {
        if (s.none { isWs(it) }) return s
        val sb = StringBuilder(s.length)
        for (c in s) if (!isWs(c)) sb.append(c)
        return sb.toString()
    }

    /** 单个字符是否是 JS 空白（等价 JS `\s`） */
    fun isWhitespace(c: Char): Boolean = isWs(c)

    private val jsDecNumber = Regex("^[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?$")

    /** 等价 JS `Number(s)`（StringToNumber）：JS trim 后空串 0、Infinity 字面量、0x/0b/0o 前缀、十进制（含指数），其余 NaN */
    fun stringToNumber(raw: String): Double {
        val s = trim(raw)
        if (s.isEmpty()) return 0.0
        when (s) {
            "Infinity", "+Infinity" -> return Double.POSITIVE_INFINITY
            "-Infinity" -> return Double.NEGATIVE_INFINITY
        }
        if (s.length > 2 && s[0] == '0') {
            when (s[1]) {
                'x', 'X' -> return s.substring(2).toLongOrNull(16)?.toDouble() ?: Double.NaN
                'b', 'B' -> return s.substring(2).toLongOrNull(2)?.toDouble() ?: Double.NaN
                'o', 'O' -> return s.substring(2).toLongOrNull(8)?.toDouble() ?: Double.NaN
            }
        }
        if (!jsDecNumber.matches(s)) return Double.NaN
        return s.toDoubleOrNull() ?: Double.NaN
    }

    /** 与 JS `\s` 等价的字符类内容（正则里用）：TAB/LF/VT/FF/CR/空格、NBSP、BOM、U+2028/2029 与 Zs 空格 */
    const val JS_WS = "\\t\\n\\x0B\\x0C\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"

    private fun isWs(c: Char): Boolean =
        c == '\t' || c == '\n' || c == '\u000B' || c == '\u000C' || c == '\r' ||
            c == ' ' || c == '\u00A0' || c == '\uFEFF' || c == '\u2028' || c == '\u2029' ||
            Character.getType(c) == Character.SPACE_SEPARATOR.toInt()
}
