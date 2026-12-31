package com.passvault.app.crypto

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Steam 令牌（Steam Guard）编解码测试 */
class TotpSteamTest {

    // Steam 字母表（与 Valve 官方一致）
    private val steamAlphabet = "23456789BCDFGHJKMNPQRTVWXY"

    /** 独立参考实现：标准 TOTP 计数器 → Steam 字母表 5 位 */
    private fun referenceSteamCode(secretBase32: String, atSeconds: Long): String {
        val key = Totp.base32Decode(secretBase32)
        val counter = atSeconds / 30
        val msg = ByteArray(8)
        for (i in 0 until 8) msg[i] = ((counter shr ((7 - i) * 8)) and 0xFF).toByte()
        val mac = javax.crypto.Mac.getInstance("HmacSHA1").run {
            init(javax.crypto.spec.SecretKeySpec(key, "HmacSHA1"))
            doFinal(msg)
        }
        val off = mac[mac.size - 1].toInt() and 0x0f
        var full = (((mac[off].toInt() and 0x7f) shl 24) or
            ((mac[off + 1].toInt() and 0xff) shl 16) or
            ((mac[off + 2].toInt() and 0xff) shl 8) or
            (mac[off + 3].toInt() and 0xff)).toLong() and 0x7FFFFFFFL
        val out = StringBuilder()
        repeat(5) {
            out.append(steamAlphabet[(full % steamAlphabet.length).toInt()])
            full /= steamAlphabet.length
        }
        return out.toString()
    }

    @Test
    fun `steam code matches reference implementation`() {
        val secret = "JBSWY3DPEHPK3PXP"
        for (t in listOf(0L, 300L, 1234567L, 1700000000L)) {
            val got = Totp.code("steam://$secret", t)
            val want = referenceSteamCode(secret, t)
            assertEquals("t=$t", want, got)
        }
    }

    @Test
    fun `steam code format is 5 chars from steam alphabet`() {
        val code = Totp.code("steam://JBSWY3DPEHPK3PXP", 1700000000L)
        assertNotNull(code)
        assertEquals(5, code!!.length)
        code.forEach { assertTrue(it in steamAlphabet) }
    }

    @Test
    fun `steam prefix is case insensitive and space tolerant`() {
        val a = Totp.code("steam://JBSWY3DPEHPK3PXP", 42L)
        val b = Totp.code("STEAM://JBSWY3DPEHPK3PXP", 42L)
        val c = Totp.code("steam://JBSW Y3DP EHPK3PXP", 42L)
        assertEquals(a, b)
        assertEquals(a, c)
    }

    @Test
    fun `base64 shared secret (steam maFile style) matches base32`() {
        val b32 = "JBSWY3DPEHPK3PXP"
        val b64 = java.util.Base64.getEncoder().encodeToString(Totp.base32Decode(b32))
        val fromB32 = Totp.code("steam://$b32", 1700000000L)
        val fromB64 = Totp.code("steam://$b64", 1700000000L)
        assertEquals(fromB32, fromB64)
    }

    @Test
    fun `otpauth uri is normalized before generating code`() {
        val plain = Totp.code("JBSWY3DPEHPK3PXP", 1700000000L)
        assertEquals(plain, Totp.code("otpauth://totp/GitHub:alice?issuer=GitHub&secret=JBSWY3DPEHPK3PXP", 1700000000L))
        assertEquals(plain, Totp.code("otpauth://totp/示例:alice?secret=jbswy3dpehpk3pxp", 1700000000L))
        // Steam: issuer=Steam 的 otpauth 与 steam:// 等价
        assertEquals(Totp.code("steam://JBSWY3DPEHPK3PXP", 1700000000L), Totp.code("otpauth://totp/Steam:alice?issuer=Steam&secret=JBSWY3DPEHPK3PXP", 1700000000L))
        // 无 secret 的 otpauth 返回 null，不能把 URI 文本当密钥解出垃圾码
        assertNull(Totp.code("otpauth://totp/x", 1700000000L))
        assertEquals("JBSWY3DPEHPK3PXP", Totp.normalizeSecret(" otpauth://totp/alice?secret=JBSWY3DPEHPK3PXP "))
    }

