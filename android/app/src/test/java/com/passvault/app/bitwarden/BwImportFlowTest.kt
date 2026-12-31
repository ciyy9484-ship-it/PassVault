package com.passvault.app.bitwarden

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * Bitwarden 拉取全流程测试：MockWebServer 模拟 prelogin / token / sync 三段响应，
 * 响应体中的 cipherstring 由 tools/bw_mock_server.mjs（独立实现）生成。
 */
class BwImportFlowTest {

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

    private fun enqueueFlow() {
        server.enqueue(
            MockResponse().setBody("""{"kdf":0,"kdfIterations":100000}""").setHeader("Content-Type", "application/json"),
        )
        server.enqueue(
            MockResponse()
                .setBody("""{"access_token":"mock-token-abc","token_type":"Bearer","refresh_token":"mock-refresh-xyz","expires_in":3600}""")
                .setHeader("Content-Type", "application/json"),
        )
        server.enqueue(MockResponse().setBody(SYNC_JSON).setHeader("Content-Type", "application/json"))
    }

    @Test
    fun `loginPull decrypts and maps ciphers`() {
        enqueueFlow()
        val result = BwImport.loginPull(
            server.url("/").toString(),
            "test@example.com",
            "pv-test-1234",
            null,
            "device-1",
        )

        // c1 登录条目 + c2 安全笔记 + c5 旧式条目 = 3 条；组织和回收站条目被跳过
        assertEquals(3, result.mapped.size)
        assertEquals(1, result.skippedOrg)
        assertEquals(1, result.skippedTrash)
        assertEquals(0, result.skippedErr)

        // 会话材料
        assertEquals(
            "11111111111111111111111111111111111111111111111111111111111111112222222222222222222222222222222222222222222222222222222222222222",
            result.userKey!!.joinToString("") { "%02x".format(it) },
        )
        assertEquals("mock-refresh-xyz", result.refreshToken)

        // c1：登录条目映射
        val login = result.mapped.first { it.fields["bwId"] == "c1" }
        assertEquals("password", login.type)
        assertEquals("测试网站", login.title)
        assertEquals("root", login.fields["username"])
        assertEquals("P@ss 高兴 🎉", login.fields["password"])
        assertEquals("https://example.com/login", login.fields["url"])
        assertEquals("JBSWY3DPEHPK3PXP", login.fields["totpSecret"])
        assertEquals("这是备注，含中文与 emoji 🎉", login.fields["notes"])
        assertTrue(login.favorite)
        assertEquals(listOf("生产环境"), login.tags)
        // 文件夹 id 记进 bwFolderId，推送 PUT 时原样带回（不能恒写 folderId:null 把远端文件夹清掉）
        assertEquals("f1", login.fields["bwFolderId"])
        assertEquals(3, login.entries.size)
        assertEquals("文本字段", login.entries[0].key)
        assertEquals("值 1", login.entries[0].value)
        assertEquals(false, login.entries[0].secret)
        assertEquals("API Key", login.entries[1].key)
        assertEquals("sk-123456", login.entries[1].value)
        assertEquals(true, login.entries[1].secret)
        assertEquals("已开启", login.entries[2].key)
        assertEquals("true", login.entries[2].value)
        assertEquals(false, login.entries[2].secret)

        // c2：安全笔记
        val note = result.mapped.first { it.fields["bwId"] == "c2" }
        assertEquals("note", note.type)
        assertEquals("服务器笔记", note.title)
        assertTrue(note.fields["content"]!!.contains("# 服务器笔记"))
        assertTrue(note.fields["content"]!!.contains("- [x] 已装宝塔"))

        // c5：旧式 type 1 cipherstring 也能解
        val legacy = result.mapped.first { it.fields["bwId"] == "c5" }
        assertEquals("旧式条目（type 1）", legacy.title)
        assertEquals("legacy-user", legacy.fields["username"])
        assertEquals("legacy-pw", legacy.fields["password"])

        // 请求路径与鉴权
        val pre = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/identity/accounts/prelogin", pre.path)
        val token = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/identity/connect/token", token.path)
        val form = token.body.readUtf8()
        assertTrue(form.contains("grant_type=password"))
        assertTrue(form.contains("username=test%40example.com"))
        assertTrue(form.contains("client_id=desktop"))
        assertTrue(form.contains("deviceType=8"))
        val sync = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/api/sync", sync.path)
        assertEquals("Bearer mock-token-abc", sync.getHeader("Authorization"))
    }

