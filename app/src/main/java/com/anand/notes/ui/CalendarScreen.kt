package com.anand.notes.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.anand.notes.data.NoteEntity
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun CalendarDialog(
    notes: List<NoteEntity>,
    darkTheme: Boolean,
    onDismiss: () -> Unit,
    onOpenNote: (NoteEntity) -> Unit
) {
    val background = if (darkTheme) Color(0xFF0B0A0D) else Color(0xFFFBF9FC)
    val surface = if (darkTheme) Color(0xFF211824) else Color.White
    val text = if (darkTheme) Color(0xFFF5EDF8) else Color(0xFF201824)
    val muted = if (darkTheme) Color(0xFFB5A8BC) else Color(0xFF77707D)
    val accent = Color(0xFFB18AC8)
    var month by remember { mutableStateOf(YearMonth.now()) }
    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()) }
    val timeFormatter = remember { DateTimeFormatter.ofPattern("h:mm a", Locale.getDefault()) }
    val notesByDate = remember(notes) {
        notes.filter { !it.isDeleted && !it.isArchived }
            .groupBy { Instant.ofEpochMilli(it.updatedAt).atZone(ZoneId.systemDefault()).toLocalDate() }
    }
    val firstOffset = month.atDay(1).dayOfWeek.value % 7
    val cellCount = ((firstOffset + month.lengthOfMonth() + 6) / 7) * 7
    val days = (0 until cellCount).map { index ->
        val day = index - firstOffset + 1
        if (day in 1..month.lengthOfMonth()) month.atDay(day) else null
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.96f).fillMaxHeight(0.92f),
            color = background,
            shape = RoundedCornerShape(26.dp),
            border = BorderStroke(1.dp, if (darkTheme) Color(0xFF3A2A42) else Color(0xFFE8E0EB))
        ) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CalendarMonth, contentDescription = null, tint = accent)
                    Text(
                        "Calendar",
                        modifier = Modifier.weight(1f).padding(start = 10.dp),
                        color = text,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(onClick = onDismiss) {
                        Text("✕", color = muted, fontSize = 20.sp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        month = month.minusMonths(1)
                        selectedDate = month.atDay(1)
                    }) { Icon(Icons.Default.ChevronLeft, "Previous month", tint = text) }
                    Text(
                        month.format(dateFormatter),
                        modifier = Modifier.weight(1f),
                        color = text,
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.titleMedium
                    )
                    IconButton(onClick = {
                        month = month.plusMonths(1)
                        selectedDate = month.atDay(1)
                    }) { Icon(Icons.Default.ChevronRight, "Next month", tint = text) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 6.dp)) {
                    listOf("S", "M", "T", "W", "T", "F", "S").forEach { label ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Text(label, color = muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                days.chunked(7).forEach { week ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        week.forEach { date ->
                            val hasNotes = date != null && !notesByDate[date].isNullOrEmpty()
                            val isSelected = date == selectedDate
                            val isToday = date == LocalDate.now()
                            Surface(
                                modifier = Modifier.weight(1f).height(44.dp)
                                    .clickable(enabled = date != null) {
                                        if (date != null) selectedDate = date
                                    },
                                color = if (isSelected) accent.copy(alpha = 0.25f) else Color.Transparent,
                                shape = RoundedCornerShape(12.dp),
                                border = when {
                                    isSelected -> BorderStroke(1.dp, accent)
                                    isToday -> BorderStroke(1.dp, accent.copy(alpha = 0.55f))
                                    else -> null
                                }
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center) {
                                    if (date != null) {
                                        Text(
                                            date.dayOfMonth.toString(),
                                            color = if (isSelected) accent else text,
                                            fontSize = 14.sp,
                                            fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal
                                        )
                                        if (hasNotes) {
                                            Box(Modifier.padding(top = 2.dp).size(4.dp)
                                                .then(Modifier), contentAlignment = Alignment.Center) {
                                                Surface(color = accent, shape = RoundedCornerShape(50),
                                                    modifier = Modifier.size(4.dp)) {}
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    selectedDate.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())),
                    color = text,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    (notesByDate[selectedDate]?.size ?: 0).toString() + " notes updated",
                    color = muted,
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                val selectedNotes = notesByDate[selectedDate].orEmpty().sortedByDescending { it.updatedAt }
                if (selectedNotes.isEmpty()) {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        Text("No notes for this date", color = muted)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(selectedNotes, key = { it.id }) { note ->
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable { onOpenNote(note) },
                                colors = CardDefaults.cardColors(containerColor = surface),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, if (darkTheme) Color(0xFF3A2A42) else Color(0xFFE9E2EC))
                            ) {
                                Column(Modifier.padding(13.dp)) {
                                    Text(note.title.ifBlank { "Untitled note" },
                                        color = text, fontWeight = FontWeight.SemiBold,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (note.content.isNotBlank()) {
                                        Text(note.content, color = muted, fontSize = 13.sp,
                                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(
                                        Instant.ofEpochMilli(note.updatedAt).atZone(ZoneId.systemDefault())
                                            .format(timeFormatter),
                                        color = accent, fontSize = 11.sp,
                                        modifier = Modifier.padding(top = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
