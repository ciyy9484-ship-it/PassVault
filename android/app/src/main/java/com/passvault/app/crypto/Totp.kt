package com.passvault.app.crypto

import com.passvault.app.data.JsText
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

    fun base32Decode(s: String): ByteArray {
        val clean = JsText.removeWhitespace(s.uppercase().replace("=", ""))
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

    /** 扩展 `/^steam([:\s]|$)/i` 的等价判定：\s 按 JS 空白集（含 NBSP/BOM/Zs，不含 U+001C–U+001F） */
    private fun isSteamLabel(label: String): Boolean {
        if (!label.startsWith("steam", true)) return false
        if (label.length == 5) return true
        val c = label[5]
        return c == ':' || JsText.isWhitespace(c)
    }

    private fun hexVal(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }

    /**
     * 等价扩展 totp.js 的 decodeParam：`+` → 空格后按 JS decodeURIComponent 严格解码。
     * 非法百分号编码或非法 UTF-8 字节序列（%FF、%C0%AF、代理区 %ED%A0%80 等）抛 URIError → 返回未替换 `+` 的原文；
     * java.net.URLDecoder 对非法 UTF-8 不抛异常而是替换成 U+FFFD，会把畸形 secret 解成另一把密钥。
     */
    private fun decodeParam(v: String): String {
        val s = v.replace('+', ' ')
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            if (s[i] != '%') {
                out.append(s[i])
                i++
                continue
            }
            val bytes = java.io.ByteArrayOutputStream()
            var j = i
            while (j < s.length && s[j] == '%') {
                if (j + 2 >= s.length) return v
                val hi = hexVal(s[j + 1])
                val lo = hexVal(s[j + 2])
                if (hi < 0 || lo < 0) return v
                bytes.write((hi shl 4) or lo)
                j += 3
            }
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
            val decoded = try {
                decoder.decode(java.nio.ByteBuffer.wrap(bytes.toByteArray())).toString()
            } catch (_: Exception) {
                return v
            }
            out.append(decoded)
            i = j
        }
        return out.toString()
    }

    /** 把 otpauth:// URI、steam:// 前缀与带空格密钥归一化成 code() 可直接使用的形式（与扩展端 otpauthToSecret 一致） */
    fun normalizeSecret(raw: String): String {
        val t = JsText.trim(raw)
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
                val value = decodeParam(it.substring(i + 1))
                key to value
            }.toMap()
            val secret = JsText.removeWhitespace(params["secret"] ?: return "")
            if (secret.isEmpty()) return ""
            val issuer = params["issuer"].orEmpty()
            val rawLabel = t.substringBefore('?').substringBefore('#').drop(10).substringAfter('/', "")
            // label 与参数一样做 URL 解码（扩展端 decodeURIComponent）：`%53team:user` 也是 Steam 令牌；非法编码保留原文
            val label = decodeParam(rawLabel)
            // issuer=Steam 或 label 以 Steam:/Steam /仅 Steam 开头的 otpauth 码按 Steam 令牌处理；
            // 仅子串包含 steam（如标题「r33-ext-steamlabel」）的普通 TOTP 条目不能误判
            if (issuer.equals("Steam", true) || isSteamLabel(label)) {
                return STEAM_PREFIX + secret
            }
            return secret
        }
        // 等价扩展 totp.js otpauthToSecret 第 71 行 `return t`：普通 secret 只 trim 两端，内部空白原样保留（出码时 base32Decode 再去空白）
        return t
    }

    fun code(secret: String, atSeconds: Long = System.currentTimeMillis() / 1000): String? {
        val normalized = normalizeSecret(secret)
        val isSteam = normalized.startsWith(STEAM_PREFIX, true)
        val raw = if (isSteam) JsText.trim(normalized.substring(STEAM_PREFIX.length)) else normalized
        // Steam maFile 的 shared_secret 是 Base64；steam:// 约定（Bitwarden/KeePassXC）是 Base32。
        // 含小写字母 → Base64，否则按 Base32。
        val key = if (isSteam && raw.any { it in 'a'..'z' }) {
            runCatching { java.util.Base64.getDecoder().decode(raw) }.getOrElse { ByteArray(0) }
        } else {
            base32Decode(raw)
        }
        if (key.isEmpty()) return null
        // 等价扩展 totp.js 的 Math.floor(nowSec / 30)：Kotlin `/` 向零截断，1970 前的负时间戳会落到相邻窗口
        val counter = Math.floorDiv(atSeconds, PERIOD.toLong())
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
