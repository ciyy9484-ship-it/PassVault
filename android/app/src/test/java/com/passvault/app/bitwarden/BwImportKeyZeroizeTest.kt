package com.passvault.app.bitwarden

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/**
 * BwImport 临时密钥副本清零回归（F 内存残留密钥）：
 * copyOfRange 拆出来的 enc/mac 32B 副本在回调结束后必须 fill(0)，异常路径同样清零，原 userKey 不受影响。
 */
class BwImportKeyZeroizeTest {

    @Test
    fun userKeyPartsAreZeroedAfterUse() {
        val userKey = ByteArray(64) { (it + 1).toByte() }
        var encRef: ByteArray? = null
        var macRef: ByteArray? = null
        var seenEnc = 0
        var seenMac = 0
        val ret = BwImport.withUserKeyParts(userKey) { enc, mac ->
            encRef = enc
            macRef = mac
            seenEnc = enc[0].toInt()
            seenMac = mac[0].toInt()
            "ok"
        }
        assertEquals("ok", ret)
        assertEquals(1, seenEnc)
        assertEquals(33, seenMac)
        assertTrue("enc 副本用完应清零", encRef!!.all { it == 0.toByte() })
        assertTrue("mac 副本用完应清零", macRef!!.all { it == 0.toByte() })
        assertEquals("原 userKey 不应被清零", 1, userKey[0].toInt())
        assertEquals(64, userKey.size)
    }

    @Test
    fun userKeyPartsAreZeroedOnException() {
        val userKey = ByteArray(64) { 7 }
        var encRef: ByteArray? = null
        var macRef: ByteArray? = null
        try {
            BwImport.withUserKeyParts(userKey) { enc, mac ->
                encRef = enc
                macRef = mac
                throw IllegalStateException("boom")
            }
            fail("回调异常应向上抛出")
        } catch (e: IllegalStateException) {
            assertEquals("boom", e.message)
        }
        assertTrue("异常路径 enc 副本也应清零", encRef!!.all { it == 0.toByte() })
        assertTrue("异常路径 mac 副本也应清零", macRef!!.all { it == 0.toByte() })
    }
}
