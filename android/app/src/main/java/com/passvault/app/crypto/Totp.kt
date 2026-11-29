package com.passvault.app.crypto

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

/** RFC 6238 TOTP：Base32 密钥 + HMAC-SHA1 / 30s 周期 / 6 位数字（与 Web 端一致） */
object Totp {

    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val PERIOD = 30
    private const val DIGITS = 6

    fun base32Decode(s: String): ByteArray {
        val clean = s.uppercase().replace("=", "").replace(Regex("\\s+"), "")
        var bits = 0
        var value = 0
        val out = ArrayList<Byte>(clean.length * 5 / 8 + 1)
        for (c in clean) {
            val i = ALPHABET.indexOf(c)
            if (i < 0) continue
            value = (value shl 5) or i
            bits += 5
            if (bits >= 8) {
                out.add(((value shr (bits - 8)) and 0xFF).toByte())
                bits -= 8
            }
        }
        return out.toByteArray()
    }

    fun code(secret: String, atSeconds: Long = System.currentTimeMillis() / 1000): String? {
        val key = base32Decode(secret)
        if (key.isEmpty()) return null
        val counter = atSeconds / PERIOD
        val msg = ByteArray(8)
        for (i in 0 until 8) {
            msg[i] = ((counter shr ((7 - i) * 8)) and 0xFF).toByte()
        }
        val mac = try {
            val m = Mac.getInstance("HmacSHA1")
            m.init(SecretKeySpec(key, "HmacSHA1"))
            m.doFinal(msg)
        } catch (_: Exception) {
            return null
        }
        val off = mac[mac.size - 1].toInt() and 0x0f
        val num = ((mac[off].toInt() and 0x7f) shl 24) or
            ((mac[off + 1].toInt() and 0xff) shl 16) or
            ((mac[off + 2].toInt() and 0xff) shl 8) or
            (mac[off + 3].toInt() and 0xff)
        val mod = (10.0.pow(DIGITS.toDouble())).toInt()
        return (num % mod).toString().padStart(DIGITS, '0')
    }

    fun secondsRemaining(atSeconds: Long = System.currentTimeMillis() / 1000): Int =
        (PERIOD - (atSeconds % PERIOD)).toInt()
}
