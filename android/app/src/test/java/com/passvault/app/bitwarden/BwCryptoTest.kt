package com.passvault.app.bitwarden

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * BwCrypto 向量对拍测试。
 * 向量来源：tools/bw_mock_server.mjs --vectors（独立 Node 实现），
 * 其中 stretchKey 用官方 Rust SDK utils.rs 的测试向量，HKDF 用 RFC 5869 附录 A.1。
 */
class BwCryptoTest {

    private fun hex(s: String): ByteArray = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    @Test
    fun `deriveMasterKey matches node reference`() {
        val key = BwCrypto.deriveMasterKey("pv-test-1234", "test@example.com", 100000, 0)
        assertEquals(
            "dd08fffc3417a5928540c518c2fac250ba857afe043dca5e4bc5b1d785d38810",
            key.toHex(),
        )
    }

    @Test
    fun `deriveMasterKey normalizes email`() {
        // 大小写与首尾空白必须被规范化
        val key = BwCrypto.deriveMasterKey("pv-test-1234", "  Test@Example.COM ", 100000, 0)
        assertEquals(
            "dd08fffc3417a5928540c518c2fac250ba857afe043dca5e4bc5b1d785d38810",
            key.toHex(),
        )
    }

    @Test
    fun `masterPasswordHash matches node reference`() {
        val key = BwCrypto.deriveMasterKey("pv-test-1234", "test@example.com", 100000, 0)
        assertEquals(
            "dMcc3czrkgh7L+YA0VhX4oRjCq7isaoL7dATVcIeRjA=",
            BwCrypto.masterPasswordHash(key, "pv-test-1234", 0),
        )
    }

    @Test
    fun `hkdfExpand matches RFC 5869 appendix A1`() {
        // PRK = RFC A.1 的提取阶段结果（0777…b3e5），Expand 单独验证
        val okm = BwCrypto.hkdfExpand(
            hex("077709362c2e32df0ddc3f0dc47bba6390b6c73bb50f9c3122ec844ad7c2b3e5"),
            hex("f0f1f2f3f4f5f6f7f8f9"),
            42,
        )
        assertEquals(
            "3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
            okm.toHex(),
        )
    }

    @Test
    fun `stretchKey matches official Rust SDK vector`() {
        // key 来自官方 utils.rs test_stretch_kdf_key 的十进制字节数组（[31,79,104,…,86,75]）
        val (enc, mac) = BwCrypto.stretchKey(hex("1f4f68e29647b15ac250acd1118184518aa745a7fe95021b27c5402a16c3564b"))
        assertEquals("6f1fb22dee9825728fd77c5387adc3178e8678f93d84a3b671c5bdccbc15ed60", enc.toHex())
        assertEquals("dd7fceea651bca265634221c4e1cb910303d7fa6d1f7c257e81a3055c1f9b39b", mac.toHex())
    }

    @Test
    fun `stretchKey matches node reference`() {
        val (enc, mac) = BwCrypto.stretchKey(hex("dd08fffc3417a5928540c518c2fac250ba857afe043dca5e4bc5b1d785d38810"))
        assertEquals("f4c39050e9ea366b9cc2d8e0e589b484a2cd12a99e923c05452c8e06a48d13f6", enc.toHex())
        assertEquals("222467a70ee5d71bfe4e9597c2b60e2b0c946b4a45e3ada24b8b18d89137b288", mac.toHex())
    }

    @Test
    fun `unwrap user key cipherstring`() {
        val masterKey = hex("dd08fffc3417a5928540c518c2fac250ba857afe043dca5e4bc5b1d785d38810")
        val (enc, mac) = BwCrypto.stretchKey(masterKey)
        val cs = BwCrypto.parseCipherString(
            "2.mTn7jfjuDrJkt+ZI2rdg/A==|ezmLYfzK7A1jKBuTqEdVBtQHnbGhpNpDlfhJrGfgzVeZYKdHHi3U/gHP+0XbwgzhxVfEMB4TWBcW2ywGWsUEdaT/ixOM1wKPXNxk7u8OQ0o=|5ISoxU9hTkoywAJazwy6zNEvJTV4Uc47J8UopH5/woE=",
        )
        val userKey = BwCrypto.decrypt(cs, enc, mac)
        assertEquals(
            "11111111111111111111111111111111111111111111111111111111111111112222222222222222222222222222222222222222222222222222222222222222",
            userKey.toHex(),
        )
    }

