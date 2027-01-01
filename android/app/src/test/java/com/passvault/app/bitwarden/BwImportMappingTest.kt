package com.passvault.app.bitwarden

import com.passvault.app.data.Interop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * mapSync 的字段解密行为：任何字段 MAC 校验失败都必须整条跳过并计数，
 * 不能静默置空——空密码副本在 revisionDate 较新时会把本地真实密码覆盖掉。
 */
class BwImportMappingTest {

    private val enc = ByteArray(32) { (it + 1).toByte() }
    private val mac = ByteArray(32) { (it + 101).toByte() }
    private val userKey = enc + mac

    private fun cs(s: String) = BwCrypto.encryptToString(s, enc, mac)

    private fun tamperMac(cipherString: String): String {
        val dot = cipherString.indexOf('.')
        val parts = cipherString.substring(dot + 1).split('|')
        val last = parts[2].last()
        val bad = parts[2].dropLast(1) + if (last == 'A') 'B' else 'A'
        return "2.${parts[0]}|${parts[1]}|$bad"
    }

    @Test
    fun `a valid cipher maps normally`() {
        val cipher = BwCipher(
            id = "c1",
            type = 1,
            name = cs("站点"),
            login = BwLogin(username = cs("u"), password = cs("secret-pw")),
            revisionDate = "2024-01-02T00:00:00Z",
        )
        val result = BwImport.mapSync(BwSync(ciphers = listOf(cipher)), userKey, null)
        assertEquals(1, result.mapped.size)
        assertEquals(0, result.skippedErr)
        assertEquals("secret-pw", result.mapped.single().fields["password"])
        assertTrue(result.revisions.containsKey("c1"))
    }

    @Test
    fun `a field that fails the MAC check skips the whole cipher instead of emptying it`() {
        val cipher = BwCipher(
            id = "c2",
            type = 1,
            name = cs("站点"),
            login = BwLogin(username = cs("u"), password = tamperMac(cs("secret-pw"))),
            revisionDate = "2024-01-02T00:00:00Z",
        )
        val result = BwImport.mapSync(BwSync(ciphers = listOf(cipher)), userKey, null)
        assertEquals(0, result.mapped.size)
        assertEquals(1, result.skippedErr)
    }

    @Test
    fun `card and identity ciphers keep their notes`() {
        val card = BwCipher(
            id = "card1", type = 3, name = cs("银行卡"), notes = cs("卡片备注"),
            card = BwCard(cardholderName = cs("张三"), number = cs("4111")),
        )
        val idn = BwCipher(
            id = "idn1", type = 4, name = cs("身份"), notes = cs("证件备注"),
            identity = BwIdentity(firstName = cs("San"), lastName = cs("Zhang")),
        )
        val result = BwImport.mapSync(BwSync(ciphers = listOf(card, idn)), userKey, null)
        assertEquals(2, result.mapped.size)
        assertEquals("卡片备注", result.mapped.first { it.title == "银行卡" }.fields["notes"])
        assertEquals("证件备注", result.mapped.first { it.title == "身份" }.fields["notes"])
    }

    @Test
    fun `a broken custom field also skips the cipher`() {
        val cipher = BwCipher(
            id = "c3",
            type = 1,
            name = cs("站点"),
            login = BwLogin(username = cs("u"), password = cs("pw")),
            fields = listOf(BwField(type = 0, name = cs("API Key"), value = tamperMac(cs("sk-1")))),
            revisionDate = "2024-01-02T00:00:00Z",
        )
        val result = BwImport.mapSync(BwSync(ciphers = listOf(cipher)), userKey, null)
        assertEquals(0, result.mapped.size)
        assertEquals(1, result.skippedErr)
    }

