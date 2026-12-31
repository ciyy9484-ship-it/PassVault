package com.passvault.app.data

import com.passvault.app.App
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 重复 UUID 的 KDBX 跨端回归（B/G）：外部工具/手工构造的库可能让两个 entry 共用同一个 uuid。
 * 扩展 kdbx.js 与 Android KdbxVault 解码时都给后出现的条目分配确定性新 id「原 id#2」，
 * 不再互相覆盖（mergeVaults 也不丢条目），且重编码重开 id 不漂移。
 * 样本 dup-uuid.kdbx 由 kdbxweb 直接构造（「重复 A」与「重复 B」共用 uuid，另有「正常 C」）。
 */
class CrossEndDupUuidTest {

    private fun res(name: String): ByteArray =
        javaClass.classLoader!!.getResourceAsStream("interop/$name")?.use { it.readBytes() }
            ?: error("missing resource interop/$name")

    @Test
    fun `duplicate uuid entries get deterministic suffixed ids and survive merge and reencode`() {
        val decoded = KdbxVault.decodeResult(res("dup-uuid.kdbx"), "dup-pw-2026")
        assertTrue(decoded.skippedIds.isEmpty())
        assertEquals(3, decoded.vault.items.size)
        val ids = decoded.vault.items.map { it.id }
        assertEquals("3 条 id 互不相同", 3, ids.toSet().size)
        val dup = decoded.vault.items.filter { it.title.startsWith("重复") }
        assertEquals(2, dup.size)
        assertEquals("重复 A", dup[0].title)
        assertEquals("重复 B", dup[1].title)
        assertEquals("后出现的条目 id 为「原 id#2」（与扩展一致）", dup[0].id + "#2", dup[1].id)
        assertEquals("ua", dup[0].fields["username"])
        assertEquals("ub", dup[1].fields["username"])
        assertEquals("pa", dup[0].fields["password"])
        assertEquals("pb", dup[1].fields["password"])

        // 合并空库不再静默丢条目（此前 associateBy 同 id 覆盖丢「重复 A」）
        val merged = App.mergeVaults(Vault(), decoded.vault, App.baseHashes(Vault())).first
        assertEquals(3, merged.items.size)
        assertEquals(3, merged.items.map { it.id }.toSet().size)

        // 再编码重开：3 条、id 不漂移
        val reEnc = KdbxVault.encode(decoded.vault, "dup-pw-2026")
        val reopened = KdbxVault.decodeResult(reEnc, "dup-pw-2026")
        assertTrue(reopened.skippedIds.isEmpty())
        assertEquals(3, reopened.vault.items.size)
        assertEquals(ids.sorted(), reopened.vault.items.map { it.id }.sorted())
        assertEquals("重复 A", reopened.vault.items.first { it.id == dup[0].id }.title)
        assertEquals("重复 B", reopened.vault.items.first { it.id == dup[1].id }.title)
        // 两次解码结果一致（确定性）
        assertEquals(ids, KdbxVault.decodeResult(res("dup-uuid.kdbx"), "dup-pw-2026").vault.items.map { it.id })
        assertNotEquals(dup[0].id, dup[1].id)
    }
}
