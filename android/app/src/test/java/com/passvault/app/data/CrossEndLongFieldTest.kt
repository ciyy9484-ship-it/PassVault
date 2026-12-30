package com.passvault.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest

/**
 * 超长字符串跨端回归（G/B）：扩展 kdbx.js 生成的样本 long-cases.kdbx（1MB 标题、1MB 多行 emoji 备注、
 * 512KB 自定义字段值 + 2000 字符 URL），期望摘要见 long-expected.json。验证 Android 解码后各字段长度与
 * sha256 与扩展一致、再编码重开一致，并写出 build/tmp/android-long-roundtrip.kdbx 供扩展解码对比。
 */
class CrossEndLongFieldTest {

    private fun res(name: String): ByteArray =
        javaClass.classLoader!!.getResourceAsStream("interop/$name")?.use { it.readBytes() }
            ?: error("missing resource interop/$name")

    private fun sha(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    @Test
    fun `1MB title notes and custom field survive extension kdbx roundtrip`() {
        val exp = Json.parseToJsonElement(String(res("long-expected.json"), Charsets.UTF_8)).jsonObject
        val pw = exp.getValue("password").jsonPrimitive.content
        val expItems = exp.getValue("items").jsonArray

        val t0 = System.currentTimeMillis()
        val decoded = KdbxVault.decodeResult(res("long-cases.kdbx"), pw)
        val decMs = System.currentTimeMillis() - t0
        assertTrue("skipped: " + decoded.skippedIds, decoded.skippedIds.isEmpty())
        val byId = decoded.vault.items.associateBy { it.id }
        assertEquals(expItems.size, byId.size)
        for (el in expItems) {
            val e = el.jsonObject
            val id = e.getValue("id").jsonPrimitive.content
            val got = byId[id] ?: error("missing item $id")
            val title = e.getValue("title").jsonObject
            assertEquals("title len $id", title.getValue("len").jsonPrimitive.int, got.title.length)
            assertEquals("title sha $id", title.getValue("sha256").jsonPrimitive.content, sha(got.title))
            assertEquals("favorite $id", e.getValue("favorite").jsonPrimitive.boolean, got.favorite)
            assertEquals("tags $id", e.getValue("tags").jsonArray.map { it.jsonPrimitive.content }, got.tags)
            for ((k, fEl) in e.getValue("fields").jsonObject) {
                val f = fEl.jsonObject
                val v = got.fields[k] ?: error("missing field $id.$k")
                if (v.length != f.getValue("len").jsonPrimitive.int) {
                    println(
                        "DBG field $id.$k len=${v.length} head=" + v.take(24).replace("\n", "\\n") +
                            " tail=" + v.takeLast(24).replace("\n", "\\n").replace("\r", "\\r"),
                    )
                }
                assertEquals("field len $id.$k", f.getValue("len").jsonPrimitive.int, v.length)
                assertEquals("field sha $id.$k", f.getValue("sha256").jsonPrimitive.content, sha(v))
            }
            for (en in e.getValue("entries").jsonArray) {
                val ej = en.jsonObject
                val key = ej.getValue("key").jsonPrimitive.content
                val ge = got.entries.firstOrNull { it.key == key } ?: error("missing entry $id.$key")
                assertEquals("entry len $id.$key", ej.getValue("len").jsonPrimitive.int, ge.value.length)
                assertEquals("entry sha $id.$key", ej.getValue("sha256").jsonPrimitive.content, sha(ge.value))
                assertEquals("entry secret $id.$key", ej.getValue("secret").jsonPrimitive.boolean, ge.secret)
            }
        }
        println("long-field decode ms=$decMs items=${byId.size}")
        assertTrue("解码 1MB 样本不应异常耗时：${decMs}ms", decMs < 30000)

        val t1 = System.currentTimeMillis()
        val reEnc = KdbxVault.encode(decoded.vault, pw)
        val encMs = System.currentTimeMillis() - t1
        val out = java.io.File("build/tmp/android-long-roundtrip.kdbx")
        out.parentFile?.mkdirs()
        out.writeBytes(reEnc)
        println("long-field encode ms=$encMs bytes=${reEnc.size}")
        assertTrue("再编码 1MB 样本不应异常耗时：${encMs}ms", encMs < 30000)

        val reopened = KdbxVault.decodeResult(reEnc, pw)
        assertTrue(reopened.skippedIds.isEmpty())
        val again = reopened.vault.items.associateBy { it.id }
        for (el in expItems) {
            val e = el.jsonObject
            val id = e.getValue("id").jsonPrimitive.content
            val got = again[id] ?: error("missing reopened item $id")
            assertEquals(
                "reopen title sha $id",
                e.getValue("title").jsonObject.getValue("sha256").jsonPrimitive.content,
                sha(got.title),
            )
            for ((k, fEl) in e.getValue("fields").jsonObject) {
                val f = fEl.jsonObject
                assertEquals("reopen field sha $id.$k", f.getValue("sha256").jsonPrimitive.content, sha(got.fields.getValue(k)))
            }
        }
    }
}
