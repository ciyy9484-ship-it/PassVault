package com.passvault.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DavConfigTest {

    private fun resource(name: String): String =
        javaClass.classLoader!!.getResourceAsStream(name)
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("missing resource $name")

    @Test
    fun `shared dav vector matches extension WebDavClient config normalization`() {
        // 共享向量（扩展 test/webdav.mjs 同读）：url/user/dir 空白清洗与目录规范化两端一致
        val cases = Json.parseToJsonElement(resource("interop/dav-cases.json")) as JsonArray
        assertTrue("cases=" + cases.size, cases.size >= 10)
        for (c in cases) {
            val o = c as JsonObject
            val name = o["name"]!!.jsonPrimitive.content
            val cfg = normalizeDavConfig(
                DavConfig(
                    url = o["url"]!!.jsonPrimitive.content,
                    user = o["user"]!!.jsonPrimitive.content,
                    pass = "p",
                    dir = o["dir"]!!.jsonPrimitive.content,
                )
            )
            val expect = o["expect"] as JsonObject
            assertEquals(name + " url", expect["url"]!!.jsonPrimitive.content, cfg.url)
            assertEquals(name + " user", expect["user"]!!.jsonPrimitive.content, cfg.user)
            assertEquals(name + " dir", expect["dir"]!!.jsonPrimitive.content, cfg.dir)
        }
    }

    @Test
    fun `prefs dav fields use js whitespace rules`() {
        val f = Prefs.davFields("\uFEFF https://dav.example.com/ ", "\u00A0alice\u00A0", "\uFEFF")
        assertEquals("https://dav.example.com/", f.url)
        assertEquals("alice", f.user)
        assertEquals("passvault", f.dir)
        val sep = Prefs.davFields("https://dav.example.com", "\u001Calice", "\u001C")
        assertEquals("\u001Calice", sep.user)
        assertEquals("\u001C", sep.dir)
    }
}
