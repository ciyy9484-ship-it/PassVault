package com.passvault.app.data

/**
 * 生物识别解锁凭据的封装方式，决定解锁时用哪种密钥和 Prompt：
 * - STRONG：密钥绑定 BIOMETRIC_STRONG，每次使用都要强生物识别（默认，旧版 PVB2）
 * - PLAIN：设备无法创建绑定认证的密钥（root / 解锁引导的机器上常见）时，
 *   密钥仍由 Android Keystore 保管，但生物识别只作界面门禁
 *
 * 没有「弱绑定」这一级：Android Keystore 只允许密钥绑定强生物识别或设备凭据，
 * AUTH_BIOMETRIC_WEAK 不能用来创建绑定认证的密钥。
 */
enum class BioMode { STRONG, PLAIN }

/**
 * PVB2 / PVB4 + iv(12 字节) + ciphertext 的纯数据格式。
 * 单独放在这里是为了不依赖 Android 类，能直接跑单元测试。
 */
object BioBlob {
    const val IV_SIZE = 12
    private val MAGICS = linkedMapOf(
        "PVB2" to BioMode.STRONG,
        "PVB4" to BioMode.PLAIN,
    )

    fun modeOf(blob: ByteArray): BioMode? {
        if (blob.size <= 4 + IV_SIZE) return null
        return MAGICS[String(blob, 0, 4, Charsets.US_ASCII)]
    }

    fun pack(mode: BioMode, iv: ByteArray, ciphertext: ByteArray): ByteArray {
        require(iv.size == IV_SIZE) { "iv 必须是 $IV_SIZE 字节" }
        val magic = MAGICS.entries.first { it.value == mode }.key.toByteArray(Charsets.US_ASCII)
        return magic + iv + ciphertext
    }

    /** 返回 (mode, iv, ciphertext)；格式不对返回 null */
    fun split(blob: ByteArray): Triple<BioMode, ByteArray, ByteArray>? {
        val mode = modeOf(blob) ?: return null
        return Triple(mode, blob.copyOfRange(4, 4 + IV_SIZE), blob.copyOfRange(4 + IV_SIZE, blob.size))
    }
}
