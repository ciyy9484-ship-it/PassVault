package com.passvault.app

import android.content.ContextWrapper
import com.passvault.app.data.KdbxVault
import com.passvault.app.data.NoteAtts
import com.passvault.app.data.NoteDraftFiles
import com.passvault.app.data.Vault
import com.passvault.app.data.VaultItem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * 笔记媒体清理：notes 目录下的图片/附件，被任何笔记（含回收站墓碑）或「正在编辑的草稿」引用时保留。
 * 之前清理不认草稿：编辑笔记时另一次保存/同步会把刚插入、还没保存的图片直接删掉。
 */
class NoteMediaGcTest {

    private val saved = VaultItem(
        id = "n",
        type = "note",
        fields = mutableMapOf(
            "content" to "![](monica-image://kept)",
            "atts" to """[{"id":"kept","name":"a.pdf"}]""",
        ),
    )

    private val files = listOf(
        "kept.png", "att-kept", // 被已保存的笔记引用
        "draft.png", "att-draft", // 只被草稿引用
        "orphan.png", "att-orphan", // 没人引用
        ".nomedia", "readme.txt", // 不是媒体文件，永远不动
    )

    private val tempDir: File = File(System.getProperty("java.io.tmpdir"), "pv-note-media-gc-${System.nanoTime()}")

    @Before
    fun setUp() {
        // KdbxVault.encode 读取附件时直接取 App.appContext；单测给个指向临时目录的最小 Context。
        val ctx = object : ContextWrapper(null) {
            override fun getFilesDir(): File = tempDir
        }
        val field = App::class.java.getDeclaredField("appContext")
        field.isAccessible = true
        field.set(App, ctx)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun orphans(item: VaultItem = saved, draft: NoteDraftFiles? = null, names: List<String> = files): Set<String> =
        App.orphanNoteFiles(
            Vault(items = mutableListOf(item)),
            names,
            draft?.referencedAttachments().orEmpty(),
            draft?.referencedImages().orEmpty(),
        )

    @Test
    fun `unreferenced media is removed and unrelated files are kept`() {
        assertEquals(setOf("orphan.png", "att-orphan", "draft.png", "att-draft"), orphans())
    }

    @Test
    fun `media ids with dots or spaces are matched after the same file name sanitizing`() {
        // 外部 KDBX/手工构造的图片、附件 id 可含点/空格（如 img-1、att-file.1:doc.pdf）；
        // 落盘文件名会把非 [A-Za-z0-9_-] 字符替换成 _，GC 必须同样清洗后再比，否则把仍在引用的媒体当孤儿删掉。
        val item = VaultItem(
            id = "n2",
            type = "note",
            fields = mutableMapOf(
                "content" to "![](monica-image://img.1) ![](monica-image://img.2)",
                "atts" to """[{"id":"file.1","name":"a.pdf"},{"id":"att 2","name":"b.pdf"}]""",
            ),
        )
        val names = listOf("img_1.png", "img_2.png", "att-file_1", "att-att_2", "orphan.png", "att-orphan")
        assertEquals(setOf("orphan.png", "att-orphan"), orphans(item = item, names = names))
    }

    @Test
    fun `media staged by the open draft survives`() {
        val draft = NoteDraftFiles(originalAttachments = setOf("kept"), originalImages = setOf("kept")).apply {
            stageImage("draft")
            stageAttachment("draft")
        }
        // 另一次保存 / 同步触发的清理不能动草稿刚加的文件
        assertEquals(setOf("orphan.png", "att-orphan"), orphans(draft = draft))
    }

    @Test
    fun `media removed in the draft is kept until the note is saved`() {
        val draft = NoteDraftFiles(originalAttachments = setOf("kept"), originalImages = setOf("kept")).apply {
            removeImage("kept")
            removeAttachment("kept")
        }
        // 草稿里删掉了但还没保存：已保存的笔记仍引用这些文件，不能删
        assertEquals(setOf("orphan.png", "att-orphan", "draft.png", "att-draft"), orphans(draft = draft))
    }

    @Test
    fun `deleted note media survives kdbx sync and restore until purge`() {
        val trashed = saved.copy(deleted = true, updatedAt = 2_000)
        val encoded = KdbxVault.encode(Vault(items = mutableListOf(trashed)), "fixture-key")
        val remote = KdbxVault.decode(encoded, "fixture-key").items.single()

        // 删除后同步：墓碑条目与图片/附件引用原样保留，媒体不能被 GC 当成孤儿。
        assertEquals(true, remote.deleted)
        assertEquals(saved.fields["content"], remote.fields["content"])
        assertEquals(saved.fields["atts"], remote.fields["atts"])
        assertEquals("kept", KdbxVault.extractImageIds(remote.fields["content"].orEmpty()).single())
        assertEquals("kept", NoteAtts.parse(remote.fields["atts"]).single().id)
        assertEquals(setOf("draft.png", "att-draft", "orphan.png", "att-orphan"), orphans(remote))

        // 从回收站恢复：引用仍在，媒体继续保留。
        val restored = remote.copy(deleted = false, updatedAt = 3_000)
        assertEquals("kept", KdbxVault.extractImageIds(restored.fields["content"].orEmpty()).single())
        assertEquals("kept", NoteAtts.parse(restored.fields["atts"]).single().id)
        assertEquals(setOf("draft.png", "att-draft", "orphan.png", "att-orphan"), orphans(restored))

        // purgeDeleted 移除 tombstone 后，下一轮 GC 才把它的媒体列为孤儿。
        assertEquals(setOf("kept.png", "att-kept", "draft.png", "att-draft", "orphan.png", "att-orphan"),
            App.orphanNoteFiles(Vault(), files))
    }
}
