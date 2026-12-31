package com.passvault.app.crypto

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

/** RFC 6238 TOTP：Base32 密钥 + HMAC-SHA1 / 30s 周期 / 6 位数字。
 *  支持 Steam 令牌：密钥带 steam:// 前缀时用 Steam 字母表输出 5 位（Steam Guard 同款） */
object Totp {

    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
    private const val PERIOD = 30
    private const val DIGITS = 6
    private const val STEAM_PREFIX = "steam://"
    private const val STEAM_ALPHABET = "23456789BCDFGHJKMNPQRTVWXY"
    private const val STEAM_DIGITS = 5
    private val STEAM_LABEL = Regex("^steam([:\\s]|$)", RegexOption.IGNORE_CASE)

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

    /** 把 otpauth:// URI、steam:// 前缀与带空格密钥归一化成 code() 可直接使用的形式（与扩展端 otpauthToSecret 一致） */
    fun normalizeSecret(raw: String): String {
        val t = raw.trim()
        // Steam Guard：Bitwarden/KeePassXC 用 steam://<base32> 存储令牌
        if (t.startsWith(STEAM_PREFIX, true)) return t.replace(" ", "")
        if (t.startsWith("otpauth://", true)) {
            // 不用 java.net.URI：label / issuer 带空格或未编码字符时它直接抛异常，会把整串 URI 当密钥解出垃圾码
            // fragment 不属于查询参数：`?secret=ABC#x` 里的 #x 不能并进密钥（扩展端 new URL().searchParams 同样丢弃）
            val query = t.substringAfter('?', "").substringBefore('#')
            val params = query.split("&").mapNotNull {
                val i = it.indexOf('=')
                if (i <= 0) return@mapNotNull null
                val key = it.substring(0, i).lowercase()
                val value = runCatching { java.net.URLDecoder.decode(it.substring(i + 1), "UTF-8") }
                    .getOrDefault(it.substring(i + 1))
                key to value
            }.toMap()
            val secret = (params["secret"] ?: return "").replace(Regex("\\s+"), "")
            if (secret.isEmpty()) return ""
            val issuer = params["issuer"].orEmpty()
            val rawLabel = t.substringBefore('?').substringBefore('#').drop(10).substringAfter('/', "")
            // label 与参数一样做 URL 解码（扩展端 decodeURIComponent）：`%53team:user` 也是 Steam 令牌；非法编码保留原文
            val label = runCatching { java.net.URLDecoder.decode(rawLabel, "UTF-8") }.getOrDefault(rawLabel)
            // issuer=Steam 或 label 以 Steam:/Steam /仅 Steam 开头的 otpauth 码按 Steam 令牌处理；
            // 仅子串包含 steam（如标题「r33-ext-steamlabel」）的普通 TOTP 条目不能误判
            if (issuer.equals("Steam", true) || STEAM_LABEL.containsMatchIn(label)) {
                return STEAM_PREFIX + secret
            }
            return secret
        }
        return t.replace(" ", "")
    }

    fun code(secret: String, atSeconds: Long = System.currentTimeMillis() / 1000): String? {
        val normalized = normalizeSecret(secret)
        val isSteam = normalized.startsWith(STEAM_PREFIX, true)
        val raw = if (isSteam) normalized.substring(STEAM_PREFIX.length).trim() else normalized
        // Steam maFile 的 shared_secret 是 Base64；steam:// 约定（Bitwarden/KeePassXC）是 Base32。
        // 含小写字母 → Base64，否则按 Base32。
        val key = if (isSteam && raw.any { it in 'a'..'z' }) {
            runCatching { java.util.Base64.getDecoder().decode(raw) }.getOrElse { ByteArray(0) }
        } else {
            base32Decode(raw)
        }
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
        if (isSteam) {
            var v = num.toLong() and 0x7FFFFFFFL
            val out = StringBuilder()
            repeat(STEAM_DIGITS) {
                out.append(STEAM_ALPHABET[(v % STEAM_ALPHABET.length).toInt()])
                v /= STEAM_ALPHABET.length
            }
            return out.toString()
        }
        val mod = (10.0.pow(DIGITS.toDouble())).toInt()
        return (num % mod).toString().padStart(DIGITS, '0')
    }

    fun secondsRemaining(atSeconds: Long = System.currentTimeMillis() / 1000): Int =
        (PERIOD - (atSeconds % PERIOD)).toInt()
}
