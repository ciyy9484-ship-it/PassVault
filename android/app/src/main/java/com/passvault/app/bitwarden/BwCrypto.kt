package com.passvault.app.bitwarden

import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Bitwarden 账户加密协议实现（对齐官方 Rust SDK bitwarden-crypto 与旧版 jslib 客户端）：
 *
 * - 主密钥: PBKDF2-HMAC-SHA256(主密码 UTF-8 字节, 邮箱小写 UTF-8 字节, kdfIterations, 256bit)
 *   （官方协议 KdfType 只有 0=PBKDF2_SHA256、1=Argon2id；本端仅支持 kdf=0，
 *    kdf=1 在 prelogin 检查处明确拒绝，不存在「PBKDF2-SHA512」这一档）
 * - 登录哈希: PBKDF2(主密钥, 主密码, 1 轮, 256bit) → Base64（HashPurpose.ServerAuthorization）
 * - 拉伸密钥: HKDF-Expand-SHA256（仅 expand、无 extract），prk=主密钥，
 *   info="enc" 得 32B 加密键，info="mac" 得 32B 校验键
 * - cipherstring 格式: "2.iv|ct|mac"（AES-256-CBC + HMAC-SHA256，encrypt-then-MAC，MAC 覆盖 iv||ct）；
 *   旧式 "0.iv|ct"（AES-128）/ "1.iv|ct"（AES-256）无 MAC
 * - 解包用户密钥: type 2 用拉伸密钥；旧式 type 0/1 用未拉伸主密钥直接解
 */
object BwCrypto {

    class BwCryptoException(message: String) : Exception(message)

    // ---------- 基础工具 ----------

    fun b64Encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    fun b64Decode(s: String): ByteArray = try {
        Base64.getDecoder().decode(s)
    } catch (e: Exception) {
        throw BwCryptoException("Base64 解码失败")
    }

    private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    private fun hmacBy(hash: String, key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance(hash)
        mac.init(SecretKeySpec(key, hash))
        return mac.doFinal(data)
    }

    /** 常量时间比较 */
    private fun ctEquals(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)

    // ---------- PBKDF2（原始字节密码，兼容主密钥作密码输入的场景） ----------

    /**
     * RFC 2898 PBKDF2。手工实现而非 PBEKeySpec，因为javax 的实现会把 char[] 按 UTF-8 重新编码，
     * 无法接受「主密钥原始字节作为密码」的用法。
     */
    fun pbkdf2(password: ByteArray, salt: ByteArray, iterations: Int, outBits: Int, hash: String = "HmacSHA256"): ByteArray {
        if (iterations < 1) throw BwCryptoException("PBKDF2 迭代数非法")
        val mac = Mac.getInstance(hash)
        val hLen = mac.macLength
        val outLen = outBits / 8
        val blocks = (outLen + hLen - 1) / hLen
        val out = ByteArray(blocks * hLen)
        for (block in 1..blocks) {
            mac.init(SecretKeySpec(password, hash))
            mac.update(salt)
            mac.update(byteArrayOf(0, 0, block.shr(8).and(0xFF).toByte(), block.toByte()))
            var u = mac.doFinal()
            val t = u.copyOf()
            for (i in 2..iterations) {
                u = hmacBy(hash, password, u)
                for (j in t.indices) t[j] = (t[j].toInt() xor u[j].toInt()).toByte()
            }
            t.copyInto(out, (block - 1) * hLen)
        }
        return out.copyOf(outLen)
    }

    /** Bitwarden 主密钥：PBKDF2-SHA256(主密码, 邮箱小写, iterations, 256bit)。仅支持 kdf=0 */
    fun deriveMasterKey(password: String, email: String, iterations: Int, kdf: Int = 0): ByteArray {
        if (kdf != 0) throw BwCryptoException("不支持的 KDF 类型 $kdf（本端仅支持 PBKDF2，kdf=0）")
        return pbkdf2(
            password.toByteArray(Charsets.UTF_8),
            email.trim().lowercase().toByteArray(Charsets.UTF_8),
            iterations,
            256,
            "HmacSHA256",
        )
    }

    /** 登录用密码哈希：PBKDF2-SHA256(主密钥, 主密码, 1 轮, 256bit) → Base64。官方对任意 KDF 类型都用 SHA256 */
    fun masterPasswordHash(masterKey: ByteArray, password: String, kdf: Int = 0): String {
        if (kdf != 0) throw BwCryptoException("不支持的 KDF 类型 $kdf（本端仅支持 PBKDF2，kdf=0）")
        return b64Encode(pbkdf2(masterKey, password.toByteArray(Charsets.UTF_8), 1, 256, "HmacSHA256"))
    }

    // ---------- HKDF（RFC 5869 仅 Expand 阶段） ----------

    /** HKDF-Expand-SHA256：prk 直接作为 HMAC 密钥，T_i = HMAC(prk, T_{i-1} || info || i) */
    fun hkdfExpand(prk: ByteArray, info: ByteArray, outLen: Int, hash: String = "HmacSHA256"): ByteArray {
        val mac = Mac.getInstance(hash)
        val hLen = mac.macLength
        require(outLen <= 255 * hLen) { "HKDF 输出过长" }
        val out = ByteArray(outLen)
        var t = ByteArray(0)
        var pos = 0
        var counter = 1
        while (pos < outLen) {
            mac.init(SecretKeySpec(prk, hash))
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val n = minOf(hLen, outLen - pos)
            t.copyInto(out, pos, 0, n)
            pos += n
            counter++
        }
        return out
    }

