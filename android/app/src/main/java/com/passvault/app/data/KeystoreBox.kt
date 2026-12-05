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
    private const val BIO_ALIAS_STRONG = "pv_bio_key" // 与旧版本同名：已开启的 PVB2 凭据继续可用
    private const val BIO_ALIAS_PLAIN = "pv_bio_plain_key"
    private const val GCM = "AES/GCM/NoPadding"

    private fun ks(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(): SecretKey {
        (ks().getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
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
        val cipher = Cipher.getInstance(GCM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val ct = cipher.doFinal(plain)
        return iv + ct
    }

    fun unwrap(blob: ByteArray): ByteArray {
        if (blob.size <= 12) throw IllegalArgumentException("blob 太短")
        val cipher = Cipher.getInstance(GCM)
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, blob.copyOfRange(0, 12)))
        return cipher.doFinal(blob.copyOfRange(12, blob.size))
    }

    fun wipe() {
        try {
            val ks = ks()
            listOf(ALIAS, BIO_ALIAS_STRONG, BIO_ALIAS_PLAIN).forEach {
                if (ks.containsAlias(it)) ks.deleteEntry(it)
            }
        } catch (_: Exception) {
        }
    }

    // ---------- 生物识别解锁：优先绑定用户认证，不行再降级到兼容模式 ----------
    // 旧实现用普通 Keystore 密钥包裹主密码，生物识别只是 UI 门禁；v1.7.13 起密钥本身要求
    // 每次使用都通过 BIOMETRIC_STRONG，并在录入新指纹后失效。但 root / 解锁引导的设备上
    // 有的 TEE 拒绝创建「绑定认证」的密钥（KeyStoreException: Keystore key generation failed），
    // 这时退到不绑定认证的密钥（生物识别仅作界面门禁），否则这些设备完全用不了指纹解锁。
    // 注：Android Keystore 只支持把密钥绑定到强生物识别或设备凭据，没有「弱生物识别绑定」这一级。

    private fun aliasFor(mode: BioMode): String = when (mode) {
        BioMode.STRONG -> BIO_ALIAS_STRONG
        BioMode.PLAIN -> BIO_ALIAS_PLAIN
    }

    private fun createKey(alias: String, authBound: Boolean): SecretKey {
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
        if (authBound) {
            builder.setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            } else {
                @Suppress("DEPRECATION")
                builder.setUserAuthenticationValidityDurationSeconds(-1)
            }
        }
        gen.init(builder.build())
        return gen.generateKey()
    }

    private fun existingOrCreate(alias: String, authBound: Boolean): SecretKey =
        (ks().getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey ?: createKey(alias, authBound)

    private fun existing(alias: String): SecretKey =
        (ks().getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey
            ?: throw IllegalStateException("密钥不存在（可能被系统清除），请用主密码解锁后重新开启")

    private fun encryptCipher(mode: BioMode): Cipher {
        val alias = aliasFor(mode)
        val authBound = mode == BioMode.STRONG
        fun init() = Cipher.getInstance(GCM).apply { init(Cipher.ENCRYPT_MODE, existingOrCreate(alias, authBound)) }
        return try {
            init()
        } catch (e: java.security.InvalidKeyException) {
            // 录入新指纹 / 重置锁屏后旧密钥作废（KeyPermanentlyInvalidatedException）：
            // 删掉重建，否则这台设备会一直卡在「无法创建生物识别密钥」
            runCatching { ks().deleteEntry(alias) }
            init()
        }
    }

    /**
     * 开启生物识别：设备支持强生物识别时先试绑定认证的密钥，失败（root / 解锁引导的机器上
     * TEE 可能拒绝）再退到兼容模式；只支持弱生物识别时直接用兼容模式。
     * 返回实际可用的 Cipher 和模式；全部失败时抛出带完整原因链的异常。
     */
    fun bioEncryptCipher(strongAvailable: Boolean): Pair<Cipher, BioMode> {
        val modes = if (strongAvailable) listOf(BioMode.STRONG, BioMode.PLAIN) else listOf(BioMode.PLAIN)
        val errors = StringBuilder()
        for (mode in modes) {
            try {
                return encryptCipher(mode) to mode
            } catch (e: Exception) {
                errors.append(mode).append(": ").append(AppLog.chain(e)).append("；")
            }
        }
        throw IllegalStateException(errors.toString())
    }

    /** 认证通过后调用：把主密码按对应模式封装 */
    fun bioWrap(cipher: Cipher, plain: ByteArray, mode: BioMode): ByteArray =
        BioBlob.pack(mode, cipher.iv, cipher.doFinal(plain))

    fun isBioBlob(blob: ByteArray): Boolean = BioBlob.modeOf(blob) != null

    fun modeOf(blob: ByteArray): BioMode? = BioBlob.modeOf(blob)

    /**
     * 解锁：返回等待认证的解密 Cipher 与密文；认证通过后 cipher.doFinal(ciphertext)。
     * PLAIN 模式没有 Cipher（密钥不绑定认证），认证通过后用 [plainDecrypt] 解开。
     */
    fun bioDecryptCipher(blob: ByteArray): Pair<Cipher?, ByteArray> {
        val (mode, iv, ct) = BioBlob.split(blob) ?: throw IllegalArgumentException("生物识别数据格式过旧")
        if (mode == BioMode.PLAIN) return null to ct
        val cipher = Cipher.getInstance(GCM)
        cipher.init(
            Cipher.DECRYPT_MODE,
            existing(aliasFor(mode)),
            GCMParameterSpec(128, iv),
        )
        return cipher to ct    }

    /** PLAIN 模式：生物识别通过后用它解开（密钥由 Keystore 保管，但不绑定认证） */
    fun plainDecrypt(blob: ByteArray): ByteArray {
        val (mode, iv, ct) = BioBlob.split(blob) ?: throw IllegalArgumentException("生物识别数据格式过旧")
        require(mode == BioMode.PLAIN) { "不是兼容模式的凭据" }
        val cipher = Cipher.getInstance(GCM)
        cipher.init(Cipher.DECRYPT_MODE, existing(aliasFor(mode)), GCMParameterSpec(128, iv))
        return cipher.doFinal(ct)
    }

    fun wipeBio() {
        try {
            val ks = ks()
            listOf(BIO_ALIAS_STRONG, BIO_ALIAS_PLAIN).forEach {
                if (ks.containsAlias(it)) ks.deleteEntry(it)
            }
        } catch (_: Exception) {
        }
    }
}
