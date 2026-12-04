package com.passvault.app.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec

/** 用 Android Keystore 中的密钥做包裹加密：保护 WebDAV 密码 / 生物识别解锁 blob */
object KeystoreBox {

    private const val ALIAS = "pv_wrap_key"
    private const val BIO_ALIAS = "pv_bio_key"
    private const val BIO_MAGIC = "PVB2"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    /** 返回 iv(12B) + ciphertext */
    fun wrap(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val ct = cipher.doFinal(plain)
        return iv + ct
    }

    fun unwrap(blob: ByteArray): ByteArray {
        if (blob.size <= 12) throw IllegalArgumentException("blob 太短")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob.copyOfRange(0, 12)))
        return cipher.doFinal(blob.copyOfRange(12, blob.size))
    }

    fun wipe() {
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS)
            if (ks.containsAlias(BIO_ALIAS)) ks.deleteEntry(BIO_ALIAS)
        } catch (_: Exception) {
        }
    }

    // ---------- 生物识别解锁：密钥绑定用户认证 ----------
    // 旧实现用普通 Keystore 密钥包裹主密码，生物识别只是 UI 门禁；现在密钥本身要求
    // 每次使用都通过 BIOMETRIC_STRONG，并在录入新指纹后失效。

    private fun bioKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(BIO_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val builder = KeyGenParameterSpec.Builder(
            BIO_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            builder.setUserAuthenticationValidityDurationSeconds(-1)
        }
        gen.init(builder.build())
        return gen.generateKey()
    }

    /** 开启生物识别：返回一个等待用户认证的加密 Cipher（交给 BiometricPrompt 的 CryptoObject） */
    fun bioEncryptCipher(): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, bioKey()) }

    /** 认证通过后调用：把主密码包成 PVB2 + iv + ciphertext */
    fun bioWrap(cipher: Cipher, plain: ByteArray): ByteArray =
        BIO_MAGIC.toByteArray(Charsets.US_ASCII) + cipher.iv + cipher.doFinal(plain)

    fun isBioBlob(blob: ByteArray): Boolean =
        blob.size > BIO_MAGIC.length + 12 &&
            String(blob, 0, BIO_MAGIC.length, Charsets.US_ASCII) == BIO_MAGIC

    /** 解锁：返回等待认证的解密 Cipher 与密文；认证通过后 cipher.doFinal(ciphertext) */
    fun bioDecryptCipher(blob: ByteArray): Pair<Cipher, ByteArray> {
        require(isBioBlob(blob)) { "生物识别数据格式过旧" }
        val ivStart = BIO_MAGIC.length
        val iv = blob.copyOfRange(ivStart, ivStart + 12)
        val ct = blob.copyOfRange(ivStart + 12, blob.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, bioKey(), GCMParameterSpec(128, iv))
        return cipher to ct
    }

    fun wipeBio() {
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(BIO_ALIAS)) ks.deleteEntry(BIO_ALIAS)
        } catch (_: Exception) {
        }
    }
}
