package com.passvault.app.bitwarden

import com.passvault.app.data.FieldEntry
import com.passvault.app.data.History
import com.passvault.app.data.Vault
import com.passvault.app.data.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 拉取结果的合并规则。这些用例覆盖「⟳ 之后会不会把本地改动用远端旧值盖掉」：
 * 推送再拉回、只改了用户名、Bitwarden 没有文件夹（标签）、两边都改过。
 */
class BwMergeTest {

    private val bwId = "c1"

    private fun local(
        updatedAt: Long = 1_000,
        password: String = "old-pw",
        favorite: Boolean = false,
        tags: List<String> = emptyList(),
        extraFields: Map<String, String> = emptyMap(),
    ) = VaultItem(
        id = "local-1",
        type = "password",
        title = "站点",
        favorite = favorite,
        tags = tags,
        createdAt = 500,
        updatedAt = updatedAt,
        fields = (mutableMapOf("bwId" to bwId, "username" to "u", "password" to password) + extraFields).toMutableMap(),
    )

    /** Bitwarden 映射出来的条目：字段是「解码后补齐空字符串」的形态 */
    private fun remote(
        password: String = "old-pw",
        favorite: Boolean = false,
        notes: String = "",
        tags: List<String> = emptyList(),
        entries: List<FieldEntry> = emptyList(),
    ) = VaultItem(
        id = "mapped-${System.nanoTime()}",
        type = "password",
        title = "站点",
        favorite = favorite,
        tags = tags,
        fields = mutableMapOf(
            "bwId" to bwId,
            "username" to "u",
            "password" to password,
            "url" to "",
            "totpSecret" to "",
            "notes" to notes,
        ),
        entries = entries.toMutableList(),
    )

    private fun pull(vararg items: VaultItem, revisions: Map<String, Long> = emptyMap()) =
        BwImport.BwPullResult(
            mapped = items.toList(),
            skippedOrg = 0, skippedTrash = 0, skippedErr = 0,
            userKey = null, refreshToken = null, revisions = revisions,
        )

    @Test
    fun `the echo of our own push is not treated as an update`() {
        // 本地有备注/收藏/自定义字段，推送时这些都带上；拉回来时多出来的只是空键，不应算改动，
        // 否则每次 ⟳ 都会生成一条「被 Bitwarden 更新覆盖」历史
        val item = local(favorite = true, extraFields = mapOf("notes" to "给未来的自己"))
        item.entries.add(FieldEntry("PIN", "1234", true))
        val vault = Vault(items = mutableListOf(item))
        val report = BwMerge.apply(vault, pull(remote(favorite = true, notes = "给未来的自己", entries = listOf(FieldEntry("PIN", "1234", true))), revisions = mapOf(bwId to 5_000)))

        assertEquals(0, report.updated)
        assertEquals(1, report.unchanged)
        val kept = vault.items.single()
        assertTrue(kept.favorite)
        assertEquals("给未来的自己", kept.fields["notes"])
        assertEquals(listOf(FieldEntry("PIN", "1234", true)), kept.entries)
        assertTrue(History.parse(kept.fields["history"]).isEmpty())
    }

    @Test
    fun `an edit to anything but the password is not overwritten by an older remote revision`() {
        // 只改了用户名/备注的本地编辑，之前只能靠「修改密码」的历史时间判断，结果 localEditedAt=0，
        // 远端旧值无条件获胜。现在按 updatedAt 判断：本地明显更晚就保留（容忍窗口之外）。
        val item = local(updatedAt = 70_000, extraFields = mapOf("notes" to "本地新备注"))
        val vault = Vault(items = mutableListOf(item))
        val report = BwMerge.apply(
            vault,
            pull(remote(notes = "远端旧备注"), revisions = mapOf(bwId to 5_000)),
        )

        assertEquals(1, report.skippedLocal)
        assertEquals(0, report.updated)
        assertEquals("本地新备注", vault.items.single().fields["notes"])
    }

    @Test
    fun `a clock a few seconds ahead does not permanently block remote updates`() {
        // 设备时钟比服务器快 4 秒：本地时间看起来「更晚」，但不应因此永远保留本地。
        // 60 秒容忍窗口内按远端更新处理。
        val item = local(updatedAt = 9_000, password = "old-pw")
        val vault = Vault(items = mutableListOf(item))
        val report = BwMerge.apply(
            vault,
            pull(remote(password = "remote-pw"), revisions = mapOf(bwId to 5_000)),
        )
        assertEquals(1, report.updated)
        assertEquals("remote-pw", vault.items.single().fields["password"])
    }

