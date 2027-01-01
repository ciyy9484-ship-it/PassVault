package com.passvault.app.data

import app.keemobile.kotpass.cryptography.EncryptedValue
import app.keemobile.kotpass.database.Credentials
import app.keemobile.kotpass.database.KeePassDatabase
import app.keemobile.kotpass.database.decode
import app.keemobile.kotpass.database.encode
import app.keemobile.kotpass.database.modifiers.modifyContent
import app.keemobile.kotpass.models.CustomDataValue
import app.keemobile.kotpass.models.Entry
import app.keemobile.kotpass.models.EntryFields
import app.keemobile.kotpass.models.EntryValue
import app.keemobile.kotpass.models.Group
import app.keemobile.kotpass.models.Meta
import app.keemobile.kotpass.models.TimeData
import com.passvault.app.App
import com.passvault.app.crypto.Totp
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KdbxVaultTest {

    private fun sampleVault(): Vault {
        val pw = VaultItem(id = "11111111-1111-1111-1111-111111111111").apply {
            type = "password"
            title = "测试网站"
            fields["username"] = "root"
            fields["password"] = "pw!123"
            fields["url"] = "https://example.com"
            fields["totpSecret"] = "JBSWY3DPEHPK3PXP"
            tags = listOf("work")
            favorite = true
            createdAt = 1700000000000
            updatedAt = 1700000100000
        }
        val note = VaultItem(id = "22222222-2222-2222-2222-222222222222").apply {
            type = "note"
            title = "服务器笔记"
            fields["content"] = "# 标题\n- 条目一\n![](https://should-not-match)"
            entries += FieldEntry("参考链接", "https://example.com")
            entries += FieldEntry("恢复码", "sensitive-recovery-code", secret = true)
            createdAt = 1700000000000
            updatedAt = 1700000200000
        }
        return Vault(rev = 3, updatedAt = 1700000200000, items = mutableListOf(pw, note))
    }

    @Test
    fun `round trip preserves fields`() {
        val src = sampleVault()
        val bytes = KdbxVault.encode(src, "master-pw")
        assertTrue(KdbxVault.isKdbx(bytes))
        assertFalse(Interop.looksLikeJson(bytes))

        val back = KdbxVault.decode(bytes, "master-pw")
        assertEquals(2, back.items.size)

        val backPw = back.items.first { it.title == "测试网站" }
        assertEquals("root", backPw.fields["username"])
        assertEquals("pw!123", backPw.fields["password"])
        assertEquals("https://example.com", backPw.fields["url"])
        assertEquals("JBSWY3DPEHPK3PXP", backPw.fields["totpSecret"])
        assertEquals("work", backPw.tags.firstOrNull())
        assertTrue(backPw.favorite)
        assertEquals("11111111-1111-1111-1111-111111111111", backPw.id)

        val backNote = back.items.first { it.title == "服务器笔记" }
        assertEquals("note", backNote.type)
        assertEquals("# 标题\n- 条目一\n![](https://should-not-match)", backNote.fields["content"])
        assertFalse(backNote.favorite)
    }

    @Test
    fun `card bank and identity survive kdbx round trip without plaintext secrets`() {
        fun sample(type: String, vararg values: Pair<String, String>) = VaultItem(
            id = UUID.randomUUID().toString(), type = type, title = "合成$type",
            favorite = true, tags = listOf("合成标签", type),
            createdAt = 1700000000000, updatedAt = 1700000100123,
            fields = mutableMapOf("notes" to "合成备注\n第二行", "extra" to "保留值", *values),
            entries = mutableListOf(FieldEntry("说明", "测试"), FieldEntry("恢复码", "custom-secret", true)),
        )
        val active = listOf(
            sample("card", "bank" to "合成银行", "cardNumber" to "0000 1122 3344 5566",
                "cardholder" to "测试持卡人", "expiry" to "12/30", "cvv" to "073", "pin" to "09024"),
            sample("bank", "bank" to "合成银行", "accountName" to "测试账户",
                "accountNumber" to "000123456789", "branch" to "测试网点"),
            sample("identity", "documentType" to "测试证件", "fullName" to "测试姓名",
                "documentNumber" to "ID-987654321", "issuedBy" to "测试机构", "expiresAt" to "2030-12-31"),
        )
        val deleted = active.map { it.copy(id = UUID.randomUUID().toString(), deleted = true, favorite = false) }
        val source = Vault(items = (active + deleted).toMutableList())
        val bytes = KdbxVault.encode(source.snapshot(), fixturePassword)
        val result = KdbxVault.decodeResult(bytes, fixturePassword)
        assertTrue(result.skippedIds.isEmpty())
        assertEquals(source.items.size, result.vault.items.size)
        assertEquals(source.items.sortedBy { it.id }, result.vault.items.sortedBy { it.id })
        val merged = App.mergeVaults(source, result.vault, App.baseHashes(source)).first
        assertEquals(source.items.sortedBy { it.id }, merged.items.sortedBy { it.id })

        val db = KeePassDatabase.decode(ByteArrayInputStream(bytes), fixtureCredentials)
        val groups = db.content.group.groups
        val trash = groups.single { it.uuid == db.content.meta.recycleBinUuid }
        assertEquals(deleted.map { it.id }.toSet(), trash.entries.map { it.uuid.toString() }.toSet())
        val exported = groups.flatMap { it.entries }
        val secrets = setOf("cardNumber", "cvv", "pin", "accountNumber", "documentNumber")
        for (item in source.items) {
            val entry = exported.single { it.uuid.toString() == item.id }
            val data = entry.customData.getValue(KdbxVault.FIELD_DATA).value
            for ((key, value) in item.fields.filterKeys { it in secrets }) {
                assertTrue(key, entry.fields[key] is EntryValue.Encrypted)
                assertEquals(value, entry.fields[key]?.content)
                assertEquals(1, entry.fields.keys.count { entry.fields[it]?.content == value })
                assertFalse(key, data.contains(value))
            }
        }
    }

    @Test
    fun `legacy type data and custom strings with matching names stay separate`() {
        val root = Group(uuid = UUID.randomUUID(), name = "Legacy", entries = listOf(
            fixtureEntry("合成卡", "PV_Type" to EntryValue.Plain("card"),
                "PV_Data" to EntryValue.Plain("""{"pin":"01234","cardNumber":"00000001"}"""),
                "pin" to EntryValue.Encrypted(EncryptedValue.fromString("自定义值")),
                "pin (2)" to EntryValue.Plain("已占用"), "cvv" to EntryValue.Plain("同名非内置")),
            fixtureEntry("外部登录", "pin" to EntryValue.Plain("普通字段")),
        ))
        val legacy = KdbxVault.decode(fixtureBytes(root = root), fixturePassword)
        val card = legacy.items.single { it.type == "card" }
        assertEquals(mapOf("pin" to "01234", "cardNumber" to "00000001"), card.fields)
        assertEquals(listOf(FieldEntry("pin", "自定义值", true), FieldEntry("pin (2)", "已占用"),
            FieldEntry("cvv", "同名非内置")), card.entries)
        assertEquals(listOf(FieldEntry("pin", "普通字段")), legacy.items.single { it.type == "password" }.entries)
        val back = KdbxVault.decode(KdbxVault.encode(legacy, fixturePassword), fixturePassword)
        assertEquals(legacy.items.sortedBy { it.id }, back.items.sortedBy { it.id })
    }

    @Test
    fun `manual note order survives kdbx round trip`() {
        val src = sampleVault()
        val note = src.items.single { it.type == "note" }
        val other = VaultItem(id = "33333333-3333-3333-3333-333333333333", type = "note", title = "另一条笔记")
        src.items.add(other)
        assertTrue(moveNote(listOf(note, other), other.id, note.id, afterTarget = false, NoteSort.Updated))
        val back = KdbxVault.decode(KdbxVault.encode(src, "fixture-key"), "fixture-key")
        val sorted = back.items.filter { it.type == "note" }.sortedWith(NoteSort.Manual.comparator(true))
        assertEquals(listOf(other.id, note.id), sorted.map { it.id })
        assertTrue(sorted.all { it.noteOrder != null })
        assertEquals(note.fields["content"], sorted.last().fields["content"])
    }

    @Test
    fun `deleted items propagate through kdbx`() {
        val src = sampleVault()
        val del = VaultItem(id = "33333333-3333-3333-3333-333333333333").apply {
            type = "password"
            title = "被删条目"
            fields["username"] = "gone"
            deleted = true
            updatedAt = 1700000300000
        }
        src.items += del
        val bytes = KdbxVault.encode(src, fixturePassword)
        val db = KeePassDatabase.decode(ByteArrayInputStream(bytes), fixtureCredentials)
        val trash = db.content.group.groups.single { it.name == "回收站" }
        assertEquals(trash.uuid, db.content.meta.recycleBinUuid)
        assertTrue(db.content.meta.recycleBinEnabled)
        assertEquals(del.id, trash.entries.single().uuid.toString())
        assertEquals("1", trash.entries.single().customData["PV_Deleted"]?.value)

        val back = KdbxVault.decode(bytes, fixturePassword)
        assertEquals(3, back.items.size)
        val backDel = back.items.first { it.id == "33333333-3333-3333-3333-333333333333" }
        assertTrue(backDel.deleted)
        assertEquals(del.updatedAt, backDel.updatedAt)
        assertEquals("gone", backDel.fields["username"])
    }

    private val fixturePassword = "fixture-key"
    private val fixtureCredentials = Credentials.from(EncryptedValue.fromString(fixturePassword))

    @Test
    fun `passvault metadata lives in custom data and keeps string fields clean`() {
        val src = sampleVault()
        val bytes = KdbxVault.encode(src, fixturePassword)
        val db = KeePassDatabase.decode(ByteArrayInputStream(bytes), fixtureCredentials)
        val entries = db.content.group.groups.flatMap { it.entries }
        val login = entries.single { it.uuid.toString() == "11111111-1111-1111-1111-111111111111" }
        // 其他 KeePass 客户端的自定义字段列表不应出现任何 PV_* 键
        assertTrue(login.fields.keys.none { it.startsWith("PV_") })
        assertEquals("password", login.customData.getValue("PV_Type").value)
        assertEquals("1", login.customData.getValue("PV_Favorite").value)
        // 自定义字段必须可供标准 KDBX 客户端直接读取。
        val note = entries.single { it.uuid.toString() == "22222222-2222-2222-2222-222222222222" }
        assertEquals("https://example.com", note.fields["参考链接"]?.content)
        assertTrue(note.fields["恢复码"] is EntryValue.Encrypted)
        assertTrue(note.customData["PV_Data"]?.value?.contains("_pvEntries") != true)

        val back = KdbxVault.decode(bytes, fixturePassword)
        val backLogin = back.items.single { it.id == "11111111-1111-1111-1111-111111111111" }
        assertEquals("password", backLogin.type)
        assertEquals(true, backLogin.favorite)
        assertEquals(1700000000000, backLogin.createdAt)
        assertEquals(1700000100000, backLogin.updatedAt)
        assertEquals("JBSWY3DPEHPK3PXP", backLogin.fields["totpSecret"])
    }

    @Test
    fun `legacy string field metadata still imports`() {
        val root = Group(
            uuid = UUID.randomUUID(),
            name = "Legacy",
            entries = listOf(
                fixtureEntry(
                    "旧版条目",
                    "PV_Id" to EntryValue.Plain("44444444-4444-4444-4444-444444444444"),
                    "PV_Type" to EntryValue.Plain("password"),
                    "PV_Favorite" to EntryValue.Plain("1"),
                    "PV_CreatedAt" to EntryValue.Plain("1700000000000"),
                    "PV_UpdatedAt" to EntryValue.Plain("1700000100000"),
                    "PV_Data" to EntryValue.Plain("""{"api":"key"}"""),
                ),
            ),
        )
        val imported = KdbxVault.decode(fixtureBytes(root = root), fixturePassword)
        val item = imported.items.single { it.id == "44444444-4444-4444-4444-444444444444" }
        assertEquals("password", item.type)
        assertEquals(true, item.favorite)
        assertEquals("key", item.fields["api"])
        // 重新编码后元数据迁移到 customData
        val bytes = KdbxVault.encode(imported, fixturePassword)
        val db = KeePassDatabase.decode(ByteArrayInputStream(bytes), fixtureCredentials)
        val entry = db.content.group.groups.flatMap { it.entries }.single()
        assertTrue(entry.fields.keys.none { it.startsWith("PV_") })
        assertEquals("password", entry.customData.getValue("PV_Type").value)
    }

    @Test
    fun `shared kdbx pvdata vector matches extension entryToItem`() {
        // 共享向量（扩展 kdbx-roundtrip step18 同读 interop/kdbx-pvdata-cases.json）：
        // PV_Data 非字符串值/顶层非对象/_pvNoteOrder/_pvEntries 解析两端一致
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/kdbx-pvdata-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("missing resource interop/kdbx-pvdata-cases.json")
        val cases = kotlinx.serialization.json.Json.parseToJsonElement(raw) as kotlinx.serialization.json.JsonArray
        assertTrue("cases=" + cases.size, cases.size >= 33)
        val now = Instant.ofEpochMilli(1700000000000)
        val entries = cases.map { c ->
            val o = c as kotlinx.serialization.json.JsonObject
            val name = (o["name"] as kotlinx.serialization.json.JsonPrimitive).content
            val pvData = (o["pvData"] as kotlinx.serialization.json.JsonPrimitive).content
            val meta = linkedMapOf(
                "PV_Id" to CustomDataValue("pvdata-$name", now),
                "PV_Type" to CustomDataValue("password", now),
                "PV_Data" to CustomDataValue(pvData, now),
            )
            val fields = linkedMapOf<String, EntryValue>("Title" to EntryValue.Plain(name))
            (o["kdbxFields"] as? kotlinx.serialization.json.JsonObject)?.forEach { (k, v) ->
                fields[k] = EntryValue.Plain((v as kotlinx.serialization.json.JsonPrimitive).content)
            }
            Entry(uuid = UUID.randomUUID(), fields = EntryFields(fields), customData = meta)
        }
        val root = Group(uuid = UUID.randomUUID(), name = "PvData", entries = entries)
        val vault = KdbxVault.decode(fixtureBytes(root = root), fixturePassword)
        for (c in cases) {
            val o = c as kotlinx.serialization.json.JsonObject
            val name = (o["name"] as kotlinx.serialization.json.JsonPrimitive).content
            val item = vault.items.single { it.title == name }
            val expFields = (o["fields"] as kotlinx.serialization.json.JsonObject)
                .mapValues { (it.value as kotlinx.serialization.json.JsonPrimitive).content }
            assertEquals("fields $name", expFields, item.fields)
            val noEl = o["noteOrder"]
            val expNoteOrder: Long? = if (noEl == null || noEl is kotlinx.serialization.json.JsonNull) null
                else (noEl as kotlinx.serialization.json.JsonPrimitive).content.toLong()
            assertEquals("noteOrder $name", expNoteOrder, item.noteOrder)
            val expEntries = (o["entries"] as kotlinx.serialization.json.JsonArray).map { e ->
                val eo = e as kotlinx.serialization.json.JsonObject
                FieldEntry(
                    (eo["key"] as kotlinx.serialization.json.JsonPrimitive).content,
                    (eo["value"] as kotlinx.serialization.json.JsonPrimitive).content,
                    (eo["secret"] as kotlinx.serialization.json.JsonPrimitive).content.toBoolean(),
                )
            }
            assertEquals("entries $name", expEntries, item.entries)
        }
    }

    private fun fixtureEntry(title: String, vararg fields: Pair<String, EntryValue>) = Entry(
        uuid = UUID.randomUUID(),
        fields = EntryFields(mapOf("Title" to EntryValue.Plain(title), *fields)),
    )

    private fun fixtureBytes(meta: Meta = Meta(), root: Group): ByteArray {
        val db = KeePassDatabase.Ver4x.create(rootName = root.name, meta = meta, credentials = fixtureCredentials)
            .modifyContent { copy(group = root) }
        return ByteArrayOutputStream().also { db.encode(it) }.toByteArray()
    }

    @Test
    fun `standard totp exports a protected otp and the legacy field`() {
        val src = sampleVault()
        val login = src.items.single { it.type == "password" }
        login.title = "Example"
        login.fields["totpSecret"] = "MFRGGZDF"
        val bytes = KdbxVault.encode(src, fixturePassword)
        val db = KeePassDatabase.decode(ByteArrayInputStream(bytes), fixtureCredentials)
        val fields = db.content.group.groups.flatMap { it.entries }.single { it.uuid.toString() == login.id }.fields
        val otp = fields["otp"]
        val expected = "otpauth://totp/Example?secret=MFRGGZDF"
        assertTrue(fields["TOTP"] is EntryValue.Encrypted)
        assertEquals(expected, fields["TOTP"]?.content)
        assertTrue(otp is EntryValue.Encrypted)
        assertEquals(expected, otp?.content)
    }

    @Test
    fun `external otp edits take precedence with legacy and Steam fallback`() {
        val steam = "steam://mfrggzdf"
        val legacy = EntryValue.Plain("otpauth://totp/Old?secret=MFRGGZDF")
        val root = Group(
            uuid = UUID.randomUUID(),
            name = "External",
            entries = listOf(
                fixtureEntry(
                    "Edited", "TOTP" to legacy,
                    "otp" to EntryValue.Encrypted(EncryptedValue.fromString("otpauth://totp/New?secret=ONSWG4TF")),
                ),
                fixtureEntry("Legacy", "TOTP" to legacy, "otp" to EntryValue.Plain(" ")),
                fixtureEntry("Steam", "TOTP" to EntryValue.Plain(steam)),
            ),
        )
        val imported = KdbxVault.decode(fixtureBytes(root = root), fixturePassword)
        val expected = mapOf("Edited" to "ONSWG4TF", "Legacy" to "MFRGGZDF", "Steam" to steam)
        assertEquals(expected, imported.items.associate { it.title to it.fields["totpSecret"] })
        val exported = KdbxVault.encode(imported, fixturePassword)
        val db = KeePassDatabase.decode(ByteArrayInputStream(exported), fixtureCredentials)
        val steamEntry = db.content.group.groups.flatMap { it.entries }.single { it.fields["Title"]?.content == "Steam" }
        assertEquals(steam, steamEntry.fields["TOTP"]?.content)
        assertEquals(expected, KdbxVault.decode(exported, fixturePassword).items.associate { it.title to it.fields["totpSecret"] })
    }

    @Test
    fun `otp removal and same-second edits replace the local snapshot`() {
        val local = sampleVault()
        val original = local.items.first()
        original.updatedAt += 450
        val replacement = original.copy(id = UUID.randomUUID().toString(), title = "Replace OTP")
        local.items.add(replacement)
        val bytes = KdbxVault.encode(local, fixturePassword)
        val db = KeePassDatabase.decode(ByteArrayInputStream(bytes), fixtureCredentials)
        val root = db.content.group
        val remoteDb = db.modifyContent {
            copy(group = root.copy(groups = root.groups.map { group ->
                group.copy(entries = group.entries.map { entry ->
                    when (entry.uuid.toString()) {
                        original.id -> entry.copy(fields = entry.fields - "otp")
                        replacement.id -> entry.copy(fields = entry.fields +
                            ("otp" to EntryValue.Plain("otpauth://totp/Replace?secret=GEZDGNBV")))
                        else -> entry
                    }
                })
            }))
        }
        val editedBytes = ByteArrayOutputStream().also { remoteDb.encode(it) }.toByteArray()
        val remote = KdbxVault.decode(editedBytes, fixturePassword)
        val merged = App.mergeVaults(local, remote).first
        assertEquals(null, merged.items.single { it.id == original.id }.fields["totpSecret"])
        assertEquals("GEZDGNBV", merged.items.single { it.id == replacement.id }.fields["totpSecret"])
    }

    @Test
    fun `native edit and recycle bin move timestamps beat stale private timestamps`() {
        val originalTime = 1_700_000_000_640L
        val movedAt = Instant.ofEpochMilli(1_700_000_005_000L)
        val staleTime = "PV_UpdatedAt" to EntryValue.Plain(originalTime.toString())
        val originalTimes = TimeData.create(Instant.ofEpochMilli(originalTime))
        val edited = fixtureEntry("Edited", staleTime).copy(times = originalTimes.copy(lastModificationTime = movedAt))
        val recycled = fixtureEntry("Recycled with group", staleTime).copy(times = originalTimes)
        val recycledSameSecond = fixtureEntry("Recycled immediately", staleTime).copy(times = originalTimes)
        val movedGroup = Group(
            uuid = UUID.randomUUID(),
            name = "Moved group",
            times = originalTimes.copy(locationChanged = movedAt),
            entries = listOf(recycled),
        )
        val trash = Group(
            uuid = UUID.randomUUID(),
            name = "Renamed bin",
            entries = listOf(recycledSameSecond),
            groups = listOf(movedGroup),
        )
        val root = Group(uuid = UUID.randomUUID(), name = "External", entries = listOf(edited), groups = listOf(trash))
        val local = Vault(items = mutableListOf(
            VaultItem(id = edited.uuid.toString(), title = "Older title", updatedAt = originalTime),
            VaultItem(id = recycled.uuid.toString(), title = "Recycled with group", updatedAt = originalTime),
            VaultItem(id = recycledSameSecond.uuid.toString(), title = "Recycled immediately", updatedAt = originalTime),
        ))
        val meta = Meta(recycleBinEnabled = true, recycleBinUuid = trash.uuid)
        val remote = KdbxVault.decode(fixtureBytes(meta, root), fixturePassword)
        val merged = App.mergeVaults(local, remote).first.items.associateBy { it.id }
        assertEquals("Edited", merged.getValue(edited.uuid.toString()).title)
        assertEquals(movedAt.toEpochMilli(), merged.getValue(edited.uuid.toString()).updatedAt)
        assertTrue(merged.getValue(recycled.uuid.toString()).deleted)
        assertEquals(movedAt.toEpochMilli(), merged.getValue(recycled.uuid.toString()).updatedAt)
        assertTrue(merged.getValue(recycledSameSecond.uuid.toString()).deleted)
        assertEquals(originalTime + 1, merged.getValue(recycledSameSecond.uuid.toString()).updatedAt)
    }

    @Test
    fun `only an enabled recycle bin UUID marks an entire group tree deleted`() {
        val marked = "PV_Deleted" to EntryValue.Plain("1")
        val ordinary = Group(
            uuid = UUID.randomUUID(),
            name = "回收站",
            entries = listOf(fixtureEntry("Active"), fixtureEntry("Explicitly deleted", marked)),
        )
        val trash = Group(
            uuid = UUID.randomUUID(),
            name = "Renamed bin",
            entries = listOf(fixtureEntry("Direct")),
            groups = listOf(Group(uuid = UUID.randomUUID(), name = "Nested", entries = listOf(fixtureEntry("Nested")))),
        )
        val root = Group(uuid = UUID.randomUUID(), name = "External", groups = listOf(ordinary, trash))
        val meta = Meta(recycleBinEnabled = true, recycleBinUuid = trash.uuid)
        fun flags(metadata: Meta, group: Group = root) =
            KdbxVault.decode(fixtureBytes(metadata, group), fixturePassword).items.associate { it.title to it.deleted }

        val explicitOnly = mapOf("Active" to false, "Explicitly deleted" to true, "Direct" to false, "Nested" to false)
        assertEquals(explicitOnly + mapOf("Direct" to true, "Nested" to true), flags(meta))
        assertEquals(explicitOnly, flags(meta.copy(recycleBinEnabled = false)))
        val unsetUuid = UUID(0, 0)
        val rootWithZeroUuid = root.copy(uuid = unsetUuid)
        assertEquals(explicitOnly, flags(meta.copy(recycleBinUuid = unsetUuid), rootWithZeroUuid))
        assertEquals(explicitOnly, flags(meta.copy(recycleBinUuid = null)))
    }

    @Test
    fun `wrong password is rejected`() {
        val bytes = KdbxVault.encode(sampleVault(), "master-pw")
        var threw = false
        try {
            KdbxVault.decode(bytes, "wrong-pw")
        } catch (e: KdbxVault.KdbxBadPassword) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun `qr secret plausibility rejects ordinary text`() {
        // 扫到普通二维码文本不能当 2FA 密钥：至少要 16 位合法 Base32 或 steam:// 前缀
        assertTrue(KdbxVault.isPlausibleTotpSecret("JBSWY3DPEHPK3PXP"))
        assertTrue(KdbxVault.isPlausibleTotpSecret("jbsw y3dp ehpk 3pxp"))
        assertTrue(KdbxVault.isPlausibleTotpSecret("steam://mfrggzdf"))
        assertFalse(KdbxVault.isPlausibleTotpSecret("https://example.com"))
        assertFalse(KdbxVault.isPlausibleTotpSecret("订单号 12345"))
        assertFalse(KdbxVault.isPlausibleTotpSecret(""))
        assertFalse(KdbxVault.isPlausibleTotpSecret("JBSWY3DP")) // 8 位太短
        assertFalse(KdbxVault.isPlausibleTotpSecret("JBSWY3DPEHPK3PX@")) // 非法字符
    }

    @Test
    fun `totp conversion round trip`() {
        val uri = KdbxVault.totpToOtpauth("jbswy3dpehpk3pxp", "Example")
        assertTrue(uri.startsWith("otpauth://totp/"))
        assertTrue(uri.contains("secret=JBSWY3DPEHPK3PXP"))
        assertEquals("JBSWY3DPEHPK3PXP", KdbxVault.otpauthToSecret(uri))
        // 已是 otpauth 的输入原样保留
        assertEquals("otpauth://totp/x?secret=ABC", KdbxVault.totpToOtpauth("otpauth://totp/x?secret=ABC", "t"))
        // Steam 令牌原样保留（与扩展端 totp.toOtpauth 一致），不能包成 otpauth?secret=STEAM://...
        assertEquals("steam://JBSWY3DPEHPK3PXP", KdbxVault.totpToOtpauth("steam://JBSWY3DPEHPK3PXP", "Steam"))
        // Steam 令牌：issuer=Steam 或 Steam: 标签的 otpauth 转 steam://，生成 5 位 Steam 字母码（对齐扩展端）
        assertEquals("steam://JBSWY3DPEHPK3PXP", KdbxVault.otpauthToSecret("otpauth://totp/Steam:alice?issuer=Steam&secret=JBSWY3DPEHPK3PXP"))
        assertEquals("steam://JBSWY3DPEHPK3PXP", KdbxVault.otpauthToSecret("otpauth://totp/Steam:alice?secret=JBSWY3DPEHPK3PXP"))
        assertEquals("JBSWY3DPEHPK3PXP", KdbxVault.otpauthToSecret("otpauth://totp/GitHub:alice?issuer=GitHub&secret=JBSWY3DPEHPK3PXP"))
        assertEquals("JBSWY3DPEHPK3PXP", KdbxVault.otpauthToSecret("otpauth://totp/alice?issuer=Steam%20Guard&secret=JBSWY3DPEHPK3PXP"))
        assertEquals("", KdbxVault.otpauthToSecret("otpauth://totp/x"))
        val steamCode = Totp.code(KdbxVault.otpauthToSecret("otpauth://totp/Steam:alice?issuer=Steam&secret=JBSWY3DPEHPK3PXP"), 1700000000)
        assertEquals(5, steamCode?.length)
        assertTrue(steamCode!!.all { it in "23456789BCDFGHJKMNPQRTVWXY" })
    }

    @Test
    fun `bitwarden json export import round trip`() {
        val src = sampleVault()
        val jsonText = Interop.exportBitwardenJson(src)
        assertTrue(Interop.looksLikeJson(jsonText.toByteArray()))
        val items = Interop.importBitwardenJson(jsonText)
        assertEquals(2, items.size)
        val login = items.first { it.title == "测试网站" }
        assertEquals("root", login.fields["username"])
        assertEquals("pw!123", login.fields["password"])
        assertEquals("https://example.com", login.fields["url"])
        assertTrue(login.fields["totpSecret"].orEmpty().isNotBlank())
        assertEquals(0, login.entries.size)
        val note = items.first { it.title == "服务器笔记" }
        assertEquals("note", note.type)
        assertEquals("# 标题\n- 条目一\n![](https://should-not-match)", note.fields["content"])
        assertEquals(2, note.entries.size)
        assertEquals(FieldEntry("参考链接", "https://example.com", secret = false), note.entries[0])
        assertEquals(FieldEntry("恢复码", "sensitive-recovery-code", secret = true), note.entries[1])
    }

    @Test
    fun `csv export import round trip`() {
        val src = sampleVault()
        val csv = Interop.exportCsv(src)
        assertTrue(Interop.looksLikeCsv(csv.toByteArray()))
        val items = Interop.importCsv(csv)
        assertEquals(2, items.size)
        val login = items.first { it.title == "测试网站" }
        assertEquals("root", login.fields["username"])
        assertEquals("pw!123", login.fields["password"])
        assertTrue(login.fields["totpSecret"].orEmpty().isNotBlank())
        val note = items.first { it.title == "服务器笔记" }
        assertEquals("note", note.type)
    }

    @Test
    fun `foreign custom strings remain editable and retain protection`() {
        val root = Group(uuid = UUID.randomUUID(), name = "External", entries = listOf(
            fixtureEntry("Demo", "Department" to EntryValue.Plain("Sales"),
                "恢复码" to EntryValue.Encrypted(EncryptedValue.fromString("sample")),
                "Empty" to EntryValue.Plain("")),
        ))
        val vault = KdbxVault.decode(fixtureBytes(root = root), fixturePassword)
        val item = vault.items.single()
        assertEquals(3, item.entries.size)
        assertTrue(FieldEntry("恢复码", "sample", true) in item.entries)
        item.entries.removeAll { it.key == "Department" }
        val db = KeePassDatabase.decode(ByteArrayInputStream(KdbxVault.encode(vault, fixturePassword)), fixtureCredentials)
        val fields = db.content.group.groups.flatMap { it.entries }.single().fields
        assertTrue(fields["Department"] == null)
        assertEquals("", fields["Empty"]?.content)
        assertTrue(fields["恢复码"] is EntryValue.Encrypted)
    }

    @Test
    fun `legacy fields migrate without overwriting built in or duplicate keys`() {
        val raw = """{"_pvEntries":"[{\"key\":\"Password\",\"value\":\"old\",\"secret\":true},{\"key\":\"X\",\"value\":\"a\"},{\"key\":\"X\",\"value\":\"b\"}]"}"""
        val root = Group(uuid = UUID.randomUUID(), name = "Legacy", entries = listOf(
            fixtureEntry("Demo", "Password" to EntryValue.Plain("actual"), "PV_Data" to EntryValue.Plain(raw)),
        ))
        val old = KdbxVault.decode(fixtureBytes(root = root), fixturePassword)
        val item = KdbxVault.decode(KdbxVault.encode(old, fixturePassword), fixturePassword).items.single()
        assertEquals("actual", item.fields["password"])
        assertTrue(FieldEntry("Password (2)", "old", true) in item.entries)
        assertEquals(setOf("old", "a", "b"), item.entries.map { it.value }.toSet())
    }

    @Test
    fun `custom entries survive kdbx round trip`() {
        val src = sampleVault()
        val custom = VaultItem(id = "44444444-4444-4444-8444-444444444444", type = "custom", title = "自定义")
        custom.entries.add(FieldEntry("卡号", "1234", secret = true))
        custom.entries.add(FieldEntry("备注", "hello", secret = false))
        src.items.add(custom)
        val note = src.items.single { it.type == "note" }
        note.entries.add(FieldEntry("参考链接", "https://example.com", secret = false))
        note.entries.add(FieldEntry("恢复码", "sensitive-recovery-code", secret = true))
        val back = KdbxVault.decode(KdbxVault.encode(src, "master-pw"), "master-pw")
        val got = back.items.first { it.id == custom.id }
        assertEquals(2, got.entries.size)
        assertEquals("1234", got.entries.first { it.key == "卡号" }.value)
        assertTrue(got.entries.first { it.key == "卡号" }.secret)
    }

    @Test
    fun `bitwarden bookkeeping fields stay invisible to other kdbx clients`() {
        // bwId / bwDirty / bwDeleted 只属于本地记账：写进 PV_Data（KDBX customData），
        // 不占标准字段和自定义字段，KeePassXC / KeePassDX 里看到的完全信息不变
        val item = VaultItem(id = "66666666-6666-4666-8666-666666666666", type = "password", title = "带 bwId 的条目").apply {
            fields["username"] = "u"
            fields["password"] = "p"
            fields["bwId"] = "cipher-123"
            fields["bwDirty"] = "1700000000000"
        }
        val bytes = KdbxVault.encode(Vault(items = mutableListOf(item)), fixturePassword)
        val db = KeePassDatabase.decode(ByteArrayInputStream(bytes), fixtureCredentials)
        val entry = db.content.group.groups.flatMap { it.entries }.single { it.fields["Title"]?.content == "带 bwId 的条目" }
        assertTrue(entry.fields.keys.none { it == "bwId" || it == "bwDirty" || it == "bwDeleted" })
        assertEquals("u", entry.fields["UserName"]?.content)
        assertEquals("p", entry.fields["Password"]?.content)
        assertTrue(entry.customData.getValue("PV_Data").value.contains("bwId"))

        // 解码回来 bwId 还在（重新登录 Bitwarden 后继续认这条）
        val back = KdbxVault.decode(bytes, fixturePassword).items.single { it.id == item.id }
        assertEquals("cipher-123", back.fields["bwId"])
        assertEquals("1700000000000", back.fields["bwDirty"])
    }

    @Test
    fun `shared kdbx type vector matches extension entryToItem`() {
        // 共享向量（扩展 kdbx-roundtrip step17 同读）：无 PV_Type 的第三方 KDBX 条目类型判定两端一致
        val kb = javaClass.classLoader!!.getResourceAsStream("interop/kdbx-type-cases.kdbx")
            ?.use { it.readBytes() } ?: error("missing resource interop/kdbx-type-cases.kdbx")
        val expText = javaClass.classLoader!!.getResourceAsStream("interop/kdbx-type-expected.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("missing resource interop/kdbx-type-expected.json")
        val exp = kotlinx.serialization.json.Json.parseToJsonElement(expText) as kotlinx.serialization.json.JsonArray
        assertTrue("cases=" + exp.size, exp.size >= 7)
        val vault = KdbxVault.decode(kb, "interop-pw")
        for (c in exp) {
            val o = c as kotlinx.serialization.json.JsonObject
            val title = (o["title"] as kotlinx.serialization.json.JsonPrimitive).content
            val type = (o["type"] as kotlinx.serialization.json.JsonPrimitive).content
            val it = vault.items.find { it.title == title }
            assertTrue("missing " + title, it != null)
            assertEquals("type " + title, type, it!!.type)
        }
    }

    @Test
    fun `shared kdbx isMarkdown vector round trips with extension`() {
        // 共享向量（扩展 kdbx-roundtrip step19 同读 interop/kdbx-ismarkdown-cases.json）：
        // encode→decode 往返后 isMarkdown 等非标准字段保留（扩展曾跳过 isMarkdown 不写 PV_Data，Android 一直保留）
        val raw = javaClass.classLoader!!.getResourceAsStream("interop/kdbx-ismarkdown-cases.json")
            ?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("missing resource interop/kdbx-ismarkdown-cases.json")
        val cases = kotlinx.serialization.json.Json.parseToJsonElement(raw) as kotlinx.serialization.json.JsonArray
        assertEquals(4, cases.size)
        for ((i, c) in cases.withIndex()) {
            val o = c as kotlinx.serialization.json.JsonObject
            val name = (o["name"] as kotlinx.serialization.json.JsonPrimitive).content
            val type = (o["type"] as kotlinx.serialization.json.JsonPrimitive).content
            val fields = (o["fields"] as kotlinx.serialization.json.JsonObject)
                .mapValues { (it.value as kotlinx.serialization.json.JsonPrimitive).content }.toMutableMap()
            val item = VaultItem(
                id = "81818181-0000-4000-8000-" + (i + 1).toString().padStart(12, '0'),
                type = type,
                title = name,
                createdAt = 1,
                updatedAt = 2,
                fields = fields,
            )
            val bytes = KdbxVault.encode(Vault(items = mutableListOf(item)), "test-master-password-2026")
            val back = KdbxVault.decode(bytes, "test-master-password-2026").items.single()
            val exp = o["expect"] as kotlinx.serialization.json.JsonObject
            for ((k, v) in exp) {
                val want = if (v is kotlinx.serialization.json.JsonNull) null
                else (v as kotlinx.serialization.json.JsonPrimitive).content
                assertEquals("$name fields.$k", want, back.fields[k])
            }
        }
    }
}
