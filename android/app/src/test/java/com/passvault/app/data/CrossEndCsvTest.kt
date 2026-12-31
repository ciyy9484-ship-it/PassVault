package com.passvault.app.data

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * CSV 边界跨端回归（G/A/B）：样本由浏览器扩展 0.4.29 interop.js exportCsv 生成（csv-edge.csv），
 * 期望由扩展 importCsv 解回（csv-expected.json）。覆盖：含逗号/引号/换行的标题与字段、
 * 公式前缀 = + - @ 的导出中和与导入还原、自定义字段 ~PVCSV1~ 编码（逗号/公式键/多行/保留标记）、
 * 空字段不残留、已删除条目不导出、note/custom 映射、emoji/RTL/零宽/组合字符、otpauth label 编码。
 */
class CrossEndCsvTest {

    private fun res(name: String): String =
        javaClass.classLoader!!.getResourceAsStream("interop/$name")?.use { it.readBytes().decodeToString() }
            ?: error("missing resource interop/$name")

    private fun normElement(items: List<VaultItem>): JsonElement = buildJsonArray {
        items.sortedBy { it.title }.forEach { i ->
            add(buildJsonObject {
                put("title", i.title)
                put("type", i.type)
                put("favorite", i.favorite)
                putJsonArray("tags") { i.tags.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } }
                putJsonObject("fields") {
                    i.fields.filterValues { it.isNotBlank() }.toSortedMap().forEach { (k, v) -> put(k, v) }
                }
                putJsonArray("entries") {
                    i.entries.forEach { e ->
                        add(buildJsonObject {
                            put("key", e.key)
                            put("value", e.value)
                            put("secret", e.secret)
                        })
                    }
                }
            })
        }
    }

    @Test
    fun `extension csv edge sample imports with fields intact`() {
        val csv = res("csv-edge.csv")
        val expected = kotlinx.serialization.json.Json.parseToJsonElement(res("csv-expected.json"))
        val imported = Interop.importCsv(csv)
        assertEquals("已删除条目不进 CSV：6 条", 6, imported.size)
        assertEquals(expected, normElement(imported))
    }

    @Test
    fun `android csv re-export matches extension bytes and round trips`() {
        val csv = res("csv-edge.csv")
        val imported = Interop.importCsv(csv)
        val reExported = Interop.exportCsv(Vault(items = imported.toMutableList()))
        java.io.File("build/tmp").mkdirs()
        java.io.File("build/tmp/android-csv-roundtrip.csv").writeText(reExported, Charsets.UTF_8)
        assertEquals("Android 再导出 CSV 应与扩展导出逐字节一致", csv, reExported)
        val again = Interop.importCsv(reExported)
        assertEquals("CSV 再导出再导入应幂等", normElement(imported), normElement(again))
    }

    @Test
    fun `blank csv fields are dropped like extension`() {
        val csv = listOf(
            "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp",
            ",0,login,blank-user, ,,,https://example.com/login,   ,secret123,",
            ",0,login,blank-password,,, ,https://example.com/2,,   ,",
        ).joinToString("\n") + "\n"
        val items = Interop.importCsv(csv)
        assertEquals("空白字段应被删除（与扩展一致）", 2, items.size)
        assertEquals(mapOf("url" to "https://example.com/login", "password" to "secret123"), items[0].fields)
        assertEquals(mapOf("url" to "https://example.com/2"), items[1].fields)
    }

    @Test
    fun `bare quote in unquoted csv field stays literal and does not swallow rows`() {
        // 未加引号字段中间的裸引号按字面保留（RFC 4180），不能开启引用模式把后续行吞进同一字段
        val csv = listOf(
            "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp",
            ",x,login,a\"b,,,0,,u,p,",
            ",y,login,second,,,0,,u2,p2,",
        ).joinToString("\n") + "\n"
        val items = Interop.importCsv(csv)
        assertEquals("裸引号字段不能吞掉后续行", 2, items.size)
        assertEquals("a\"b", items[0].title)
        assertEquals("second", items[1].title)
        assertEquals("u2", items[1].fields["username"])
    }

    @Test
    fun `bare carriage return in exported csv field is normalized and round trips`() {
        // parseCsv 把所有 \r 归一为 \n；导出时也归一，裸 \r 不再把一条记录拆成两条
        val item = VaultItem(id = "cr", title = "a\rb", fields = mutableMapOf("username" to "u", "password" to "p"))
        val csv = Interop.exportCsv(Vault(items = mutableListOf(item)))
        assertFalse("导出 CSV 不含裸 \\r", csv.contains('\r'))
        val back = Interop.importCsv(csv)
        assertEquals("裸 \\r 归一为 \\n 后往返仍是 1 条", 1, back.size)
        assertEquals("a\nb", back.single().title)
        assertEquals("u", back.single().fields["username"])
    }
}
