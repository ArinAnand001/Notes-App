package com.anand.notes.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.speech.RecognizerIntent
import android.graphics.Canvas as NativeCanvas
import android.graphics.Paint as NativePaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Notifications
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
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListBulleted
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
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
import java.net.URL

private val AppBackground = Color(0xFF120C19)
private val CardBackground = Color(0xFF21172B)
private val CardBorder = Color(0xFF312249)
private val Accent = Color(0xFF312249)
private val MidnightPlum = Color(0xFF312249)
private const val InlinePhotoMarker: Char = '\uFFFC'
private val Gold = Color(0xFF312249)
private val Muted = Color.White.copy(alpha = 0.78f)

private fun screenBackground(dark: Boolean) = AppBackground
private fun cardBackground(dark: Boolean) = CardBackground
private fun borderColor(dark: Boolean) = CardBorder
private fun primaryText(dark: Boolean) = Color.White
private fun secondaryText(dark: Boolean) = Muted
private fun accentColor(dark: Boolean) = Accent
private fun categoryTint(category: String, dark: Boolean): Color = AppBackground
private fun categoryAccent(category: String): Color = Accent
private val NoteCategories = listOf("Home", "Work", "General", "Personal", "Ideas", "Important")
private enum class MainTab { CATEGORIES, SEARCH, STARRED, ARCHIVE, SETTINGS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
    viewModel: NotesViewModel,
    darkTheme: Boolean,
    onDarkThemeChange: (Boolean) -> Unit,
    onGoogleSignIn: () -> Unit,
    onGoogleSignOut: () -> Unit,
    onDriveBackup: () -> Unit,
    onAutoDriveSync: () -> Unit,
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
    val archivedNotes by viewModel.archivedNotes.collectAsStateWithLifecycle()
    val trashedNotes by viewModel.trashedNotes.collectAsStateWithLifecycle()
    val user by viewModel.googleUser.collectAsStateWithLifecycle()
    var selectedTab by remember { mutableStateOf(MainTab.CATEGORIES) }
    var search by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var editorOpen by remember { mutableStateOf(false) }
    var calendarOpen by remember { mutableStateOf(false) }
    var editingNote by remember { mutableStateOf<NoteEntity?>(null) }
    var pendingPhotos by remember { mutableStateOf(emptyList<String>()) }
    var categoryDialogOpen by remember { mutableStateOf(false) }
    var newCategoryName by remember { mutableStateOf("") }
    var showInfo by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<NoteEntity?>(null) }
    var trashMode by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val customCategories = remember {
        mutableStateListOf<String>().apply {
            addAll(context.getSharedPreferences("my_notes_categories", android.content.Context.MODE_PRIVATE)
                .getStringSet("custom_categories", emptySet()).orEmpty().sorted())
        }
    }
    val allCategories = NoteCategories + customCategories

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
            MainTab.ARCHIVE, MainTab.SETTINGS -> false
        }
    }
    val pinnedNotes = visibleNotes.filter { it.isPinned }
    val otherNotes = visibleNotes.filterNot { it.isPinned }

    val baseTypography = MaterialTheme.typography
    val serifTypography = baseTypography.copy(
        displayLarge = baseTypography.displayLarge.copy(fontFamily = FontFamily.Serif),
        displayMedium = baseTypography.displayMedium.copy(fontFamily = FontFamily.Serif),
        displaySmall = baseTypography.displaySmall.copy(fontFamily = FontFamily.Serif),
        headlineLarge = baseTypography.headlineLarge.copy(fontFamily = FontFamily.Serif),
        headlineMedium = baseTypography.headlineMedium.copy(fontFamily = FontFamily.Serif),
        headlineSmall = baseTypography.headlineSmall.copy(fontFamily = FontFamily.Serif),
        titleLarge = baseTypography.titleLarge.copy(fontFamily = FontFamily.Serif),
        titleMedium = baseTypography.titleMedium.copy(fontFamily = FontFamily.Serif),
        titleSmall = baseTypography.titleSmall.copy(fontFamily = FontFamily.Serif),
        bodyLarge = baseTypography.bodyLarge.copy(fontFamily = FontFamily.Serif),
        bodyMedium = baseTypography.bodyMedium.copy(fontFamily = FontFamily.Serif),
        bodySmall = baseTypography.bodySmall.copy(fontFamily = FontFamily.Serif),
        labelLarge = baseTypography.labelLarge.copy(fontFamily = FontFamily.Serif),
        labelMedium = baseTypography.labelMedium.copy(fontFamily = FontFamily.Serif),
        labelSmall = baseTypography.labelSmall.copy(fontFamily = FontFamily.Serif)
    )

    MaterialTheme(
        typography = serifTypography,
        colorScheme = darkColorScheme(
            primary = Accent,
            onPrimary = Color.White,
            primaryContainer = CardBackground,
            onPrimaryContainer = Color.White,
            secondary = Accent,
            onSecondary = Color.White,
            secondaryContainer = CardBackground,
            onSecondaryContainer = Color.White,
            tertiary = Accent,
            onTertiary = Color.White,
            tertiaryContainer = AppBackground,
            onTertiaryContainer = Color.White,
            background = AppBackground,
            onBackground = Color.White,
            surface = CardBackground,
            onSurface = Color.White,
            surfaceVariant = AppBackground,
            onSurfaceVariant = Color.White,
            surfaceTint = Accent,
            inverseSurface = CardBackground,
            inverseOnSurface = Color.White,
            inversePrimary = Accent,
            error = Color.White,
            onError = Color.Black,
            errorContainer = CardBackground,
            onErrorContainer = Color.White,
            outline = CardBorder,
            outlineVariant = CardBorder,
            scrim = Color.Black,
            surfaceBright = CardBackground,
            surfaceDim = Color.Black,
            surfaceContainer = CardBackground,
            surfaceContainerHigh = CardBackground,
            surfaceContainerHighest = CardBorder,
            surfaceContainerLow = AppBackground,
            surfaceContainerLowest = Color.Black
        )
    ) {
        Scaffold(
            containerColor = screenBackground(darkTheme),
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = screenBackground(darkTheme),
                        titleContentColor = primaryText(darkTheme),
                        navigationIconContentColor = primaryText(darkTheme),
                        actionIconContentColor = accentColor(darkTheme)
                    ),
                    title = {
                        Column {
                            Text(
                                when (selectedTab) {
                                    MainTab.CATEGORIES -> "My Notes"
                                    MainTab.SEARCH -> "Search"
                                    MainTab.STARRED -> "Starred notes"
                                    MainTab.ARCHIVE -> "Archive"
                                    MainTab.SETTINGS -> "Settings"
                                }, fontWeight = FontWeight.SemiBold
                            )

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
                            IconButton(onClick = { calendarOpen = true }) {
                                Icon(Icons.Default.CalendarMonth, "Calendar")
                            }
                            IconButton(onClick = { selectedTab = MainTab.ARCHIVE; trashMode = false }) { Icon(Icons.Default.Archive, "Archive folder") }
                            IconButton(onClick = { showInfo = true }) { Icon(Icons.Default.Notifications, "App information and updates") }
                            ProfileAvatar(user = user, darkTheme = darkTheme,
                                modifier = Modifier.padding(end = 14.dp).size(40.dp)
                                    .clickable { selectedTab = MainTab.SETTINGS })
                        }
                    }
                )
            },
            bottomBar = {
                NavigationBar(
                    containerColor = cardBackground(darkTheme),
                    contentColor = primaryText(darkTheme),
                    tonalElevation = 8.dp
                ) {
                    NavigationBarItem(
                        selected = selectedTab == MainTab.CATEGORIES,
                        onClick = { selectedTab = MainTab.CATEGORIES },
                        icon = { Icon(Icons.Default.Category, contentDescription = "Categories") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = accentColor(darkTheme),
                            selectedTextColor = accentColor(darkTheme),
                            indicatorColor = if (darkTheme) Color(0xFF312249) else Color(0xFF312249),
                            unselectedIconColor = secondaryText(darkTheme),
                            unselectedTextColor = secondaryText(darkTheme)
                        ),
                        label = { Text("Category") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == MainTab.SEARCH,
                        onClick = { selectedTab = MainTab.SEARCH },
                        icon = { Icon(Icons.Default.Search, contentDescription = "Search") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = accentColor(darkTheme),
                            selectedTextColor = accentColor(darkTheme),
                            indicatorColor = if (darkTheme) Color(0xFF312249) else Color(0xFF312249),
                            unselectedIconColor = secondaryText(darkTheme),
                            unselectedTextColor = secondaryText(darkTheme)
                        ),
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
                            Surface(shape = RoundedCornerShape(18.dp), color = accentColor(darkTheme),
                                modifier = Modifier.size(52.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Add, contentDescription = "Add note",
                                        tint = if (darkTheme) Color.White else Color.White,
                                        modifier = Modifier.size(30.dp))
                                }
                            }
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = accentColor(darkTheme),
                            selectedTextColor = accentColor(darkTheme),
                            indicatorColor = if (darkTheme) Color(0xFF312249) else Color(0xFF312249),
                            unselectedIconColor = secondaryText(darkTheme),
                            unselectedTextColor = secondaryText(darkTheme)
                        ),
                        label = { Text("Add") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == MainTab.STARRED,
                        onClick = { selectedTab = MainTab.STARRED },
                        icon = { Icon(Icons.Default.Star, contentDescription = "Starred") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = accentColor(darkTheme),
                            selectedTextColor = accentColor(darkTheme),
                            indicatorColor = if (darkTheme) Color(0xFF312249) else Color(0xFF312249),
                            unselectedIconColor = secondaryText(darkTheme),
                            unselectedTextColor = secondaryText(darkTheme)
                        ),
                        label = { Text("Star") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == MainTab.SETTINGS,
                        onClick = { selectedTab = MainTab.SETTINGS },
                        icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = accentColor(darkTheme),
                            selectedTextColor = accentColor(darkTheme),
                            indicatorColor = if (darkTheme) Color(0xFF312249) else Color(0xFF312249),
                            unselectedIconColor = secondaryText(darkTheme),
                            unselectedTextColor = secondaryText(darkTheme)
                        ),
                        label = { Text("Settings") }
                    )
                }
            }
        ) { padding ->
            when (selectedTab) {
                MainTab.ARCHIVE -> Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 12.dp)) {
                        FilterChip(selected = !trashMode, onClick = { trashMode = false }, label = { Text("Archive (${archivedNotes.size})") })
                        FilterChip(selected = trashMode, onClick = { trashMode = true }, label = { Text("Trash (${trashedNotes.size})") })
                    }
                    val folder = if (trashMode) trashedNotes else archivedNotes
                    if (folder.isEmpty()) Text(if (trashMode) "Trash is empty · Deleted notes are kept for 7 days" else "No archived notes", modifier = Modifier.padding(20.dp), color = Muted)
                    else LazyVerticalGrid(columns = GridCells.Fixed(2), modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        gridItems(folder, key = { it.id }) { note -> NoteCard(note, darkTheme, { editingNote = note; pendingPhotos = decodePhotoUris(note.imageUris); editorOpen = true }, { deleteTarget = note }, { viewModel.setStarred(note, !note.isStarred) }, { viewModel.setPinned(note, !note.isPinned) }, { viewModel.restoreNote(note) }, "Restore") }
                    }
                }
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
                        shape = RoundedCornerShape(20.dp),
                        colors = TextFieldDefaults.colors(
                            focusedTextColor = primaryText(darkTheme),
                            unfocusedTextColor = primaryText(darkTheme),
                            focusedContainerColor = cardBackground(darkTheme),
                            unfocusedContainerColor = cardBackground(darkTheme),
                            focusedIndicatorColor = accentColor(darkTheme),
                            unfocusedIndicatorColor = borderColor(darkTheme),
                            focusedLeadingIconColor = accentColor(darkTheme),
                            unfocusedLeadingIconColor = secondaryText(darkTheme),
                            focusedPlaceholderColor = secondaryText(darkTheme),
                            unfocusedPlaceholderColor = secondaryText(darkTheme),
                            cursorColor = accentColor(darkTheme)
                        )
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
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        (listOf("All") + allCategories).forEach { category ->
                            FilterChip(
                                selected = selectedCategory == category,
                                onClick = { selectedCategory = category },
                                label = { Text(category) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = if (darkTheme) Color(0xFF312249) else Color(0xFF312249),
                                    selectedLabelColor = accentColor(darkTheme),
                                    containerColor = cardBackground(darkTheme),
                                    labelColor = secondaryText(darkTheme)
                                )
                            )
                        }
                        FilterChip(
                            selected = false,
                            onClick = { newCategoryName = ""; categoryDialogOpen = true },
                            label = { Text("+ New") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF312249),
                                containerColor = cardBackground(darkTheme),
                                labelColor = accentColor(darkTheme)
                            )
                        )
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
                            if (pinnedNotes.isNotEmpty()) {
                                item(span = { GridItemSpan(2) }) { SectionLabel("Pinned") }
                                gridItems(pinnedNotes, key = { it.id }) { note ->
                                    NoteCard(note, darkTheme, { editingNote = note; pendingPhotos = decodePhotoUris(note.imageUris); editorOpen = true },
                                        { deleteTarget = note; trashMode = false },
                                        { viewModel.setStarred(note, !note.isStarred) },
                                        { viewModel.setPinned(note, !note.isPinned) }, { viewModel.archiveNote(note) })
                                }
                            }
                            item(span = { GridItemSpan(2) }) {
                                SectionLabel(if (selectedCategory == "All") "Others" else "Unpinned")
                            }
                            gridItems(otherNotes, key = { it.id }) { note ->
                                NoteCard(note, darkTheme, { editingNote = note; pendingPhotos = decodePhotoUris(note.imageUris); editorOpen = true },
                                    { deleteTarget = note; trashMode = false },
                                    { viewModel.setStarred(note, !note.isStarred) },
                                    { viewModel.setPinned(note, !note.isPinned) }, { viewModel.archiveNote(note) })
                            }
                        }
                    }
                }
            }
        }
    }

    if (categoryDialogOpen) {
        AlertDialog(
            containerColor = Color(0xFF21172B), titleContentColor = Color.White, textContentColor = Color.White, onDismissRequest = { categoryDialogOpen = false },
            title = { Text("Create category") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newCategoryName,
                        onValueChange = { newCategoryName = it },
                        singleLine = true,
                        label = { Text("Category name") },
                        placeholder = { Text("e.g. Projects") }
                    )
                    Text("Your custom categories stay on this device and appear when creating notes.",
                        color = secondaryText(darkTheme), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(colors = ButtonDefaults.textButtonColors(contentColor = Color.White), onClick = {
                    val clean = newCategoryName.trim()
                    if (clean.isNotBlank() && (NoteCategories + customCategories).none { it.equals(clean, true) }) {
                        customCategories.add(clean)
                        context.getSharedPreferences("my_notes_categories", android.content.Context.MODE_PRIVATE)
                            .edit().putStringSet("custom_categories", customCategories.toSet()).apply()
                        selectedCategory = clean
                    }
                    categoryDialogOpen = false
                }, enabled = newCategoryName.trim().isNotBlank()) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { categoryDialogOpen = false }) { Text("Cancel") } }
        )
    }

    if (editorOpen) {
        NoteEditorDialog(
            note = editingNote, initialPhotos = pendingPhotos, darkTheme = darkTheme, categories = allCategories,
            onPickPhotos = {
                onPickingMediaChange(true)
                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
            onDismiss = { editorOpen = false; onPickingMediaChange(false) },
            onSave = { title, body, category, photoUris, pinned ->
                viewModel.saveNote(
                    editingNote, title, body, category, photoUris, pinned,
                    onSaved = { if (user != null) onAutoDriveSync() }
                )
                editorOpen = false
            }
        )
    }
    if (deleteTarget != null) {
        val target = deleteTarget!!
        AlertDialog(containerColor = Color(0xFF21172B), titleContentColor = Color.White, textContentColor = Color.White, onDismissRequest = { deleteTarget = null }, title = { Text(if (trashMode) "Delete permanently?" else "Move to Trash?") }, text = { Text(if (trashMode) "This note will be permanently deleted." else "This note will stay in Trash for 7 days before permanent deletion.") }, confirmButton = { TextButton(onClick = { if (trashMode) viewModel.permanentlyDelete(target) else viewModel.moveToTrash(target); deleteTarget = null }) { Text(if (trashMode) "Delete" else "Move to Trash") } }, dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } })
    }
    if (showInfo) AlertDialog(onDismissRequest = { showInfo = false }, title = { Text("My Notes") }, text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Text("Created by Adon Mevix\n~ Developer Arin Anand", fontWeight = FontWeight.Bold); Text("ABOUT THE APP"); Text("A personal space to capture ideas, organise thoughts and keep important information."); Text("HOW TO USE"); Text("Tap + to create notes, add photos and choose categories. Pin or star important notes, search from Search, archive notes to keep them out of the main list. Deleted notes remain in Trash for 7 days."); Text("FEATURES"); Text("Photo attachments · Custom categories · Pin and Star · Search · Archive · 7-day Trash · Google Drive backup · App lock · Themes"); Text("APP UPDATES"); Text("Installed version: " + BuildConfig.VERSION_NAME + ". Use Check for updates in Settings to get the latest version.") } }, confirmButton = { TextButton(onClick = { showInfo = false; onCheckUpdates() }) { Text("Check updates") } }, dismissButton = { TextButton(onClick = { showInfo = false }) { Text("Close") } })
    if (calendarOpen) {
        CalendarDialog(
            notes = notes,
            darkTheme = darkTheme,
            onDismiss = { calendarOpen = false },
            onOpenNote = { note ->
                calendarOpen = false
                editingNote = note
                pendingPhotos = decodePhotoUris(note.imageUris)
                editorOpen = true
            }
        )
    }
}

