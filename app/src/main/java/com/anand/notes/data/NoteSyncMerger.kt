package com.anand.notes.data

/**
 * Applies last-write-wins for ordinary edits and keeps deletion markers until they have been
 * written into the shared Drive snapshot. A permanent marker always beats a live copy.
 */
object NoteSyncMerger {
    const val TRASH_RETENTION_MILLIS = 7L * 24L * 60L * 60L * 1000L

    fun merge(
        local: List<NoteEntity>,
        remote: List<NoteEntity>,
        remoteSupportsPhotoAttachments: Boolean,
        now: Long = System.currentTimeMillis()
    ): List<NoteEntity> {
        val merged = LinkedHashMap<String, NoteEntity>()
        remote.map { normalize(it, now) }.forEach { remoteNote ->
            val existing = merged[remoteNote.id]
            merged[remoteNote.id] = when {
                existing == null -> remoteNote
                existing.isPermanentlyDeleted -> existing
                remoteNote.isPermanentlyDeleted -> remoteNote
                remoteNote.updatedAt >= existing.updatedAt -> remoteNote
                else -> existing
            }
        }

        local.map { normalize(it, now) }.forEach { localNote ->
            val remoteNote = merged[localNote.id]
            merged[localNote.id] = when {
                remoteNote == null -> localNote
                remoteNote.isPermanentlyDeleted || localNote.isPermanentlyDeleted -> {
                    val tombstone = if (localNote.isPermanentlyDeleted) localNote else remoteNote
                    tombstone.copy(updatedAt = maxOf(localNote.updatedAt, remoteNote.updatedAt))
                }
                localNote.updatedAt >= remoteNote.updatedAt -> localNote
                !remoteSupportsPhotoAttachments &&
                    !hasPhotoUris(remoteNote.imageUris) &&
                    hasPhotoUris(localNote.imageUris) ->
                    remoteNote.copy(imageUris = localNote.imageUris)
                else -> remoteNote
            }
        }

        return merged.values.sortedByDescending { it.updatedAt }
    }

    private fun normalize(note: NoteEntity, now: Long): NoteEntity {
        val cutoff = now - TRASH_RETENTION_MILLIS
        val expired = note.isDeleted && note.deletedAt > 0L && note.deletedAt <= cutoff
        if (!note.isPermanentlyDeleted && !expired) return note

        return note.copy(
            title = "",
            content = "",
            deletedAt = note.deletedAt.takeIf { it > 0L } ?: now,
            isDeleted = true,
            isArchived = false,
            isPermanentlyDeleted = true,
            isPinned = false,
            isStarred = false,
            category = "General",
            imageUris = "[]",
            updatedAt = if (expired) maxOf(note.updatedAt, now) else note.updatedAt
        )
    }

    // imageUris is always written as a compact JSON array by this app's editor.
    // Avoid Android's framework org.json implementation here so the merge policy
    // remains directly testable in local JVM unit tests.
    private fun hasPhotoUris(value: String): Boolean {
        val encoded = value.trim()
        return encoded.length > 2 && encoded.startsWith("[") && encoded.endsWith("]")
    }
}
