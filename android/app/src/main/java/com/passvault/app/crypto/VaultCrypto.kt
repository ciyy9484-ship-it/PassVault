package com.passvault.app.crypto

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 本机缓存及 .pvault 备份格式见 docs/vault-format.md。
 * PBKDF2-HMAC-SHA256 (16B salt, 310000 iters) -> AES-256-GCM (12B nonce, 128bit tag)
 */
object VaultCrypto {

    const val DEFAULT_ITERATIONS = 310000
    const val MIN_ITERATIONS = 10_000
    const val MAX_ITERATIONS = 2_000_000
    private val MAGIC = byteArrayOf(0x50, 0x56, 0x4C, 0x54) // "PVLT"
    private val random = SecureRandom()

    class BadPasswordException : Exception("主密码错误")
    class FormatException(message: String) : Exception(message)

    fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKey {
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "PBKDF2 迭代数超出支持范围" }
        require(salt.size == 16) { "PBKDF2 盐长度非法" }
        // 复制一份再交给 PBEKeySpec：避免某些 JDK 实现清空调用方持有的 CharArray
        val copy = password.copyOf()
        val spec = PBEKeySpec(copy, salt, iterations, 256)
        try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
            copy.fill('\u0000')
        }
    }

    fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKey =
        deriveKey(password.toCharArray(), salt, iterations)

    fun encrypt(password: CharArray, plain: String): ByteArray {
        val salt = ByteArray(16).also { random.nextBytes(it) }
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val key = deriveKey(password, salt, DEFAULT_ITERATIONS)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))

        val iters = DEFAULT_ITERATIONS
        val out = ByteArray(37 + ct.size)
        MAGIC.copyInto(out)
        out[4] = 1
        salt.copyInto(out, 5)
        out[21] = (iters ushr 24).toByte()
        out[22] = (iters ushr 16).toByte()
        out[23] = (iters ushr 8).toByte()
        out[24] = iters.toByte()
        iv.copyInto(out, 25)
        ct.copyInto(out, 37)
        return out
    }

    fun encrypt(password: String, plain: String): ByteArray = encrypt(password.toCharArray(), plain)

    fun decrypt(password: CharArray, data: ByteArray): String {
        if (data.size < 37 || !data.copyOfRange(0, 4).contentEquals(MAGIC)) {
            throw FormatException("不是 PassVault 文件")
        }
        if (data[4].toInt() != 1) {
            throw FormatException("不支持的格式版本")
        }
        val salt = data.copyOfRange(5, 21)
        val iters = ((data[21].toInt() and 0xFF) shl 24) or
            ((data[22].toInt() and 0xFF) shl 16) or
            ((data[23].toInt() and 0xFF) shl 8) or
            (data[24].toInt() and 0xFF)
        if (iters !in MIN_ITERATIONS..MAX_ITERATIONS) {
            throw FormatException("PBKDF2 迭代数超出支持范围：$iters（支持 $MIN_ITERATIONS-$MAX_ITERATIONS）")
        }
        val iv = data.copyOfRange(25, 37)
        val key = try {
            deriveKey(password, salt, iters)
        } catch (e: IllegalArgumentException) {
            throw FormatException("PVLT 头部损坏：${e.message}")
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        val plain = try {
            cipher.doFinal(data.copyOfRange(37, data.size))
        } catch (e: Exception) {
            throw BadPasswordException()
        }
        return String(plain, Charsets.UTF_8)
    }

    fun decrypt(password: String, data: ByteArray): String = decrypt(password.toCharArray(), data)
}