private fun starredLabel(count: Int) = count.toString() + " starred notes"

@Composable
private fun SectionLabel(label: String) {
    Text(label, Modifier.padding(top = 11.dp, bottom = 3.dp, start = 2.dp),
        color = MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun ProfileAvatar(user: GoogleUser?, darkTheme: Boolean, modifier: Modifier = Modifier) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = user?.photoUrl) {
        value = null
        val photo = user?.photoUrl
        if (!photo.isNullOrBlank()) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    URL(photo).openConnection().apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                    }.getInputStream().use { BitmapFactory.decodeStream(it) }
                }.getOrNull()
            }
        }
    }
    Surface(
        modifier = modifier.clip(CircleShape),
        color = if (darkTheme) Color(0xFF312249) else Color(0xFF312249),
        shape = CircleShape,
        border = BorderStroke(1.dp, if (darkTheme) Color(0xFF312249) else Color(0xFF312249))
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (bitmap != null) {
                Image(bitmap!!.asImageBitmap(), contentDescription = "Google account profile",
                    modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Text(user?.displayName?.firstOrNull()?.uppercase() ?: "A",
                    color = accentColor(darkTheme), fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun NotesGrid(
    notes: List<NoteEntity>, darkTheme: Boolean,
    onOpen: (NoteEntity) -> Unit,
    viewModel: NotesViewModel,
    modifier: Modifier = Modifier
) {
    var deleteTarget by remember { mutableStateOf<NoteEntity?>(null) }
    if (notes.isEmpty()) EmptyNotes(modifier)
    else LazyVerticalGrid(
        columns = GridCells.Fixed(2), modifier = modifier,
        contentPadding = PaddingValues(bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        gridItems(notes, key = { it.id }) { note ->
            NoteCard(note, darkTheme, { onOpen(note) }, { deleteTarget = note },
                { viewModel.setStarred(note, !note.isStarred) },
                { viewModel.setPinned(note, !note.isPinned) }, { viewModel.archiveNote(note) })
        }
    }
    if (deleteTarget != null) {
        val target = deleteTarget!!
        AlertDialog(onDismissRequest = { deleteTarget = null }, title = { Text("Move to Trash?") }, text = { Text("This note will stay in Trash for 7 days before permanent deletion.") }, confirmButton = { TextButton(onClick = { viewModel.moveToTrash(target); deleteTarget = null }) { Text("Move to Trash") } }, dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } })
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
    note: NoteEntity,
    darkTheme: Boolean,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
    onStar: () -> Unit,
    onPin: () -> Unit,
    onArchive: () -> Unit = {}, archiveLabel: String = "Archive"
) {
    val noteTint = CardBackground
    val categoryColor = categoryAccent(note.category)
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen),
        colors = CardDefaults.cardColors(containerColor = noteTint),
        shape = RoundedCornerShape(21.dp),
        border = BorderStroke(1.dp, if (darkTheme) Color(0xFF312249) else Color(0xFF312249)),
        elevation = CardDefaults.cardElevation(defaultElevation = if (darkTheme) 1.dp else 2.dp)
    ) {
        Column(Modifier.padding(12.dp)) {
            val photos = decodePhotoUris(note.imageUris)
            if (photos.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                NotePhoto(photos.first(), Modifier.fillMaxWidth().height(112.dp).clip(RoundedCornerShape(14.dp)))
                if (photos.size > 1) {
                    Spacer(Modifier.height(5.dp))
                    Text("+" + (photos.size - 1) + " more photos", color = secondaryText(darkTheme),
                        style = MaterialTheme.typography.labelSmall)
                }
            }
            Spacer(Modifier.height(11.dp))
            Text(note.title.ifBlank { "Untitled note" }, color = primaryText(darkTheme),
                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (note.content.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(note.content,
                    color = secondaryText(darkTheme),
                    maxLines = 5, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, lineHeight = 19.sp)
            }
            Spacer(Modifier.height(11.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(note.updatedAt)),
                    color = secondaryText(darkTheme), style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f))
                IconButton(onClick = onPin, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Bookmarks, if (note.isPinned) "Unpin note" else "Pin note",
                        tint = if (note.isPinned) accentColor(darkTheme) else secondaryText(darkTheme),
                        modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onStar, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.Star, "Star note",
                        tint = if (note.isStarred) accentColor(darkTheme) else secondaryText(darkTheme),
                        modifier = Modifier.size(17.dp))
                }
                IconButton(onClick = onArchive, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.Archive, archiveLabel, tint = secondaryText(darkTheme), modifier = Modifier.size(17.dp)) }
                IconButton(onClick = onDelete, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Default.DeleteOutline, "Move to trash",
                        tint = secondaryText(darkTheme), modifier = Modifier.size(17.dp))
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
    categories: List<String>,
    onPickPhotos: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (String, String, String, List<String>, Boolean) -> Unit
) {
    val context = LocalContext.current
    val paper = screenBackground(darkTheme)
    val ink = primaryText(darkTheme)
    val mutedInk = secondaryText(darkTheme)
    val toolbar = if (darkTheme) Color(0xFF21172B) else Color(0xFF21172B)
    var title by remember(note?.id) { mutableStateOf(note?.title.orEmpty()) }
    var body by remember(note?.id) { mutableStateOf(TextFieldValue(note?.content.orEmpty())) }
    var category by remember(note?.id) { mutableStateOf(note?.category ?: "Home") }
    var photos by remember(note?.id) { mutableStateOf(initialPhotos) }
    var lastInitialPhotos by remember(note?.id) { mutableStateOf(initialPhotos) }
    var categoryMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var formatMenu by remember { mutableStateOf(false) }
    var emojiMenu by remember { mutableStateOf(false) }
    var drawDialogOpen by remember { mutableStateOf(false) }
    var pinned by remember(note?.id) { mutableStateOf(note?.isPinned ?: false) }
    val undoHistory = remember(note?.id) { mutableStateListOf<String>() }
    val redoHistory = remember(note?.id) { mutableStateListOf<String>() }

    fun rememberCurrentText() {
        undoHistory.add(body.text)
        if (undoHistory.size > 60) undoHistory.removeAt(0)
        redoHistory.clear()
    }

    fun insertAtCursor(value: String) {
        val start = body.selection.min.coerceIn(0, body.text.length)
        val end = body.selection.max.coerceIn(start, body.text.length)
        val next = body.text.replaceRange(start, end, value)
        rememberCurrentText()
        body = TextFieldValue(next, TextRange(start + value.length))
    }

    fun toggleLinePrefix(prefix: String) {
        val cursor = body.selection.start.coerceIn(0, body.text.length)
        val lineStart = body.text.lastIndexOf('\n', (cursor - 1).coerceAtLeast(0)) + 1
        val lineEnd = body.text.indexOf('\n', cursor).let { if (it < 0) body.text.length else it }
        val line = body.text.substring(lineStart, lineEnd)
        val existing = Regex("^(?:☐ |• |\\\\d+\\\\. )").find(line)?.value.orEmpty()
        val replacement = if (existing == prefix) "" else prefix
        val next = body.text.replaceRange(lineStart, lineStart + existing.length, replacement)
        rememberCurrentText()
        val delta = replacement.length - existing.length
        val nextCursor = if (cursor >= lineStart + existing.length) cursor + delta else cursor
        body = TextFieldValue(next, TextRange(nextCursor.coerceIn(0, next.length)))
    }

    fun insertPhotoAtCursor(uri: String) {
        val cursor = body.selection.min.coerceIn(0, body.text.length)
        val photoIndex = body.text.take(cursor).count { it == InlinePhotoMarker }
        val next = body.text.substring(0, cursor) + InlinePhotoMarker + body.text.substring(cursor)
        rememberCurrentText()
        photos = photos.toMutableList().apply { add(photoIndex.coerceIn(0, size), uri) }
        body = TextFieldValue(next, TextRange(cursor + 1))
    }

    LaunchedEffect(initialPhotos) {
        val added = initialPhotos.filterNot { it in lastInitialPhotos }
        added.forEach { uri -> if (photos.size < 10) insertPhotoAtCursor(uri) }
        lastInitialPhotos = initialPhotos
    }

    fun wrapSelection(before: String, after: String) {
        val start = body.selection.min.coerceIn(0, body.text.length)
        val end = body.selection.max.coerceIn(start, body.text.length)
        val selected = body.text.substring(start, end)
        val replacement = before + selected + after
        val next = body.text.replaceRange(start, end, replacement)
        rememberCurrentText()
        val caret = if (selected.isEmpty()) start + before.length
            else start + replacement.length
        body = TextFieldValue(next, TextRange(caret))
    }

    fun undo() {
        if (undoHistory.isNotEmpty()) {
            redoHistory.add(body.text)
            val previous = undoHistory.removeAt(undoHistory.lastIndex)
            body = TextFieldValue(previous, TextRange(previous.length))
        }
    }

    fun redo() {
        if (redoHistory.isNotEmpty()) {
            undoHistory.add(body.text)
            val next = redoHistory.removeAt(redoHistory.lastIndex)
            body = TextFieldValue(next, TextRange(next.length))
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()?.trim().orEmpty()
        if (result.resultCode == android.app.Activity.RESULT_OK && spoken.isNotBlank()) {
            insertAtCursor((if (body.text.isNotBlank()) " " else "") + spoken)
        }
    }

    val dateTime = remember(note?.updatedAt) {
        val timestamp = note?.updatedAt ?: System.currentTimeMillis()
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(timestamp)) + ", " +
            DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(timestamp))
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.fillMaxWidth(0.97f).fillMaxHeight(0.94f),
            shape = RoundedCornerShape(24.dp),
            color = paper,
            border = BorderStroke(1.dp, if (darkTheme) CardBorder else Color(0xFF312249))
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 7.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { onSave(title, body.text, category, photos, pinned) }) {
                        Icon(Icons.Default.Check, "Save note", tint = ink)
                    }
                    IconButton(onClick = { undo() }, enabled = undoHistory.isNotEmpty()) {
                        Icon(Icons.Default.Undo, "Undo", tint = if (undoHistory.isNotEmpty()) ink else mutedInk.copy(alpha = 0.35f))
                    }
                    IconButton(onClick = { redo() }, enabled = redoHistory.isNotEmpty()) {
                        Icon(Icons.Default.Redo, "Redo", tint = if (redoHistory.isNotEmpty()) ink else mutedInk.copy(alpha = 0.35f))
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = {
                        val shareText = (title + "\n\n" + body.text).trim()
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share note"))
                    }) {
                        Icon(Icons.Default.Share, "Share note", tint = ink)
                    }
                    Box {
                        IconButton(onClick = { moreMenu = true }) {
                            Icon(Icons.Default.MoreVert, "More options", tint = ink)
                        }
                        DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(if (pinned) "Unpin note" else "Pin note") },
                                onClick = { pinned = !pinned; moreMenu = false }
                            )
                            DropdownMenuItem(
                                text = { Text("Remove all photos") },
                                enabled = photos.isNotEmpty(),
                                onClick = { photos = emptyList(); moreMenu = false }
                            )
                            DropdownMenuItem(text = { Text("Close editor") }, onClick = {
                                moreMenu = false
                                onDismiss()
                            })
                        }
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 3.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(dateTime, color = mutedInk, style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f))
                    Box {
                        TextButton(onClick = { categoryMenu = true }) {
                            Icon(Icons.Default.Category, null, tint = mutedInk, modifier = Modifier.size(18.dp))
                            Text(" " + category, color = mutedInk, maxLines = 1)
                            Text("⌄", color = mutedInk, fontSize = 18.sp)
                        }
                        DropdownMenu(expanded = categoryMenu, onDismissRequest = { categoryMenu = false }) {
                            categories.forEach { item ->
                                DropdownMenuItem(text = { Text(item) }, onClick = {
                                    category = item
                                    categoryMenu = false
                                })
                            }
                        }
                    }
                }

                BasicTextField(
                    value = title,
                    onValueChange = { title = it },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 7.dp),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.headlineSmall.copy(
                        color = ink, fontWeight = FontWeight.Bold, fontSize = 27.sp
                    ),
                    decorationBox = { inner ->
                        Box {
                            if (title.isBlank()) Text("Title", color = mutedInk.copy(alpha = 0.55f),
                                style = MaterialTheme.typography.headlineSmall)
                            inner()
                        }
                    }
                )

                val inlinePhotoCount = body.text.count { it == InlinePhotoMarker }
                val legacyPhotos = photos.drop(inlinePhotoCount)
                if (legacyPhotos.isNotEmpty()) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        listItems(legacyPhotos) { uri ->
                            Box {
                                NotePhoto(uri, Modifier.size(118.dp, 104.dp).clip(RoundedCornerShape(12.dp)))
                                Surface(color = Color.Black.copy(alpha = 0.8f), shape = CircleShape,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
                                        .size(25.dp).clickable { photos = photos - uri }) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Close, "Remove photo", tint = Color.White,
                                            modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                        }
                    }
                }

                Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        val segments = body.text.split(InlinePhotoMarker)
                        var globalStart = 0
                        segments.forEachIndexed { index, segment ->
                            val segmentStart = globalStart
                            val globalSelection = body.selection.start
                            val localSelection = if (globalSelection in segmentStart..(segmentStart + segment.length)) {
                                TextRange((globalSelection - segmentStart).coerceIn(0, segment.length))
                            } else TextRange(segment.length)
                            BasicTextField(
                                value = TextFieldValue(segment, localSelection),
                                onValueChange = { next ->
                                    val updated = body.text.replaceRange(
                                        segmentStart, segmentStart + segment.length, next.text
                                    )
                                    if (updated != body.text) {
                                        undoHistory.add(body.text)
                                        if (undoHistory.size > 60) undoHistory.removeAt(0)
                                        redoHistory.clear()
                                    }
                                    body = TextFieldValue(updated,
                                        TextRange((segmentStart + next.selection.start).coerceIn(0, updated.length)))
                                },
                                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 32.dp),
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = ink, fontSize = 19.sp, lineHeight = 29.sp
                                ),
                                decorationBox = { inner ->
                                    Box {
                                        if (body.text.isBlank()) {
                                            Text("Note here", color = mutedInk.copy(alpha = 0.55f),
                                                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 20.sp))
                                        }
                                        inner()
                                    }
                                }
                            )
                            globalStart += segment.length
                            if (index < segments.lastIndex) {
                                val uri = photos.getOrNull(index)
                                if (uri != null) {
                                    val markerPosition = globalStart
                                    Box(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                                        NotePhoto(uri, Modifier.fillMaxWidth().heightIn(max = 230.dp)
                                            .clip(RoundedCornerShape(12.dp)))
                                        Surface(color = Color(0xCC000000), shape = CircleShape,
                                            modifier = Modifier.align(Alignment.TopEnd).padding(6.dp)
                                                .size(27.dp).clickable {
                                                    body = TextFieldValue(
                                                        body.text.removeRange(markerPosition, markerPosition + 1),
                                                        TextRange(markerPosition))
                                                    photos = photos.toMutableList().apply {
                                                        if (index in indices) removeAt(index)
                                                    }
                                                }) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(Icons.Default.Close, "Remove photo", tint = Color.White,
                                                    modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                                globalStart += 1
                            }
                        }
                    }
                }

                if (formatMenu) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        EditorFormatButton(Icons.Default.FormatBold, "Bold") { wrapSelection("**", "**"); formatMenu = false }
                        EditorFormatButton(Icons.Default.FormatItalic, "Italic") { wrapSelection("_", "_"); formatMenu = false }
                        EditorFormatButton(Icons.Default.FormatUnderlined, "Underline") { wrapSelection("__", "__"); formatMenu = false }
                        EditorFormatButton(Icons.Default.FormatStrikethrough, "Strikethrough") { wrapSelection("~~", "~~"); formatMenu = false }
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    color = toolbar,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, Color(0xFF312249))
                ) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box {
                            EditorToolButton(Icons.Default.TextFields, "Text formatting") { formatMenu = !formatMenu }
                        }
                        EditorToolButton(Icons.Default.CheckBox, "Checklist") { toggleLinePrefix("☐ ") }
                        EditorToolButton(Icons.Default.Mic, "Voice input") {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your note")
                            }
                            runCatching { speechLauncher.launch(intent) }
                        }
                        EditorToolButton(Icons.Default.Brush, "Drawing") { drawDialogOpen = true }
                        EditorToolButton(Icons.Default.ImageIcon, "Add photos") { if (photos.size < 10) onPickPhotos() }
                        Box {
                            EditorToolButton(Icons.Default.EmojiEmotions, "Emoji") { emojiMenu = true }
                            DropdownMenu(expanded = emojiMenu, onDismissRequest = { emojiMenu = false }) {
                                listOf("😀", "✨", "🔥", "❤️", "✅", "📌", "💡", "🚀", "⭐", "🎯").forEach { emoji ->
                                    DropdownMenuItem(text = { Text(emoji, fontSize = 20.sp) }, onClick = {
                                        insertAtCursor(emoji)
                                        emojiMenu = false
                                    })
                                }
                            }
                        }
                        EditorToolButton(Icons.Default.FormatListBulleted, "Bullet points") { toggleLinePrefix("• ") }
                        EditorToolButton(Icons.Default.FormatListNumbered, "Numbered list") { toggleLinePrefix("1. ") }
                    }
                }
                Text(
                    photos.size.toString() + "/10 photos attached",
                    color = mutedInk.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.align(Alignment.End).padding(end = 18.dp, bottom = 7.dp)
                )
            }
        }
    }

    if (drawDialogOpen) {
        DrawPadDialog(
            onDismiss = { drawDialogOpen = false },
            onSave = { uri ->
                if (photos.size < 10) photos = (photos + uri).distinct().take(10)
                drawDialogOpen = false
            }
        )
    }
}

