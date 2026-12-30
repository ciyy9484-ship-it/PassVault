package com.passvault.app.data

import com.passvault.app.crypto.VaultCrypto
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 跨端互操作回归（G 维度）：样本由浏览器扩展 0.4.22 的 interop.js / kdbx.js 实际导出，
 * 放在 src/test/resources/interop/ 下，验证 Android 端能无损读回扩展导出的
 * Bitwarden JSON / CSV / KDBX，并且 Android 再导出后自己还能读回（保存-重开-再保存幂等）。
 */
class CrossEndInteropTest {

    private val password = "master-pw-2026"

    private fun res(name: String): ByteArray =
        javaClass.classLoader!!.getResourceAsStream("interop/$name")?.use { it.readBytes() }
            ?: error("missing resource interop/$name")

    @Test
    fun `extension bitwarden json imports all active items with fields intact`() {
        val result = Interop.importBitwardenJsonExt(String(res("ext-export.json"), Charsets.UTF_8))
        assertEquals(0, result.skipped)
        assertEquals(7, result.items.size) // 已删除条目不进 Bitwarden 导出
        val byTitle = result.items.associateBy { it.title }

        val gh = byTitle.getValue("GitHub 🎉")
        assertEquals("11111111-2222-4333-8444-555555555555", gh.id)
        assertEquals("password", gh.type)
        assertTrue(gh.favorite)
        assertEquals(listOf("工作"), gh.tags)
        assertEquals("alice@example.com", gh.fields["username"])
        assertEquals("p@ss\"w:o rd\nline2", gh.fields["password"])
        assertEquals("https://github.com/login?x=1&y=2", gh.fields["url"])
        assertEquals("JBSWY3DPEHPK3PXP", gh.fields["totpSecret"])
        assertEquals("备注 第一行\n第二行, \"引号\"", gh.fields["notes"])
        assertEquals(1735560000000L, gh.createdAt)
        assertEquals(1735560001000L, gh.updatedAt)
        assertEquals(
            listOf(Triple("PIN", "1234", true), Triple("recovery", "abc-123", false), Triple("带冒号的字段: key", "v:1\nline2", false)),
            gh.entries.map { Triple(it.key, it.value, it.secret) },
        )

        val note = byTitle.getValue("我的笔记 📝")
        assertEquals("note", note.type)
        assertEquals("# 标题\n正文\n- [ ] todo", note.fields["content"])
        assertEquals("1", note.fields["isMarkdown"])
        assertEquals(listOf("work"), note.tags)
        assertEquals(listOf("来源" to "手动"), note.entries.map { it.key to it.value })

        // 银行卡在 Bitwarden 格式里是 login + 自定义字段：业务字段进 entries，且不留空字段
        val card = byTitle.getValue("招行卡")
        assertFalse(card.fields.containsKey("username"))
        assertFalse(card.fields.containsKey("password"))
        assertFalse(card.fields.containsKey("url"))
        assertEquals("卡备注", card.fields["notes"])
        val cardEntries = card.entries.associate { it.key to it }
        assertEquals("6225888800001234", cardEntries.getValue("cardNumber").value)
        assertTrue(cardEntries.getValue("cardNumber").secret)
        assertTrue(cardEntries.getValue("cvv").secret)
        assertTrue(cardEntries.getValue("pin").secret)
    }

    @Test
    fun `extension csv imports all active items including encoded custom fields`() {
        val items = Interop.importCsv(String(res("ext-export.csv"), Charsets.UTF_8))
        assertEquals(7, items.size)
        val byTitle = items.associateBy { it.title }

        val gh = byTitle.getValue("GitHub 🎉")
        assertTrue(gh.favorite)
        assertEquals(listOf("工作"), gh.tags)
        assertEquals("alice@example.com", gh.fields["username"])
        assertEquals("p@ss\"w:o rd\nline2", gh.fields["password"])
        assertEquals("JBSWY3DPEHPK3PXP", gh.fields["totpSecret"])
        val ghEntries = gh.entries.associate { it.key to it.value }
        assertEquals("1234", ghEntries["PIN"])
        assertEquals("v:1\nline2", ghEntries["带冒号的字段: key"])

        val note = byTitle.getValue("我的笔记 📝")
        assertEquals("note", note.type)
        assertEquals("# 标题\n正文\n- [ ] todo", note.fields["content"])
        assertEquals(listOf("来源" to "手动"), note.entries.map { it.key to it.value })

        val card = byTitle.getValue("招行卡")
        assertFalse(card.fields.containsKey("url"))
        assertFalse(card.fields.containsKey("username"))
        assertFalse(card.fields.containsKey("password"))
        assertEquals("6225888800001234", card.entries.first { it.key == "cardNumber" }.value)
    }

