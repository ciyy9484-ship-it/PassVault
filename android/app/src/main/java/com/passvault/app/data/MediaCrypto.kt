package com.passvault.app.data

/**
 * 笔记图片/附件的静态加密：文件内容用 Android Keystore 密钥做 AES-GCM 包裹。
 * 旧版本留下的明文文件没有 PVM1 头，读取时原样返回，下一次写入会自动迁移成密文。
 */
object MediaCrypto {

    private val MAGIC = "PVM1".toByteArray(Charsets.US_ASCII)

    fun encrypt(bytes: ByteArray): ByteArray = MAGIC + KeystoreBox.wrap(bytes)

    fun decrypt(blob: ByteArray): ByteArray =
        if (isEncrypted(blob)) KeystoreBox.unwrap(blob.copyOfRange(MAGIC.size, blob.size)) else blob

    fun isEncrypted(blob: ByteArray): Boolean =
        blob.size > MAGIC.size + 12 &&
            MAGIC.indices.all { blob[it] == MAGIC[it] }
}
