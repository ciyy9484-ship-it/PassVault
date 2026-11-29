package com.passvault.app.data

import android.content.Context
import java.io.File

/** 本机加密缓存（filesDir/vault.bin），内容与 WebDAV 上的文件完全一致 */
object VaultStore {

    private fun file(ctx: Context) = File(ctx.filesDir, "vault.bin")

    fun readCache(ctx: Context): ByteArray? {
        val f = file(ctx)
        return if (f.exists() && f.length() > 0) f.readBytes() else null
    }

    fun writeCache(ctx: Context, bytes: ByteArray) {
        val tmp = File(ctx.filesDir, "vault.bin.tmp")
        tmp.writeBytes(bytes)
        if (!tmp.renameTo(file(ctx))) {
            file(ctx).writeBytes(bytes)
            tmp.delete()
        }
    }

    fun clearCache(ctx: Context) {
        file(ctx).delete()
    }
}