    @Test
    fun `extension kdbx decodes with metadata protected fields and trash intact`() {
        val decoded = KdbxVault.decodeResult(res("ext.kdbx"), password)
        assertTrue(decoded.skippedIds.isEmpty())
        assertEquals(8, decoded.vault.items.size)
        val byTitle = decoded.vault.items.associateBy { it.title }

        val gh = byTitle.getValue("GitHub 🎉")
        assertEquals(listOf("工作", "dev"), gh.tags)
        assertTrue(gh.favorite)
        assertEquals("JBSWY3DPEHPK3PXP", gh.fields["totpSecret"])
        assertEquals(listOf(Triple("PIN", "1234", true), Triple("recovery", "abc-123", false), Triple("带冒号的字段: key", "v:1\nline2", false)),
            gh.entries.map { Triple(it.key, it.value, it.secret) })

        val card = byTitle.getValue("招行卡")
        assertEquals("card", card.type)
        assertEquals("6225888800001234", card.fields["cardNumber"])
        assertEquals("123", card.fields["cvv"])
        assertEquals("654321", card.fields["pin"])
        assertEquals("张三", card.fields["holder"])
        assertEquals("12/29", card.fields["expiry"])
        assertEquals(listOf("bank" to "CMB"), card.entries.map { it.key to it.value })

        val bank = byTitle.getValue("银行账户")
        assertEquals("bank", bank.type)
        assertEquals("1234567890", bank.fields["accountNumber"])
        assertEquals("ICBC", bank.fields["bankName"])
        assertEquals("开户行", bank.fields["notes"])

        val identity = byTitle.getValue("身份证")
        assertEquals("identity", identity.type)
        assertEquals("110101199001011234", identity.fields["documentNumber"])
        assertFalse(identity.fields.containsKey("notes")) // 扩展导出的空 notes 不产生空字段

        val note = byTitle.getValue("我的笔记 📝")
        assertEquals("note", note.type)
        assertEquals("# 标题\n正文\n- [ ] todo", note.fields["content"])
        assertEquals(listOf("work"), note.tags)

        val deleted = byTitle.getValue("已删除站点")
        assertTrue(deleted.deleted)
        assertEquals(listOf("old"), deleted.tags)
    }

    @Test
    fun `android re-export of extension kdbx survives json csv and kdbx round trips`() {
        val decoded = KdbxVault.decodeResult(res("ext.kdbx"), password).vault
        val active = decoded.items.filter { !it.deleted }
        assertEquals(7, active.size)

        val jsonBack = Interop.importBitwardenJson(Interop.exportBitwardenJson(decoded))
        assertEquals(7, jsonBack.size)
        val jsonGh = jsonBack.first { it.title == "GitHub 🎉" }
        assertEquals("JBSWY3DPEHPK3PXP", jsonGh.fields["totpSecret"])
        assertEquals("p@ss\"w:o rd\nline2", jsonGh.fields["password"])
        assertEquals(listOf("工作"), jsonGh.tags)
        assertEquals(1735560001000L, jsonGh.updatedAt)

        val csvBack = Interop.importCsv(Interop.exportCsv(decoded))
        assertEquals(7, csvBack.size)
        val csvGh = csvBack.first { it.title == "GitHub 🎉" }
        assertEquals("JBSWY3DPEHPK3PXP", csvGh.fields["totpSecret"])
        assertEquals("1234", csvGh.entries.first { it.key == "PIN" }.value)
        val csvCard = csvBack.first { it.title == "招行卡" }
        assertEquals("6225888800001234", csvCard.entries.first { it.key == "cardNumber" }.value)

        // 保存-重开-再保存：解码结果重新编码后再解码，字段/entries/标签/删除标记不漂移
        val reEncoded = KdbxVault.encode(decoded, password)
        val reopened = KdbxVault.decode(reEncoded, password)
        assertEquals(8, reopened.items.size)
        val before = decoded.items.associateBy { it.id }
        for (item in reopened.items) {
            val orig = before.getValue(item.id)
            assertEquals(orig.type, item.type)
            assertEquals(orig.title, item.title)
            assertEquals(orig.favorite, item.favorite)
            assertEquals(orig.deleted, item.deleted)
            assertEquals(orig.tags, item.tags)
            assertEquals(orig.createdAt, item.createdAt)
            assertEquals(orig.updatedAt, item.updatedAt)
            for (key in listOf("username", "password", "url", "notes", "content", "totpSecret", "cardNumber", "cvv", "pin", "holder", "expiry", "bankName", "accountNumber", "fullName", "documentNumber", "host", "port")) {
                assertEquals("${item.title}:$key", orig.fields[key], item.fields[key])
            }
            assertEquals(orig.entries.map { Triple(it.key, it.value, it.secret) }, item.entries.map { Triple(it.key, it.value, it.secret) })
        }
        assertNotNull(reopened.items.firstOrNull { it.title == "招行卡" && it.fields["cardNumber"] == "6225888800001234" })
        assertNull(reopened.items.first { it.title == "身份证" }.fields["notes"])
    }

