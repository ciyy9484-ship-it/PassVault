package com.passvault.app.data

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class UpdateCheckerTest {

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

    private val releaseJson = """
        {
          "tag_name": "v1.10.1",
          "html_url": "https://github.com/ciyy9484-ship-it/PassVault/releases/tag/v1.10.1",
          "published_at": "2026-12-17T04:50:20Z",
          "body": "**安装包：** [PassVault-v1.10.1.apk](https://example.com/x.apk)\n\n- 修复一\n- 修复二",
          "assets": [
            {"name": "README.txt", "browser_download_url": "https://example.com/README.txt"},
            {"name": "PassVault-v1.10.1.apk", "browser_download_url": "https://github.com/ciyy9484-ship-it/PassVault/releases/download/v1.10.1/PassVault-v1.10.1.apk"}
          ]
        }
    """.trimIndent()

    // ---- 版本比较 ----

    @Test
    fun `numeric comparison treats 1_10 as newer than 1_9`() {
        assertTrue(UpdateChecker.isNewer("1.10.0", "1.9.9"))
        assertFalse(UpdateChecker.isNewer("1.9.9", "1.10.0"))
    }

    @Test
    fun `v prefix and trailing zero segments are equal`() {
        assertEquals(0, UpdateChecker.compareVersions("v1.10.1", "1.10.1"))
        assertEquals(0, UpdateChecker.compareVersions("1.10", "1.10.0"))
    }

    @Test
    fun `same version is not newer`() {
        assertFalse(UpdateChecker.isNewer("1.10.1", "1.10.1"))
        assertFalse(UpdateChecker.isNewer("v1.10.1", "1.10.1"))
    }

    @Test
    fun `stable release is newer than prerelease of same version`() {
        assertTrue(UpdateChecker.isNewer("1.10.1", "1.10.1-beta"))
        assertFalse(UpdateChecker.isNewer("1.10.1-beta", "1.10.1"))
    }

    @Test
    fun `normalizeVersion strips v and keeps numeric core`() {
        assertEquals("1.10.1", UpdateChecker.normalizeVersion("v1.10.1"))
        assertEquals("1.10.1", UpdateChecker.normalizeVersion("1.10.1"))
        assertEquals("2.0", UpdateChecker.normalizeVersion("release 2.0 beta"))
        assertEquals("", UpdateChecker.normalizeVersion("not-a-version"))
    }

    // ---- 解析 releases/latest 的 JSON ----

    @Test
    fun `parseRelease reads tag notes and apk asset`() {
        val info = UpdateChecker.parseRelease(releaseJson)
        assertEquals("1.10.1", info.version)
        assertEquals("v1.10.1", info.tagName)
        assertEquals("https://github.com/ciyy9484-ship-it/PassVault/releases/tag/v1.10.1", info.htmlUrl)
        assertEquals(
            "https://github.com/ciyy9484-ship-it/PassVault/releases/download/v1.10.1/PassVault-v1.10.1.apk",
            info.apkUrl,
        )
        assertTrue(info.notes.contains("修复一"))
        assertEquals("2026-12-17T04:50:20Z", info.publishedAt)
    }

    @Test
    fun `parseRelease returns null apkUrl when no apk asset`() {
        val info = UpdateChecker.parseRelease("""{"tag_name":"v2.0","html_url":"https://github.com/x","body":"","assets":[]}""")
        assertEquals("2.0", info.version)
        assertNull(info.apkUrl)
    }

    @Test
    fun `parseRelease rejects response without tag`() {
        try {
            UpdateChecker.parseRelease("""{"message":"Not Found"}""")
            fail("expected exception")
        } catch (e: Exception) {
            assertTrue(e.message!!.contains("版本号"))
        }
    }

    @Test
    fun `parseRelease only accepts https asset urls`() {
        val json = """{"tag_name":"v2.0","assets":[{"name":"PassVault-2.0.apk","browser_download_url":"http://evil.example/x.apk"}]}"""
        assertNull(UpdateChecker.parseRelease(json).apkUrl)
    }

    // ---- 网络请求 ----

    @Test
    fun `fetchLatest sends UA header and parses 200 response`() {
        server.enqueue(MockResponse().setResponseCode(200).setBody(releaseJson))
        val info = UpdateChecker.fetchLatest(server.url("/releases/latest").toString())
        assertEquals("1.10.1", info.version)
        val req = server.takeRequest()
        assertEquals("PassVault-Android", req.getHeader("User-Agent"))
        assertTrue(req.path!!.endsWith("/releases/latest"))
    }

    @Test
    fun `fetchLatest reports 404 as no released version`() {
        server.enqueue(MockResponse().setResponseCode(404).setBody("{}"))
        try {
            UpdateChecker.fetchLatest(server.url("/releases/latest").toString())
            fail("expected exception")
        } catch (e: Exception) {
            assertTrue(e.message!!.contains("正式版本"))
        }
    }

    @Test
    fun `fetchLatest reports 403 as rate limited`() {
        server.enqueue(MockResponse().setResponseCode(403).setBody("{}"))
        try {
            UpdateChecker.fetchLatest(server.url("/releases/latest").toString())
            fail("expected exception")
        } catch (e: Exception) {
            assertTrue(e.message!!.contains("403"))
        }
    }
}
