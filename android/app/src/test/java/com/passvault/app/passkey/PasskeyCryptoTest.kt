package com.passvault.app.passkey

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.interfaces.ECPublicKey

class PasskeyCryptoTest {

    @Test
    fun `base64url 无填充且可往返`() {
        val raw = PasskeyCrypto.randomBytes(32)
        val s = PasskeyCrypto.b64u(raw)
        assertFalse("base64url 不应包含填充", s.contains("="))
        assertFalse(s.contains("+"))
        assertFalse(s.contains("/"))
        assertArrayEquals(raw, PasskeyCrypto.b64uDecode(s))
    }

    @Test
    fun `COSE 公钥往返并能验签`() {
        val kp = PasskeyCrypto.generateKey()
        val cose = PasskeyCrypto.coseKey(kp.public as ECPublicKey)
        val parsed = PasskeyCrypto.parseCoseKey(cose)

        val data = "hello-passkey".toByteArray()
        val sig = PasskeyCrypto.sign(kp.private, data)
        assertTrue("解析出的公钥应能验证私钥签名", PasskeyCrypto.verify(parsed, data, sig))
        assertFalse("篡改数据后应验证失败", PasskeyCrypto.verify(parsed, "hello-passkeZ".toByteArray(), sig))
    }

    @Test
    fun `COSE 结构符合 CTAP2 规定`() {
        val kp = PasskeyCrypto.generateKey()
        val map = Cbor.decode(PasskeyCrypto.coseKey(kp.public as ECPublicKey)) as Map<*, *>
        assertEquals(2L, map[1L])          // kty = EC2
        assertEquals(-7L, map[3L])         // alg = ES256
        assertEquals(1L, map[-1L])         // crv = P-256
        assertEquals(32, (map[-2L] as ByteArray).size)
        assertEquals(32, (map[-3L] as ByteArray).size)
    }

    @Test
    fun `attestationObject 含 fmt none 与 authData`() {
        val kp = PasskeyCrypto.generateKey()
        val credId = PasskeyCrypto.randomBytes(32)
        val cose = PasskeyCrypto.coseKey(kp.public as ECPublicKey)
        val authData = PasskeyCrypto.authenticatorData(
            rpId = "example.com",
            flags = 0x59,
            signCount = 0,
            aaguid = ByteArray(16),
            credId = credId,
            cose = cose,
        )
        val att = PasskeyCrypto.attestationObject(authData)
        val map = Cbor.decode(att) as Map<*, *>

        assertEquals("none", map["fmt"])
        assertTrue(map["attStmt"] is Map<*, *>)
        assertArrayEquals(authData, map["authData"] as ByteArray)
        assertEquals(16 + 2 + credId.size + cose.size, authData.size - 37)
    }

    @Test
    fun `authData 布局正确 rpIdHash flags signCount credId`() {
        val kp = PasskeyCrypto.generateKey()
        val credId = PasskeyCrypto.randomBytes(32)
        val cose = PasskeyCrypto.coseKey(kp.public as ECPublicKey)
        val authData = PasskeyCrypto.authenticatorData(
            rpId = "example.com",
            flags = 0x5D,
            signCount = 7,
            aaguid = ByteArray(16),
            credId = credId,
            cose = cose,
        )

        assertArrayEquals(
            PasskeyCrypto.sha256("example.com".toByteArray()),
            authData.copyOfRange(0, 32),
        )
        assertEquals(0x5D, authData[32].toInt() and 0xFF)
        assertEquals(7, ((authData[33].toInt() and 0xFF) shl 24) or
            ((authData[34].toInt() and 0xFF) shl 16) or
            ((authData[35].toInt() and 0xFF) shl 8) or
            (authData[36].toInt() and 0xFF))

        val credIdLen = ((authData[53].toInt() and 0xFF) shl 8) or (authData[54].toInt() and 0xFF)
        assertEquals(credId.size, credIdLen)
        assertArrayEquals(credId, authData.copyOfRange(55, 55 + credIdLen))
        assertArrayEquals(cose, authData.copyOfRange(55 + credIdLen, authData.size))
    }

