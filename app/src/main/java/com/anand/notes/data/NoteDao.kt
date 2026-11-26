package com.anand.notes.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes WHERE isDeleted = 0 AND isArchived = 0 AND isPermanentlyDeleted = 0 ORDER BY isPinned DESC, updatedAt DESC")
    fun observeActiveNotes(): Flow<List<NoteEntity>>

    /** Includes hidden deletion markers so later Drive backups can propagate removals. */
    @Query("SELECT * FROM notes ORDER BY updatedAt DESC")
    suspend fun getAllNotes(): List<NoteEntity>

    @Query("SELECT * FROM notes WHERE isArchived = 1 AND isDeleted = 0 AND isPermanentlyDeleted = 0 ORDER BY updatedAt DESC")
    fun observeArchivedNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE isDeleted = 1 AND isPermanentlyDeleted = 0 ORDER BY deletedAt DESC")
    fun observeDeletedNotes(): Flow<List<NoteEntity>>

    /** Expired Trash entries become content-free tombstones instead of vanishing before Drive can sync them. */
    @Query("UPDATE notes SET isPermanentlyDeleted = 1, title = '', content = '', imageUris = '[]', category = 'General', isPinned = 0, isStarred = 0, isArchived = 0, updatedAt = :purgedAt WHERE isDeleted = 1 AND isPermanentlyDeleted = 0 AND deletedAt > 0 AND deletedAt <= :cutoff")
    suspend fun purgeExpiredTrash(cutoff: Long, purgedAt: Long): Int

    /** Retain only an ID marker so older Drive snapshots cannot resurrect this note. */
    @Query("UPDATE notes SET isDeleted = 1, deletedAt = CASE WHEN deletedAt > 0 THEN deletedAt ELSE :now END, isPermanentlyDeleted = 1, isArchived = 0, isPinned = 0, isStarred = 0, title = '', content = '', imageUris = '[]', category = 'General', updatedAt = :now WHERE id = :id")
    suspend fun markPermanentlyDeleted(id: String, now: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(note: NoteEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(notes: List<NoteEntity>)
}