    @Test
    fun `a genuinely later local edit beyond the skew window is kept`() {
        val item = local(updatedAt = 5_000 + 61_000, password = "local-new")
        val vault = Vault(items = mutableListOf(item))
        val report = BwMerge.apply(
            vault,
            pull(remote(password = "remote-new"), revisions = mapOf(bwId to 5_000)),
        )
        assertEquals(1, report.skippedLocal)
        assertEquals("local-new", vault.items.single().fields["password"])
    }

    @Test
    fun `a locally deleted bitwarden item is not resurrected by the next pull`() {
        // 本地删掉的条目在 Bitwarden 侧仍然存在（不推删除），重复拉取不能把它插回来
        val tombstone = local(updatedAt = 2_000).apply { deleted = true }
        val vault = Vault(items = mutableListOf(tombstone))
        val report = BwMerge.apply(vault, pull(remote(), revisions = mapOf(bwId to 5_000)))
        assertEquals(1, report.keptDeleted)
        assertEquals(0, report.created)
        assertEquals(1, vault.items.size)
        assertTrue(vault.items.single().deleted)
    }

    @Test
    fun `claiming a local twin merges the remote fields that local lacks`() {
        // 本地有同标题+账号+密码的条目（没有 bwId）：认领时要补进远端的 TOTP/备注/URL/收藏，
        // 且不能 touch()——否则本地永远「较新」，远端字段再也进不来
        val item = VaultItem(
            id = "local-3", type = "password", title = "站点",
            createdAt = 500, updatedAt = 1_000,
            fields = mutableMapOf("username" to "u", "password" to "old-pw"),
        )
        val vault = Vault(items = mutableListOf(item))
        val remoteItem = remote(notes = "远端备注", favorite = true, tags = listOf("工作"))
        remoteItem.fields["url"] = "https://example.com"
        remoteItem.fields["totpSecret"] = "JBSWY3DPEHPK3PXP"

        val report = BwMerge.apply(vault, pull(remoteItem, revisions = mapOf(bwId to 5_000)))

        assertEquals(1, report.updated)
        val got = vault.items.single()
        assertEquals(bwId, got.fields["bwId"])
        assertEquals("远端备注", got.fields["notes"])
        assertEquals("https://example.com", got.fields["url"])
        assertEquals("JBSWY3DPEHPK3PXP", got.fields["totpSecret"])
        assertTrue(got.favorite)
        assertEquals(listOf("工作"), got.tags)
        assertEquals(1_000L, got.updatedAt) // 认领不刷新时间，后续远端更新还能进来

        // 再拉一次：内容一致，不再产生更新或历史
        val second = BwMerge.apply(vault, pull(remoteItem, revisions = mapOf(bwId to 5_000)))
        assertEquals(1, second.unchanged)
        assertEquals(0, second.updated)
    }

    @Test
    fun `a genuinely newer remote revision replaces the local item`() {
        val item = local(updatedAt = 1_000, password = "old-pw", favorite = false)
        val vault = Vault(items = mutableListOf(item))
        val report = BwMerge.apply(
            vault,
            pull(remote(password = "new-pw", favorite = true), revisions = mapOf(bwId to 5_000)),
        )

        assertEquals(1, report.updated)
        val got = vault.items.single()
        assertEquals("local-1", got.id) // 保留本地 id，冲突副本/附件引用不受影响
        assertEquals("new-pw", got.fields["password"])
        assertTrue(got.favorite)
    }

    @Test
    fun `local tags survive when bitwarden has no folder`() {
        // Bitwarden 的文件夹只是一个标签位；我们推送时不建文件夹，拉回来是空标签。
        // 用空标签覆盖会让「生产环境」这类本地标签在一次 ⟳ 后消失。
        val item = local(updatedAt = 1_000, tags = listOf("生产环境", "旧域名"))
        val vault = Vault(items = mutableListOf(item))
        BwMerge.apply(vault, pull(remote(password = "new-pw", tags = emptyList()), revisions = mapOf(bwId to 5_000)))
        assertEquals(listOf("生产环境", "旧域名"), vault.items.single().tags)
    }

    @Test
    fun `a folder from bitwarden replaces local tags`() {
        val item = local(updatedAt = 1_000, tags = listOf("本地标签"))
        val vault = Vault(items = mutableListOf(item))
        BwMerge.apply(vault, pull(remote(password = "new-pw", tags = listOf("工作")), revisions = mapOf(bwId to 5_000)))
        assertEquals(listOf("工作"), vault.items.single().tags)
    }

