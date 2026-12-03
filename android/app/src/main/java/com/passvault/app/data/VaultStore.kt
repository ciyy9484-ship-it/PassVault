package com.passvault.app.data

import android.content.Context
import java.io.File

/** 本机加密缓存（filesDir/vault.bin），内容与 WebDAV 上的文件完全一致 */
object VaultStore {

    private val cacheCommitLock = Any()

    private fun file(ctx: Context) = File(ctx.filesDir, "vault.bin")

    fun readCache(ctx: Context): ByteArray? {
        val f = file(ctx)
        return if (f.exists() && f.length() > 0) f.readBytes() else null
    }

    fun writeCache(ctx: Context, bytes: ByteArray) {
        writeCacheIf(ctx, bytes) { true }
    }

    fun writeCacheIf(ctx: Context, bytes: ByteArray, mayCommit: () -> Boolean): Boolean = synchronized(cacheCommitLock) {
        if (!mayCommit()) return@synchronized false
        val tmp = File(ctx.filesDir, "vault.bin.tmp")
        tmp.writeBytes(bytes)
        if (!mayCommit()) {
            tmp.delete()
            return@synchronized false
        }
        if (!tmp.renameTo(file(ctx))) {
            if (!mayCommit()) {
                tmp.delete()
                return@synchronized false
            }
            file(ctx).writeBytes(bytes)
            tmp.delete()
        }
        true
    }

    fun clearCache(ctx: Context) = synchronized(cacheCommitLock) {
        file(ctx).delete()
        File(ctx.filesDir, "vault.bin.tmp").delete()
    }
}