    @Test
    fun `otpauth uri with spaces or uppercase params still normalized`() {
        val plain = Totp.code("JBSWY3DPEHPK3PXP", 1700000000L)
        // label / issuer 带空格时 java.net.URI 会解析失败，不能把整串 URI 当密钥解出垃圾码
        assertEquals(plain, Totp.code("otpauth://totp/My Site:alice?secret=JBSWY3DPEHPK3PXP", 1700000000L))
        assertEquals(plain, Totp.code("otpauth://totp/alice?secret=JBSWY3DPEHPK3PXP&issuer=My Issuer", 1700000000L))
        // 参数名大小写不敏感（对齐扩展端 /[?&]secret=/i）
        assertEquals(plain, Totp.code("otpauth://totp/alice?SECRET=JBSWY3DPEHPK3PXP", 1700000000L))
        // URL 编码的空白密钥
        assertEquals(plain, Totp.code("otpauth://totp/alice?secret=JBSW%20Y3DP%20EHPK3PXP", 1700000000L))
        // Steam 判定仍生效（label 里的 Steam 前缀）
        assertEquals(
            Totp.code("steam://JBSWY3DPEHPK3PXP", 1700000000L),
            Totp.code("otpauth://totp/Steam:alice?issuer=My Steam&secret=JBSWY3DPEHPK3PXP", 1700000000L),
        )
    }

    @Test
    fun `otpauth uri fragment and percent-encoded label or issuer match the extension`() {
        val plain = Totp.code("JBSWY3DPEHPK3PXP", 1700000000L)
        // 扩展端 new URL(...).searchParams 会丢弃 #fragment：secret 不能把 #frag 的字母并进密钥
        assertEquals("JBSWY3DPEHPK3PXP", Totp.normalizeSecret("otpauth://totp/Site?secret=JBSWY3DPEHPK3PXP#frag"))
        assertEquals(plain, Totp.code("otpauth://totp/Site?secret=JBSWY3DPEHPK3PXP#frag", 1700000000L))
        // 百分号编码的 label / issuer：扩展端 decodeURIComponent 后仍识别为 Steam 令牌
        assertEquals("steam://JBSWY3DPEHPK3PXP", Totp.normalizeSecret("otpauth://totp/%53team%3Auser?secret=JBSWY3DPEHPK3PXP"))
        assertEquals("steam://JBSWY3DPEHPK3PXP", Totp.normalizeSecret("otpauth://totp/user?secret=JBSWY3DPEHPK3PXP&issuer=%53team"))
        // 编码的非 Steam issuer 仍按普通 TOTP
        assertEquals("JBSWY3DPEHPK3PXP", Totp.normalizeSecret("otpauth://totp/user?secret=JBSWY3DPEHPK3PXP&issuer=Steam%20Guard"))
        // 非法的百分号序列不能抛异常：保留原始 label
        assertEquals("JBSWY3DPEHPK3PXP", Totp.normalizeSecret("otpauth://totp/100%ZZ:user?secret=JBSWY3DPEHPK3PXP"))
    }

    @Test
    fun `title containing steam substring is not a steam token`() {
        // 普通 TOTP 条目标题含 steam 子串（导出 otpauth label 用标题）不能被误判成 Steam 令牌
        assertEquals("JBSWY3DPEHPK3PXP", Totp.normalizeSecret("otpauth://totp/r33-ext-steamlabel?secret=JBSWY3DPEHPK3PXP"))
        assertEquals("JBSWY3DPEHPK3PXP", Totp.normalizeSecret("otpauth://totp/My Steam:alice?secret=JBSWY3DPEHPK3PXP"))
        assertEquals(Totp.code("JBSWY3DPEHPK3PXP", 1700000000L), Totp.code("otpauth://totp/r33-ext-steamlabel?secret=JBSWY3DPEHPK3PXP", 1700000000L))
        // Steam: 前缀 / Steam Guard: 前缀 / 仅 Steam 仍按 Steam 令牌
        assertEquals("steam://JBSWY3DPEHPK3PXP", Totp.normalizeSecret("otpauth://totp/Steam:alice?secret=JBSWY3DPEHPK3PXP"))
        assertEquals("steam://JBSWY3DPEHPK3PXP", Totp.normalizeSecret("otpauth://totp/Steam Guard:alice?secret=JBSWY3DPEHPK3PXP"))
        assertEquals("steam://JBSWY3DPEHPK3PXP", Totp.normalizeSecret("otpauth://totp/Steam?secret=JBSWY3DPEHPK3PXP"))
    }

    @Test
    fun `standard totp path unaffected by steam support`() {
        // 同一密钥：普通 6 位数字码与 steam 5 位字母码并存
        val six = Totp.code("JBSWY3DPEHPK3PXP", 42L)
        val five = Totp.code("steam://JBSWY3DPEHPK3PXP", 42L)
        assertEquals(6, six!!.length)
        assertEquals(5, five!!.length)
        assertTrue(six.all { it.isDigit() })
    }
}
