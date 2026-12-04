package com.passvault.app.data

/** Tracks note media changes separately from the editor's mutable draft. */
internal class NoteDraftFiles(
    private val originalAttachments: Set<String>,
    private val originalImages: Set<String>,
) {
    private val stagedAttachments = linkedSetOf<String>()
    private val stagedImages = linkedSetOf<String>()
    private val removedAttachments = linkedSetOf<String>()
    private val removedImages = linkedSetOf<String>()

    fun stageAttachment(id: String) { stagedAttachments += id }
    fun stageImage(id: String) { stagedImages += id }

    /** 草稿仍在引用的媒体：原有的 + 本次新增的。保存前它们还没写进任何条目，不能当成孤儿清掉 */
    fun referencedAttachments(): Set<String> = originalAttachments + stagedAttachments
    fun referencedImages(): Set<String> = originalImages + stagedImages

    fun removeAttachment(id: String) {
        if (id in originalAttachments) removedAttachments += id
    }

    fun removeImage(id: String) {
        if (id in originalImages) removedImages += id
    }

    fun finish(
        saved: Boolean,
        finalAttachments: Set<String>,
        finalImages: Set<String>,
        sharedAttachments: Set<String> = emptySet(),
        sharedImages: Set<String> = emptySet(),
    ): NoteMediaCleanup {
        val attachments = if (saved) {
            (removedAttachments + (originalAttachments - finalAttachments) + (stagedAttachments - finalAttachments)) - finalAttachments
        } else stagedAttachments.toSet()
        val images = if (saved) {
            (removedImages + (originalImages - finalImages) + (stagedImages - finalImages)) - finalImages
        } else stagedImages.toSet()
        stagedAttachments.clear()
        stagedImages.clear()
        removedAttachments.clear()
        removedImages.clear()
        return NoteMediaCleanup(attachments - sharedAttachments, images - sharedImages)
    }
}

internal data class NoteMediaCleanup(val attachmentIds: Set<String>, val imageIds: Set<String>)
