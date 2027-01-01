package com.passvault.app.data

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InteropFolderTest {

    private fun vault() = Vault(items = mutableListOf(
        VaultItem(
            id = "1", title = "示例", tags = listOf("工作"),
            fields = mutableMapOf("username" to "u", "password" to "p"),
        )
    ))

    @Test
    fun `json export carries folder and import restores tag`() {
        val json = Interop.exportBitwardenJson(vault())
        assertTrue(json.contains("\"folderId\":\"工作\""))
        val back = Interop.importBitwardenJson(json)
        assertEquals(listOf("工作"), back.first().tags)
    }

    @Test
    fun `secure-note custom fields survive Bitwarden JSON round trip`() {
        val note = VaultItem(id = "2", type = "note", title = "Secure note")
        note.fields["content"] = "note body"
        note.entries += FieldEntry("reference", "https://example.com", secret = false)
        note.entries += FieldEntry("recovery code", "sensitive-code", secret = true)

        val json = Interop.exportBitwardenJson(Vault(items = mutableListOf(note)))
        val exported = Interop.importBitwardenJson(json).single()

        assertEquals("note", exported.type)
        assertEquals("note body", exported.fields["content"])
        assertEquals(note.entries, exported.entries)
    }

    @Test
    fun `csv export carries folder and import restores tag`() {
        val csv = Interop.exportCsv(vault())
        assertTrue(csv.lineSequence().drop(1).first().startsWith("工作,"))
        val back = Interop.importCsv(csv)
        assertEquals(listOf("工作"), back.first().tags)
    }

    @Test
    fun `imported timestamps come from the file, so an old backup cannot overwrite newer local data`() {
        // 官方 Bitwarden JSON 带 creationDate/revisionDate。导入必须沿用它；
        // 若像以前那样刷成「现在」，再导入旧备份会把较新的本地修改静默盖掉。
        val json = """
            {"encrypted":false,"folders":[],"items":[
              {"id":"x","type":1,"name":"站点","favorite":false,
               "login":{"username":"u","password":"old-pw"},
               "creationDate":"2024-01-01T00:00:00Z",
               "revisionDate":"2024-01-02T00:00:00Z"}
            ]}
        """.trimIndent()
        val imported = Interop.importBitwardenJson(json).single()
        assertEquals(1704153600000L, imported.updatedAt) // 2024-01-02T00:00:00Z
        assertEquals(1704067200000L, imported.createdAt) // 2024-01-01T00:00:00Z

        // 本地同 id 且更新（2024-01-11）→ 导入旧文件不能覆盖
        val localItem = VaultItem(
            id = "x", title = "站点", updatedAt = 1704931200000,
            fields = mutableMapOf("username" to "u", "password" to "new-pw"),
        )
        val merged = com.passvault.app.App.mergeVaults(
            Vault(items = mutableListOf(localItem)),
            Vault(items = mutableListOf(imported)),
        ).first
        assertEquals("new-pw", merged.items.single().fields["password"])
    }

    @Test
    fun `bitwarden export carries timestamps for round trip`() {
        val item = VaultItem(
            id = "x", title = "站点", createdAt = 1704067200000, updatedAt = 1704153600000,
            fields = mutableMapOf("username" to "u", "password" to "p"),
        )
        val json = Interop.exportBitwardenJson(Vault(items = mutableListOf(item)))
        // 整秒时间戳导出固定 3 位毫秒（对齐扩展 toISOString；原断言写死 Instant.toString 的省略格式）
        assertTrue(json.contains("2024-01-01T00:00:00.000Z"))
        assertTrue(json.contains("2024-01-02T00:00:00.000Z"))
        val back = Interop.importBitwardenJson(json).single()
        assertEquals(1704153600000L, back.updatedAt)
    }

    @Test
    fun `csv import has no timestamps and only fills missing entries`() {
        // CSV 没有时间来源：置 0，重复导入不会把导入时刻当成最新修改
        val csv = Interop.exportCsv(vault())
        val back = Interop.importCsv(csv)
        assertTrue(back.isNotEmpty())
        assertTrue(back.all { it.updatedAt == 0L && it.createdAt == 0L })
    }

    @Test
    fun `iso timestamps require an explicit offset like the extension`() {
        // 与扩展端 parseIsoMillis 对齐：只认带显式时区的 ISO 8601 日期时间。
        // 无时区 / 仅日期 / 非 ISO 写法两端都按 0（没有时间戳）处理，避免跨端时间戳不一致和本机时区漂移。
        fun created(raw: String): Long {
            val json = """{"encrypted":false,"items":[{"id":"t","type":1,"name":"n","login":{"username":"u"},"creationDate":"$raw","revisionDate":"$raw"}]}"""
            return Interop.importBitwardenJson(json).single().createdAt
        }
        assertEquals(1704067200000L, created("2024-01-01T00:00:00.000Z"))
        assertEquals(1704038400000L, created("2024-01-01T00:00:00+08:00"))
        assertEquals(0L, created("2024-01-01T00:00:00+0800"))
        assertEquals(1704038400000L, created("2024-01-01T00:00:00+08"))
        assertEquals(1704067200000L, created("2024-01-01T00:00Z"))
        assertEquals(1704067200123L, created("2024-01-01T00:00:00.123456789Z"))
        assertEquals(1704002400000L, created("2024-01-01T00:00:00+18:00"))
        assertEquals(1704002400000L, created("2024-01-01T00:00:00+18"))
        assertEquals(1704132000000L, created("2024-01-01T00:00:00-18:00"))
        assertEquals(1704067200000L, created("2024-01-01t00:00:00z"))
        assertEquals(1704153600000L, created("2024-01-01T24:00:00Z"))
        assertEquals(1704153600000L, created("2024-01-01T24:00:00.000Z"))
        assertEquals(1704124800000L, created("2024-01-01T24:00:00+08:00"))
        assertEquals(0L, created("2024-01-01T24:00Z"))
        assertEquals(0L, created("2024-01-01T24:00+08:00"))
        assertEquals(0L, created("2024-01-01T24:00:00.123Z"))
        assertEquals(0L, created("1970-01-01T00:00:00Z"))
        assertEquals(-86400000L, created("1969-12-31T00:00:00Z"))
        assertEquals(0L, created("2024-01-01T00:00:00"))
        assertEquals(0L, created("2024-01-01"))
        assertEquals(0L, created("2024/01/01"))
        assertEquals(0L, created("2024-02-30T00:00:00Z"))
        assertEquals(0L, created("2024-01-01T24:30:00Z"))
        assertEquals(0L, created("2024-01-01T00:00:00+19:00"))
        assertEquals(0L, created("2024-01-01T00:00:00+18:30"))
    }

    @Test
    fun `bitwarden json card and identity are imported as custom entries`() {
        val json = """
            {"encrypted":false,"items":[
              {"id":"card","type":3,"name":"银行卡","card":{"cardholderName":"张三","brand":"Visa","number":"4111","expMonth":"01","expYear":"2030","code":"123"}},
              {"id":"idn","type":4,"name":"身份","identity":{"firstName":"San","lastName":"Zhang","email":"a@b.c","ssn":"111222"}}
            ]}
        """.trimIndent()
        val items = Interop.importBitwardenJson(json)
        val card = items.first { it.title == "银行卡" }
        assertEquals("custom", card.type)
        assertTrue(card.entries.any { it.key == "卡号" && it.value == "4111" && it.secret })
        assertTrue(card.entries.any { it.key == "安全码" && it.secret })
        val idn = items.first { it.title == "身份" }
        assertEquals("custom", idn.type)
        assertTrue(idn.entries.any { it.key == "姓名" && it.value == "San Zhang" })
        assertTrue(idn.entries.any { it.key == "证件号" && it.value == "111222" && it.secret })
    }

    @Test
    fun `encrypted bitwarden export is rejected instead of imported as garbage`() {
        try {
            Interop.importBitwardenJsonExt("""{"encrypted":true,"data":"cipher"}""")
            throw IllegalStateException("加密导出必须被拒绝")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("encrypted"))
        }
    }

    @Test
    fun `a malformed item does not abort the whole json import`() {
        val json = """
            {"encrypted":false,"items":[
              {"id":"ok","type":1,"name":"好条目","login":{"username":"u","password":"p"}},
              {"type":1,"name":""},
              123
            ]}
        """.trimIndent()
        val result = Interop.importBitwardenJsonExt(json)
        assertEquals(1, result.items.size)
        assertEquals("好条目", result.items.single().title)
        // 空 name 条目与 123 都是「未导入的畸形条目」，与扩展端 skipped 口径一致
        assertEquals(2, result.skipped)
    }

    @Test
    fun `csv export neutralizes formula cells and import restores them`() {
        // Excel 会把 = 开头的单元格当公式：导出前置 '，导入还原，保证应用内往返不变
        val item = VaultItem(
            id = "f", title = "=cmd|' /C calc'!A0",
            fields = mutableMapOf("username" to "u", "password" to "=1+2"),
        )
        val csv = Interop.exportCsv(Vault(items = mutableListOf(item)))
        assertTrue(csv.contains("'=cmd"))
        assertTrue(csv.contains("'=1+2"))
        val back = Interop.importCsv(csv).single()
        assertEquals("=cmd|' /C calc'!A0", back.title)
        assertEquals("=1+2", back.fields["password"])
    }

    @Test
    fun `csv export carries custom fields and import restores them`() {
        val item = VaultItem(
            id = "1", title = "站点", tags = listOf("工作"),
            fields = mutableMapOf("username" to "u", "password" to "p"),
        ).apply {
            entries += FieldEntry("恢复码", "abc-123", secret = false)
            entries += FieldEntry("API 地址", "https://example.com", secret = false)
        }
        val note = VaultItem(id = "2", type = "note", title = "记事").apply {
            fields["content"] = "正文"
            entries += FieldEntry("类型", "文档", secret = false)
        }
        val csv = Interop.exportCsv(Vault(items = mutableListOf(item, note)))
        assertTrue(csv.contains("恢复码: abc-123"))
        val back = Interop.importCsv(csv).associateBy { it.title }
        assertEquals(
            listOf("恢复码" to "abc-123", "API 地址" to "https://example.com"),
            back["站点"]!!.entries.map { it.key to it.value },
        )
        assertEquals(listOf("类型" to "文档"), back["记事"]!!.entries.map { it.key to it.value })
        assertEquals("正文", back["记事"]!!.fields["content"])
    }

    @Test
    fun `csv import maps card and identity rows to custom entries`() {
        val csv = listOf(
            "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp",
            "金融,false,card,招商信用卡,,\"卡号: 4111 1111\n有效期: 12/2027\n安全码: 123\",0,,,,",
            "个人,true,identity,身份证,,\"姓名: 张三\n证件号: 110101\",0,,,,",
        ).joinToString("\n")
        val items = Interop.importCsv(csv)
        assertEquals(2, items.size)
        val card = items[0]
        assertEquals("custom", card.type)
        assertEquals(listOf("金融"), card.tags)
        assertEquals(
            listOf("卡号" to "4111 1111", "有效期" to "12/2027", "安全码" to "123"),
            card.entries.map { it.key to it.value },
        )
        val idn = items[1]
        assertEquals("custom", idn.type)
        assertEquals(listOf("姓名" to "张三", "证件号" to "110101"), idn.entries.map { it.key to it.value })
    }

    @Test
    fun `csv field lines split on the last colon space and skip malformed lines`() {
        val parsed = Interop.parseCsvFields("A: 1\nB: x:y\n没有分隔符\n:C 3")
        assertEquals(listOf("A" to "1", "B" to "x:y"), parsed)
    }

    @Test
    fun `bitwarden json export writes fields the official importer requires`() {
        // Bitwarden 官方导入器按 JSON 的 type 分支映射 login / secureNote 等；缺了 type 就全丢
        val login = VaultItem(
            id = "1", title = "站点", favorite = true,
            fields = mutableMapOf("username" to "u", "password" to "p"),
        ).apply { entries += FieldEntry("k", "v", secret = true) }
        val note = VaultItem(id = "2", type = "note", title = "记事").apply {
            fields["content"] = "body"
        }
        val json = Interop.exportBitwardenJson(Vault(items = mutableListOf(login, note)))
        val root = kotlinx.serialization.json.Json.parseToJsonElement(json).jsonObject
        assertEquals("false", root["encrypted"].toString())
        assertTrue(root.containsKey("folders"))
        val items = root["items"]!!.jsonArray
        val l = items[0].jsonObject
        assertEquals("1", l["type"].toString())
        assertEquals("true", l["favorite"].toString())
        assertEquals("1", l["fields"]!!.jsonArray[0].jsonObject["type"].toString())
        val n = items[1].jsonObject
        assertEquals("2", n["type"].toString())
        assertEquals("0", n["secureNote"]!!.jsonObject["type"].toString())
        // 导出再导回来：显式 null 的字段不能被当成字符串 "null"
        val back = Interop.importBitwardenJson(json)
        val loginBack = back.first { it.title == "站点" }
        assertEquals("u", loginBack.fields["username"])
        assertNull(loginBack.fields["totpSecret"])
        assertNull(loginBack.fields["notes"])
        assertEquals("body", back.first { it.title == "记事" }.fields["content"])
    }

    @Test
    fun `bitwarden official json custom fields use name and legacy key still imports`() {
        // Bitwarden 官方明文导出：fields[{name, value, type}]；旧版 PassVault 导出用 key，两种都要还原
        val official = """
            {"encrypted":false,"items":[
              {"id":"o1","type":1,"name":"官方格式","login":{"username":"u","password":"p"},
               "fields":[{"name":"PIN","value":"4321","type":1},{"name":"备用邮箱","value":"a@b.c","type":0}]}
            ]}
        """.trimIndent()
        val officialItem = Interop.importBitwardenJson(official).single()
        assertTrue(officialItem.entries.any { it.key == "PIN" && it.value == "4321" && it.secret })
        assertTrue(officialItem.entries.any { it.key == "备用邮箱" && it.value == "a@b.c" && !it.secret })
        val legacy = """
            {"encrypted":false,"items":[
              {"id":"l1","type":1,"name":"旧格式","login":{"username":"u","password":"p"},
               "fields":[{"key":"PIN","value":"1234","type":1}]}
            ]}
        """.trimIndent()
        assertTrue(Interop.importBitwardenJson(legacy).single().entries.any { it.key == "PIN" && it.value == "1234" && it.secret })
    }

    @Test
    fun `json and csv import drop empty fields like the extension does`() {
        // 扩展端导入 JSON/CSV 会删掉空字段；Android 端保留空字段会让同一份导出的条目指纹与
        // 扩展/再读回的 KDBX 不一致，合并时可能被误判成「双方都改了」而复制出冲突副本
        val json = """
            {"encrypted":false,"items":[
              {"id":"e1","type":1,"name":"空字段登录","login":{"username":null,"password":"p","uris":null}}
            ]}
        """.trimIndent()
        val fromJson = Interop.importBitwardenJson(json).single()
        assertFalse(fromJson.fields.containsKey("username"))
        assertFalse(fromJson.fields.containsKey("url"))
        assertEquals("p", fromJson.fields["password"])

        val csv = "folder,favorite,type,name,notes,fields,reprompt,login_uri,login_username,login_password,login_totp\n" +
            ",0,login,空字段CSV,,,0,,only-user,,\n"
        val fromCsv = Interop.importCsv(csv).single()
        assertFalse(fromCsv.fields.containsKey("url"))
        assertFalse(fromCsv.fields.containsKey("password"))
        assertFalse(fromCsv.fields.containsKey("totpSecret"))
        assertEquals("only-user", fromCsv.fields["username"])
    }

    @Test
    fun `csv export writes favorite as 1 or 0 like bitwarden`() {
        // Bitwarden 的 CSV 导入器按 `favorite !== "0"` 判真：写 "false" 会被当成收藏
        val csv = Interop.exportCsv(Vault(items = mutableListOf(
            VaultItem(id = "1", title = "A", favorite = true, fields = mutableMapOf("username" to "u", "password" to "p")),
            VaultItem(id = "2", title = "B", favorite = false, fields = mutableMapOf("username" to "u", "password" to "p")),
        )))
        val rows = Interop.parseCsv(csv)
        assertEquals("1", rows[1][1])
        assertEquals("0", rows[2][1])
        // 自己导回来收藏状态不丢
        val back = Interop.importCsv(csv).associateBy { it.title }
        assertTrue(back["A"]!!.favorite)
        assertTrue(!back["B"]!!.favorite)
    }

    @Test
    fun `csv and json export round trip exact custom field characters`() {
        val expected = listOf(
            "plain" to "alpha",
            "colon" to "alpha: beta",
            "multiline" to "first\nsecond",
            "both" to "head: value\nnext",
            "crlf" to "one\r\ntwo",
            "quoted, key" to "say \"hi\", 世界",
            "unicode" to "雪だるま ☃️",
            "edge key " to " value ",
            "reserved" to "~PVCSV1~legacy-looking-value",
        )
        val item = VaultItem(id = "csv-roundtrip", title = "CSV round trip").apply {
            entries += expected.map { (key, value) -> FieldEntry(key, value) }
        }
        val exported = Interop.exportCsv(Vault(items = mutableListOf(item)))
        val imported = Interop.importCsv(exported).single()
        assertEquals(expected, imported.entries.map { it.key to it.value })
        assertTrue(exported.contains("plain: alpha"))
        assertTrue(exported.contains("~PVCSV1~"))

        val json = Interop.exportBitwardenJson(Vault(items = mutableListOf(item)))
        val jsonImported = Interop.importBitwardenJson(json).single()
        assertEquals(expected, jsonImported.entries.map { it.key to it.value })
    }

    @Test
    fun `literal marker and malformed csv lines do not consume neighboring entries`() {
        assertEquals(listOf("~PVCSV1~old" to "ok", "A: B" to "old", "end" to "yes"),
            Interop.parseCsvFields("~PVCSV1~old: ok\n~PVCSV1~!\nA: B: old\n~PVCSV1~MjE0NzQ4MzY0Nzp4\nend: yes"))
        val pairs = listOf("'=note" to "x", "组: 😀" to "  a: b\r\nc  ", "~PVCSV1~test" to "旧字段")
        val item = VaultItem(id = "sample", title = "特殊字符").apply {
            entries += pairs.map { (k, v) -> FieldEntry(k, v) }
        }
        val restored = Interop.importCsv(Interop.exportCsv(Vault(items = mutableListOf(item)))).single()
        assertEquals(pairs, restored.entries.map { it.key to it.value })
    }

    @Test
    fun `csv import keeps legacy custom field syntax`() {
        assertEquals(
            listOf("alpha" to "one", "beta" to "x:y"),
            Interop.parseCsvFields("alpha: one\nbeta: x:y"),
        )
    }

    @Test
    fun `non-note business fields survive bitwarden json and csv export`() {
        // 银行卡/证件/VPS 这类条目的业务字段以前只导出 username/password/url，卡号、CVV、私钥等全丢
        val card = VaultItem(id = "c1", type = "card", title = "招行卡").apply {
            fields["bank"] = "招商银行"
            fields["cardNumber"] = "6225 8888 0000 0000"
            fields["cvv"] = "123"
            fields["pin"] = "654321"
            fields["expiry"] = "12/29"
            fields["notes"] = "备注"
            fields["bwId"] = "should-not-export"
            fields["history"] = "[]"
        }
        val json = Interop.exportBitwardenJson(Vault(items = mutableListOf(card)))
        val exportedItem = kotlinx.serialization.json.Json.parseToJsonElement(json)
            .jsonObject["items"]!!.jsonArray[0].jsonObject
        val exportedFields = exportedItem["fields"]!!.jsonArray
        val byKey = exportedFields.associate {
            it.jsonObject["name"]!!.jsonPrimitive.content to it.jsonObject["value"]!!.jsonPrimitive.content
        }
        assertEquals("6225 8888 0000 0000", byKey["cardNumber"])
        assertEquals("123", byKey["cvv"])
        assertEquals("654321", byKey["pin"])
        assertEquals("招商银行", byKey["bank"])
        assertEquals("12/29", byKey["expiry"])
        // 内部元数据不进导出
        assertNull(byKey["bwId"])
        assertNull(byKey["history"])
        // 敏感业务字段标成 protected
        val typeOf = exportedFields.associate {
            it.jsonObject["name"]!!.jsonPrimitive.content to it.jsonObject["type"]!!.jsonPrimitive.content
        }
        assertEquals("1", typeOf["cardNumber"])
        assertEquals("0", typeOf["bank"])

        val csv = Interop.exportCsv(Vault(items = mutableListOf(card)))
        assertTrue(csv.contains("cardNumber: 6225 8888 0000 0000"))
        assertTrue(csv.contains("cvv: 123"))
        // CSV 导回来这些字段也在
        val back = Interop.importCsv(csv).single()
        assertTrue(back.entries.any { it.key == "cardNumber" && it.value == "6225 8888 0000 0000" })
    }

    private fun resource(name: String): String =
        javaClass.classLoader!!.getResourceAsStream(name)?.use { it.readBytes().toString(Charsets.UTF_8) }
            ?: error("missing resource $name")

    @Test
    fun `malformed item field types are tolerated like the browser extension`() {
        // 与扩展端 test/fixtures/bw-malformed.json 同一份样本：单条里某个字段类型不对只忽略该字段，
        // 不能把整条丢掉（扩展端保留 m1..m7、m9、m10；只有 name 不是原始值的 m8 算畸形跳过）
        val result = Interop.importBitwardenJsonExt(resource("interop/bw-malformed.json"))
        assertEquals(1, result.skipped)
        assertEquals(
            listOf("UrisNull", "UrisString", "LoginString", "CardString", "IdentityArray", "FieldsObject", "FieldsMixed", "FavObject", "FolderNum"),
            result.items.map { it.title },
        )
        val byTitle = result.items.associateBy { it.title }
        assertEquals("u1", byTitle.getValue("UrisNull").fields["username"])
        assertNull(byTitle.getValue("UrisNull").fields["url"])
        assertNull(byTitle.getValue("UrisString").fields["url"])
        assertEquals("n3", byTitle.getValue("LoginString").fields["notes"])
        assertNull(byTitle.getValue("LoginString").fields["username"])
        assertEquals("password", byTitle.getValue("LoginString").type)
        assertEquals("custom", byTitle.getValue("CardString").type)
        assertEquals("n4", byTitle.getValue("CardString").fields["notes"])
        assertTrue(byTitle.getValue("CardString").entries.isEmpty())
        assertEquals("custom", byTitle.getValue("IdentityArray").type)
        assertTrue(byTitle.getValue("IdentityArray").entries.isEmpty())
        assertEquals("u6", byTitle.getValue("FieldsObject").fields["username"])
        assertEquals(listOf("k" to "v"), byTitle.getValue("FieldsMixed").entries.map { it.key to it.value })
        assertFalse(byTitle.getValue("FavObject").favorite)
        assertTrue(byTitle.getValue("FolderNum").tags.isEmpty())
    }

    @Test
    fun `malformed root containers do not abort the whole json import`() {
        val empty = Interop.importBitwardenJsonExt("""{"encrypted":{},"folders":{},"items":{}}""")
        assertTrue(empty.items.isEmpty())
        assertEquals(0, empty.skipped)
        val one = Interop.importBitwardenJsonExt(
            """{"encrypted":false,"folders":"x","items":[{"id":"a","type":1,"name":"A","login":{"username":"u","password":"p"}}]}"""
        )
        assertEquals(listOf("A"), one.items.map { it.title })
        assertEquals("p", one.items.single().fields["password"])
        for (bad in listOf("[]", "\"x\"", "null")) {
            try {
                Interop.importBitwardenJsonExt(bad)
                throw IllegalStateException("非对象根必须被拒绝：$bad")
            } catch (e: IllegalArgumentException) {
                assertTrue(e.message!!.contains("不是有效的 Bitwarden JSON"))
            }
        }
    }
}
