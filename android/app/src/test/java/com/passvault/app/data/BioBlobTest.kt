package com.passvault.app.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BioBlobTest {

    private val iv = ByteArray(BioBlob.IV_SIZE) { (it + 1).toByte() }
    private val ct = byteArrayOf(9, 8, 7, 6, 5)

    @Test
    fun `each mode round trips with its own magic`() {
        for ((mode, magic) in listOf(
            BioMode.STRONG to "PVB2",
            BioMode.PLAIN to "PVB4",
        )) {
            val blob = BioBlob.pack(mode, iv, ct)
            assertEquals(magic, String(blob, 0, 4, Charsets.US_ASCII))
            assertEquals(mode, BioBlob.modeOf(blob))
            val (m, gotIv, gotCt) = BioBlob.split(blob)!!
            assertEquals(mode, m)
            assertArrayEquals(iv, gotIv)
            assertArrayEquals(ct, gotCt)
        }
    }

    @Test
    fun `old PVB2 blobs stay readable`() {
        // v1.7.18 及更早写下的凭据就是 PVB2，升级后必须继续认
        val legacy = "PVB2".toByteArray(Charsets.US_ASCII) + iv + ct
        assertEquals(BioMode.STRONG, BioBlob.modeOf(legacy))
        assertArrayEquals(ct, BioBlob.split(legacy)!!.third)
    }

    @Test
    fun `unknown magic and short blobs are rejected`() {
        assertNull(BioBlob.modeOf("PVB9".toByteArray(Charsets.US_ASCII) + iv + ct))
        assertNull(BioBlob.modeOf("PVB2".toByteArray(Charsets.US_ASCII) + iv)) // 只有 iv、没有密文
        assertNull(BioBlob.modeOf(ByteArray(0)))
        assertNull(BioBlob.split("xxxx".toByteArray(Charsets.US_ASCII) + iv + ct))
        assertNull(BioBlob.split(ByteArray(16)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `pack rejects an iv of the wrong length`() {
        BioBlob.pack(BioMode.STRONG, ByteArray(8), ct)
    }

    @Test
    fun `a blob without ciphertext is rejected`() {
        // GCM 至少要 16 字节 tag；只有 magic + iv 的 16 字节块不可能是合法凭据
        val blob = BioBlob.pack(BioMode.PLAIN, iv, ByteArray(0))
        assertEquals(BioBlob.IV_SIZE + 4, blob.size)
        assertNull(BioBlob.modeOf(blob))
        assertNull(BioBlob.split(blob))
    }
}
