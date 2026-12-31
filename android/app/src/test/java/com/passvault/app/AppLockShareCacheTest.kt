package com.passvault.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 打开附件会把解密后的明文写到 cache/notes_share 给外部应用读。
 * 之前只在回前台/启动/清空数据时清：手动锁定时明文副本仍留在 cache 目录。
 */
class AppLockShareCacheTest {

    private fun tempCacheDir(): File =
        File(System.getProperty("java.io.tmpdir"), "pv-share-cache-${System.nanoTime()}").apply { mkdirs() }

    @Test
    fun `clears decrypted attachment copies but keeps other cache files`() {
        val cache = tempCacheDir()
        val share = File(cache, "notes_share").apply { mkdirs() }
        val plain = File(share, "att-1-secret.pdf").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val other = File(cache, "favicons/icon.png").apply { parentFile.mkdirs(); writeBytes(byteArrayOf(9)) }
        assertTrue(plain.exists())
        clearShareCacheDir(cache)
        assertFalse("notes_share 目录应被删除", share.exists())
        assertFalse("明文附件副本应被删除", plain.exists())
        assertTrue("cache 下其它文件不受影响", other.exists())
        cache.deleteRecursively()
    }

    @Test
    fun `safe when directory or cache dir missing`() {
        val cache = tempCacheDir()
        clearShareCacheDir(cache)
        clearShareCacheDir(File(cache, "no-such-cache"))
        assertFalse(File(cache, "notes_share").exists())
        cache.deleteRecursively()
    }
}
