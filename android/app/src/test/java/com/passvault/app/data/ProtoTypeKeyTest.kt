package com.passvault.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 畸形 type 值（Object.prototype 属性名）与 "__proto__" 字段键的跨端一致性。
 * 共享样本 interop/kdbx-proto-type.kdbx 由扩展 kdbx.js 编码（扩展 kdbx-roundtrip step16 同读）：
 * 扩展曾因 PROTECTED_TYPE_FIELDS 是普通对象在 type="__proto__" 时 for...of 抛错
 * （导出失败、解码跳过条目），Android 用 Map 查找不受影响，两端不一致。
 */
class ProtoTypeKeyTest {
    private val password = "test-master-password-2026"

    private fun res(name: String): ByteArray =
        javaClass.classLoader!!.getResourceAsStream("interop/$name")?.use { it.readBytes() }
            ?: error("missing resource interop/$name")

    @Test
    fun protoTypeAndProtoFieldSurviveDecodeAndReencode() {
        val d = KdbxVault.decodeResult(res("kdbx-proto-type.kdbx"), password)
        assertTrue("skipped: " + d.skippedIds, d.skippedIds.isEmpty())
        assertEquals(2, d.vault.items.size)
        val proto = d.vault.items.first { it.id == "proto-type-1" }
        assertEquals("__proto__", proto.type)
        assertEquals("原型键类型", proto.title)
        assertEquals("proto-u", proto.fields["username"])
        assertEquals("proto-p", proto.fields["password"])
        assertEquals("proto-val", proto.fields["__proto__"])
        val ctor = d.vault.items.first { it.id == "proto-type-2" }
        assertEquals("constructor", ctor.type)
        assertEquals("ctor-u", ctor.fields["username"])
        // Android 再编码 → 再解码仍保留（与扩展互读）
        val out = KdbxVault.encode(d.vault, password)
        val back = KdbxVault.decodeResult(out, password)
        assertTrue(back.skippedIds.isEmpty())
        assertEquals(2, back.vault.items.size)
        val proto2 = back.vault.items.first { it.id == "proto-type-1" }
        assertEquals("__proto__", proto2.type)
        assertEquals("proto-val", proto2.fields["__proto__"])
    }
}