    @Test
    fun `refreshPull works without master password`() {
        server.enqueue(
            MockResponse()
                .setBody("""{"access_token":"mock-token-refreshed","token_type":"Bearer","refresh_token":"mock-refresh-2","expires_in":3600}""")
                .setHeader("Content-Type", "application/json"),
        )
        server.enqueue(MockResponse().setBody(SYNC_JSON).setHeader("Content-Type", "application/json"))

        val userKey = ("1111111111111111111111111111111111111111111111111111111111111111" +
            "2222222222222222222222222222222222222222222222222222222222222222")
            .chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val result = BwImport.refreshPull(server.url("/").toString(), "device-1", userKey, "mock-refresh-xyz")

        assertEquals(3, result.mapped.size)
        assertEquals("mock-refresh-2", result.refreshToken)

        val token = server.takeRequest(1, TimeUnit.SECONDS)!!
        val form = token.body.readUtf8()
        assertTrue(form.contains("grant_type=refresh_token"))
        assertTrue(form.contains("refresh_token=mock-refresh-xyz"))
    }

    @Test
    fun `a pushed password item comes back complete`() {
        // ⟳ 会把本地新增密码推到 Bitwarden，下一次 ⟳ 再拉回来。推送时就少个字段的话，
        // 拉回来的那份副本会把本地的备注、收藏、自定义字段盖掉。
        val enc = ByteArray(32) { (it + 1).toByte() }
        val mac = ByteArray(32) { (it + 41).toByte() }
        val item = com.passvault.app.data.VaultItem(
            id = "local-1",
            type = "password",
            title = "站点 A",
            favorite = true,
            fields = mutableMapOf(
                "username" to "u",
                "password" to "p",
                "url" to "https://a.example",
                "totpSecret" to "JBSWY3DPEHPK3PXP",
                "notes" to "给未来的自己",
            ),
        )
        item.entries.add(com.passvault.app.data.FieldEntry("PIN", "1234", true))
        item.entries.add(com.passvault.app.data.FieldEntry("环境", "prod", false))

        val json = BwImport.buildCipherJson(item, enc, mac)
        val cipher = bwJson.decodeFromString(BwCipher.serializer(), json).copy(id = "c9")
        val result = BwImport.mapSync(BwSync(ciphers = listOf(cipher)), enc + mac, null)
        val back = result.mapped.single()

        assertEquals("站点 A", back.title)
        assertEquals("u", back.fields["username"])
        assertEquals("p", back.fields["password"])
        assertEquals("https://a.example", back.fields["url"])
        assertEquals("JBSWY3DPEHPK3PXP", back.fields["totpSecret"])
        assertEquals("给未来的自己", back.fields["notes"])
        assertTrue(back.favorite)
        assertEquals(
            listOf(
                com.passvault.app.data.FieldEntry("PIN", "1234", true),
                com.passvault.app.data.FieldEntry("环境", "prod", false),
            ),
            back.entries,
        )

        // 回声必须与原条目等价，否则每次 ⟳ 都会把它当成「远端更新」覆盖一次
        assertEquals(item.type, back.type)
        assertEquals(item.title, back.title)
        assertEquals(item.favorite, back.favorite)
        assertTrue(
            "回声与原条目应等价，实际差异：" +
                "fields(local)=" + item.fields.filterKeys { it != "bwId" && it != "history" } +
                " fields(remote)=" + back.fields.filterKeys { it != "bwId" && it != "history" },
            !BwMerge.contentDiffers(item, back),
        )
    }