    /** 拉伸 32B 主密钥为 64B（enc 32B + mac 32B） */
    fun stretchKey(masterKey: ByteArray): Pair<ByteArray, ByteArray> {
        require(masterKey.size >= 32) { "主密钥长度不足" } // kdf=1（SHA-512）会得到 64 字节
        val enc = hkdfExpand(masterKey, "enc".toByteArray(Charsets.UTF_8), 32)
        val mac = hkdfExpand(masterKey, "mac".toByteArray(Charsets.UTF_8), 32)
        return enc to mac
    }

    // ---------- cipherstring（EncString） ----------

    data class CipherString(val type: Int, val iv: ByteArray, val ct: ByteArray, val mac: ByteArray?)

    fun parseCipherString(s: String): CipherString {
        val dot = s.indexOf('.')
        if (dot <= 0) throw BwCryptoException("cipherstring 格式错误")
        val type = s.substring(0, dot).toIntOrNull() ?: throw BwCryptoException("cipherstring 类型错误")
        val parts = s.substring(dot + 1).split('|')
        return when (type) {
            0, 1 -> {
                if (parts.size < 2) throw BwCryptoException("cipherstring 格式错误")
                CipherString(type, b64Decode(parts[0]), b64Decode(parts[1]), null)
            }
            2 -> {
                if (parts.size < 3) throw BwCryptoException("cipherstring 格式错误")
                CipherString(type, b64Decode(parts[0]), b64Decode(parts[1]), b64Decode(parts[2]))
            }
            else -> throw BwCryptoException("不支持的 cipherstring 类型 $type")
        }
    }

    /**
     * 解密 cipherstring。
     * type 2: 先校验 HMAC-SHA256(macKey, iv||ct)，再 AES-256-CBC 解密。
     * type 1: AES-256-CBC（用 encKey）。type 0: AES-128-CBC（用 encKey 前 16B）。
     */
    fun decrypt(cs: CipherString, encKey: ByteArray, macKey: ByteArray?): ByteArray {
        when (cs.type) {
            2 -> {
                if (macKey == null) throw BwCryptoException("缺少 macKey")
                val expect = hmacSha256(macKey, cs.iv + cs.ct)
                if (!ctEquals(expect, cs.mac ?: byteArrayOf())) throw BwCryptoException("数据校验失败（MAC 不匹配）")
                return aesCbcDecrypt(encKey, cs.iv, cs.ct)
            }
            1 -> return aesCbcDecrypt(encKey, cs.iv, cs.ct)
            0 -> return aesCbcDecrypt(encKey.copyOf(16), cs.iv, cs.ct)
            else -> throw BwCryptoException("不支持的 cipherstring 类型 ${cs.type}")
        }
    }

    fun decryptToString(cs: CipherString, encKey: ByteArray, macKey: ByteArray?): String =
        String(decrypt(cs, encKey, macKey), Charsets.UTF_8)

    private fun aesCbcDecrypt(key: ByteArray, iv: ByteArray, ct: ByteArray): ByteArray {
        return try {
            val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            cipher.doFinal(ct)
        } catch (e: Exception) {
            throw BwCryptoException("解密失败（密钥或数据不匹配）")
        }
    }

    // ---------- 加密（推送条目用） ----------

    /** type 2 EncString：随机 IV + AES-256-CBC + HMAC-SHA256(macKey, iv||ct) */
    fun encrypt(plain: ByteArray, encKey: ByteArray, macKey: ByteArray): CipherString {
        val iv = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val ct = aesCbcEncrypt(encKey, iv, plain)
        val mac = hmacSha256(macKey, iv + ct)
        return CipherString(2, iv, ct, mac)
    }

    fun encryptToString(plain: String, encKey: ByteArray, macKey: ByteArray): String {
        val cs = encrypt(plain.toByteArray(Charsets.UTF_8), encKey, macKey)
        val macPart = cs.mac?.let { b64Encode(it) } ?: ""
        return "${cs.type}.${b64Encode(cs.iv)}|${b64Encode(cs.ct)}|$macPart"
    }

    private fun aesCbcEncrypt(key: ByteArray, iv: ByteArray, plain: ByteArray): ByteArray = try {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        cipher.doFinal(plain)
    } catch (e: Exception) {
        throw BwCryptoException("加密失败")
    }

    // ---------- TOTP ----------

    /** Bitwarden 的 totp 字段可能是 otpauth:// URI 或裸 Base32，统一抽出 Base32 密钥 */
    fun extractTotpSecret(raw: String): String {
        val s = raw.trim()
        if (s.startsWith("otpauth://", ignoreCase = true)) {
            return try {
                val query = s.substringAfter("?", "")
                val params = query.split('&').mapNotNull {
                    val i = it.indexOf('=')
                    if (i <= 0) null else it.substring(0, i) to it.substring(i + 1)
                }.toMap()
                params["secret"]?.replace(" ", "") ?: ""
            } catch (_: Exception) {
                ""
            }
        }
        return s.replace(" ", "")
    }

    // ---------- 与 PassVault 保险库格式共享的 Base32（Totp.kt 一致），此处仅做校验 ----------

    fun isBase32(s: String): Boolean = s.uppercase().replace("=", "").all { it in "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567" }
}