    @Test
    fun `a local item without bwId is claimed instead of duplicated`() {
        val item = VaultItem(
            id = "local-2", type = "password", title = "站点",
            updatedAt = 1_000,
            fields = mutableMapOf("username" to "u", "password" to "old-pw"),
        )
        val vault = Vault(items = mutableListOf(item))
        val report = BwMerge.apply(vault, pull(remote()))

        assertEquals(0, report.created)
        assertEquals(1, report.updated)
        assertEquals(1, vault.items.size)
        assertEquals(bwId, vault.items.single().fields["bwId"])
    }

    @Test
    fun `a remote-only item is created once and not again on the next pull`() {
        val vault = Vault()
        val first = BwMerge.apply(vault, pull(remote(password = "pw"), revisions = mapOf(bwId to 1_000)))
        assertEquals(1, first.created)
        val second = BwMerge.apply(vault, pull(remote(password = "pw"), revisions = mapOf(bwId to 1_000)))
        assertEquals(0, second.created)
        assertEquals(1, second.unchanged)
        assertEquals(1, vault.items.size)
    }

    @Test
    fun `bookkeeping history does not make every pull look like a change`() {
        // 本地 fields 里带着 history（Bitwarden 里没有这个字段）。把它算进内容比较的话，
        // 每按一次 ⟳ 都会生成一条「被 Bitwarden 更新覆盖」，再下一次又变成「本地修改更晚」。
        val item = local(updatedAt = 1_000)
        History.record(item.fields, "修改密码", "older-pw")
        item.fields["history"] = History.encode(
            History.parse(item.fields["history"]) + com.passvault.app.data.HistoryEntry(1_000L, "同步到 Bitwarden"),
        )
        val before = History.parse(item.fields["history"]).size
        assertEquals(1, before)
        val vault = Vault(items = mutableListOf(item))
        repeat(3) {
            val report = BwMerge.apply(vault, pull(remote(), revisions = mapOf(bwId to 5_000)))
            assertEquals(1, report.unchanged)
        }
        assertEquals(before, History.parse(vault.items.single().fields["history"]).size)
        assertEquals(0, BwMerge.apply(vault, pull(remote(), revisions = mapOf(bwId to 5_000))).updated)
    }

    @Test
    fun `a replaced item keeps the local history trail`() {
        val item = local(updatedAt = 1_000)
        // 固定时间戳：History.record 用的是当前墙钟，和用例里的合成 revisionDate 不可比
        item.fields["history"] = History.encode(
            listOf(com.passvault.app.data.HistoryEntry(900L, "修改密码", "even-older-pw")),
        )
        val vault = Vault(items = mutableListOf(item))
        BwMerge.apply(vault, pull(remote(password = "new-pw"), revisions = mapOf(bwId to 5_000)))
        val got = vault.items.single()
        assertEquals("new-pw", got.fields["password"])
        val actions = History.parse(got.fields["history"]).map { it.a }
        assertEquals(listOf("修改密码"), actions)
        assertTrue(History.parse(got.fields["history"]).none { it.a != "修改密码" })
    }

    @Test
    fun `a note's derived isMarkdown field does not look like a change`() {
        // KDBX 解码会给笔记补 isMarkdown=1，Bitwarden 里没有这个字段
        val note = VaultItem(
            id = "n1", type = "note", title = "笔记", updatedAt = 1_000,
            fields = mutableMapOf("bwId" to bwId, "content" to "正文", "isMarkdown" to "1"),
        )
        val remoteNote = VaultItem(
            id = "mapped-n", type = "note", title = "笔记",
            fields = mutableMapOf("bwId" to bwId, "content" to "正文"),
        )
        val vault = Vault(items = mutableListOf(note))
        val report = BwMerge.apply(vault, pull(remoteNote, revisions = mapOf(bwId to 5_000)))
        assertEquals(1, report.unchanged)
        assertEquals(0, report.updated)
        assertEquals("1", vault.items.single().fields["isMarkdown"])
    }

    @Test
    fun `an untimed remote change still wins so nothing is silently dropped`() {
        // 服务器没给 revisionDate 时无法比较新旧，按原行为采用远端
        val item = local(updatedAt = 9_000, password = "local-pw")
        val vault = Vault(items = mutableListOf(item))
        val report = BwMerge.apply(vault, pull(remote(password = "remote-pw")))
        assertEquals(1, report.updated)
        assertEquals("remote-pw", vault.items.single().fields["password"])
    }