    @Test
    fun `a pushed note item comes back complete`() {
        // 本机新增的笔记也要能推到 Bitwarden（SecureNote，type 2），拉回来内容与自定义字段一致
        val enc = ByteArray(32) { (it + 1).toByte() }
        val mac = ByteArray(32) { (it + 41).toByte() }
        val item = com.passvault.app.data.VaultItem(
            id = "local-note",
            type = "note",
            title = "服务器笔记",
            favorite = true,
            fields = mutableMapOf("content" to "# 标题\n- [x] 已装宝塔"),
        )
        item.entries.add(com.passvault.app.data.FieldEntry("环境", "prod", false))

        val json = BwImport.buildCipherJson(item, enc, mac)
        assertTrue(json.contains("\"type\":2"))
        assertTrue(json.contains("\"secureNote\":{\"type\":0}"))

        val cipher = bwJson.decodeFromString(BwCipher.serializer(), json).copy(id = "c-note")
        val result = BwImport.mapSync(BwSync(ciphers = listOf(cipher)), enc + mac, null)
        val back = result.mapped.single()
        assertEquals("note", back.type)
        assertEquals("服务器笔记", back.title)
        assertEquals("# 标题\n- [x] 已装宝塔", back.fields["content"])
        assertTrue(back.favorite)
        assertEquals(listOf("环境" to "prod"), back.entries.map { it.key to it.value })
        assertTrue(!BwMerge.contentDiffers(item, back))
    }

    @Test
    fun `pushed item with blank totp secret omits totp field`() {
        // 空/纯空白 totpSecret 不能生成 otpauth://totp/<标题>?secret= 空密钥 URI 推到 Bitwarden：
        // 导出 JSON/CSV（Interop）与 KDBX（KdbxVault）都按 isNotBlank 判空，推送路径（buildCipherJson）漏了
        val enc = ByteArray(32) { (it + 1).toByte() }
        val mac = ByteArray(32) { (it + 41).toByte() }
        for (secret in listOf("", "   ", "\t ")) {
            val item = com.passvault.app.data.VaultItem(
                id = "local-blank-totp",
                type = "password",
                title = "空白 TOTP",
                fields = mutableMapOf(
                    "username" to "u",
                    "password" to "p",
                    "totpSecret" to secret,
                ),
            )
            val json = BwImport.buildCipherJson(item, enc, mac)
            assertTrue("空白 totpSecret 不应写顶层 totp：$json", !json.contains("\"totp\""))
            val cipher = bwJson.decodeFromString(BwCipher.serializer(), json)
            assertEquals(null, cipher.login?.totp)
        }
        val real = com.passvault.app.data.VaultItem(
            id = "local-real-totp",
            type = "password",
            title = "真实 TOTP",
            fields = mutableMapOf(
                "username" to "u",
                "password" to "p",
                "totpSecret" to "JBSWY3DPEHPK3PXP",
            ),
        )
        val realJson = BwImport.buildCipherJson(real, enc, mac)
        assertTrue("有效 totpSecret 仍应写 totp", realJson.contains("\"totp\""))
    }

    @Test
    fun `pushed totp secret whitespace follows js trim`() {
        // 与 Interop/KdbxVault 导出同口径（JsText，对齐扩展 JS trim）：BOM(U+FEFF) 算空白不写 totp，
        // U+001C–U+001F 不算空白（仍写 totp，secret 保留）；Kotlin isNotBlank 恰好相反
        val enc = ByteArray(32) { (it + 1).toByte() }
        val mac = ByteArray(32) { (it + 41).toByte() }
        for (secret in listOf("﻿", " ﻿ ")) {
            val item = com.passvault.app.data.VaultItem(
                id = "local-bom-totp",
                type = "password",
                title = "BOM TOTP",
                fields = mutableMapOf("username" to "u", "password" to "p", "totpSecret" to secret),
            )
            val json = BwImport.buildCipherJson(item, enc, mac)
            assertTrue("BOM-only totpSecret 不应写 totp：$json", !json.contains("\"totp\""))
        }
        val sep = com.passvault.app.data.VaultItem(
            id = "local-sep-totp",
            type = "password",
            title = "SEP TOTP",
            fields = mutableMapOf("username" to "u", "password" to "p", "totpSecret" to ""),
        )
        val sepJson = BwImport.buildCipherJson(sep, enc, mac)
        assertTrue("U+001C totpSecret 应写 totp（JS 不把 U+001C 当空白）", sepJson.contains("\"totp\""))
    }

