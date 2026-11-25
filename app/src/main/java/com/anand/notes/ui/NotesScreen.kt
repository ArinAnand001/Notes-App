package com.anand.notes.ui
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.weight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anand.notes.auth.GoogleUser
import com.anand.notes.data.NoteEntity
import java.text.DateFormat
import java.util.Date

private val AppBackground = Color(0xFF101018)
private val CardBackground = Color(0xFF1B1B28)
private val Accent = Color(0xFFB8A3FF)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
    viewModel: NotesViewModel,
    onGoogleSignIn: () -> Unit,
    onGoogleSignOut: () -> Unit,
    onDriveBackup: () -> Unit
) {
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val user by viewModel.googleUser.collectAsStateWithLifecycle()
    var search by remember { mutableStateOf("") }
    var editorOpen by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<NoteEntity?>(null) }

    val visibleNotes = notes.filter { note ->
        val query = search.trim()
        query.isEmpty() || note.title.contains(query, ignoreCase = true) ||
            note.content.contains(query, ignoreCase = true)
    }

    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(
            primary = Accent,
            onPrimary = Color(0xFF201638),
            background = AppBackground,
            surface = CardBackground,
            onSurface = Color(0xFFF3F0FF),
            onBackground = Color(0xFFF3F0FF)
        )
    ) {
        Scaffold(
            containerColor = AppBackground,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text("Arin's Notes", fontWeight = FontWeight.Bold)
                            Text(
                                user?.email ?: "Private notes · stored on this device",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFAAA5BD),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = onDriveBackup, enabled = user != null) {
                            Icon(Icons.Default.CloudUpload, contentDescription = "Back up to Google Drive")
                        }
                        if (user == null) {
                            IconButton(onClick = onGoogleSignIn) {
                                Icon(Icons.Default.Person, contentDescription = "Sign in with Google")
                            }
                        } else {
                            IconButton(onClick = onGoogleSignOut) {
                                Icon(Icons.Default.Logout, contentDescription = "Sign out")
                            }
                        }
                    }
                )
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { editingNote = null; editorOpen = true },
                    containerColor = Accent,
                    contentColor = Color(0xFF201638)
                ) { Icon(Icons.Default.Add, contentDescription = "Create note") }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 18.dp)) {
                Spacer(Modifier.height(12.dp))
                GoogleDriveCard(user, onGoogleSignIn, onDriveBackup, onGoogleSignOut)
                Spacer(Modifier.height(18.dp))
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    placeholder = { Text("Search your notes") },
                    shape = RoundedCornerShape(16.dp)
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Your notes", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(visibleNotes.size.toString() + " notes", style = MaterialTheme.typography.labelMedium, color = Color(0xFFAAA5BD))
                }
                Spacer(Modifier.height(8.dp))
                if (visibleNotes.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.Default.Description, contentDescription = null, tint = Accent, modifier = Modifier.size(42.dp))
                            Spacer(Modifier.height(12.dp))
                            Text(if (search.isBlank()) "Your space is ready" else "No matching notes", fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (search.isBlank()) "Create your first note. It will be saved on this device."
                                else "Try a different search term.",
                                color = Color(0xFFAAA5BD),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 100.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(visibleNotes, key = { it.id }) { note ->
                            NoteCard(
                                note = note,
                                onOpen = { editingNote = note; editorOpen = true },
                                onDelete = { viewModel.moveToTrash(note) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (editorOpen) {
        NoteEditorDialog(
            note = editingNote,
            onDismiss = { editorOpen = false },
            onSave = { title, content ->
                viewModel.saveNote(editingNote, title, content)
                editorOpen = false
            }
        )
    }
}

@Composable
private fun GoogleDriveCard(
    user: GoogleUser?,
    onSignIn: () -> Unit,
    onBackup: () -> Unit,
    onSignOut: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    color = Color(0xFF2B2440),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.CloudUpload, contentDescription = null, tint = Accent)
                    }
                }
                Column(Modifier.padding(start = 12.dp).weight(1f)) {
                    Text("Google Drive backup", fontWeight = FontWeight.SemiBold)
                    Text(
                        if (user == null) "Connect an account to back up your notes"
                        else "Connected as " + user.email,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFAAA5BD),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Divider(color = Color(0xFF343244))
            Spacer(Modifier.height(10.dp))
            if (user == null) {
                Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Continue with Google")
                }
            } else {
                Button(onClick = onBackup, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  Back up and merge")
                }
                TextButton(onClick = onSignOut, modifier = Modifier.align(Alignment.End)) { Text("Sign out") }
            }
            Text(
                "Drive app-data backups are private to this app and do not appear in the normal Drive file list.",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFAAA5BD)
            )
        }
    }
}

@Composable
private fun NoteCard(note: NoteEntity, onOpen: () -> Unit, onDelete: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        shape = RoundedCornerShape(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 14.dp, bottom = 14.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(note.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (note.content.isNotBlank()) {
                    Spacer(Modifier.height(5.dp))
                    Text(note.content, color = Color(0xFFB9B4C8), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(note.updatedAt)),
                    color = Color(0xFF8F899F),
                    style = MaterialTheme.typography.labelSmall
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Move note to trash", tint = Color(0xFFAAA5BD))
            }
        }
    }
}

@Composable
private fun NoteEditorDialog(note: NoteEntity?, onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var title by remember(note?.id) { mutableStateOf(note?.title.orEmpty()) }
    var content by remember(note?.id) { mutableStateOf(note?.content.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (note == null) "New note" else "Edit note") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title, onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("Title") }
                )
                OutlinedTextField(
                    value = content, onValueChange = { content = it },
                    modifier = Modifier.fillMaxWidth(), minLines = 5, maxLines = 9,
                    label = { Text("Write something...") }
                )
            }
        },
        confirmButton = { Button(onClick = { onSave(title, content) }) { Text("Save note") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