    @Test
    fun `decrypt item key and fields`() {
        val userKey = hex("11111111111111111111111111111111111111111111111111111111111111112222222222222222222222222222222222222222222222222222222222222222")
        val uEnc = userKey.copyOfRange(0, 32)
        val uMac = userKey.copyOfRange(32, 64)

        // 条目密钥
        val itemKey = BwCrypto.decrypt(
            BwCrypto.parseCipherString(
                "2.bCAQToOqHm0QmDmpjP+mRA==|7wMaoeu7wrspS/JSSPb9hgRv6KImUI+EHa4jsTXeEOnZdVhS0WmNML1sysNrV1bbUwE4dUOyCY3KhC/UPGiLzEekN4OIYwho0A9ACIF+L/c=|urV6gNlLgFAQk0wPP3NvMQAsjbIy+Izx6ZZzY161Bww=",
            ),
            uEnc,
            uMac,
        )
        assertEquals(
            "33333333333333333333333333333333333333333333333333333333333333334444444444444444444444444444444444444444444444444444444444444444",
            itemKey.toHex(),
        )

        // 用条目密钥解密字段
        val iEnc = itemKey.copyOfRange(0, 32)
        val iMac = itemKey.copyOfRange(32, 64)
        assertEquals(
            "root",
            BwCrypto.decryptToString(
                BwCrypto.parseCipherString("2.faff7WH8E17Wr/EnxHAwSQ==|pcVJU3FUwlfZ6uP8KePdQQ==|Hxl/qqRNx+m6GQ0IpJrDWM3lV2uhdiDl48aeKjOZbzA="),
                iEnc,
                iMac,
            ),
        )
        assertEquals(
            "P@ss 高兴 🎉",
            BwCrypto.decryptToString(
                BwCrypto.parseCipherString("2.zuK7ZZKPkKq9aq0OWEW8VQ==|HqaKIp9/w0EmtpNaj3aMoUfprati/7kn/O19t/64hBs=|7/n80Rr7E2T+GBXkSG045RSQ/LbUtkmu4Y5Nfob6y4s="),
                iEnc,
                iMac,
            ),
        )
    }

    @Test
    fun `decrypt legacy type1 cipherstring`() {
        val userKey = hex("11111111111111111111111111111111111111111111111111111111111111112222222222222222222222222222222222222222222222222222222222222222")
        val uEnc = userKey.copyOfRange(0, 32)
        assertEquals(
            "旧式条目（type 1）",
            BwCrypto.decryptToString(
                BwCrypto.parseCipherString("1.pu4BpOvI03EH0E3Z5An91w==|A3RpqwkYl1O0zs/OP22GN3kHukUVty7xNsY22peHIqI="),
                uEnc,
                null,
            ),
        )
    }

    @Test
    fun `tampered cipherstring fails mac check`() {
        val userKey = hex("11111111111111111111111111111111111111111111111111111111111111112222222222222222222222222222222222222222222222222222222222222222")
        val uEnc = userKey.copyOfRange(0, 32)
        val uMac = userKey.copyOfRange(32, 64)
        // 篡改密文最后一个字符
        val cs = BwCrypto.parseCipherString("2.faff7WH8E17Wr/EnxHAwSQ==|pcVJU3FUwlfZ6uP8KePdQR==|Hxl/qqRNx+m6GQ0IpJrDWM3lV2uhdiDl48aeKjOZbzA=")
        try {
            BwCrypto.decrypt(cs, uEnc, uMac)
            throw IllegalStateException("应当抛出 MAC 校验失败")
        } catch (e: BwCrypto.BwCryptoException) {
            assertTrue(e.message!!.contains("MAC"))
        }
    }

    @Test
    fun `extract totp secret from otpauth uri`() {
        assertEquals(
            "JBSWY3DPEHPK3PXP",
            BwCrypto.extractTotpSecret("otpauth://totp/Bitwarden:test%40example.com?secret=JBSWY3DPEHPK3PXP&issuer=Example"),
        )
        assertEquals("JBSWY3DPEHPK3PXP", BwCrypto.extractTotpSecret("JBSWY3DPEHPK3PXP"))
        assertEquals("JBSWY3DPEHPK3PXP", BwCrypto.extractTotpSecret(" JBSW Y3DP EHPK3PXP "))
    }

    @Test
    fun `totp code matches RFC 6238 vector`() {
        // RFC 6238 测试密钥（"12345678901234567890" 的 Base32），T=59s → 8 位 94287082，6 位 287082
        assertEquals(
            "287082",
            com.passvault.app.crypto.Totp.code("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", atSeconds = 59),
        )
    }

    @Test
    fun `kdf 1 is argon2id and is rejected before deriving a wrong key`() {
        // 官方 KdfType：0=PBKDF2_SHA256、1=Argon2id。协议里不存在 PBKDF2-SHA512，
        // kdf=1 绝不能按 SHA512 派生出错误密钥再报「密码错误」。
        for (kdf in listOf(1, 2, 99)) {
            try {
                BwCrypto.deriveMasterKey("pw", "a@b.c", 100000, kdf)
                throw IllegalStateException("kdf=$kdf 应当被拒绝")
            } catch (e: BwCrypto.BwCryptoException) {
                assertTrue(e.message!!.contains("仅支持 PBKDF2"))
            }
            try {
                BwCrypto.masterPasswordHash(ByteArray(32), "pw", kdf)
                throw IllegalStateException("kdf=$kdf 的哈希应当被拒绝")
            } catch (e: BwCrypto.BwCryptoException) {
                assertTrue(e.message!!.contains("仅支持 PBKDF2"))
            }
            try {
                BwImport.requirePbkdf2(kdf)
                throw IllegalStateException("prelogin kdf=$kdf 应当被拒绝")
            } catch (e: BwImport.BwImportException) {
                assertTrue(e.message!!.contains("Argon2id"))
            }
        }
    }

    @Test
    fun `prelogin kdf 0 passes the gate`() {
        BwImport.requirePbkdf2(0)
    }
}