    @Test
    fun `pushed field whitespace follows export rules`() {
        // 与 Interop/扩展导出同口径：username/password/notes 非空串即写（BOM/U+001C 保留），
        // url 按 JsText 判空（BOM 算空白不写、U+001C 写），title 非空原样（U+001C 不回落「未命名」）；
        // Kotlin isNotBlank/ifBlank 恰好相反（U+001C 算空白、BOM 不算）
        val enc = ByteArray(32) { (it + 1).toByte() }
        val mac = ByteArray(32) { (it + 41).toByte() }
        val item = com.passvault.app.data.VaultItem(
            id = "local-ws",
            type = "password",
            title = "",
            fields = mutableMapOf(
                "username" to "",
                "password" to "﻿",
                "url" to "﻿",
                "notes" to "",
            ),
        )
        item.entries.add(com.passvault.app.data.FieldEntry("", "v", false))
        val json = BwImport.buildCipherJson(item, enc, mac)
        val cipher = bwJson.decodeFromString(BwCipher.serializer(), json).copy(id = "c-ws")
        val back = BwImport.mapSync(BwSync(ciphers = listOf(cipher)), enc + mac, null).mapped.single()
        assertEquals("U+001C 标题应原样推送（不回落未命名）", "", back.title)
        assertEquals("U+001C 用户名应推送（导出 isNotEmpty 口径）", "", back.fields["username"])
        assertEquals("BOM 密码应推送", "﻿", back.fields["password"])
        assertEquals("U+001C 备注应推送", "", back.fields["notes"])
        assertTrue("BOM-only url 不应推送（导出 JsText 口径）", back.fields["url"].isNullOrEmpty())
        assertTrue("U+001C-only 字段键应推送", back.entries.any { it.key == "" })

        val sepUrl = com.passvault.app.data.VaultItem(
            id = "local-ws-url",
            type = "password",
            title = "SEP URL",
            fields = mutableMapOf("username" to "u", "password" to "p", "url" to ""),
        )
        val sepJson = BwImport.buildCipherJson(sepUrl, enc, mac)
        val sepCipher = bwJson.decodeFromString(BwCipher.serializer(), sepJson).copy(id = "c-ws2")
        val sepBack = BwImport.mapSync(BwSync(ciphers = listOf(sepCipher)), enc + mac, null).mapped.single()
        assertEquals("U+001C-only url 应推送（JS 不把 U+001C 当空白）", "", sepBack.fields["url"])
    }

    @Test
    fun `deleting a cipher moves it to the bitwarden trash`() {
        server.enqueue(
            MockResponse()
                .setBody("""{"access_token":"mock-token-del","refresh_token":"mock-refresh-del","expires_in":3600}""")
                .setHeader("Content-Type", "application/json"),
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody(""))
        server.enqueue(MockResponse().setResponseCode(404)) // 已经不在 Bitwarden 里：也算删掉了

        val result = BwImport.deleteCiphers(server.url("/").toString(), "device-1", "mock-refresh-xyz", listOf("c1", "c2"))

        assertEquals(setOf("c1", "c2"), result.deletedIds)
        assertTrue(result.failed.isEmpty())
        assertEquals("mock-refresh-del", result.newRefresh)

        val token = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/identity/connect/token", token.path)
        assertTrue(token.body.readUtf8().contains("grant_type=refresh_token"))
        val del = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("DELETE", del.method)
        assertEquals("/api/ciphers/c1", del.path)
        assertEquals("Bearer mock-token-del", del.getHeader("Authorization"))
        val del2 = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/api/ciphers/c2", del2.path)
    }