@Composable
private fun EditorToolButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(43.dp)) {
        Icon(icon, contentDescription = description, tint = Color.White,
            modifier = Modifier.size(24.dp))
    }
}

@Composable
private fun EditorFormatButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    Surface(
        color = Color(0xFF312249),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.size(42.dp).clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, description, tint = Color.White)
        }
    }
}

@Composable
private fun DrawPadDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    val context = LocalContext.current
    var strokes by remember { mutableStateOf(listOf<List<Offset>>()) }
    var activeStroke by remember { mutableStateOf(emptyList<Offset>()) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.82f),
            color = Color(0xFF120C19),
            shape = RoundedCornerShape(22.dp)
        ) {
            Column(Modifier.fillMaxSize().padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Drawing", Modifier.weight(1f), color = Color(0xFF21172B),
                        style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { strokes = emptyList(); activeStroke = emptyList() }) {
                        Text("Clear", color = Color.White)
                    }
                    TextButton(onClick = onDismiss) { Text("Cancel", color = Color.White) }
                }
                Canvas(
                    Modifier.fillMaxWidth().weight(1f).padding(4.dp)
                        .background(Color(0xFF120C19), RoundedCornerShape(12.dp))
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { point -> activeStroke = listOf(point) },
                                onDrag = { change, _ ->
                                    activeStroke = activeStroke + change.position
                                    change.consume()
                                },
                                onDragEnd = {
                                    if (activeStroke.isNotEmpty()) strokes = strokes + listOf(activeStroke)
                                    activeStroke = emptyList()
                                },
                                onDragCancel = { activeStroke = emptyList() }
                            )
                        }
                ) {
                    (strokes + listOf(activeStroke)).forEach { stroke ->
                        if (stroke.size == 1) {
                            drawCircle(Color.White, radius = 4.dp.toPx(), center = stroke.first())
                        } else {
                            stroke.zipWithNext().forEach { (start, end) ->
                                drawLine(Color.White, start, end, strokeWidth = 5.dp.toPx(),
                                    cap = StrokeCap.Round)
                            }
                        }
                    }
                }
                Button(
                    onClick = {
                        val bitmap = Bitmap.createBitmap(1080, 1400, Bitmap.Config.ARGB_8888)
                        val native = NativeCanvas(bitmap)
                        native.drawColor(android.graphics.Color.rgb(18, 12, 25))
                        val sx = bitmap.width.toFloat() / canvasSize.width.coerceAtLeast(1)
                        val sy = bitmap.height.toFloat() / canvasSize.height.coerceAtLeast(1)
                        val paint = NativePaint(NativePaint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.WHITE
                            style = NativePaint.Style.STROKE
                            strokeWidth = 12f
                            strokeCap = NativePaint.Cap.ROUND
                            strokeJoin = NativePaint.Join.ROUND
                        }
                        (strokes + listOf(activeStroke)).forEach { stroke ->
                            if (stroke.isNotEmpty()) {
                                val path = android.graphics.Path()
                                path.moveTo(stroke.first().x * sx, stroke.first().y * sy)
                                stroke.drop(1).forEach { point -> path.lineTo(point.x * sx, point.y * sy) }
                                if (stroke.size == 1) {
                                    native.drawCircle(stroke.first().x * sx, stroke.first().y * sy, 7f, paint)
                                } else native.drawPath(path, paint)
                            }
                        }
                        val directory = java.io.File(context.filesDir, "note-drawings").apply { mkdirs() }
                        val file = java.io.File(directory, "drawing-" + System.currentTimeMillis() + ".png")
                        java.io.FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                        bitmap.recycle()
                        onSave(Uri.fromFile(file).toString())
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF312249))
                ) { Text("Add drawing", color = Color.White) }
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
                    ProfileAvatar(user = user, darkTheme = darkTheme, modifier = Modifier.size(50.dp))
                    Column(Modifier.padding(start = 12.dp).weight(1f)) {
                        Text(user?.displayName ?: "Not signed in", fontWeight = FontWeight.SemiBold, color = Color.White)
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
            SettingsSection("SYNC & BACKUP", darkTheme) {
                SettingsRow(Icons.Default.CloudUpload, "Sync & Backup",
                    if (user == null) "Sign in with Google to enable automatic Drive sync"
                    else "Connected as " + user.email + " · Automatic sync is enabled",
                    { if (user == null) onGoogleSignIn() else onDriveBackup() })
                Text(
                    "Notes and attached photos sync to your private Google Drive app-data area after sign-in and whenever you save a note. Use this row to retry or sync now.",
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
                SettingsRow(Icons.Default.Settings, "Dark Theme",
                    "Black and purple appearance is active", {})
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
                    informationDialog = "My Notes saves notes on this device. Sign in with Google to enable automatic Google Drive sync after sign-in and after each note save. App Lock uses a four-digit PIN protected by Android Keystore."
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
            containerColor = cardBackground(darkTheme),
            titleContentColor = primaryText(darkTheme),
            textContentColor = secondaryText(darkTheme),
            title = { Text(title, color = primaryText(darkTheme)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(when (pinStage) {
                        "new" -> "Choose a four-digit PIN."
                        "confirm" -> "Enter the same four digits again."
                        "verify_change" -> "Enter your current PIN to continue."
                        else -> "Confirm your PIN before turning off app lock."
                    }, color = secondaryText(darkTheme))
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = { value ->
                            if (value.length <= 4 && value.all { it.isDigit() }) {
                                pinInput = value; pinError = ""
                            }
                        },
                        singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        colors = TextFieldDefaults.colors(
                            focusedTextColor = primaryText(darkTheme),
                            unfocusedTextColor = primaryText(darkTheme),
                            focusedContainerColor = cardBackground(darkTheme),
                            unfocusedContainerColor = cardBackground(darkTheme),
                            focusedIndicatorColor = Accent,
                            unfocusedIndicatorColor = CardBorder,
                            focusedLabelColor = Accent,
                            unfocusedLabelColor = secondaryText(darkTheme),
                            cursorColor = Accent
                        ),
                        label = { Text("4-digit PIN", color = secondaryText(darkTheme)) }
                    )
                    if (pinError.isNotBlank()) Text(pinError, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                Button(colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.White), onClick = { submitPin() }, enabled = pinInput.length == 4) { Text("Continue") }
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
        Text(title, color = secondaryText(darkTheme), style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold, letterSpacing = 1.35.sp,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        Surface(color = cardBackground(darkTheme), shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, borderColor(darkTheme))) { Column { content() } }
    }
}

@Composable
private fun SettingsRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 15.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Surface(color = AppBackground,
            shape = RoundedCornerShape(12.dp), modifier = Modifier.size(40.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
            }
        }
        Column(Modifier.padding(start = 13.dp).weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector, title: String, subtitle: String,
    checked: Boolean, onCheckedChange: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 15.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            shape = RoundedCornerShape(12.dp), modifier = Modifier.size(40.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
            }
        }
        Column(Modifier.padding(start = 13.dp).weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall, lineHeight = 17.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun PinLockScreen(accountEmail: String? = null, onUnlock: (String) -> Boolean) {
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
        Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(Color(0xFF120C19), Color.Black, Color.Black))
        ).padding(horizontal = 34.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Surface(color = Color(0xFF312249), shape = CircleShape, modifier = Modifier.size(76.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Lock, null, tint = Color.White, modifier = Modifier.size(32.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("My Notes is locked", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Medium, color = Color.White, letterSpacing = 0.sp)
        Spacer(Modifier.height(7.dp))
        Text("Enter your PIN", color = Color.White)
        if (!accountEmail.isNullOrBlank()) Text(accountEmail, color = Color.White.copy(alpha = 0.78f), style = MaterialTheme.typography.labelSmall)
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
            Text("Incorrect PIN. Try again.", color = Color.White)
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
    Surface(color = Color(0xFF21172B), shape = CircleShape,
        border = BorderStroke(1.dp, Color(0xFF312249)), modifier = Modifier.size(62.dp).clickable(onClick = onClick)) {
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
