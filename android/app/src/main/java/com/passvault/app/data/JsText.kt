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

    private fun isWs(c: Char): Boolean =
        c == '\t' || c == '\n' || c == '\u000B' || c == '\u000C' || c == '\r' ||
            c == ' ' || c == '\u00A0' || c == '\uFEFF' || c == '\u2028' || c == '\u2029' ||
            Character.getType(c) == Character.SPACE_SEPARATOR.toInt()
}
