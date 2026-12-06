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
        // 远端旧值无条件获胜。现在按 updatedAt 判断：本地更晚就保留。
        val item = local(updatedAt = 9_000, extraFields = mapOf("notes" to "本地新备注"))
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
        History.record(item.fields, BwMerge.PUSH_ACTION)
        val before = History.parse(item.fields["history"]).size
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
        assertTrue(actions.contains("修改密码"))
        assertTrue(actions.contains("被 Bitwarden 更新覆盖"))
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
        // 服务器没给 revisionDate 时无法比较新旧，按原行为采用远端（本地改动会体现为一条历史记录）
        val item = local(updatedAt = 9_000, password = "local-pw")
        val vault = Vault(items = mutableListOf(item))
        val report = BwMerge.apply(vault, pull(remote(password = "remote-pw")))
        assertEquals(1, report.updated)
        assertEquals("remote-pw", vault.items.single().fields["password"])
    }
}