    @Test
    fun `断言签名覆盖 authenticatorData 与 clientDataHash`() {
        val kp = PasskeyCrypto.generateKey()
        val pub = PasskeyCrypto.parseCoseKey(PasskeyCrypto.coseKey(kp.public as ECPublicKey))
        val challenge = PasskeyCrypto.b64u(PasskeyCrypto.randomBytes(32))
        val cdj = PasskeyCrypto.clientDataJson(
            type = "webauthn.get",
            challengeB64 = challenge,
            origin = PasskeyCrypto.originOf("cert".toByteArray()),
            packageName = "com.passvault.app",
        )
        val authData = PasskeyCrypto.authenticatorData("example.com", 0x19, 3)
        val sig = PasskeyCrypto.sign(kp.private, authData + PasskeyCrypto.sha256(cdj))

        assertTrue(PasskeyCrypto.verify(pub, authData + PasskeyCrypto.sha256(cdj), sig))
        assertFalse(
            "换了 authenticatorData 就不该通过",
            PasskeyCrypto.verify(pub, PasskeyCrypto.authenticatorData("example.com", 0x19, 4) + PasskeyCrypto.sha256(cdj), sig),
        )
    }

    @Test
    fun `clientDataJSON 字段齐全`() {
        val origin = PasskeyCrypto.originOf(byteArrayOf(1, 2, 3))
        val s = String(
            PasskeyCrypto.clientDataJson("webauthn.create", "Y2hhbA", origin, "com.example.app"),
            Charsets.UTF_8,
        )
        assertTrue(s.contains("\"type\":\"webauthn.create\""))
        assertTrue(s.contains("\"challenge\":\"Y2hhbA\""))
        assertTrue(s.contains("\"origin\":\"$origin\""))
        assertTrue(s.contains("\"androidPackageName\":\"com.example.app\""))
        assertTrue(s.contains("\"crossOrigin\":false"))
        assertTrue(origin.startsWith("android:apk-key-hash:"))
    }

    @Test
    fun `浏览器流 clientDataJSON 不带包名和 crossOrigin`() {
        val s = String(
            PasskeyCrypto.clientDataJson(
                type = "webauthn.get",
                challengeB64 = "Y2hhbA",
                origin = "https://example.com",
                packageName = null,
                includeCrossOrigin = false,
            ),
            Charsets.UTF_8,
        )
        assertTrue(s.contains("\"origin\":\"https://example.com\""))
        assertFalse(s.contains("androidPackageName"))
        assertFalse(s.contains("crossOrigin"))
    }

    @Test
    fun `CBOR 长度编码边界`() {
        assertEquals(0x17, Cbor.uint(23).single().toInt() and 0xFF)
        assertArrayEquals(byteArrayOf(0x18.toByte(), 24), Cbor.uint(24))
        assertArrayEquals(byteArrayOf(0x18.toByte(), 0xFF.toByte()), Cbor.uint(255))
        assertArrayEquals(byteArrayOf(0x19, 0x01, 0x00), Cbor.uint(256))
        assertEquals(23L, Cbor.decode(Cbor.uint(23)))
        assertEquals(70000L, Cbor.decode(Cbor.uint(70000)))
        assertEquals(-7L, Cbor.decode(Cbor.nint(-7)))
    }

    @Test
    fun `私钥 PKCS8 往返可签名`() {
        val kp = PasskeyCrypto.generateKey()
        val restored = PasskeyCrypto.privateKeyFromPkcs8(kp.private.encoded)
        val pub = PasskeyCrypto.parseCoseKey(PasskeyCrypto.coseKey(kp.public as ECPublicKey))
        val data = "payload".toByteArray()
        assertTrue(PasskeyCrypto.verify(pub, data, PasskeyCrypto.sign(restored, data)))
        assertNotNull(pub)
    }
}
