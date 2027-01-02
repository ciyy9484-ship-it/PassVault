package com.passvault.app.data

import android.content.Context
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** 本机加密缓存（filesDir/vault.bin），内容与 WebDAV 上的文件完全一致 */
object VaultStore {

    private val cacheCommitLock = Any()
    private val baseJson = Json { ignoreUnknownKeys = true }

    private fun file(ctx: Context) = File(ctx.filesDir, "vault.bin")
    private fun baseFile(ctx: Context) = File(ctx.filesDir, "sync_base.json")

    fun readCache(ctx: Context): ByteArray? = readCacheFile(file(ctx))

    /**
     * 读本地缓存；文件存在但不可读（EACCES/IO 异常，如真机 vault.bin 权限 000）时按「无本地缓存」返回 null，
     * 不能把异常抛到锁屏组合期（App.hasLocalCache → LockScreen.kt:57）导致启动崩溃。
     */
    internal fun readCacheFile(f: File, read: (File) -> ByteArray = { it.readBytes() }): ByteArray? =
        try {
            if (f.exists() && f.length() > 0) read(f) else null
        } catch (_: Exception) {
            null
        }

    fun writeCache(ctx: Context, bytes: ByteArray) {
        writeCacheIf(ctx, bytes) { true }
    }

    fun writeCacheIf(ctx: Context, bytes: ByteArray, mayCommit: () -> Boolean): Boolean = synchronized(cacheCommitLock) {
        if (!mayCommit()) return@synchronized false
        val tmp = File(ctx.filesDir, "vault.bin.tmp")
        // 先落盘并 fsync，再原子替换；任一步失败都保留旧缓存，绝不直接截断写正式文件
        try {
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.flush()
                out.fd.sync()
            }
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
        if (!mayCommit()) {
            tmp.delete()
            return@synchronized false
        }
        try {
            Files.move(tmp.toPath(), file(ctx).toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: Exception) {
            try {
                Files.move(tmp.toPath(), file(ctx).toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (e: Exception) {
                tmp.delete()
                throw e
            }
        }
        true
    }

    fun clearCache(ctx: Context) = synchronized(cacheCommitLock) {
        file(ctx).delete()
        File(ctx.filesDir, "vault.bin.tmp").delete()
        baseFile(ctx).delete()
    }

    /** 删除同步基线：WebDAV 连接目标变更/清除配置时调用（旧基线属于旧远端库，不能再用来判定远端删除） */
    fun clearBaseHashes(ctx: Context) = synchronized(cacheCommitLock) {
        baseFile(ctx).delete()
        File(ctx.filesDir, "sync_base.json.tmp").delete()
    }

    /** 上次成功同步后的条目指纹（id → SHA-256），用于三方合并识别真正的冲突 */
    fun readBaseHashes(ctx: Context): Map<String, String> = try {
        val f = baseFile(ctx)
        if (!f.exists()) emptyMap()
        else baseJson.decodeFromString(MapSerializer(String.serializer(), String.serializer()), f.readText())
    } catch (_: Exception) {
        emptyMap()
    }

    fun writeBaseHashes(ctx: Context, hashes: Map<String, String>) {
        try {
            val tmp = File(ctx.filesDir, "sync_base.json.tmp")
            tmp.writeText(baseJson.encodeToString(MapSerializer(String.serializer(), String.serializer()), hashes))
            Files.move(tmp.toPath(), baseFile(ctx).toPath(), StandardCopyOption.REPLACE_EXISTING)
        } catch (_: Exception) {
        }
    }
}
