package com.passvault.app

import com.passvault.app.data.NoteDraftFiles
import com.passvault.app.data.Vault
import com.passvault.app.data.VaultItem
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 笔记媒体清理：notes 目录下的图片/附件，被未删除的笔记或「正在编辑的草稿」引用时保留。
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

    private fun orphans(item: VaultItem = saved, draft: NoteDraftFiles? = null): Set<String> =
        App.orphanNoteFiles(
            Vault(items = mutableListOf(item)),
            files,
            draft?.referencedAttachments().orEmpty(),
            draft?.referencedImages().orEmpty(),
        )

    @Test
    fun `unreferenced media is removed and unrelated files are kept`() {
        assertEquals(setOf("orphan.png", "att-orphan", "draft.png", "att-draft"), orphans())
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
    fun `deleted notes no longer keep their media`() {
        val trashed = saved.copy(deleted = true)
        assertEquals(setOf("kept.png", "att-kept", "draft.png", "att-draft", "orphan.png", "att-orphan"), orphans(trashed))
    }
}