    @Test
    fun `restoring a cipher uses the restore endpoint and reports failures`() {
        server.enqueue(
            MockResponse()
                .setBody("""{"access_token":"mock-token-res","refresh_token":"mock-refresh-res","expires_in":3600}""")
                .setHeader("Content-Type", "application/json"),
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        server.enqueue(MockResponse().setResponseCode(500).setBody(""))

        val result = BwImport.restoreCiphers(server.url("/").toString(), "device-1", "mock-refresh-xyz", listOf("c1", "c2"))

        assertEquals(setOf("c1"), result.restoredIds)
        assertEquals(setOf("c2"), result.failed.keys)
        val token = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/identity/connect/token", token.path)
        val restore = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("PUT", restore.method)
        assertEquals("/api/ciphers/c1/restore", restore.path)
        assertEquals("Bearer mock-token-res", restore.getHeader("Authorization"))
    }

    @Test
    fun `updating a cipher calls PUT and reports failures`() {
        server.enqueue(
            MockResponse()
                .setBody("""{"access_token":"mock-token-upd","refresh_token":"mock-refresh-upd","expires_in":3600}""")
                .setHeader("Content-Type", "application/json"),
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        server.enqueue(MockResponse().setResponseCode(500).setBody(""))

        val enc = ByteArray(32) { (it + 1).toByte() }
        val mac = ByteArray(32) { (it + 41).toByte() }
        val item1 = com.passvault.app.data.VaultItem(
            id = "i1", type = "password", title = "站点 A",
            fields = mutableMapOf("bwId" to "c1", "bwFolderId" to "f1", "username" to "u", "password" to "new-pw"),
        )
        val item2 = com.passvault.app.data.VaultItem(
            id = "i2", type = "note", title = "笔记 B",
            fields = mutableMapOf("bwId" to "c2", "content" to "新正文"),
        )
        val result = BwImport.updateCiphers(
            server.url("/").toString(), "device-1", enc + mac, "mock-refresh-xyz", listOf(item1, item2),
        )

        assertEquals(setOf("c1"), result.updatedIds)
        assertEquals(setOf("c2"), result.failed.keys)
        val token = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("/identity/connect/token", token.path)
        val put = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("PUT", put.method)
        assertEquals("/api/ciphers/c1", put.path)
        assertEquals("Bearer mock-token-upd", put.getHeader("Authorization"))
        val putBody = put.body.readUtf8()
        assertTrue(putBody.contains("\"type\":1"))
        assertTrue("PUT 更新必须保留 Bitwarden 文件夹归属：$putBody", putBody.contains("\"folderId\":\"f1\""))
        val put2 = server.takeRequest(1, TimeUnit.SECONDS)!!
        assertEquals("PUT", put2.method)
        assertEquals("/api/ciphers/c2", put2.path)
        assertTrue(put2.body.readUtf8().contains("\"type\":2"))
    }

    @Test
    fun `pushed cipher keeps its bitwarden folder id and echoes without diff`() {
        val enc = ByteArray(32) { (it + 1).toByte() }
        val mac = ByteArray(32) { (it + 41).toByte() }
        val item = com.passvault.app.data.VaultItem(
            id = "local-f", type = "password", title = "文件夹里的条目",
            fields = mutableMapOf("bwId" to "c1", "bwFolderId" to "f1", "username" to "u", "password" to "p"),
        )
        val json = BwImport.buildCipherJson(item, enc, mac)
        val cipher = bwJson.decodeFromString(BwCipher.serializer(), json)
        assertEquals("f1", cipher.folderId)
        // 拉回来同样记 bwFolderId，回声不因记账字段被当成内容变化
        val back = BwImport.mapSync(BwSync(ciphers = listOf(cipher.copy(id = "c1"))), enc + mac, null).mapped.single()
        assertEquals("f1", back.fields["bwFolderId"])
        assertFalse(BwMerge.contentDiffers(item, back))
        // 没有 bwFolderId 的条目仍然写 folderId:null
        val plain = item.copy(fields = mutableMapOf("username" to "u", "password" to "p"))
        assertEquals(null, bwJson.decodeFromString(BwCipher.serializer(), BwImport.buildCipherJson(plain, enc, mac)).folderId)
    }

    @Test
    fun `wrong password surfaces friendly error`() {
        server.enqueue(
            MockResponse().setBody("""{"kdf":0,"kdfIterations":100000}""").setHeader("Content-Type", "application/json"),
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"error":"invalid_grant","error_description":"Username or password incorrect."}"""),
        )
        try {
            BwImport.loginPull(server.url("/").toString(), "test@example.com", "wrong-pw", null, "device-1")
            throw IllegalStateException("应当抛出错误")
        } catch (e: BwClient.BwApiException) {
            assertTrue(e.message!!.contains("邮箱或主密码错误"))
        }
    }

    private companion object {
        // 以下 cipherstring 全部由 tools/bw_mock_server.mjs --vectors 生成（密钥固定）
        const val USER_KEY_CIPHER =
            "2.mTn7jfjuDrJkt+ZI2rdg/A==|ezmLYfzK7A1jKBuTqEdVBtQHnbGhpNpDlfhJrGfgzVeZYKdHHi3U/gHP+0XbwgzhxVfEMB4TWBcW2ywGWsUEdaT/ixOM1wKPXNxk7u8OQ0o=|5ISoxU9hTkoywAJazwy6zNEvJTV4Uc47J8UopH5/woE="
        const val ITEM_KEY_CIPHER =
            "2.bCAQToOqHm0QmDmpjP+mRA==|7wMaoeu7wrspS/JSSPb9hgRv6KImUI+EHa4jsTXeEOnZdVhS0WmNML1sysNrV1bbUwE4dUOyCY3KhC/UPGiLzEekN4OIYwho0A9ACIF+L/c=|urV6gNlLgFAQk0wPP3NvMQAsjbIy+Izx6ZZzY161Bww="
        const val FOLDER_CIPHER =
            "2.8yXNh7L3bWj1XtWjhycqlw==|md1r3gtdn+9IJznanMVJRQ==|uduj27dsqedjLsTgFGADEWwMNthMXijOYo94Lj4jbqs="

        val SYNC_JSON = """
        {
          "profile": {"key": "$USER_KEY_CIPHER"},
          "folders": [{"id": "f1", "name": "$FOLDER_CIPHER"}],
          "ciphers": [
            {
              "id": "c1", "organizationId": null, "folderId": "f1", "type": 1,
              "name": "2.d8Zipz8OO5ubY4Ojn9LOQg==|t6DebFeW+bwVE+xlysS/4Q==|U1FcuPStbTOsaPTMVFeS1dIh4aTfyDeB4DBeS3GYH7E=",
              "notes": "2.KcHQKWUeQUK3EbQ282gpbg==|QoT0fx4yRYyioJnyclVKyQGZimYp8WEUMLIPN1rKTRTirCk0rRmuhVhO1xDTL/dt|bbxTQvde1lcNkARXzQUGLJajx6ObEBxR0N+KWtu/DrI=",
              "key": "$ITEM_KEY_CIPHER",
              "favorite": true, "deletedDate": null,
              "login": {
                "username": "2.faff7WH8E17Wr/EnxHAwSQ==|pcVJU3FUwlfZ6uP8KePdQQ==|Hxl/qqRNx+m6GQ0IpJrDWM3lV2uhdiDl48aeKjOZbzA=",
                "password": "2.zuK7ZZKPkKq9aq0OWEW8VQ==|HqaKIp9/w0EmtpNaj3aMoUfprati/7kn/O19t/64hBs=|7/n80Rr7E2T+GBXkSG045RSQ/LbUtkmu4Y5Nfob6y4s=",
                "totp": "2.TgsYOPkgUGaZjIB7c+L7mQ==|wL4PMTt7+qia7gx95VRqhsU3JZ7O1pMpQ11AUZBAIsLlRQpTYZAKYDKgcZ70kCrxrKXSC87dgAZE6QvP14Hy5KCoVjEJEJC5qZAlQQKy15+mtdUGBtJvuiLRbCtHZ/CL|oEB3/WNe+QnM7u6nUSSAwEpbPSMtle6917x/KuhePY0=",
                "uris": [{"uri": "2.cUKT85AREmEqzy5DXPiq6Q==|j0xvbxfjkRtEXPsWBkdmPgcK8CdL9JBImaEnA53zCGg=|0CADikTDMI/A6YETdUqBBZxQQqnq+exnG4YphUDfBpE=", "match": null}]
              },
              "card": null, "identity": null,
              "fields": [
                {"type": 0, "name": "2.Ftz3t6Kj9W5sycuele+PjQ==|EV8rsln/vBiMrElECcrVgw==|S+Ij4F77ZUUtryT64iyRNrE/F5vF6Dr8u0OJWZlqHlc=", "value": "2.J8qSjAyhQG07llMQWC3jlQ==|GRSpsfIsV1Olkhn+DXBzgA==|rtKQFiaYv7Xh5Jg3F1u0PEjVuxrzD5gcdReJTLIqbFs="},
                {"type": 1, "name": "2.8AZdmETQPCxKmyYsxuI76w==|3GdzHa7sJ8MfG4zChckZ1Q==|/fqxP5lBsptXdUZ9OQkVHiZXTKCorIa0zi2DJ4+IoRA=", "value": "2.iGRcbfJQcqZjhZivfDYfYg==|k8fdPswbtMN6iKz7yoH3eg==|PXofLmcmERQ9hh+DhqEogYEoh6LtPNeDPGMhUrPPZIQ="},
                {"type": 2, "name": "2.IvjlJkAXFQbUdl1tr1u3/g==|kjfVTRnHnRaucwYhdALlCA==|AB+rrOotHsqoYf/hCl31mqD6RdywA+taOwWcnmmYf9k=", "value": "2./8dtnwnFWVR7He6zuwXhZA==|zgcZBRoWc4pF7jUunb4AsQ==|kYoVCTBoTXlp/jWUoVdlbd/vNu+qNoWLWYoNp91AjPA="}
              ]
            },
            {
              "id": "c2", "organizationId": null, "folderId": null, "type": 2,
              "name": "2.4J3q51hbXfXoOeqYl+tSgA==|aQBVRTQBqFDLiO4X3ECCSg==|97j3yCbiBkNodxif48aVOqwyneoivJQcC/GvsmsQIkA=",
              "notes": "2.hmfYVMb0l+eLGNT+5OR8jA==|EpANgl9GEcnkZEE4NdpaFg6Cp+o5injXOCqybAo3ueRAzdUNA+nbyfLe1bHVQjnHzi0HUub5PJwTrVMIubIYdIYyOuLv2UY22dCulqgkK0fzfsBmXg3Xv7c+5RfWKnC/DsX/zKEhkBsaIstRbR86NQ==|omgHtismxzdoOUSMVLoAOdRGuJhx5Lf9sVRiSt1wH60=",
              "key": null, "favorite": false, "deletedDate": null,
              "login": null, "card": null, "identity": null, "fields": []
            },
            {
              "id": "c3", "organizationId": "org-1", "folderId": null, "type": 1,
              "name": "2.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA==|BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBAAAAAAAAAAAAAAAAAAAA|CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCBBBBBBBBBBBBBBBBBBBB",
              "notes": null, "key": null, "favorite": false, "deletedDate": null,
              "login": {"username": null, "password": null, "totp": null, "uris": null},
              "card": null, "identity": null, "fields": []
            },
            {
              "id": "c4", "organizationId": null, "folderId": null, "type": 1,
              "name": "2.AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA==|BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBAAAAAAAAAAAAAAAAAAAA|CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCBBBBBBBBBBBBBBBBBBBB",
              "notes": null, "key": null, "favorite": false, "deletedDate": "2026-01-01T00:00:00.000Z",
              "login": {"username": null, "password": null, "totp": null, "uris": null},
              "card": null, "identity": null, "fields": []
            },
            {
              "id": "c5", "organizationId": null, "folderId": null, "type": 1,
              "name": "1.pu4BpOvI03EH0E3Z5An91w==|A3RpqwkYl1O0zs/OP22GN3kHukUVty7xNsY22peHIqI=",
              "notes": null, "key": null, "favorite": false, "deletedDate": null,
              "login": {"username": "1.TAu9Wk8SAgJY3+IGARLagw==|AkFRxqJZb0RlOWFYiKjbSA==", "password": "2.0KvfGWGfFsR2p2faTFrdlA==|ISTokHNfzlKGxCZPVjrRyw==|NYBJ7C5dj4TBAutwDoNvpy1QFS4edSM98DSFhIPD8tQ=", "totp": null, "uris": null},
              "card": null, "identity": null, "fields": []
            }
          ]
        }
        """.trimIndent()
    }
}
