package com.passvault.app.data

import com.passvault.app.App
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * H 规模：500 条批量导入/导出/解码/合并。样本由扩展 0.4.31 生成（bw500.json / csv500.csv / kdbx500.kdbx，
 * 含密码/笔记/emoji 标题/引号密码/自定义字段），验证 Android 500 条无丢失并打印耗时（性能基线）。
 */
class BulkImportTest {

    private fun res(name: String): ByteArray =
        javaClass.classLoader!!.getResourceAsStream("interop/$name")?.use { it.readBytes() }
            ?: error("missing resource interop/$name")

    @Test
    fun `bulk import 500 items json csv kdbx and merge`() {
        val t0 = System.currentTimeMillis()
        val j = Interop.importBitwardenJsonExt(String(res("bw500.json"), Charsets.UTF_8))
        val tJsonImp = System.currentTimeMillis() - t0
        assertEquals(500, j.items.size)
        assertEquals(0, j.skipped)

        val t1 = System.currentTimeMillis()
        val c = Interop.importCsv(String(res("csv500.csv"), Charsets.UTF_8))
        val tCsvImp = System.currentTimeMillis() - t1
        assertEquals(500, c.size)

        val t2 = System.currentTimeMillis()
        val d = KdbxVault.decodeResult(res("kdbx500.kdbx"), "bulk-pw-2026")
        val tKdbxDec = System.currentTimeMillis() - t2
        assertTrue("skipped: " + d.skippedIds, d.skippedIds.isEmpty())
        assertEquals(500, d.vault.items.size)

        // 抽样核对字段
        val it = c.first { it.title == "批量条目 1" }
        assertEquals("user1@example.com", it.fields["username"])
        assertEquals("pw-1-\"quoted\"", it.fields["password"])
        assertEquals("1001", it.entries.first { e -> e.key == "PIN" }.value)
        val note = d.vault.items.first { it.title == "批量条目 4" }
        assertEquals("note", note.type)
        assertTrue(note.fields["content"]!!.contains("# 笔记 4"))
        val k1 = d.vault.items.first { it.title == "批量条目 1" }
        assertEquals("user1@example.com", k1.fields["username"])
        assertEquals("pw-1-\"quoted\"", k1.fields["password"])
        assertEquals("1001", k1.entries.first { e -> e.key == "PIN" }.value)

        val t3 = System.currentTimeMillis()
        val jsonOut = Interop.exportBitwardenJson(d.vault)
        val csvOut = Interop.exportCsv(d.vault)
        val tExp = System.currentTimeMillis() - t3
        assertTrue(jsonOut.length > 100000 && csvOut.length > 50000)

        val t4 = System.currentTimeMillis()
        val reEnc = KdbxVault.encode(d.vault, "bulk-pw-2026")
        val tKdbxEnc = System.currentTimeMillis() - t4
        assertTrue(reEnc.size > 10000)

        val t5 = System.currentTimeMillis()
        val merged = App.mergeVaults(Vault(), d.vault, App.baseHashes(Vault())).first
        val tMerge = System.currentTimeMillis() - t5
        assertEquals(500, merged.items.size)

        println(
            "bulk500 jsonImp=${tJsonImp}ms csvImp=${tCsvImp}ms kdbxDec=${tKdbxDec}ms export=${tExp}ms " +
                "kdbxEnc=${tKdbxEnc}ms merge=${tMerge}ms kdbxBytes=${reEnc.size}",
        )
        assertTrue("json 导入 500 条耗时异常：${tJsonImp}ms", tJsonImp < 30000)
        assertTrue("csv 导入 500 条耗时异常：${tCsvImp}ms", tCsvImp < 30000)
        assertTrue("kdbx 解码 500 条耗时异常：${tKdbxDec}ms", tKdbxDec < 30000)
        assertTrue("kdbx 编码 500 条耗时异常：${tKdbxEnc}ms", tKdbxEnc < 30000)
        assertTrue("合并 500 条耗时异常：${tMerge}ms", tMerge < 30000)
    }
}
