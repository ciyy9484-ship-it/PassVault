package com.passvault.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.io.FileNotFoundException

class VaultStoreTest {

    @Test
    fun readCacheFile_readsNormalFile() {
        val f = File.createTempFile("vault", ".bin")
        try {
            f.writeBytes(byteArrayOf(1, 2, 3, 4))
            assertArrayEquals(byteArrayOf(1, 2, 3, 4), VaultStore.readCacheFile(f))
        } finally {
            f.delete()
        }
    }

    @Test
    fun readCacheFile_nullForEmptyAndMissing() {
        val empty = File.createTempFile("vault-empty", ".bin")
        try {
            empty.writeBytes(ByteArray(0))
            assertNull(VaultStore.readCacheFile(empty))
            assertNull(VaultStore.readCacheFile(File(empty.parentFile, "no-such-vault.bin")))
        } finally {
            empty.delete()
        }
    }

    @Test
    fun readCacheFile_returnsNullWhenReadFails() {
        // 真机复现：vault.bin chmod 000 → readBytes 抛 FileNotFoundException(EACCES) → LockScreen 组合期崩溃（v1.17.96）
        // 修复后：读失败按「无本地缓存」返回 null，不抛异常
        val f = File.createTempFile("vault-eacces", ".bin")
        try {
            f.writeBytes(byteArrayOf(9, 8, 7))
            val denied = VaultStore.readCacheFile(f) { throw FileNotFoundException("vault.bin: open failed: EACCES (Permission denied)") }
            assertNull(denied)
            // 目录当缓存文件时同样返回 null（不抛）
            val dir = File(f.parentFile, "vault-dir-" + System.nanoTime())
            dir.mkdirs()
            try {
                assertNull(VaultStore.readCacheFile(dir))
            } finally {
                dir.delete()
            }
            assertEquals(3, f.readBytes().size)
        } finally {
            f.delete()
        }
    }
}
