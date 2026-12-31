package com.passvault.app.bitwarden

import com.passvault.app.data.VaultItem
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * Bitwarden 登录/两步验证/令牌过期（A/D）：
 * - 2FA：无验证码时服务端 400 Two factor required → BwTwoFactorRequired；带验证码的表单含 twoFactorProvider/Token/Remember，
 *   成功后 sync → unwrapUserKey（64B）→ mapSync
 * - 邮箱验证码发送：POST /api/two-factor/send-email-login 的 JSON 字段
 * - 令牌过期：refresh token invalid_grant → 「会话已失效，请重新登录」；sync/cipher 接口 401 → 「登录已过期，请重新登录」
 * - 弱网/断连：网络异常映射为 BwApiException「网络请求失败」
 * - Argon2 账户在派生密钥前拒绝（不请求 token）
 * - 推送时 401 单条失败进 failed、不抛异常、仍返回轮换后的 refresh token
 */
class BwTokenExpiryTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun json(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setBody(body).setHeader("Content-Type", "application/json")

    private val userKeyCipher =
        "2.mTn7jfjuDrJkt+ZI2rdg/A==|ezmLYfzK7A1jKBuTqEdVBtQHnbGhpNpDlfhJrGfgzVeZYKdHHi3U/gHP+0XbwgzhxVfEMB4TWBcW2ywGWsUEdaT/ixOM1wKPXNxk7u8OQ0o=|5ISoxU9hTkoywAJazwy6zNEvJTV4Uc47J8UopH5/woE="

    @Test
    fun `two factor login requires code then succeeds with token sync and user key`() {
        server.enqueue(json("""{"kdf":0,"kdfIterations":100000}"""))
        server.enqueue(json("""{"error":"invalid_grant","error_description":"Two factor required.","TwoFactorProviders":[1]}""", 400))
        val client = BwClient(server.url("/").toString())

        val pre = client.prelogin("test@example.com")
        assertEquals(0, pre.kdf)
        val masterKey = BwCrypto.deriveMasterKey("pv-test-1234", "test@example.com", pre.kdfIterations, pre.kdf)
        val hash = BwCrypto.masterPasswordHash(masterKey, "pv-test-1234", pre.kdf)

        try {
            client.tokenPassword("test@example.com", hash, "device-1", null)
            throw IllegalStateException("应当要求两步验证")
        } catch (e: BwClient.BwTwoFactorRequired) {
            assertTrue(e.message!!.contains("两步验证"))
        }
        server.takeRequest(1, TimeUnit.SECONDS)!! // prelogin
        val noCode = server.takeRequest(1, TimeUnit.SECONDS)!!
        val noCodeForm = noCode.body.readUtf8()
        assertTrue(noCodeForm.contains("grant_type=password"))
        assertTrue(!noCodeForm.contains("twoFactorProvider"))

        server.enqueue(json("""{"access_token":"tok-2fa","refresh_token":"ref-2fa","expires_in":3600}"""))
        server.enqueue(json("""{"profile":{"key":"$userKeyCipher"},"folders":[],"ciphers":[]}"""))
        val (token, refresh) = client.tokenPassword("test@example.com", hash, "device-1", "123456")
        assertEquals("tok-2fa", token)
        assertEquals("ref-2fa", refresh)
        val withCode = server.takeRequest(1, TimeUnit.SECONDS)!!
        val form = withCode.body.readUtf8()
        assertTrue(form.contains("twoFactorProvider=1"))
        assertTrue(form.contains("twoFactorToken=123456"))
        assertTrue(form.contains("twoFactorRemember=0"))
        assertTrue(withCode.getHeader("Auth-Email") != null)

        val sync = client.sync(token)
        val userKey = BwImport.unwrapUserKey(sync.profile.key, masterKey)
        assertEquals(64, userKey.size)
        val mapped = BwImport.mapSync(sync, userKey, refresh)
        assertEquals(0, mapped.mapped.size)
        assertEquals(0, mapped.skippedErr)
        assertEquals("tok-2fa", server.takeRequest(1, TimeUnit.SECONDS)!!.getHeader("Authorization")!!.removePrefix("Bearer "))
    }

    @Test
    fun `wrong two factor code is reported as wrong code not another two factor prompt`() {
        server.enqueue(json("""{"kdf":0,"kdfIterations":100000}"""))
        val client = BwClient(server.url("/").toString())
        client.prelogin("test@example.com")
        // 真实 Bitwarden 对错误邮箱/TOTP 验证码的响应（含 "two factor" 字样，但不是「需要两步验证」）
        server.enqueue(json("""{"error":"invalid_grant","error_description":"Invalid two factor token."}""", 400))
        try {
            client.tokenPassword("test@example.com", "hash", "device-1", "000000")
            throw IllegalStateException("错误验证码应当报错")
        } catch (e: BwClient.BwTwoFactorRequired) {
            throw AssertionError("错误验证码不应被当成「需要两步验证」再次弹窗：" + e.message)
        } catch (e: BwClient.BwApiException) {
            assertTrue("应提示验证码错误：" + e.message, e.message!!.contains("验证码错误"))
        }
    }

    @Test
    fun `email two factor code request posts expected json`() {
        server.enqueue(json("""{}"""))
        val client = BwClient(server.url("/").toString())
        client.requestEmailTwoFactorCode("test@example.com", "hash-abc", "device-1")
        val req = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("POST", req.method)
        assertEquals("/api/two-factor/send-email-login", req.path)
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"email\":\"test@example.com\""))
        assertTrue(body.contains("\"deviceIdentifier\":\"device-1\""))
        assertTrue(body.contains("\"masterPasswordHash\":\"hash-abc\""))
    }

    @Test
    fun `expired refresh token maps to session expired message`() {
        server.enqueue(json("""{"error":"invalid_grant","error_description":"Invalid refresh token."}""", 400))
        val userKey = ByteArray(64) { 1 }
        try {
            BwImport.refreshPull(server.url("/").toString(), "device-1", userKey, "old-refresh")
            throw IllegalStateException("应当抛出错误")
        } catch (e: BwClient.BwApiException) {
            assertEquals("会话已失效，请重新登录", e.message)
        }
        val req = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/identity/connect/token", req.path)
        assertTrue(req.body.readUtf8().contains("grant_type=refresh_token"))
    }

    @Test
    fun `sync and cipher calls with 401 map to login expired message`() {
        val client = BwClient(server.url("/").toString())
        server.enqueue(json("""{"error":"unauthorized"}""", 401))
        try {
            client.sync("expired-token")
            throw IllegalStateException("sync 应当报错")
        } catch (e: BwClient.BwApiException) {
            assertEquals("登录已过期，请重新登录", e.message)
        }
        server.enqueue(json("""{}""", 401))
        try {
            client.createCipher("expired-token", "{}")
            throw IllegalStateException("createCipher 应当报错")
        } catch (e: BwClient.BwApiException) {
            assertEquals("登录已过期，请重新登录", e.message)
        }
        server.enqueue(json("""{}""", 401))
        try {
            client.updateCipher("expired-token", "c1", "{}")
            throw IllegalStateException("updateCipher 应当报错")
        } catch (e: BwClient.BwApiException) {
            assertEquals("登录已过期，请重新登录", e.message)
        }
        server.enqueue(json("""{}""", 401))
        try {
            client.deleteCipher("expired-token", "c1")
            throw IllegalStateException("deleteCipher 应当报错")
        } catch (e: BwClient.BwApiException) {
            assertEquals("登录已过期，请重新登录", e.message)
        }
        server.enqueue(json("""{}""", 401))
        try {
            client.restoreCipher("expired-token", "c1")
            throw IllegalStateException("restoreCipher 应当报错")
        } catch (e: BwClient.BwApiException) {
            assertEquals("登录已过期，请重新登录", e.message)
        }
    }

    @Test
    fun `network failure maps to friendly network error`() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        val client = BwClient(server.url("/").toString())
        try {
            client.prelogin("test@example.com")
            throw IllegalStateException("断连应当报错")
        } catch (e: BwClient.BwApiException) {
            assertTrue(e.message!!.contains("网络请求失败"))
        }
    }

    @Test
    fun `argon2 account is rejected before token request`() {
        server.enqueue(json("""{"kdf":1,"kdfIterations":3,"kdfMemory":64,"kdfParallelism":4}"""))
        try {
            BwImport.loginPull(server.url("/").toString(), "test@example.com", "pv-test-1234", null, "device-1")
            throw IllegalStateException("Argon2 应当被拒绝")
        } catch (e: BwImport.BwImportException) {
            assertTrue(e.message!!.contains("Argon2"))
        }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `push update on 401 reports per item failures without throwing`() {
        server.enqueue(json("""{"access_token":"t","refresh_token":"r2","expires_in":3600}"""))
        server.enqueue(json("""{}""", 401))
        server.enqueue(json("""{}""", 401))
        val a = VaultItem(id = "i1", title = "A").apply {
            fields["bwId"] = "c1"
            fields["password"] = "p1"
        }
        val b = VaultItem(id = "i2", title = "B").apply {
            fields["bwId"] = "c2"
            fields["password"] = "p2"
        }
        val res = BwImport.updateCiphers(server.url("/").toString(), "device-1", ByteArray(64) { 1 }, "ref-1", listOf(a, b))
        assertEquals(emptySet<String>(), res.updatedIds)
        assertEquals(2, res.failed.size)
        assertEquals("登录已过期，请重新登录", res.failed["c1"])
        assertEquals("登录已过期，请重新登录", res.failed["c2"])
        assertEquals("r2", res.newRefresh)
    }
}
