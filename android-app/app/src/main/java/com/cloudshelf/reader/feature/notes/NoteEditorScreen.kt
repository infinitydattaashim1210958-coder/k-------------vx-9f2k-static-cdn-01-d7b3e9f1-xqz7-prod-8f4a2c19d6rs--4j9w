package com.cloudshelf.reader.feature.notes

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Preview
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudshelf.reader.core.document.DocumentUriHelper
import com.cloudshelf.reader.data.repository.ProductivityRepository
import com.cloudshelf.reader.domain.model.MindMapNode
import com.cloudshelf.reader.domain.model.NoteFolder
import com.cloudshelf.reader.domain.model.NoteItem
import com.cloudshelf.reader.domain.model.NoteKind
import com.cloudshelf.reader.feature.reader.PdfDocumentTools
import com.cloudshelf.reader.feature.word.MarkdownViewBlock
import com.cloudshelf.reader.feature.word.PureMarkdownProcessor
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID
import javax.inject.Inject

/**
 * Pure helper for immutable Mind Map tree edits (unit-tested in ProductivityAndMigrationTest).
 */
object MindMapTreeHelper {
    fun addChild(root: MindMapNode, parentId: String, childText: String): MindMapNode {
        val trimmed = childText.trim()
        if (trimmed.isEmpty()) return root
        if (root.id == parentId) {
            return root.copy(
                children = root.children + MindMapNode(id = UUID.randomUUID().toString(), text = trimmed)
            )
        }
        return root.copy(children = root.children.map { addChild(it, parentId, trimmed) })
    }

    fun renameNode(root: MindMapNode, nodeId: String, newText: String): MindMapNode {
        if (root.id == nodeId) return root.copy(text = newText)
        return root.copy(children = root.children.map { renameNode(it, nodeId, newText) })
    }

    fun removeNode(root: MindMapNode, nodeId: String): MindMapNode {
        if (root.id == nodeId) return root
        return root.copy(
            children = root.children.filterNot { it.id == nodeId }.map { removeNode(it, nodeId) }
        )
    }

    fun countNodes(root: MindMapNode): Int = 1 + root.children.sumOf { countNodes(it) }
}

