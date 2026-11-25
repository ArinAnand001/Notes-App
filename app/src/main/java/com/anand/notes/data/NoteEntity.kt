package com.anand.notes.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "notes")
data class NoteEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isDeleted: Boolean = false,
    val deletedAt: Long = 0,
    val isArchived: Boolean = false,
    val isPinned: Boolean = false,
    val isStarred: Boolean = false,
    val category: String = "General",
    /** JSON array of persisted content:// photo URIs selected by the user. */
    val imageUris: String = "[]"
)
