package com.anand.notes.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteSyncMergerTest {
    private val now = 2_000_000_000L

    @Test
    fun expiredTrashBecomesContentFreeDeletionMarker() {
        val expired = note(
            updatedAt = now - NoteSyncMerger.TRASH_RETENTION_MILLIS - 10,
            isDeleted = true,
            deletedAt = now - NoteSyncMerger.TRASH_RETENTION_MILLIS - 1,
            title = "Old private note",
            content = "Sensitive text",
            imageUris = """["content://photo/1"]"""
        )
        val merged = NoteSyncMerger.merge(emptyList(), listOf(expired), true, now).single()
        assertTrue(merged.isPermanentlyDeleted)
        assertTrue(merged.isDeleted)
        assertEquals("", merged.title)
        assertEquals("", merged.content)
        assertEquals("[]", merged.imageUris)
    }

    @Test
    fun permanentDeletionWinsOverNewerLiveCopy() {
        val tombstone = note(
            updatedAt = now - 100,
            isDeleted = true,
            deletedAt = now - 200,
            isPermanentlyDeleted = true
        )
        val liveCopy = note(updatedAt = now + 500, title = "Resurrected", content = "Must not return")
        val merged = NoteSyncMerger.merge(listOf(liveCopy), listOf(tombstone), true, now).single()
        assertTrue(merged.isPermanentlyDeleted)
        assertEquals("", merged.content)
    }

    @Test
    fun latestOrdinaryEditWinsAndArchiveFlagIsKept() {
        val old = note(updatedAt = now - 50, title = "Old", isArchived = true)
        val current = note(updatedAt = now, title = "New", isArchived = true)
        val merged = NoteSyncMerger.merge(listOf(current), listOf(old), true, now).single()
        assertEquals("New", merged.title)
        assertTrue(merged.isArchived)
        assertFalse(merged.isPermanentlyDeleted)
    }

    @Test
    fun oldJsonBackupDoesNotEraseLocalPhotos() {
        val local = note(updatedAt = now - 100, imageUris = """["content://photo/1"]""")
        val legacyRemote = note(updatedAt = now, title = "Cloud edit", imageUris = "[]")
        val merged = NoteSyncMerger.merge(listOf(local), listOf(legacyRemote), false, now).single()
        assertEquals("Cloud edit", merged.title)
        assertEquals(local.imageUris, merged.imageUris)
    }

    private fun note(
        updatedAt: Long = 2_000_000_000L,
        isDeleted: Boolean = false,
        deletedAt: Long = 0L,
        isArchived: Boolean = false,
        isPermanentlyDeleted: Boolean = false,
        title: String = "Note",
        content: String = "Body",
        imageUris: String = "[]"
    ) = NoteEntity(
        id = "note-1",
        title = title,
        content = content,
        createdAt = 1_999_999_000L,
        updatedAt = updatedAt,
        isDeleted = isDeleted,
        deletedAt = deletedAt,
        isArchived = isArchived,
        isPermanentlyDeleted = isPermanentlyDeleted,
        imageUris = imageUris
    )
}
