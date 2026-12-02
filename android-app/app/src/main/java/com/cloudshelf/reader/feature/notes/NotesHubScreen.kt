package com.cloudshelf.reader.feature.notes

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudshelf.reader.core.design.GlassSurfaceCard
import com.cloudshelf.reader.core.security.AppLockHelper
import com.cloudshelf.reader.data.repository.ProductivityRepository
import com.cloudshelf.reader.domain.model.MindMapNode
import com.cloudshelf.reader.domain.model.NoteFolder
import com.cloudshelf.reader.domain.model.NoteItem
import com.cloudshelf.reader.domain.model.NoteKind
import com.cloudshelf.reader.domain.model.ThoughtOfTheDay
import com.cloudshelf.reader.feature.widgets.CloudShelfWidgets
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class NotesHubViewModel @Inject constructor(
    private val repo: ProductivityRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedFolderId = MutableStateFlow<String?>(null)
    val selectedFolderId: StateFlow<String?> = _selectedFolderId.asStateFlow()

    private val _thought = MutableStateFlow(repo.thoughtForToday())
    val thought: StateFlow<ThoughtOfTheDay> = _thought.asStateFlow()

    val folders: StateFlow<List<NoteFolder>> = repo.observeFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val notes: StateFlow<List<NoteItem>> = combine(
        repo.observeNotes(),
        _searchQuery,
        _selectedFolderId
    ) { all, query, folder ->
        all.filter { item ->
            val matchesFolder = folder == null || item.folderId == folder
            val matchesQuery = query.isBlank() ||
                item.title.contains(query, ignoreCase = true) ||
                item.contentMarkdown.contains(query, ignoreCase = true)
            matchesFolder && matchesQuery
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun setSearchQuery(q: String) { _searchQuery.value = q }
    fun selectFolder(id: String?) { _selectedFolderId.value = id }

    fun createFolder(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { repo.createOrUpdateFolder(name) }
    }

    fun deleteFolder(id: String) {
        viewModelScope.launch {
            if (_selectedFolderId.value == id) _selectedFolderId.value = null
            repo.deleteFolder(id)
        }
    }

    fun togglePin(note: NoteItem) {
        viewModelScope.launch { repo.saveNote(note.copy(pinned = !note.pinned)) }
    }

    fun deleteNote(id: String) {
        viewModelScope.launch { repo.deleteNote(id) }
    }

    fun createNewNote(kind: NoteKind, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val saved = repo.saveNote(
                NoteItem(
                    id = UUID.randomUUID().toString(),
                    title = when (kind) {
                        NoteKind.MIND_MAP -> "Mind Map"
                        NoteKind.PHOTO -> "Photo Note"
                        NoteKind.VOICE -> "Voice Note"
                        NoteKind.NOTE -> "Untitled Note"
                    },
                    contentMarkdown = "",
                    folderId = _selectedFolderId.value,
                    kind = kind,
                    mindMapRoot = if (kind == NoteKind.MIND_MAP) {
                        MindMapNode(id = "root", text = "Central Idea")
                    } else null
                )
            )
            onCreated(saved.id)
        }
    }

    fun saveReflection(text: String) {
        val current = _thought.value
        repo.saveDailyReflection(current.epochDay, text)
        _thought.value = repo.thoughtForToday()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesHubScreen(
    onOpenNote: (noteId: String) -> Unit,
    onOpenTodoShopping: () -> Unit,
    onOpenVoiceMemos: () -> Unit,
    viewModel: NotesHubViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val notes by viewModel.notes.collectAsState()
    val folders by viewModel.folders.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val selectedFolderId by viewModel.selectedFolderId.collectAsState()
    val thought by viewModel.thought.collectAsState()

    var lockedIds by remember { mutableStateOf(AppLockHelper.lockedNoteIds(context)) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var showThoughtDialog by remember { mutableStateOf(false) }
    var reflectionDraft by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Notes & Productivity") },
                actions = {
                    IconButton(onClick = onOpenTodoShopping) {
                        Icon(Icons.Default.Checklist, contentDescription = "To-Do & Shopping")
                    }
                    IconButton(onClick = onOpenVoiceMemos) {
                        Icon(Icons.Default.Mic, contentDescription = "Voice Memos")
                    }
                    IconButton(onClick = { showNewFolderDialog = true }) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = "New Folder")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { viewModel.createNewNote(NoteKind.NOTE, onOpenNote) }) {
                Icon(Icons.Default.Add, contentDescription = "New Note")
            }
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = viewModel::setSearchQuery,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    label = { Text("Search notes & mind maps") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Thought of the Day card
            item {
                GlassSurfaceCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            reflectionDraft = thought.savedReflection.orEmpty()
                            showThoughtDialog = true
                        }
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Thought of the Day", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Text("“${thought.quote}”", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(thought.reflection, style = MaterialTheme.typography.bodySmall)
                        if (!thought.savedReflection.isNullOrBlank()) {
                            Text(
                                "Your reflection: ${thought.savedReflection}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        } else {
                            Text("Tap to record today's reflection", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            // Quick Productivity Action Row
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(onClick = { viewModel.createNewNote(NoteKind.NOTE, onOpenNote) }) {
                        Icon(Icons.Default.NoteAdd, contentDescription = null)
                        Spacer(Modifier.padding(2.dp))
                        Text("Markdown Note")
                    }
                    OutlinedButton(onClick = { viewModel.createNewNote(NoteKind.MIND_MAP, onOpenNote) }) {
                        Icon(Icons.Default.AccountTree, contentDescription = null)
                        Spacer(Modifier.padding(2.dp))
                        Text("Mind Map")
                    }
                    OutlinedButton(onClick = onOpenTodoShopping) {
                        Icon(Icons.Default.Checklist, contentDescription = null)
                        Spacer(Modifier.padding(2.dp))
                        Text("To-Do & Shopping")
                    }
                    OutlinedButton(onClick = onOpenVoiceMemos) {
                        Icon(Icons.Default.Mic, contentDescription = null)
                        Spacer(Modifier.padding(2.dp))
                        Text("Voice Memo")
                    }
                }
            }

            // Folder filter chips
            if (folders.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedFolderId == null,
                            onClick = { viewModel.selectFolder(null) },
                            label = { Text("All") }
                        )
                        folders.forEach { folder ->
                            FilterChip(
                                selected = selectedFolderId == folder.id,
                                onClick = { viewModel.selectFolder(folder.id) },
                                label = { Text(folder.name) }
                            )
                        }
                    }
                }
            }

            if (notes.isEmpty()) {
                item {
                    Surface(
                        tonalElevation = 1.dp,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "No notes yet. Tap + to create a Markdown note, Mind Map, or Voice Memo.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }
            } else {
                items(notes, key = { it.id }) { note ->
                    val isLocked = note.id in lockedIds
                    Surface(
                        onClick = {
                            if (isLocked && activity != null) {
                                AppLockHelper.authenticate(
                                    activity = activity,
                                    title = "Unlock Protected Note",
                                    subtitle = note.title.ifBlank { "Private Note" }
                                ) {
                                    onOpenNote(note.id)
                                }
                            } else {
                                onOpenNote(note.id)
                            }
                        },
                        tonalElevation = if (note.pinned) 3.dp else 1.dp,
                        border = if (note.pinned) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (isLocked) {
                                    Icons.Default.Lock
                                } else {
                                    when (note.kind) {
                                        NoteKind.MIND_MAP -> Icons.Default.AccountTree
                                        NoteKind.PHOTO -> Icons.Default.Photo
                                        NoteKind.VOICE -> Icons.Default.GraphicEq
                                        NoteKind.NOTE -> Icons.Default.NoteAdd
                                    }
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(Modifier.weight(1f)) {
                                Text(note.title.ifBlank { "Untitled" }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val preview = if (isLocked) {
                                    "Locked note — biometric/PIN required"
                                } else {
                                    when (note.kind) {
                                        NoteKind.MIND_MAP -> "Mind Map · ${note.mindMapRoot?.text ?: "Root"}"
                                        NoteKind.VOICE -> "Voice recording (${note.voiceDurationMs / 1000}s)"
                                        else -> note.contentMarkdown.ifBlank { "Empty note" }
                                    }
                                }
                                Text(preview, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(
                                onClick = {
                                    if (!isLocked) {
                                        lockedIds = AppLockHelper.setNoteLocked(context, note.id, true)
                                        CloudShelfWidgets.refreshAll(context)
                                    } else if (activity != null) {
                                        AppLockHelper.authenticate(
                                            activity = activity,
                                            title = "Remove Note Lock",
                                            subtitle = note.title.ifBlank { "Private Note" }
                                        ) {
                                            lockedIds = AppLockHelper.setNoteLocked(context, note.id, false)
                                            CloudShelfWidgets.refreshAll(context)
                                        }
                                    } else {
                                        lockedIds = AppLockHelper.setNoteLocked(context, note.id, false)
                                        CloudShelfWidgets.refreshAll(context)
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = if (isLocked) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = if (isLocked) "Unlock note" else "Lock note",
                                    tint = if (isLocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { viewModel.togglePin(note) }) {
                                Icon(
                                    Icons.Default.PushPin,
                                    contentDescription = "Pin",
                                    tint = if (note.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { viewModel.deleteNote(note.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("New Note Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.createFolder(newFolderName)
                    newFolderName = ""
                    showNewFolderDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showThoughtDialog) {
        AlertDialog(
            onDismissRequest = { showThoughtDialog = false },
            title = { Text("Daily Reflection") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("“${thought.quote}”", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    OutlinedTextField(
                        value = reflectionDraft,
                        onValueChange = { reflectionDraft = it },
                        label = { Text("Your note for today") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.saveReflection(reflectionDraft)
                    showThoughtDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showThoughtDialog = false }) { Text("Close") }
            }
        )
    }
}