    private fun note(id: String, title: String = "服务器笔记", content: String = "正文", bwId: String? = null) =
        VaultItem(
            id = id, type = "note", title = title, updatedAt = 1_000,
            fields = (mutableMapOf("content" to content) + (bwId?.let { mapOf("bwId" to it) } ?: emptyMap())).toMutableMap(),
        )

    @Test
    fun `bw bookkeeping flags do not look like a change`() {
        // bwDirty / bwDeleted 只是本地记账字段，Bitwarden 里没有，不能被当成内容改动
        val item = local(updatedAt = 1_000).apply { fields["bwDirty"] = "1" }
        val vault = Vault(items = mutableListOf(item))
        val report = BwMerge.apply(vault, pull(remote(), revisions = mapOf(bwId to 5_000)))
        assertEquals(1, report.unchanged)
        assertEquals(0, report.updated)
        assertEquals("1", vault.items.single().fields["bwDirty"])
    }

    @Test
    fun `an identical local note is claimed instead of duplicated`() {
        // 笔记不再每次拉取都新增一份：本地已有同标题+同正文的笔记时直接认领
        val vault = Vault(items = mutableListOf(note("local-note", content = "第一行\n第二行")))
        val report = BwMerge.apply(
            vault,
            pull(note("mapped-1", content = "第一行\n第二行", bwId = "c2"), revisions = mapOf("c2" to 5_000)),
        )
        assertEquals(0, report.created)
        assertEquals(1, report.updated)
        assertEquals(1, vault.items.size)
        assertEquals("c2", vault.items.single().fields["bwId"])

        // 再拉一次：不变、不重复
        val again = BwMerge.apply(
            vault,
            pull(note("mapped-2", content = "第一行\n第二行", bwId = "c2"), revisions = mapOf("c2" to 5_000)),
        )
        assertEquals(1, again.unchanged)
        assertEquals(0, again.created)
        assertEquals(1, vault.items.size)
    }

    @Test
    fun `note twins tolerate trailing whitespace and line endings`() {
        val vault = Vault(items = mutableListOf(note("local-note", content = "第一行\r\n第二行\n")))
        val report = BwMerge.apply(vault, pull(note("mapped-1", content = "第一行\n第二行", bwId = "c2")))
        assertEquals(0, report.created)
        assertEquals(1, vault.items.size)
        assertEquals("c2", vault.items.single().fields["bwId"])
    }

    @Test
    fun `a note with same title but different content is not claimed`() {
        val vault = Vault(items = mutableListOf(note("local-note", content = "本地内容")))
        val report = BwMerge.apply(vault, pull(note("mapped-1", content = "Bitwarden 的内容", bwId = "c2")))
        assertEquals(1, report.created)
        assertEquals(2, vault.items.size)
    }

    @Test
    fun `an already pulled duplicate note is collapsed and keeps local extras`() {
        // 旧版本拉取时笔记不会认领，本机留着「本地原件 + 带 bwId 的拉取副本」两份。
        // 再次拉取时要把它们合并成一份：保留带 bwId 的那份，本地副本独有的字段/标签并过去，副本进回收站
        val linked = note("pulled", content = "地址: https://x", bwId = "c3")
        val localDup = note("original", content = "地址: https://x").apply {
            updatedAt = 900
            entries.add(FieldEntry("本机备注", "keep me", false))
            tags = listOf("基础设施")
        }
        val vault = Vault(items = mutableListOf(linked, localDup))
        val report = BwMerge.apply(vault, pull(note("mapped-1", content = "地址: https://x", bwId = "c3")))

        assertEquals(1, report.mergedDuplicates)
        val alive = vault.items.filter { !it.deleted }
        assertEquals(1, alive.size)
        assertEquals("pulled", alive.single().id)
        assertEquals("keep me", alive.single().entries.first { it.key == "本机备注" }.value)
        assertEquals(listOf("基础设施"), alive.single().tags)
        assertEquals(true, vault.items.first { it.id == "original" }.deleted)

        // 再拉一次不会再数重复，也不会复活
        val again = BwMerge.apply(vault, pull(note("mapped-2", content = "地址: https://x", bwId = "c3")))
        assertEquals(0, again.mergedDuplicates)
        assertEquals(1, vault.items.count { !it.deleted })
    }
}
