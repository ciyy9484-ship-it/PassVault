package com.passvault.app.crypto

import com.passvault.app.data.KdbxVault
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * TOTP 归一化/出码与 otpauth 拼装的空白口径对齐扩展 totp.js/interop.js（JS trim / \s）：
 * BOM(U+FEFF) 在 JS 里是空白、U+001C–U+001F 不是；Kotlin trim/\s 恰好相反。
 * 期望值来自 probe-totp-ext.txt 与 probe-totp-otpauth-ext.txt（扩展实测输出）。
 */
class TotpJsWhitespaceTest {

    private val bom = "\uFEFF"
    private val nbsp = "\u00A0"
    private val sep = "\u001C"
    private val ts = 1700000000L

    @Test
    fun normalizeSecretWhitespaceFollowsJsTrim() {
        val cases = listOf(
            "JBSWY3DPEHPK3PXP" to "JBSWY3DPEHPK3PXP",
            bom + "otpauth://totp/x?secret=JBSWY3DPEHPK3PXP" to "JBSWY3DPEHPK3PXP",
            "otpauth://totp/x?secret=${nbsp}JBSWY3DPEHPK3PXP" to "JBSWY3DPEHPK3PXP",
            "otpauth://totp/x?secret=${bom}JBSWY3DPEHPK3PXP" to "JBSWY3DPEHPK3PXP",
            "otpauth://totp/steam${nbsp}user?secret=JBSWY3DPEHPK3PXP" to "steam://JBSWY3DPEHPK3PXP",
            "otpauth://totp/steam${sep}user?secret=JBSWY3DPEHPK3PXP" to "JBSWY3DPEHPK3PXP",
            "otpauth://totp/x?secret=${nbsp}" to "",
            "${nbsp}JBSWY3DPEHPK3PXP" to "JBSWY3DPEHPK3PXP",
            "${bom}steam://JBSWY3DPEHPK3PXP" to "steam://JBSWY3DPEHPK3PXP",
            "steam://${nbsp}JBSWY3DPEHPK3PXP" to "steam://${nbsp}JBSWY3DPEHPK3PXP",
            "otpauth://totp/x?secret=${sep}JBSWY3DPEHPK3PXP" to "${sep}JBSWY3DPEHPK3PXP",
        )
        for ((raw, exp) in cases) {
            assertEquals("normalizeSecret(" + raw.map { it.code }.joinToString(",") + ")", exp, Totp.normalizeSecret(raw))
        }
    }

    @Test
    fun codeWhitespaceFollowsJsTrim() {
        assertEquals("324550", Totp.code("JBSWY3DPEHPK3PXP", ts))
        assertEquals("324550", Totp.code(bom + "otpauth://totp/x?secret=JBSWY3DPEHPK3PXP", ts))
        assertEquals("324550", Totp.code("otpauth://totp/x?secret=${nbsp}JBSWY3DPEHPK3PXP", ts))
        assertEquals("2KM2P", Totp.code("otpauth://totp/steam${nbsp}user?secret=JBSWY3DPEHPK3PXP", ts))
        assertEquals("324550", Totp.code("otpauth://totp/steam${sep}user?secret=JBSWY3DPEHPK3PXP", ts))
        assertNull(Totp.code("otpauth://totp/x?secret=${nbsp}", ts))
        assertEquals("2KM2P", Totp.code("${bom}steam://JBSWY3DPEHPK3PXP", ts))
        assertEquals("2KM2P", Totp.code("steam://${nbsp}JBSWY3DPEHPK3PXP", ts))
        assertEquals("324550", Totp.code("otpauth://totp/x?secret=${sep}JBSWY3DPEHPK3PXP", ts))
    }

    @Test
    fun totpToOtpauthWhitespaceFollowsJsTrim() {
        assertEquals("otpauth://totp/t?secret=JBSWY3DPEHPK3PXP", KdbxVault.totpToOtpauth("JBSWY3DPEHPK3PXP", "t"))
        assertEquals("otpauth://totp/%C2%A0?secret=JBSWY3DPEHPK3PXP", KdbxVault.totpToOtpauth("JBSWY3DPEHPK3PXP", nbsp))
        assertEquals("otpauth://totp/t?secret=JBSWY3DPEHPK3PXP", KdbxVault.totpToOtpauth(" ${nbsp}JBSWY3DPEHPK3PXP ", "t"))
        assertEquals("otpauth://totp/x?secret=ABC", KdbxVault.totpToOtpauth("otpauth://totp/x?secret=ABC", "t"))
        assertEquals("otpauth://totp/x?secret=ABC", KdbxVault.totpToOtpauth(bom + "otpauth://totp/x?secret=ABC", "t"))
        assertEquals("steam://JBSWY3DPEHPK3PXP", KdbxVault.totpToOtpauth("steam://JBSWY3DPEHPK3PXP", "t"))
        assertEquals(
            "otpauth://totp/x?secret=${nbsp}JBSWY3DPEHPK3PXP",
            KdbxVault.totpToOtpauth("otpauth://totp/x?secret=${nbsp}JBSWY3DPEHPK3PXP", "t"),
        )
    }
}
