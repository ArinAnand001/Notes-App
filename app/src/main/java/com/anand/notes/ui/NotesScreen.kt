package com.anand.notes.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as listItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Backspace
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Image as ImageIcon
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockReset
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.anand.notes.BuildConfig
import com.anand.notes.auth.GoogleUser
import com.anand.notes.data.NoteEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.text.DateFormat
import java.util.Date

private val AppBackground = Color(0xFF150D19)
private val CardBackground = Color(0xFF24142B)
private val CardBorder = Color(0xFF3C2647)
private val Accent = Color(0xFFB58BE8)
private val Gold = Color(0xFFC8A66A)
private val Muted = Color(0xFFB8A9BE)
private val NoteCategories = listOf("General", "Personal", "Work", "Ideas", "Important")
private enum class MainTab { CATEGORIES, SEARCH, STARRED, SETTINGS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
    viewModel: NotesViewModel,
    darkTheme: Boolean,
    onDarkThemeChange: (Boolean) -> Unit,
    onGoogleSignIn: () -> Unit,
    onGoogleSignOut: () -> Unit,
    onDriveBackup: () -> Unit,
    pinEnabled: Boolean,
    onPinSet: (String) -> Unit,
    onPinClear: () -> Unit,
    onVerifyPin: (String) -> Boolean,
    autoLock: Boolean,
    onAutoLockChange: (Boolean) -> Unit,
    blockScreenshots: Boolean,
    onBlockScreenshotsChange: (Boolean) -> Unit,
    onPickingMediaChange: (Boolean) -> Unit,
    onCheckUpdates: () -> Unit
) {
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val user by viewModel.googleUser.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableStateOf(MainTab.CATEGORIES) }
    var search by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var editorOpen by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<NoteEntity?>(null) }
    var pendingPhotos by remember { mutableStateOf(emptyList<String>()) }
    val context = LocalContext.current

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        onPickingMediaChange(false)
        val persisted = uris.map { uri ->
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            uri.toString()
        }
        pendingPhotos = (pendingPhotos + persisted).distinct().take(10)
    }

    val visibleNotes = notes.filter { note ->
        when (selectedTab) {
            MainTab.SEARCH -> search.isBlank() ||
                note.title.contains(search.trim(), true) || note.content.contains(search.trim(), true)
            MainTab.STARRED -> note.isStarred
            MainTab.CATEGORIES -> selectedCategory == "All" || note.category == selectedCategory
            MainTab.SETTINGS -> false
        }
    }
    val pinnedNotes = visibleNotes.filter { it.isPinned }
    val otherNotes = visibleNotes.filterNot { it.isPinned }

    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(
            primary = Accent, onPrimary = Color(0xFF1D1024), secondary = Gold,
            background = if (darkTheme) Color.Black else Color(0xFFF7F5F9),
            surface = if (darkTheme) Color(0xFF171717) else Color.White,
            onSurface = if (darkTheme) Color.White else Color(0xFF211B24),
            onBackground = if (darkTheme) Color.White else Color(0xFF211B24)
        )
    ) {
        Scaffold(
            containerColor = if (darkTheme) Color.Black else Color(0xFFF7F5F9),
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                when (selectedTab) {
                                    MainTab.CATEGORIES -> "My Notes"
                                    MainTab.SEARCH -> "Search"
                                    MainTab.STARRED -> "Starred notes"
                                    MainTab.SETTINGS -> "Settings"
                                }, fontWeight = FontWeight.SemiBold
                            )
                            if (selectedTab == MainTab.CATEGORIES) {
                                Text("Your thoughts, neatly organized", color = Muted,
                                    style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    },
                    navigationIcon = {
                        if (selectedTab == MainTab.SETTINGS) {
                            IconButton(onClick = { selectedTab = MainTab.CATEGORIES }) {
                                Icon(Icons.Default.ArrowBack, contentDescription = "Back")
                            }
                        }
                    },
                    actions = {
                        if (selectedTab != MainTab.SETTINGS) {
                            Surface(shape = CircleShape, color = CardBackground,
                                modifier = Modifier.padding(end = 14.dp)) {
                                Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                                    Text(user?.displayName?.firstOrNull()?.uppercase() ?: "M",
                                        color = Gold, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar(containerColor = Color(0xFF211328), contentColor = Color(0xFFF4ECF8)) {
                    NavigationBarItem(
                        selected = selectedTab == MainTab.CATEGORIES,
                        onClick = { selectedTab = MainTab.CATEGORIES },
                        icon = { Icon(Icons.Default.Category, contentDescription = "Categories") },
                        label = { Text("Category") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == MainTab.SEARCH,
                        onClick = { selectedTab = MainTab.SEARCH },
                        icon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                        label = { Text("Search") }
                    )
                    NavigationBarItem(
                        selected = false,
                        onClick = {
                            editingNote = null
                            pendingPhotos = emptyList()
                            editorOpen = true
                        },
                        icon = {
                            Surface(shape = CircleShape, color = Accent, modifier = Modifier.size(48.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Add, contentDescription = "Add note",
                                        tint = Color(0xFF211328), modifier = Modifier.size(30.dp))
                                }
                            }
                        },
                        label = { Text("Add") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == MainTab.STARRED,
                        onClick = { selectedTab = MainTab.STARRED },
                        icon = { Icon(Icons.Default.Star, contentDescription = "Starred") },
                        label = { Text("Star") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == MainTab.SETTINGS,
                        onClick = { selectedTab = MainTab.SETTINGS },
                        icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                        label = { Text("Settings") }
                    )
                }
            }
        ) { padding ->
            when (selectedTab) {
                MainTab.SETTINGS -> SettingsScreen(
                    user = user, noteCount = notes.size,
                    photoCount = notes.sumOf { decodePhotoUris(it.imageUris).size },
                    pinEnabled = pinEnabled, onPinSet = onPinSet, onPinClear = onPinClear,
                    onVerifyPin = onVerifyPin, autoLock = autoLock, onAutoLockChange = onAutoLockChange,
                    blockScreenshots = blockScreenshots, onBlockScreenshotsChange = onBlockScreenshotsChange,
                    onGoogleSignIn = onGoogleSignIn, onGoogleSignOut = onGoogleSignOut,
                    onDriveBackup = onDriveBackup, onCheckUpdates = onCheckUpdates,
                    darkTheme = darkTheme, onDarkThemeChange = onDarkThemeChange,
                    modifier = Modifier.padding(padding)
                )
                MainTab.SEARCH -> Column(
                    Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)
                ) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = search, onValueChange = { search = it },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        placeholder = { Text("Search your notes") },
                        shape = RoundedCornerShape(24.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    NotesGrid(visibleNotes, darkTheme, { editingNote = it; pendingPhotos = decodePhotoUris(it.imageUris); editorOpen = true },
                        viewModel, Modifier.weight(1f))
                }
                MainTab.STARRED -> Column(
                    Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)
                ) {
                    Spacer(Modifier.height(14.dp))
                    Text(starredLabel(visibleNotes.size), color = Muted,
                        style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.height(10.dp))
                    NotesGrid(visibleNotes, darkTheme, { editingNote = it; pendingPhotos = decodePhotoUris(it.imageUris); editorOpen = true },
                        viewModel, Modifier.weight(1f))
                }
                MainTab.CATEGORIES -> Column(
                    Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp)
                ) {
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (listOf("All") + NoteCategories).forEach { category ->
                            FilterChip(
                                selected = selectedCategory == category,
                                onClick = { selectedCategory = category },
                                label = { Text(category) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (visibleNotes.isEmpty()) {
                        EmptyNotes(Modifier.weight(1f))
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2), modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(bottom = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (pinnedNotes.isNotEmpty() && selectedCategory == "All") {
                                item(span = { GridItemSpan(2) }) { SectionLabel("Pinned") }
                                gridItems(pinnedNotes, key = { it.id }) { note ->
                                    NoteCard(note, darkTheme, { editingNote = note; pendingPhotos = decodePhotoUris(note.imageUris); editorOpen = true },
                                        { viewModel.moveToTrash(note) },
                                        { viewModel.setStarred(note, !note.isStarred) },
                                        { viewModel.setPinned(note, !note.isPinned) })
                                }
                            }
                            item(span = { GridItemSpan(2) }) {
                                SectionLabel(if (selectedCategory == "All") "Others" else selectedCategory)
                            }
                            gridItems(if (selectedCategory == "All") otherNotes else visibleNotes, key = { it.id }) { note ->
                                NoteCard(note, darkTheme, { editingNote = note; pendingPhotos = decodePhotoUris(note.imageUris); editorOpen = true },
                                    { viewModel.moveToTrash(note) },
                                    { viewModel.setStarred(note, !note.isStarred) },
                                    { viewModel.setPinned(note, !note.isPinned) })
                            }
                        }
                    }
                }
            }
        }
    }

    if (editorOpen) {
        NoteEditorDialog(
            note = editingNote, initialPhotos = pendingPhotos, darkTheme = darkTheme,
            onPickPhotos = {
                onPickingMediaChange(true)
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onDismiss = { editorOpen = false; onPickingMediaChange(false) },
            onSave = { title, body, category, photoUris, pinned ->
                viewModel.saveNote(editingNote, title, body, category, photoUris, pinned)
                editorOpen = false
            }
        )
    }
}

private fun starredLabel(count: Int) = count.toString() + " starred notes"

@Composable
private fun SectionLabel(label: String) {
    Text(label, Modifier.padding(top = 9.dp, bottom = 2.dp, start = 2.dp),
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun NotesGrid(
    notes: List<NoteEntity>, darkTheme: Boolean,
    onOpen: (NoteEntity) -> Unit,
    viewModel: NotesViewModel,
    modifier: Modifier = Modifier
) {
    if (notes.isEmpty()) EmptyNotes(modifier)
    else LazyVerticalGrid(
        columns = GridCells.Fixed(2), modifier = modifier,
        contentPadding = PaddingValues(bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        gridItems(notes, key = { it.id }) { note ->
            NoteCard(note, darkTheme, { onOpen(note) }, { viewModel.moveToTrash(note) },
                { viewModel.setStarred(note, !note.isStarred) },
                { viewModel.setPinned(note, !note.isPinned) })
        }
    }
}

@Composable
private fun EmptyNotes(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Default.Description, null, tint = Accent, modifier = Modifier.size(42.dp))
            Spacer(Modifier.height(12.dp))
            Text("Your space is ready", fontWeight = FontWeight.SemiBold)
            Text("Create your first note.", color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun NoteCard(
    note: NoteEntity, darkTheme: Boolean, onOpen: () -> Unit, onDelete: () -> Unit, onStar: () -> Unit, onPin: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = if (darkTheme) Color(0xFF171717) else Color.White),
        shape = RoundedCornerShape(17.dp), border = BorderStroke(1.dp, CardBorder)
    ) {
        Column(Modifier.padding(10.dp)) {
            val photos = decodePhotoUris(note.imageUris)
            if (photos.isNotEmpty()) {
                NotePhoto(photos.first(), Modifier.fillMaxWidth().height(104.dp).clip(RoundedCornerShape(10.dp)))
                Spacer(Modifier.height(7.dp))
                if (photos.size > 1) Text("+" + (photos.size - 1) + " more photos",
                    color = Muted, style = MaterialTheme.typography.labelSmall)
            }
            Text(note.title.ifBlank { "Untitled note" }, color = if (darkTheme) Color.White else Color(0xFF211B24), fontWeight = FontWeight.SemiBold,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (note.content.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Text(note.content, color = if (darkTheme) Color(0xFFCCCCCC) else Color(0xFF625B66), maxLines = 5, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(9.dp))
            Text(DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(note.updatedAt)),
                color = if (darkTheme) Color(0xFFAAAAAA) else Color(0xFF77717B), style = MaterialTheme.typography.labelSmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPin, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Bookmarks, "Pin note", tint = if (note.isPinned) Gold else Muted,
                        modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onStar, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Star, "Star note", tint = if (note.isStarred) Gold else Muted,
                        modifier = Modifier.size(18.dp))
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.DeleteOutline, "Move to trash", tint = Muted,
                        modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
private fun NotePhoto(uriText: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, uriText) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(uriText)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                val largest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
                val options = BitmapFactory.Options().apply { inSampleSize = (largest / 720).coerceAtLeast(1) }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, options)
                }
            }.getOrNull()
        }
    }
    if (bitmap != null) {
        Image(bitmap!!.asImageBitmap(), "Attached photo", modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier.background(CardBackground), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.ImageIcon, "Photo attachment", tint = Accent)
        }
    }
}

@Composable
private fun NoteEditorDialog(
    note: NoteEntity?,
    initialPhotos: List<String>,
    darkTheme: Boolean,
    onPickPhotos: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, String, String, List<String>, Boolean) -> Unit
) {
    var title by remember(note?.id) { mutableStateOf(note?.title.orEmpty()) }
    var content by remember(note?.id) { mutableStateOf(note?.content.orEmpty()) }
    var category by remember(note?.id) { mutableStateOf(note?.category ?: "General") }
    var photos by remember(note?.id, initialPhotos) { mutableStateOf(initialPhotos) }
    var categoryMenu by remember { mutableStateOf(false) }
    var pinned by remember(note?.id) { mutableStateOf(note?.isPinned ?: false) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.90f),
            shape = RoundedCornerShape(24.dp), color = if (darkTheme) Color(0xFF101010) else Color(0xFFFFFFFF),
            border = BorderStroke(1.dp, CardBorder)
        ) {
            Column(Modifier.fillMaxSize().padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, "Close") }
                    Text(if (note == null) "New note" else "Edit note",
                        color = if (darkTheme) Color.White else Color(0xFF211B24),
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { pinned = !pinned }) {
                        Icon(Icons.Default.Bookmarks, contentDescription = "Pin note",
                            tint = if (pinned) Gold else if (darkTheme) Color.White else Color(0xFF554B5A))
                        Text(if (pinned) "Pinned" else "Pin", color = if (pinned) Gold else Accent)
                    }
                    TextButton(onClick = { onSave(title, content, category, photos, pinned) }) {
                        Text("Save", color = Accent)
                    }
                }
                OutlinedTextField(value = title, onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth(), singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = if (darkTheme) Color.White else Color(0xFF211B24)),
                    colors = TextFieldDefaults.colors(
                        focusedTextColor = if (darkTheme) Color.White else Color(0xFF211B24),
                        unfocusedTextColor = if (darkTheme) Color.White else Color(0xFF211B24),
                        focusedContainerColor = if (darkTheme) Color(0xFF080808) else Color(0xFFF8F6FA),
                        unfocusedContainerColor = if (darkTheme) Color(0xFF080808) else Color(0xFFF8F6FA),
                        focusedPlaceholderColor = if (darkTheme) Color(0xFFBDBDBD) else Color(0xFF77717B),
                        unfocusedPlaceholderColor = if (darkTheme) Color(0xFFBDBDBD) else Color(0xFF77717B),
                        cursorColor = Accent
                    ), placeholder = { Text("Title") })
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Category", color = if (darkTheme) Color(0xFFCCCCCC) else Color(0xFF625B66), style = MaterialTheme.typography.labelMedium)
                    Box {
                        TextButton(onClick = { categoryMenu = true }) { Text(category, color = Accent) }
                        DropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                            NoteCategories.forEach { item ->
                                DropdownMenuItem(text = { Text(item) }, onClick = {
                                    category = item; categoryMenu = false
                                })
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onPickPhotos, enabled = photos.size < 10) {
                        Icon(Icons.Default.ImageIcon, null); Text(" Add photos")
                    }
                }
                if (photos.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listItems(photos) { uri ->
                            Box {
                                NotePhoto(uri, Modifier.size(112.dp, 96.dp).clip(RoundedCornerShape(12.dp)))
                                Surface(
                                    color = Color(0xCC150D19), shape = CircleShape,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
                                        .size(25.dp).clickable { photos = photos - uri }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Close, "Remove photo", tint = Color.White,
                                            modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                OutlinedTextField(
                    value = content, onValueChange = { content = it },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = if (darkTheme) Color.White else Color(0xFF211B24)),
                    colors = TextFieldDefaults.colors(
                        focusedTextColor = if (darkTheme) Color.White else Color(0xFF211B24),
                        unfocusedTextColor = if (darkTheme) Color.White else Color(0xFF211B24),
                        focusedContainerColor = if (darkTheme) Color(0xFF080808) else Color(0xFFF8F6FA),
                        unfocusedContainerColor = if (darkTheme) Color(0xFF080808) else Color(0xFFF8F6FA),
                        focusedPlaceholderColor = if (darkTheme) Color(0xFFBDBDBD) else Color(0xFF77717B),
                        unfocusedPlaceholderColor = if (darkTheme) Color(0xFFBDBDBD) else Color(0xFF77717B),
                        cursorColor = Accent
                    ),
                    placeholder = { Text("Write something...") }, minLines = 8
                )
                Text(photos.size.toString() + "/10 photos attached", color = Muted,
                    style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    user: GoogleUser?, noteCount: Int, photoCount: Int, darkTheme: Boolean, onDarkThemeChange: (Boolean) -> Unit,
    pinEnabled: Boolean, onPinSet: (String) -> Unit, onPinClear: () -> Unit,
    onVerifyPin: (String) -> Boolean, autoLock: Boolean, onAutoLockChange: (Boolean) -> Unit,
    blockScreenshots: Boolean, onBlockScreenshotsChange: (Boolean) -> Unit,
    onGoogleSignIn: () -> Unit, onGoogleSignOut: () -> Unit, onDriveBackup: () -> Unit,
    onCheckUpdates: () -> Unit, modifier: Modifier = Modifier
) {
    var pinStage by remember { mutableStateOf("idle") }
    var pinInput by remember { mutableStateOf("") }
    var firstPin by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf("") }
    var pinIsEnabled by remember { mutableStateOf(pinEnabled) }
    var informationDialog by remember { mutableStateOf<String?>(null) }

    fun startPinFlow(stage: String) {
        pinStage = stage; pinInput = ""; pinError = ""
    }
    fun submitPin() {
        when (pinStage) {
            "new" -> {
                if (pinInput.length == 4) {
                    firstPin = pinInput; pinInput = ""; pinError = ""; pinStage = "confirm"
                } else pinError = "Enter all four digits."
            }
            "confirm" -> {
                if (pinInput == firstPin) {
                    onPinSet(firstPin); pinIsEnabled = true; pinStage = "idle"
                    informationDialog = "A four-digit app lock PIN has been enabled."
                } else {
                    pinInput = ""; pinError = "PINs do not match. Try again."; pinStage = "new"
                }
            }
            "verify_change" -> {
                if (onVerifyPin(pinInput)) { pinInput = ""; pinError = ""; pinStage = "new" }
                else { pinInput = ""; pinError = "Incorrect PIN." }
            }
            "verify_disable" -> {
                if (onVerifyPin(pinInput)) {
                    onPinClear(); pinIsEnabled = false; pinStage = "idle"
                    informationDialog = "App lock has been disabled."
                } else { pinInput = ""; pinError = "Incorrect PIN." }
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SettingsSection("ACCOUNT", darkTheme) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = Color(0xFF633D7D), modifier = Modifier.size(46.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(user?.displayName?.firstOrNull()?.uppercase() ?: "M",
                                color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(user?.displayName ?: "Not signed in", fontWeight = FontWeight.SemiBold)
                        Text(user?.email ?: "Sign in to connect your Google account",
                            color = Muted, style = MaterialTheme.typography.bodySmall,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Divider(color = CardBorder)
                SettingsRow(
                    if (user == null) Icons.Default.Lock else Icons.Default.Logout,
                    if (user == null) "Continue with Google" else "Sign out",
                    if (user == null) "Connect your account for Drive backups" else "Your notes remain on this device",
                    { if (user == null) onGoogleSignIn() else onGoogleSignOut() }
                )
            }
        }
        item {
            SettingsSection("GOOGLE BACKUP", darkTheme) {
                SettingsRow(Icons.Default.CloudUpload, "Google Drive backup",
                    if (user == null) "Sign in to back up your notes" else "Connected as " + user.email,
                    { if (user == null) onGoogleSignIn() else onDriveBackup() })
                Divider(color = CardBorder)
                SettingsRow(Icons.Default.Download, "Back up and merge",
                    "Save a backup and merge notes from Drive",
                    { if (user == null) onGoogleSignIn() else onDriveBackup() })
                Text(
                    "Backups are stored in this app's private Google Drive app-data area, including attached photos. Photos are restored to this device when you merge a backup.",
                    color = Muted, style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 12.dp)
                )
            }
        }
        item {
            SettingsSection("SECURITY", darkTheme) {
                SettingsSwitchRow(Icons.Default.Lock, "App lock",
                    if (pinIsEnabled) "Protected with a 4-digit PIN" else "Lock My Notes with a 4-digit PIN",
                    pinIsEnabled, { enabled ->
                        if (enabled && !pinIsEnabled) startPinFlow("new")
                        else if (!enabled && pinIsEnabled) startPinFlow("verify_disable")
                    })
                if (pinIsEnabled) {
                    Divider(color = CardBorder)
                    SettingsRow(Icons.Default.LockReset, "Change PIN", "Set a new four-digit PIN",
                        { startPinFlow("verify_change") })
                    Divider(color = CardBorder)
                    SettingsSwitchRow(Icons.Default.Policy, "Auto-lock",
                        "Lock when you leave the app", autoLock, onAutoLockChange)
                }
                Divider(color = CardBorder)
                SettingsSwitchRow(Icons.Default.Shield, "Block screenshots",
                    "Hide My Notes from screenshots and recent apps",
                    blockScreenshots, onBlockScreenshotsChange)
            }
        }
        item {
            SettingsSection("APPEARANCE", darkTheme) {
                SettingsSwitchRow(Icons.Default.Settings, "Dark theme",
                    if (darkTheme) "Switch to light appearance" else "Switch to dark appearance",
                    darkTheme, onDarkThemeChange)
            }
        }
        item {
            SettingsSection("APP", darkTheme) {
                SettingsRow(Icons.Default.SystemUpdate, "App update",
                    "Version " + BuildConfig.VERSION_NAME + " · Check for updates", onCheckUpdates)
                Divider(color = CardBorder)
                SettingsRow(Icons.Default.Storage, "Storage",
                    noteCount.toString() + " notes · " + photoCount + " attached photos", {
                        informationDialog = "This device currently has " + noteCount + " notes and " +
                            photoCount + " photo attachments. Photos are stored on this device."
                    })
                Divider(color = CardBorder)
                SettingsRow(Icons.Default.HelpOutline, "Help", "Frequently asked questions and support", {
                    informationDialog = "My Notes saves notes on this device. Sign in with Google and use Google Drive Backup in Settings to create or merge a private backup. App Lock uses a four-digit PIN protected by Android Keystore."
                })
                Divider(color = CardBorder)
                SettingsRow(Icons.Default.Info, "About My Notes", "Version " + BuildConfig.VERSION_NAME, {
                    informationDialog = "My Notes\nVersion " + BuildConfig.VERSION_NAME +
                        "\nA private space for your notes."
                })
            }
        }
    }

    if (pinStage != "idle") {
        val title = when (pinStage) {
            "new" -> "Create PIN"
            "confirm" -> "Confirm PIN"
            "verify_change" -> "Verify current PIN"
            else -> "Enter PIN to disable lock"
        }
        AlertDialog(
            onDismissRequest = { pinStage = "idle"; pinInput = ""; pinError = "" },
            title = { Text(title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(when (pinStage) {
                        "new" -> "Choose a four-digit PIN."
                        "confirm" -> "Enter the same four digits again."
                        "verify_change" -> "Enter your current PIN to continue."
                        else -> "Confirm your PIN before turning off app lock."
                    }, color = Muted)
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { value ->
                            if (value.length <= 4 && value.all { it.isDigit() }) {
                                pinInput = value; pinError = ""
                            }
                        },
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        label = { Text("4-digit PIN") }
                    )
                    if (pinError.isNotBlank()) Text(pinError, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(onClick = { submitPin() }, enabled = pinInput.length == 4) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = { pinStage = "idle"; pinInput = ""; pinError = "" }) { Text("Cancel") }
            }
        )
    }
    informationDialog?.let { message ->
        AlertDialog(onDismissRequest = { informationDialog = null },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { informationDialog = null }) { Text("OK") } })
    }
}

@Composable
private fun SettingsSection(title: String, darkTheme: Boolean, content: @Composable () -> Unit) {
    Column {
        Text(title, color = if (darkTheme) Gold else Color(0xFF75562D), style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp,
            modifier = Modifier.padding(start = 3.dp, bottom = 8.dp))
        Surface(color = if (darkTheme) Color(0xFF171717) else Color.White, shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.dp, if (darkTheme) Color(0xFF333333) else Color(0xFFE2DDE5))) { Column { content() } }
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(color = Color(0xFF382241), shape = RoundedCornerShape(10.dp), modifier = Modifier.size(34.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = Gold, modifier = Modifier.size(18.dp))
            }
        }
        Column(Modifier.padding(start = 11.dp).weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector, title: String, subtitle: String,
    checked: Boolean, onCheckedChange: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Surface(color = Color(0xFF382241), shape = RoundedCornerShape(10.dp), modifier = Modifier.size(34.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = Gold, modifier = Modifier.size(18.dp)) }
        }
        Column(Modifier.padding(start = 11.dp).weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Muted, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun PinLockScreen(onUnlock: (String) -> Boolean) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    fun enterDigit(digit: String) {
        if (pin.length < 4) {
            pin += digit
            error = false
            if (pin.length == 4) {
                if (onUnlock(pin)) pin = "" else { pin = ""; error = true }
            }
        }
    }
    Column(
        Modifier.fillMaxSize().background(AppBackground).padding(horizontal = 34.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Surface(color = Color(0xFF382044), shape = CircleShape, modifier = Modifier.size(76.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Lock, null, tint = Gold, modifier = Modifier.size(32.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("My Notes", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Gold)
        Spacer(Modifier.height(7.dp))
        Text("Enter your PIN", color = Color(0xFFF3ECF6))
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            repeat(4) { index ->
                Box(Modifier.size(13.dp).clip(CircleShape)
                    .background(if (index < pin.length) Accent else Color.Transparent)
                    .border(1.dp, Accent, CircleShape))
            }
        }
        if (error) {
            Spacer(Modifier.height(12.dp))
            Text("Incorrect PIN. Try again.", color = Color(0xFFFF8A9A))
        }
        Spacer(Modifier.height(30.dp))
        listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9")).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                row.forEach { digit -> PinKey(digit) { enterDigit(digit) } }
            }
            Spacer(Modifier.height(12.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(62.dp))
            PinKey("0") { enterDigit("0") }
            Surface(color = CardBackground, shape = CircleShape,
                modifier = Modifier.size(62.dp).clickable { pin = pin.dropLast(1) }) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Backspace, "Delete digit", tint = Gold)
                }
            }
        }
    }
}

@Composable
private fun PinKey(number: String, onClick: () -> Unit) {
    Surface(color = Color(0xFF24162B), shape = CircleShape,
        border = BorderStroke(1.dp, CardBorder), modifier = Modifier.size(62.dp).clickable(onClick = onClick)) {
        Box(contentAlignment = Alignment.Center) {
            Text(number, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

private fun decodePhotoUris(value: String): List<String> = runCatching {
    val array = JSONArray(value)
    List(array.length()) { index -> array.getString(index) }
}.getOrDefault(emptyList())

fun encodePhotoUris(uris: List<String>): String {
    val array = JSONArray()
    uris.distinct().take(10).forEach { array.put(it) }
    return array.toString()
}
