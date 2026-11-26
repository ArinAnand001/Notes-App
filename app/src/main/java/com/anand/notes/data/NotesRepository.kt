package com.anand.notes.data

import kotlinx.coroutines.flow.Flow

class NotesRepository(private val dao: NoteDao) {
    fun observeNotes(): Flow<List<NoteEntity>> = dao.observeActiveNotes()
    suspend fun getAllNotes(): List<NoteEntity> = dao.getAllNotes()
    suspend fun purgeExpiredTrash(cutoff: Long, purgedAt: Long): Int =
        dao.purgeExpiredTrash(cutoff, purgedAt)
    suspend fun markPermanentlyDeleted(id: String, now: Long): Int =
        dao.markPermanentlyDeleted(id, now)
    suspend fun save(note: NoteEntity) = dao.upsert(note)
    suspend fun saveAll(notes: List<NoteEntity>) = dao.upsertAll(notes)
}
