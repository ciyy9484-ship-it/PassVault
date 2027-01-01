package com.passvault.app.ui

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FaviconTest {

    private fun resource(name: String): String =
        javaClass.classLoader!!.getResourceAsStream(name)
            ?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("missing resource $name")

    @Test
    fun `shared favicon vector matches extension favicon lib`() {
        // 共享向量（扩展 test/favicon.mjs 同读）：域名提取/规范化空白口径两端一致
        val root = Json.parseToJsonElement(resource("interop/favicon-cases.json")) as JsonObject
        val forCases = root["domainFor"] as JsonArray
        assertTrue("domainFor=" + forCases.size, forCases.size >= 20)
        for (c in forCases) {
            val o = c as JsonObject
            val name = o["name"]!!.jsonPrimitive.content
            val candidates = (o["candidates"] as JsonArray)
                .map { if (it is JsonNull) null else it.jsonPrimitive.content }
                .toTypedArray()
            val expectEl = o["expect"]!!
            val expect = if (expectEl is JsonNull) null else expectEl.jsonPrimitive.content
            assertEquals(name, expect, FaviconCache.domainFor(*candidates))
        }
        val normCases = root["normalizeDomain"] as JsonArray
        assertTrue("normalizeDomain=" + normCases.size, normCases.size >= 9)
        for (c in normCases) {
            val o = c as JsonObject
            val name = o["name"]!!.jsonPrimitive.content
            assertEquals(name, o["expect"]!!.jsonPrimitive.content, FaviconCache.normalizeDomain(o["input"]!!.jsonPrimitive.content))
        }
    }

    @Test
    fun `favicon domain rules tolerate js whitespace`() {
        assertEquals("example.com", FaviconCache.domainFor("\uFEFFhttps://www.example.com"))
        assertEquals("example.com", FaviconCache.domainFor("\u00A0example.com\u00A0"))
        assertEquals("example.com", FaviconCache.normalizeDomain("\uFEFFwww.example.com.\uFEFF"))
        assertEquals(null, FaviconCache.domainFor("\u001Cexample.com"))
    }
}