    @Test
    fun `card expiry joins only the present year and month like the json import`() {
        // 扩展 parseBwJsonItem / Android Interop 导入：filter 非空后 join("/")（只有年→"2027"、只有月→"12"）
        // API 拉取路径曾拼成 "2027/"、"/12"，同一条目跨端/跨导入方式字段不一致
        val onlyYear = BwCipher(
            id = "card-y", type = 3, name = cs("只有年"),
            card = BwCard(expYear = cs("2027")),
        )
        val onlyMonth = BwCipher(
            id = "card-m", type = 3, name = cs("只有月"),
            card = BwCard(expMonth = cs("12")),
        )
        val both = BwCipher(
            id = "card-b", type = 3, name = cs("年月"),
            card = BwCard(expYear = cs("2027"), expMonth = cs("12")),
        )
        val result = BwImport.mapSync(BwSync(ciphers = listOf(onlyYear, onlyMonth, both)), userKey, null)
        val byTitle = result.mapped.associateBy { it.title }
        assertEquals("2027", byTitle["只有年"]!!.entries.single { it.key == "有效期" }.value)
        assertEquals("12", byTitle["只有月"]!!.entries.single { it.key == "有效期" }.value)
        assertEquals("2027/12", byTitle["年月"]!!.entries.single { it.key == "有效期" }.value)
    }

    @Test
    fun `boolean custom field keeps its value like the json import`() {
        // 扩展/Interop 导入 Bitwarden JSON：type=2 字段原样保留 value；API 拉取曾强制小写（"TRUE"→"true"）
        val cipher = BwCipher(
            id = "c-bool", type = 1, name = cs("站点"),
            login = BwLogin(username = cs("u"), password = cs("pw")),
            fields = listOf(BwField(type = 2, name = cs("已开启"), value = cs("TRUE"))),
        )
        val result = BwImport.mapSync(BwSync(ciphers = listOf(cipher)), userKey, null)
        val entry = result.mapped.single().entries.single { it.key == "已开启" }
        assertEquals("TRUE", entry.value)
        assertEquals(false, entry.secret)
    }

    @Test
    fun `blank-like fields follow JsText rules like the json import`() {
        // 同一份 Bitwarden 数据：API 拉取（mapSync）与 JSON 导入（Interop / 扩展 parseBwJsonItem）必须同结果。
        // BOM-only 是 JS 空白（JsText.isBlank=true）、U+001C-only 不是（JsText.isBlank=false）；Kotlin isNullOrBlank 正好相反。
        val card = BwCipher(
            id = "card-ws", type = 3, name = cs("BOM 卡"),
            card = BwCard(cardholderName = cs("\uFEFF"), expYear = cs("\uFEFF"), expMonth = cs("\u001C"), code = cs("\u001C")),
        )
        val folder = BwFolder(id = "f-u001c", name = cs("\u001C"))
        val login = BwCipher(
            id = "login-folder", type = 1, name = cs("文件夹条目"),
            login = BwLogin(username = cs("u"), password = cs("pw")), folderId = "f-u001c",
        )
        val identity = BwCipher(
            id = "idn-ws", type = 4, name = cs("身份"),
            identity = BwIdentity(email = cs("\uFEFF"), phone = cs("\u001C")),
        )
        val result = BwImport.mapSync(BwSync(folders = listOf(folder), ciphers = listOf(card, login, identity)), userKey, null)
        val byTitle = result.mapped.associateBy { it.title }

        val cardEntries = byTitle["BOM 卡"]!!.entries.associate { it.key to it.value }
        assertEquals(mapOf("有效期" to "\u001C", "安全码" to "\u001C"), cardEntries)
        assertEquals(listOf("\u001C"), byTitle["文件夹条目"]!!.tags)
        assertEquals(mapOf("电话" to "\u001C"), byTitle["身份"]!!.entries.associate { it.key to it.value })

        val json = """{"folders":[{"id":"f-u001c","name":"\u001C"}],"items":[
          {"type":3,"name":"BOM 卡","card":{"cardholderName":"\uFEFF","expYear":"\uFEFF","expMonth":"\u001C","code":"\u001C"}},
          {"type":1,"name":"文件夹条目","folderId":"f-u001c","login":{"username":"u","password":"pw"}},
          {"type":4,"name":"身份","identity":{"email":"\uFEFF","phone":"\u001C"}}
        ]}"""
        val imported = Interop.importBitwardenJson(json).associateBy { it.title }
        assertEquals(cardEntries, imported["BOM 卡"]!!.entries.associate { it.key to it.value })
        assertEquals(listOf("\u001C"), imported["文件夹条目"]!!.tags)
        assertEquals(mapOf("电话" to "\u001C"), imported["身份"]!!.entries.associate { it.key to it.value })
    }
}
