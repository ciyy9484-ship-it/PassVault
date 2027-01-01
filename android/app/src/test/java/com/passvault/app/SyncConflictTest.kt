package com.passvault.app

import com.passvault.app.data.Vault
import com.passvault.app.data.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncConflictTest {

    private val id = "11111111-1111-1111-1111-111111111111"

    private fun item(
        updatedAt: Long = 1000,
        deleted: Boolean = false,
        username: String = "old-user",
        password: String = "old-pass",
    ) = VaultItem(
        id = id,
        type = "password",
        title = "站点",
        updatedAt = updatedAt,
        createdAt = 1000,
        deleted = deleted,
        fields = mutableMapOf("username" to username, "password" to password),
    )

    private fun baseOf(item: VaultItem): Map<String, String> =
        App.baseHashes(Vault(items = mutableListOf(item)))

    @Test
    fun `both sides edited same item keeps a conflict copy`() {
        val base = item()
        val local = item(updatedAt = 2000, password = "local-pass")
        val remote = item(updatedAt = 3000, username = "remote-user")
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(local)),
            Vault(items = mutableListOf(remote)),
            baseOf(base),
        ).first
        assertEquals(2, merged.items.size)
        val winner = merged.items.first { it.fields["username"] == "remote-user" }
        assertEquals("old-pass", winner.fields["password"])
        val copy = merged.items.first { it.title.contains("冲突副本") }
        assertEquals(id, copy.fields["conflictOf"])
        assertEquals("local-pass", copy.fields["password"])
    }

    @Test
    fun `only remote edit is applied without a copy`() {
        val base = item()
        val local = item()
        val remote = item(updatedAt = 2000, username = "remote-user")
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(local)),
            Vault(items = mutableListOf(remote)),
            baseOf(base),
        ).first
        assertEquals(1, merged.items.size)
        assertEquals("remote-user", merged.items.single().fields["username"])
    }

    @Test
    fun `remote delete removes an unchanged local item`() {
        val base = item()
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(item())),
            Vault(items = mutableListOf()),
            baseOf(base),
        ).first
        assertEquals(0, merged.items.size)
    }

    @Test
    fun `remote delete does not lose a locally edited item`() {
        val base = item()
        val local = item(updatedAt = 2000, password = "new-pass")
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(local)),
            Vault(items = mutableListOf()),
            baseOf(base),
        ).first
        assertEquals(1, merged.items.size)
        assertEquals("new-pass", merged.items.single().fields["password"])
    }

    @Test
    fun `local delete propagates when remote is unchanged`() {
        val base = item()
        val tombstone = item(updatedAt = 2000, deleted = true)
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(tombstone)),
            Vault(items = mutableListOf(item())),
            baseOf(base),
        ).first
        assertEquals(1, merged.items.size)
        assertTrue(merged.items.single().deleted)
    }

    @Test
    fun `remote edit wins over local delete`() {
        val base = item()
        val tombstone = item(updatedAt = 2000, deleted = true)
        val remote = item(updatedAt = 3000, password = "remote-new")
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(tombstone)),
            Vault(items = mutableListOf(remote)),
            baseOf(base),
        ).first
        assertEquals(1, merged.items.size)
        assertEquals("remote-new", merged.items.single().fields["password"])
        assertTrue(!merged.items.single().deleted)
    }

    @Test
    fun `re-merging the same conflict does not add a second copy`() {
        val base = item()
        val remote = item(updatedAt = 3000, username = "remote-user")
        val first = App.mergeVaults(
            Vault(items = mutableListOf(item(updatedAt = 2000, password = "local-pass"))),
            Vault(items = mutableListOf(remote)),
            baseOf(base),
        ).first
        // 第一次合并后上传失败（或 412 后重新合并）：本地带着冲突副本、基线没变，同一个远端版本再次冲突
        val second = App.mergeVaults(first, Vault(items = mutableListOf(remote)), baseOf(base)).first
        assertEquals(first.items.size, second.items.size)
        assertEquals(1, second.items.count { it.fields[App.CONFLICT_OF] != null })
        assertEquals("local-pass", second.items.single { it.fields[App.CONFLICT_OF] != null }.fields["password"])
    }

    @Test
    fun `re-merging a conflict lost by the remote side does not add a second copy`() {
        val base = item()
        val localWins = item(updatedAt = 5000, password = "local-pass")
        val first = App.mergeVaults(
            Vault(items = mutableListOf(localWins)),
            Vault(items = mutableListOf(item(updatedAt = 3000, username = "remote-user"))),
            baseOf(base),
        ).first
        assertEquals(2, first.items.size)
        val second = App.mergeVaults(
            first,
            Vault(items = mutableListOf(item(updatedAt = 3000, username = "remote-user"))),
            baseOf(base),
        ).first
        assertEquals(2, second.items.size)
    }

    @Test
    fun `a different losing version still gets its own copy`() {
        val base = item()
        val remote = item(updatedAt = 3000, username = "remote-user")
        val first = App.mergeVaults(
            Vault(items = mutableListOf(item(updatedAt = 2000, password = "local-pass"))),
            Vault(items = mutableListOf(remote)),
            baseOf(base),
        ).first
        // 用户之后又把这条改成别的内容，再次和同一个远端版本冲突：内容不同，各留一份
        val winner = first.items.single { it.fields[App.CONFLICT_OF] == null }
        val edited = winner.copy(fields = mutableMapOf("username" to winner.fields["username"]!!, "password" to "local-pass-2"), updatedAt = 6000)
        val localAgain = Vault(items = (mutableListOf(edited) + first.items.filter { it.fields[App.CONFLICT_OF] != null }).toMutableList())
        val second = App.mergeVaults(
            localAgain,
            Vault(items = mutableListOf(remote)),
            baseOf(base),
        ).first
        assertEquals(2, second.items.count { it.fields[App.CONFLICT_OF] != null })
    }

    @Test
    fun `an older backup never replaces newer local items`() {
        val current = item(updatedAt = 3000, password = "new-pass")
        val backup = item(updatedAt = 1000, password = "old-pass")
        val local = Vault(items = mutableListOf(current))
        // 导入文件不是同步对端，必须走「无基线」合并：本地较新的内容保留
        val merged = App.mergeVaults(local, Vault(items = mutableListOf(backup))).first
        assertEquals("new-pass", merged.items.single().fields["password"])
        // 只存在于备份里的条目照常补回
        val onlyInBackup = VaultItem(
            id = "22222222-2222-2222-2222-222222222222", type = "password", title = "仅备份里有",
            updatedAt = 1000, fields = mutableMapOf("password" to "x"),
        )
        val withExtra = App.mergeVaults(local, Vault(items = mutableListOf(backup, onlyInBackup))).first
        assertEquals(setOf(current.id, onlyInBackup.id), withExtra.items.map { it.id }.toSet())
        assertEquals("new-pass", withExtra.items.single { it.id == current.id }.fields["password"])
    }

    @Test
    fun `a remote entry that failed to parse is not treated as a remote delete`() {
        // 远端 KDBX 解析时这条损坏被跳过（remote 里没有它，但 id 在 skippedRemoteIds 里）：
        // 本地条目和附件必须原样保留，绝不能跟随删除。
        val local = item(updatedAt = 2000, password = "keep-me")
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(local)),
            Vault(items = mutableListOf()),
            baseOf(item()),
            skippedRemoteIds = setOf(id),
        ).first
        assertEquals(1, merged.items.size)
        assertEquals("keep-me", merged.items.single().fields["password"])
        assertFalse(merged.items.single().deleted)
    }

    @Test
    fun `a locally deleted item whose remote twin failed to parse stays deleted`() {
        // 本地已删（墓碑）、远端解析失败：本地墓碑仍是最新状态，保持删除
        val tombstone = item(updatedAt = 2000, deleted = true)
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(tombstone)),
            Vault(items = mutableListOf()),
            baseOf(item()),
            skippedRemoteIds = setOf(id),
        ).first
        assertEquals(1, merged.items.size)
        assertTrue(merged.items.single().deleted)
    }
    @Test
    fun `412 retry does not create a false conflict after consecutive remote edits`() {
        val base = item()
        val local = item()
        val r1 = item(updatedAt = 3000, username = "remote-1")
        val r2 = item(updatedAt = 4000, username = "remote-2")
        val session = App.SyncMergeSession(baseOf(base))
        val first = session.merge(Vault(items = mutableListOf(local)), Vault(items = mutableListOf(r1)))
        assertEquals(1, first.items.size)
        assertEquals("remote-1", first.items.single().fields["username"])

        val retried = session.merge(first, Vault(items = mutableListOf(r2)))
        assertEquals(1, retried.items.size)
        assertEquals(0, retried.items.count { it.fields[App.CONFLICT_OF] != null })
        assertEquals("remote-2", retried.items.single().fields["username"])
    }

    @Test
    fun `412 retry keeps locally added items that were never uploaded`() {
        val base = item()
        val localNew = item(updatedAt = 2000, password = "new-local").copy(
            id = "33333333-3333-3333-3333-333333333333",
            title = "本地新增",
        )
        val local = Vault(items = mutableListOf(item(), localNew))
        val r1 = item(updatedAt = 3000, username = "remote-1")
        val r2 = item(updatedAt = 4000, username = "remote-2")
        val session = App.SyncMergeSession(baseOf(base))
        val first = session.merge(local, Vault(items = mutableListOf(r1)))
        assertTrue(first.items.any { it.id == localNew.id && it.fields["password"] == "new-local" })

        val retried = session.merge(first, Vault(items = mutableListOf(r2)))
        assertEquals(2, retried.items.size)
        val kept = retried.items.single { it.id == localNew.id }
        assertEquals("new-local", kept.fields["password"])
        assertFalse(kept.deleted)
    }

    @Test
    fun `412 retry applies a remote edit that changes back to the baseline value`() {
        val base = item()
        val local = item()
        val r1 = item(updatedAt = 3000, username = "remote-1")
        val r2 = item(updatedAt = 4000, username = "old-user")
        val session = App.SyncMergeSession(baseOf(base))
        val first = session.merge(Vault(items = mutableListOf(local)), Vault(items = mutableListOf(r1)))
        assertEquals("remote-1", first.items.single().fields["username"])

        val retried = session.merge(first, Vault(items = mutableListOf(r2)))
        assertEquals(1, retried.items.size)
        assertEquals(0, retried.items.count { it.fields[App.CONFLICT_OF] != null })
        assertEquals("old-user", retried.items.single().fields["username"])
    }

    @Test
    fun `412 retry still creates one conflict copy for a genuine both-sides edit`() {
        val base = item()
        val localEdited = item(updatedAt = 2000, password = "local-pass")
        val r0 = item()
        val r1 = item(updatedAt = 3000, username = "remote-user")
        val session = App.SyncMergeSession(baseOf(base))
        val first = session.merge(Vault(items = mutableListOf(localEdited)), Vault(items = mutableListOf(r0)))
        assertEquals(1, first.items.size)
        assertEquals("local-pass", first.items.single().fields["password"])

        val retried = session.merge(first, Vault(items = mutableListOf(r1)))
        assertEquals(2, retried.items.size)
        assertEquals(1, retried.items.count { it.fields[App.CONFLICT_OF] != null })
        val winner = retried.items.single { it.fields[App.CONFLICT_OF] == null }
        assertEquals("remote-user", winner.fields["username"])
        val copy = retried.items.single { it.fields[App.CONFLICT_OF] != null }
        assertEquals("local-pass", copy.fields["password"])
    }

    @Test
    fun `412 retry keeps an existing conflict copy without duplicating it`() {
        val base = item()
        val localEdited = item(updatedAt = 2000, password = "local-pass")
        val remoteEdited = item(updatedAt = 3000, username = "remote-user")
        val session = App.SyncMergeSession(baseOf(base))
        val first = session.merge(
            Vault(items = mutableListOf(localEdited)),
            Vault(items = mutableListOf(remoteEdited)),
        )
        assertEquals(2, first.items.size)
        assertEquals(1, first.items.count { it.fields[App.CONFLICT_OF] != null })

        val retried = session.merge(first, Vault(items = mutableListOf(remoteEdited)))
        assertEquals(2, retried.items.size)
        assertEquals(1, retried.items.count { it.fields[App.CONFLICT_OF] != null })
        assertEquals("local-pass", retried.items.single { it.fields[App.CONFLICT_OF] != null }.fields["password"])
    }

    @Test
    fun `412 retry honors skipped remote ids when preserving local items`() {
        val base = item()
        val local = item(updatedAt = 2000, password = "keep-me")
        val session = App.SyncMergeSession(baseOf(base))
        // 远端两次解析都跳过该条目：不能把它当成远端删除
        val first = session.merge(
            Vault(items = mutableListOf(local)),
            Vault(items = mutableListOf()),
            skippedRemoteIds = setOf(id),
        )
        val retried = session.merge(first, Vault(items = mutableListOf()), skippedRemoteIds = setOf(id))
        assertEquals(1, retried.items.size)
        assertEquals("keep-me", retried.items.single().fields["password"])
        assertFalse(retried.items.single().deleted)
    }

    @Test
    fun `conflict copy keeps only password history like the extension`() {
        val legacy = """[{"t":1,"a":"修改密码","old":null,"x":1},{"t":2,"a":"修改密码"},{"t":3,"a":"同步覆盖","old":"y"}]"""
        val base = item().copy(fields = mutableMapOf("username" to "old-user", "password" to "old-pass", "history" to legacy))
        val local = item(updatedAt = 2000, password = "local-pass")
            .copy(fields = mutableMapOf("username" to "old-user", "password" to "local-pass", "history" to legacy))
        val remote = item(updatedAt = 3000, username = "remote-user")
            .copy(fields = mutableMapOf("username" to "remote-user", "password" to "old-pass", "history" to legacy))
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(local)),
            Vault(items = mutableListOf(remote)),
            baseOf(base),
        ).first
        val copy = merged.items.single { it.fields[App.CONFLICT_OF] != null }
        assertEquals("""[{"t":1,"a":"修改密码"},{"t":2,"a":"修改密码"}]""", copy.fields["history"])
    }

    @Test
    fun `a different remote vault with no baseline overlap keeps every local item`() {
        val localA = item()
        val localB = item().copy(id = "22222222-2222-2222-2222-222222222222", title = "另一个站点")
        val remoteNew = item().copy(id = "33333333-3333-3333-3333-333333333333", title = "远端新库条目")
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(localA, localB)),
            Vault(items = mutableListOf(remoteNew)),
            baseOf(localA) + App.baseHashes(Vault(items = mutableListOf(localB))),
        ).first
        assertEquals(3, merged.items.size)
        assertTrue(merged.items.any { it.id == localA.id })
        assertTrue(merged.items.any { it.id == localB.id })
        assertTrue(merged.items.any { it.id == remoteNew.id })
    }

    @Test
    fun `a replaced remote vault still follows real deletes when the remote shares baseline ids`() {
        val base = item()
        val merged = App.mergeVaults(
            Vault(items = mutableListOf(item())),
            Vault(items = mutableListOf(item().copy(id = "44444444-4444-4444-4444-444444444444"))),
            baseOf(base),
        ).first
        // 远端只剩一条全新条目、基线里的 id 一个都不在：按换库处理，本地条目保留
        assertEquals(2, merged.items.size)
        assertTrue(merged.items.any { it.id == id })
    }
}