    @Test
    fun `extension kdbx 3_1 legacy sample decodes with fields and metadata intact`() {
        val decoded = KdbxVault.decodeResult(res("kdbx31.kdbx"), "kdbx-compat-pw-2026")
        assertTrue(decoded.skippedIds.isEmpty())
        assertEquals(1, decoded.vault.items.size)
        val item = decoded.vault.items.first()
        assertEquals("legacy-item-0001", item.id)
        assertEquals("password", item.type)
        assertEquals("旧库登录条目", item.title)
        assertTrue(item.favorite)
        assertEquals(listOf("旧库"), item.tags)
        assertEquals(1704067200000L, item.createdAt)
        assertEquals(1704153600000L, item.updatedAt)
        assertEquals("legacy@example.com", item.fields["username"])
        assertEquals("legacy-pass-123", item.fields["password"])
        assertEquals("https://legacy.example.com", item.fields["url"])
        assertEquals("KDBX v3 旧库备注", item.fields["notes"])
        assertEquals("JBSWY3DPEHPK3PXP", item.fields["totpSecret"])
        assertEquals(listOf(Triple("PIN", "4321", true)), item.entries.map { Triple(it.key, it.value, it.secret) })
    }

    @Test
    fun `extension kdbx 4_0 sample decodes with fields and metadata intact`() {
        val decoded = KdbxVault.decodeResult(res("kdbx40.kdbx"), "kdbx-compat-pw-2026")
        assertTrue(decoded.skippedIds.isEmpty())
        assertEquals(1, decoded.vault.items.size)
        val item = decoded.vault.items.first()
        assertEquals("legacy-item-0001", item.id)
        assertEquals("password", item.type)
        assertEquals("旧库登录条目", item.title)
        assertTrue(item.favorite)
        assertEquals(listOf("旧库"), item.tags)
        assertEquals(1704067200000L, item.createdAt)
        assertEquals(1704153600000L, item.updatedAt)
        assertEquals("legacy@example.com", item.fields["username"])
        assertEquals("legacy-pass-123", item.fields["password"])
        assertEquals("https://legacy.example.com", item.fields["url"])
        assertEquals("KDBX v4 旧库备注", item.fields["notes"])
        assertEquals("JBSWY3DPEHPK3PXP", item.fields["totpSecret"])
        assertEquals(listOf(Triple("PIN", "4321", true)), item.entries.map { Triple(it.key, it.value, it.secret) })
    }

    @Test
    fun `external keePass kdbx 3_1 sample decodes with cross-end consistent ids`() {
        val decoded = KdbxVault.decodeResult(res("kdbx31-external.kdbx"), "kdbx-compat-pw-2026")
        assertTrue(decoded.skippedIds.isEmpty())
        assertEquals(2, decoded.vault.items.size)
        val byTitle = decoded.vault.items.associateBy { it.title }
        val login = byTitle.getValue("外部登录")
        assertEquals("9491492f-c53f-b97e-a281-b1216cea36ec", login.id)
        assertEquals("password", login.type)
        assertEquals("ext@example.com", login.fields["username"])
        assertEquals("ext-pass-456", login.fields["password"])
        assertEquals("https://ext.example.com", login.fields["url"])
        assertEquals("外部备注", login.fields["notes"])
        assertEquals(1704067200000L, login.createdAt)
        assertEquals(1704153600000L, login.updatedAt)
        val note = byTitle.getValue("外部笔记")
        assertEquals("c83a8455-85dc-7327-d54d-aa9471cb599f", note.id)
        assertEquals("note", note.type)
        assertEquals("只有备注没有密码", note.fields["content"])
        assertEquals("1", note.fields["isMarkdown"])
    }

