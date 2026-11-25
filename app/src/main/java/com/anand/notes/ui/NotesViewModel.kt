package com.anand.notes.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.anand.notes.auth.GoogleAuthManager
import com.anand.notes.auth.GoogleUser
import com.anand.notes.data.NoteEntity
import com.anand.notes.data.NotesDatabase
import com.anand.notes.data.NotesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class NotesViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = NotesRepository(NotesDatabase.getInstance(application).noteDao())

    val notes: StateFlow<List<NoteEntity>> = repository.observeNotes().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList()
    )

    val archivedNotes = NotesDatabase.getInstance(application).noteDao().observeArchivedNotes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val trashedNotes = NotesDatabase.getInstance(application).noteDao().observeDeletedNotes().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    init { viewModelScope.launch { repository.purgeExpiredTrash(System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000) } }
    private val _googleUser = MutableStateFlow(GoogleAuthManager.currentUser(application))
    val googleUser: StateFlow<GoogleUser?> = _googleUser.asStateFlow()

    fun setGoogleUser(user: GoogleUser) { _googleUser.value = user }
    fun clearGoogleUser() { _googleUser.value = null }

    fun saveNote(
        existing: NoteEntity?,
        title: String,
        content: String,
        category: String = existing?.category ?: "General",
        imageUris: List<String> = existing?.let { decodeNotePhotoUris(it.imageUris) } ?: emptyList(),
        isPinned: Boolean = existing?.isPinned ?: false
    ) {
        val now = System.currentTimeMillis()
        val cleanTitle = title.trim().ifBlank { "Untitled note" }
        viewModelScope.launch {
            val note = existing?.copy(
                title = cleanTitle,
                content = content,
                category = category,
                imageUris = encodeNotePhotoUris(imageUris),
                isPinned = isPinned,
                updatedAt = now,
                isDeleted = false, deletedAt = 0, isArchived = false
            ) ?: NoteEntity(
                id = UUID.randomUUID().toString(),
                title = cleanTitle,
                content = content,
                category = category,
                imageUris = encodeNotePhotoUris(imageUris),
                isPinned = isPinned,
                createdAt = now,
                updatedAt = now
            )
            repository.save(note)
        }
    }

    fun setStarred(note: NoteEntity, starred: Boolean) {
        viewModelScope.launch {
            repository.save(note.copy(isStarred = starred, updatedAt = System.currentTimeMillis()))
        }
    }

    fun setPinned(note: NoteEntity, pinned: Boolean) {
        viewModelScope.launch {
            repository.save(note.copy(isPinned = pinned, updatedAt = System.currentTimeMillis()))
        }
    }

    fun moveToTrash(note: NoteEntity) {
        viewModelScope.launch {
            repository.save(note.copy(isDeleted = true, deletedAt = System.currentTimeMillis(), isArchived = false, isPinned = false, updatedAt = System.currentTimeMillis()))
        }
    }

    fun archiveNote(note: NoteEntity) { viewModelScope.launch { repository.save(note.copy(isArchived = true, isDeleted = false, deletedAt = 0, isPinned = false, updatedAt = System.currentTimeMillis())) } }
    fun restoreNote(note: NoteEntity) { viewModelScope.launch { repository.save(note.copy(isArchived = false, isDeleted = false, deletedAt = 0, updatedAt = System.currentTimeMillis())) } }
    fun permanentlyDelete(note: NoteEntity) { viewModelScope.launch { repository.deleteById(note.id) } }
    suspend fun snapshotForBackup(): List<NoteEntity> = repository.getAllNotes()

    fun applySyncedNotes(notes: List<NoteEntity>) {
        viewModelScope.launch { repository.saveAll(notes) }
    }
}

private fun decodeNotePhotoUris(value: String): List<String> = runCatching {
    val array = org.json.JSONArray(value)
    List(array.length()) { index -> array.getString(index) }
}.getOrDefault(emptyList())

private fun encodeNotePhotoUris(uris: List<String>): String {
    val array = org.json.JSONArray()
    uris.distinct().take(10).forEach { array.put(it) }
    return array.toString()
}