@HiltViewModel
class NoteEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val repo: ProductivityRepository
) : ViewModel() {

    private val noteId: String = checkNotNull(savedStateHandle["noteId"])

    private val _note = MutableStateFlow<NoteItem?>(null)
    val note: StateFlow<NoteItem?> = _note.asStateFlow()

    val folders: StateFlow<List<NoteFolder>> = repo.observeFolders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    init {
        viewModelScope.launch {
            _note.value = repo.getNoteById(noteId) ?: NoteItem(
                id = noteId,
                title = "Untitled Note",
                contentMarkdown = ""
            )
        }
    }

    fun updateTitle(title: String) {
        _note.value = _note.value?.copy(title = title)
    }

    fun updateContent(content: String) {
        _note.value = _note.value?.copy(contentMarkdown = content)
    }

    fun appendSnippet(snippet: String) {
        val current = _note.value?.contentMarkdown.orEmpty()
        val next = if (current.isBlank()) snippet else "$current\n$snippet"
        updateContent(next)
    }

    fun toggleMarkdownTask(lineIdx: Int) {
        val current = _note.value?.contentMarkdown.orEmpty()
        updateContent(PureMarkdownProcessor.toggleTaskAtLine(current, lineIdx))
        save()
    }

    fun setFolder(folderId: String?) {
        _note.value = _note.value?.copy(folderId = folderId)
        save()
    }

    fun attachPhoto(uri: Uri) {
        viewModelScope.launch {
            DocumentUriHelper.stageUri(context, uri).onSuccess { staged ->
                val curr = _note.value ?: return@onSuccess
                val updated = curr.copy(
                    kind = if (curr.kind == NoteKind.NOTE) NoteKind.PHOTO else curr.kind,
                    attachmentPaths = curr.attachmentPaths + staged.file.absolutePath
                )
                _note.value = updated
                repo.saveNote(updated)
                _status.value = "Photo attached"
            }
        }
    }

    fun removeAttachment(path: String) {
        val curr = _note.value ?: return
        _note.value = curr.copy(attachmentPaths = curr.attachmentPaths.filterNot { it == path })
        save()
    }

    fun addMindMapChild(parentId: String, text: String) {
        val curr = _note.value ?: return
        val root = curr.mindMapRoot ?: MindMapNode("root", curr.title.ifBlank { "Idea" })
        _note.value = curr.copy(mindMapRoot = MindMapTreeHelper.addChild(root, parentId, text))
        save()
    }

    fun renameMindMapNode(nodeId: String, text: String) {
        val curr = _note.value ?: return
        val root = curr.mindMapRoot ?: return
        _note.value = curr.copy(mindMapRoot = MindMapTreeHelper.renameNode(root, nodeId, text))
        save()
    }

    fun deleteMindMapNode(nodeId: String) {
        val curr = _note.value ?: return
        val root = curr.mindMapRoot ?: return
        _note.value = curr.copy(mindMapRoot = MindMapTreeHelper.removeNode(root, nodeId))
        save()
    }

    fun save() {
        val curr = _note.value ?: return
        viewModelScope.launch {
            _note.value = repo.saveNote(curr)
            _status.value = "Saved"
        }
    }

    fun exportPdf() {
        val curr = _note.value ?: return
        viewModelScope.launch {
            val out = DocumentUriHelper.exportFile(context, "${DocumentUriHelper.sanitizeFileName(curr.title, "note")}.pdf")
            PdfDocumentTools.createPdfFromText(curr.title, curr.contentMarkdown, out)
                .onSuccess { f -> DocumentUriHelper.shareFile(context, f, "application/pdf") }
                .onFailure { _status.value = it.message }
        }
    }

    fun clearStatus() { _status.value = null }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
    onBack: () -> Unit,
    onEditPhoto: (String) -> Unit,
    viewModel: NoteEditorViewModel = hiltViewModel()
) {
    val note by viewModel.note.collectAsState()
    val folders by viewModel.folders.collectAsState()
    val status by viewModel.status.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    var previewMarkdown by remember { mutableStateOf(false) }
    var showFolderMenu by remember { mutableStateOf(false) }
    var pendingMindMapParentId by remember { mutableStateOf<String?>(null) }
    var mindMapInput by remember { mutableStateOf("") }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.attachPhoto(uri)
    }

    LaunchedEffect(status) {
        status?.let {
            snackbar.showSnackbar(it)
            viewModel.clearStatus()
        }
    }

    val current = note ?: return

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(if (current.kind == NoteKind.MIND_MAP) "Mind Map" else "Note Editor") },
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.save()
                        onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (current.kind != NoteKind.MIND_MAP) {
                        IconButton(onClick = { previewMarkdown = !previewMarkdown }) {
                            Icon(Icons.Default.Preview, contentDescription = "Toggle preview")
                        }
                    }
                    IconButton(onClick = { photoPicker.launch("image/*") }) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = "Attach photo")
                    }
                    IconButton(onClick = { showFolderMenu = true }) {
                        Icon(Icons.Default.Folder, contentDescription = "Move to folder")
                    }
                    DropdownMenu(expanded = showFolderMenu, onDismissRequest = { showFolderMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("No Folder") },
                            onClick = { viewModel.setFolder(null); showFolderMenu = false }
                        )
                        folders.forEach { f ->
                            DropdownMenuItem(
                                text = { Text(f.name) },
                                onClick = { viewModel.setFolder(f.id); showFolderMenu = false }
                            )
                        }
                    }
                    IconButton(onClick = { viewModel.exportPdf() }) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = "Export PDF")
                    }
                    IconButton(onClick = { viewModel.save() }) {
                        Icon(Icons.Default.Save, contentDescription = "Save note")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = current.title,
                onValueChange = viewModel::updateTitle,
                label = { Text("Title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (current.kind == NoteKind.MIND_MAP) {
                val root = current.mindMapRoot ?: MindMapNode("root", current.title.ifBlank { "Central Idea" })
                Text("Mind Map Nodes (${MindMapTreeHelper.countNodes(root)})", style = MaterialTheme.typography.titleSmall)
                MindMapNodeBranch(
                    node = root,
                    depth = 0,
                    isRoot = true,
                    onAddChild = { id ->
                        pendingMindMapParentId = id
                        mindMapInput = ""
                    },
                    onDelete = { id -> viewModel.deleteMindMapNode(id) }
                )
            } else {
                // Markdown Formatting Toolbar
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    IconButton(onClick = { viewModel.appendSnippet("**Bold text**") }) {
                        Icon(Icons.Default.FormatBold, contentDescription = "Bold")
                    }
                    IconButton(onClick = { viewModel.appendSnippet("*Italic text*") }) {
                        Icon(Icons.Default.FormatItalic, contentDescription = "Italic")
                    }
                    IconButton(onClick = { viewModel.appendSnippet("- [ ] Task item") }) {
                        Icon(Icons.Default.CheckBox, contentDescription = "Task checkbox")
                    }
                    OutlinedButton(onClick = { viewModel.appendSnippet("# Heading") }) {
                        Text("H1")
                    }
                    OutlinedButton(onClick = { viewModel.appendSnippet("- Bullet point") }) {
                        Text("List")
                    }
                }

                if (previewMarkdown) {
                    val blocks = remember(current.contentMarkdown) {
                        PureMarkdownProcessor.parse(current.contentMarkdown)
                    }
                    Surface(
                        tonalElevation = 1.dp,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (blocks.isEmpty()) {
                                Text("Nothing to preview yet.", style = MaterialTheme.typography.bodyMedium)
                            }
                            blocks.forEach { block ->
                                when (block) {
                                    is MarkdownViewBlock.Heading -> Text(block.text, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    is MarkdownViewBlock.TaskItem -> Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.clickable { viewModel.toggleMarkdownTask(block.lineIndex) }
                                    ) {
                                        Checkbox(checked = block.checked, onCheckedChange = { viewModel.toggleMarkdownTask(block.lineIndex) })
                                        Text(
                                            block.text,
                                            textDecoration = if (block.checked) TextDecoration.LineThrough else TextDecoration.None
                                        )
                                    }
                                    is MarkdownViewBlock.BulletItem -> Text("• ${block.text}")
                                    is MarkdownViewBlock.Quote -> Text("“${block.text}”", fontWeight = FontWeight.Medium)
                                    is MarkdownViewBlock.CodeBlock -> Text(block.code, style = MaterialTheme.typography.bodySmall)
                                    is MarkdownViewBlock.Divider -> HorizontalDivider()
                                    is MarkdownViewBlock.Paragraph -> Text(block.text)
                                }
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = current.contentMarkdown,
                        onValueChange = viewModel::updateContent,
                        label = { Text("Markdown / Rich Notes") },
                        minLines = 10,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (current.attachmentPaths.isNotEmpty()) {
                Text("Attached Photos (${current.attachmentPaths.size})", style = MaterialTheme.typography.titleSmall)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    current.attachmentPaths.forEach { path ->
                        val bmp = remember(path) { runCatching { BitmapFactory.decodeFile(path) }.getOrNull() }
                        Surface(
                            tonalElevation = 2.dp,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.clickable { onEditPhoto(path) }
                        ) {
                            Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Attachment",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(96.dp).clip(RoundedCornerShape(8.dp))
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Edit Photo", style = MaterialTheme.typography.labelSmall)
                                    IconButton(onClick = { viewModel.removeAttachment(path) }, modifier = Modifier.size(24.dp)) {
                                        Icon(Icons.Default.Delete, contentDescription = "Remove photo", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingMindMapParentId?.let { parentId ->
        AlertDialog(
            onDismissRequest = { pendingMindMapParentId = null },
            title = { Text("Add Mind Map Branch") },
            text = {
                OutlinedTextField(
                    value = mindMapInput,
                    onValueChange = { mindMapInput = it },
                    label = { Text("Branch topic") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.addMindMapChild(parentId, mindMapInput)
                    pendingMindMapParentId = null
                }) { Text("Add") }
            },
            dismissButton = {
                TextButton(onClick = { pendingMindMapParentId = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun MindMapNodeBranch(
    node: MindMapNode,
    depth: Int,
    isRoot: Boolean,
    onAddChild: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = (depth * 18).dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            tonalElevation = if (isRoot) 3.dp else 1.dp,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = node.text,
                    fontWeight = if (isRoot) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onAddChild(node.id) }) {
                    Icon(Icons.Default.Add, contentDescription = "Add branch")
                }
                if (!isRoot) {
                    IconButton(onClick = { onDelete(node.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete node")
                    }
                }
            }
        }
        node.children.forEach { child ->
            MindMapNodeBranch(
                node = child,
                depth = depth + 1,
                isRoot = false,
                onAddChild = onAddChild,
                onDelete = onDelete
            )
        }
    }
}