    @Test
    fun `extension pvault backup decrypts and round trips with android vault crypto`() {
        val bytes = res("ext-export.pvault")
        val vault = vaultJson.decodeFromString<Vault>(VaultCrypto.decrypt("master-pw-2026", bytes))
        assertEquals(2, vault.items.size)
        val login = vault.items.first { it.id == "11111111-2222-4333-8444-555555555555" }
        assertEquals("password", login.type)
        assertEquals("跨端 .pvault 登录", login.title)
        assertTrue(login.favorite)
        assertEquals(listOf("工作"), login.tags)
        assertEquals("alice@example.com", login.fields["username"])
        assertEquals("""p@ss"w:o rd
line2""", login.fields["password"])
        assertEquals("https://github.com/login?x=1&y=2", login.fields["url"])
        assertEquals("备注 第一行\n第二行, \"引号\"", login.fields["notes"])
        assertEquals("JBSWY3DPEHPK3PXP", login.fields["totpSecret"])
        assertEquals(listOf(Triple("PIN", "1234", true)), login.entries.map { Triple(it.key, it.value, it.secret) })
        assertEquals(1735560000000L, login.createdAt)
        assertEquals(1735560001000L, login.updatedAt)
        val note = vault.items.first { it.id == "22222222-3333-4444-8555-666666666666" }
        assertEquals("note", note.type)
        assertEquals("""# 标题
正文
- [ ] todo""", note.fields["content"])
        assertEquals("1", note.fields["isMarkdown"])
        assertEquals(listOf("work"), note.tags)

        // Android 再导出 .pvault：扩展 pvlt.js 用同一主密码可解回同一份数据（脚本读 build/tmp 文件验证）
        val reEnc = VaultCrypto.encrypt("master-pw-2026", vaultJson.encodeToString(Vault.serializer(), vault))
        val back = vaultJson.decodeFromString<Vault>(VaultCrypto.decrypt("master-pw-2026", reEnc))
        assertEquals(vault.items.map { it.id to it.title }, back.items.map { it.id to it.title })
        assertEquals("""p@ss"w:o rd
line2""", back.items.first { it.id == login.id }.fields["password"])
        val out = java.io.File("build/tmp/android-pvault-roundtrip.pvault")
        out.parentFile?.mkdirs()
        out.writeBytes(reEnc)
        assertTrue(out.length() > 37)
    }

    @Test
    fun `unicode emoji zero-width rtl combining survives extension kdbx roundtrip`() {
        // 扩展 kdbx.js 生成的样本：emoji（ZWJ 组合/旗帜/肤色）、零宽（ZWSP/ZWNJ/ZWJ/BOM）、
        // RTL（RLO/阿拉伯/希伯来）、组合字符（e+U+0301）；Android 解码逐字符一致，再编码重开仍一致，
        // 并把 Android 重新编码的 KDBX 写到 build/tmp 供扩展脚本 decode 对比（跨端往返不漂移）。
        val raw = String(res("unicode-expected.json"), Charsets.UTF_8)
        val items = vaultJson.decodeFromString<List<VaultItem>>(Json.parseToJsonElement(raw).jsonObject.getValue("items").toString())
        val decoded = KdbxVault.decodeResult(res("unicode-cases.kdbx"), "unicode-pw-2026")
        assertTrue(decoded.skippedIds.isEmpty())
        val byId = decoded.vault.items.associateBy { it.id }
        assertEquals(items.size, byId.size)
        for (exp in items) {
            val got = byId.getValue(exp.id)
            assertEquals("title " + exp.id, exp.title, got.title)
            assertEquals("tags " + exp.id, exp.tags, got.tags)
            for ((k, v) in exp.fields) assertEquals("field " + exp.id + "." + k, v, got.fields[k])
            assertEquals(
                "entries " + exp.id,
                exp.entries.map { Triple(it.key, it.value, it.secret) },
                got.entries.map { Triple(it.key, it.value, it.secret) },
            )
        }
        val reEnc = KdbxVault.encode(decoded.vault, "unicode-pw-2026")
        val out = java.io.File("build/tmp/android-unicode-roundtrip.kdbx")
        out.parentFile?.mkdirs()
        out.writeBytes(reEnc)
        assertTrue(out.length() > 500)
        val reopened = KdbxVault.decodeResult(reEnc, "unicode-pw-2026")
        assertTrue(reopened.skippedIds.isEmpty())
        val again = reopened.vault.items.associateBy { it.id }
        for (exp in items) {
            val got = again.getValue(exp.id)
            assertEquals("reopen title " + exp.id, exp.title, got.title)
            assertEquals("reopen tags " + exp.id, exp.tags, got.tags)
            for ((k, v) in exp.fields) assertEquals("reopen field " + exp.id + "." + k, v, got.fields[k])
            assertEquals(
                "reopen entries " + exp.id,
                exp.entries.map { Triple(it.key, it.value, it.secret) },
                got.entries.map { Triple(it.key, it.value, it.secret) },
            )
        }
    }
}
