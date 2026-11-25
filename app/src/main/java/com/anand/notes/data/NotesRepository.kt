package com.anand.notes.data
import kotlinx.coroutines.flow.Flow

class NotesRepository(private val dao: NoteDao) {
    fun observeNotes(): Flow<List<NoteEntity>> = dao.observeActiveNotes()
    suspend fun getAllNotes(): List<NoteEntity> = dao.getAllNotes()
    suspend fun save(note: NoteEntity) = dao.upsert(note)
    suspend fun saveAll(notes: List<NoteEntity>) = dao.upsertAll(notes)
}
