package com.cloudshelf.reader.feature.word

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudshelf.reader.core.document.DocumentUriHelper
import com.cloudshelf.reader.core.rustbridge.ArtefactNativeBridge
import com.cloudshelf.reader.core.rustbridge.gen.DocumentInfo
import com.cloudshelf.reader.core.rustbridge.gen.MobileException
import com.cloudshelf.reader.core.rustbridge.toBitmap
import com.cloudshelf.reader.feature.reader.PdfDocumentTools
import com.cloudshelf.reader.feature.reader.ReaderTtsController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/**
 * Pure-Kotlin Markdown block representation used for instant rendering, task toggling, and fallback
 * when running without the native Rust library.
 */
sealed class MarkdownViewBlock {
    data class Heading(val level: Int, val text: String, val lineIndex: Int) : MarkdownViewBlock()
    data class TaskItem(val checked: Boolean, val text: String, val lineIndex: Int) : MarkdownViewBlock()
    data class BulletItem(val text: String, val lineIndex: Int) : MarkdownViewBlock()
    data class Quote(val text: String, val lineIndex: Int) : MarkdownViewBlock()
    data class CodeBlock(val code: String, val lineIndex: Int) : MarkdownViewBlock()
    data class Divider(val lineIndex: Int) : MarkdownViewBlock()
    data class Paragraph(val text: String, val lineIndex: Int) : MarkdownViewBlock()
}

object PureMarkdownProcessor {
    fun parse(source: String): List<MarkdownViewBlock> {
        val out = mutableListOf<MarkdownViewBlock>()
        val lines = source.lines()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            when {
                trimmed.startsWith("```") -> {
                    val startLine = i
                    val buf = StringBuilder()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) {
                        if (buf.isNotEmpty()) buf.append('\n')
                        buf.append(lines[i])
                        i++
                    }
                    out.add(MarkdownViewBlock.CodeBlock(buf.toString(), startLine))
                }
                trimmed == "---" || trimmed == "***" -> out.add(MarkdownViewBlock.Divider(i))
                trimmed.startsWith("#") -> {
                    val level = trimmed.takeWhile { it == '#' }.length.coerceIn(1, 6)
                    val title = trimmed.drop(level).trim()
                    if (title.isNotBlank()) out.add(MarkdownViewBlock.Heading(level, title, i))
                }
                trimmed.startsWith("- [ ] ") || trimmed.startsWith("* [ ] ") -> {
                    out.add(MarkdownViewBlock.TaskItem(false, trimmed.drop(6), i))
                }
                trimmed.startsWith("- [x] ", ignoreCase = true) || trimmed.startsWith("* [x] ", ignoreCase = true) -> {
                    out.add(MarkdownViewBlock.TaskItem(true, trimmed.drop(6), i))
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    out.add(MarkdownViewBlock.BulletItem(trimmed.drop(2), i))
                }
                trimmed.startsWith("> ") -> {
                    out.add(MarkdownViewBlock.Quote(trimmed.drop(2), i))
                }
                trimmed.isNotBlank() -> {
                    out.add(MarkdownViewBlock.Paragraph(line, i))
                }
            }
            i++
        }
        return out
    }

    fun toggleTaskAtLine(source: String, lineIndex: Int): String {
        val lines = source.lines().toMutableList()
        if (lineIndex !in lines.indices) return source
        val raw = lines[lineIndex]
        lines[lineIndex] = when {
            raw.contains("- [ ] ") -> raw.replaceFirst("- [ ] ", "- [x] ")
            raw.contains("* [ ] ") -> raw.replaceFirst("* [ ] ", "* [x] ")
            raw.contains("- [x] ", ignoreCase = true) -> raw.replaceFirst(Regex("- \\[[xX]] "), "- [ ] ")
            raw.contains("* [x] ", ignoreCase = true) -> raw.replaceFirst(Regex("\\* \\[[xX]] "), "* [ ] ")
            else -> raw
        }
        return lines.joinToString("\n")
    }
}

data class WordUiState(
    val isLoading: Boolean = true,
    val title: String = "Document",
    val isMarkdownOrText: Boolean = false,
    val plainSource: String = "",
    val markdownBlocks: List<MarkdownViewBlock> = emptyList(),
    val isEditingPlain: Boolean = false,
    val docInfo: DocumentInfo? = null,
    val pageCount: Int = 0,
    val searchQuery: String = "",
    val searchHits: List<Int> = emptyList(),
    val needsPassword: Boolean = false,
    val passwordError: String? = null,
    val error: String? = null,
    val statusBanner: String? = null
)

@HiltViewModel
class WordDocumentViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val bridge: ArtefactNativeBridge
) : ViewModel() {

    private val filePath: String = checkNotNull(savedStateHandle["filePath"])
    private val titleArg: String = savedStateHandle.get<String>("title").orEmpty()

    private val _state = MutableStateFlow(WordUiState(title = titleArg.ifBlank { File(filePath).name }))
    val state: StateFlow<WordUiState> = _state.asStateFlow()

    val ttsController = ReaderTtsController(context)
    private var nativeDocId: ULong? = null

    init {
        openDocument()
    }

    fun submitPassword(password: String) {
        openDocument(password)
    }

    private fun openDocument(password: String? = null) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, needsPassword = false, passwordError = null, error = null)
            val file = File(filePath)
            if (!file.isFile) {
                _state.value = _state.value.copy(isLoading = false, error = "File not found: $filePath")
                return@launch
            }
            val ext = file.extension.lowercase()
            if (ext in setOf("md", "markdown", "txt", "log")) {
                val raw = withContext(Dispatchers.IO) { file.readText() }
                _state.value = _state.value.copy(
                    isLoading = false,
                    isMarkdownOrText = true,
                    plainSource = raw,
                    markdownBlocks = PureMarkdownProcessor.parse(raw),
                    pageCount = 1
                )
                return@launch
            }

            if (!bridge.isNativeAvailable) {
                _state.value = _state.value.copy(
                    isLoading = false,
                    error = "Opening .$ext Word documents requires the native WordCraft engine (libartefact.so)."
                )
                return@launch
            }

            bridge.command { it.open(file.absolutePath, password) }
                .onSuccess { info ->
                    nativeDocId = info.id
                    _state.value = _state.value.copy(
                        isLoading = false,
                        isMarkdownOrText = false,
                        docInfo = info,
                        pageCount = info.pages.size,
                        needsPassword = false,
                        passwordError = null
                    )
                }
                .onFailure { err ->
                    when (err) {
                        is MobileException.NeedsPassword -> _state.value = _state.value.copy(
                            isLoading = false,
                            needsPassword = true,
                            passwordError = null
                        )
                        is MobileException.WrongPassword -> _state.value = _state.value.copy(
                            isLoading = false,
                            needsPassword = true,
                            passwordError = "Incorrect password. Please try again."
                        )
                        else -> _state.value = _state.value.copy(
                            isLoading = false,
                            error = err.message ?: "Failed to open Word document"
                        )
                    }
                }
        }
    }

    suspend fun renderWordPage(pageIndex: Int, widthPx: Int = 1080): Bitmap? {
        val docId = nativeDocId ?: return null
        val info = _state.value.docInfo ?: return null
        val session = bridge.session ?: return null
        val page = info.pages.getOrNull(pageIndex) ?: return null
        val scale = (widthPx.toFloat() / page.width.coerceAtLeast(1f)).coerceIn(0.25f, 3.5f)
        return withContext(bridge.renders) {
            runCatching {
                val img = session.renderPage(docId, pageIndex.toUInt(), scale, null)
                img.toBitmap()
            }.getOrNull()
        }
    }

    fun updatePlainSource(next: String) {
        _state.value = _state.value.copy(
            plainSource = next,
            markdownBlocks = PureMarkdownProcessor.parse(next)
        )
    }

    fun toggleMarkdownTask(lineIndex: Int) {
        val updated = PureMarkdownProcessor.toggleTaskAtLine(_state.value.plainSource, lineIndex)
        updatePlainSource(updated)
    }

    fun toggleEditMode() {
        _state.value = _state.value.copy(isEditingPlain = !_state.value.isEditingPlain)
    }

    fun runWordCommand(command: String, paramsJson: String = "{}") {
        val docId = nativeDocId ?: return
        viewModelScope.launch {
            bridge.command { session ->
                session.wordCommand(docId, command, paramsJson)
                session.document(docId)
            }.onSuccess { info ->
                _state.value = _state.value.copy(
                    docInfo = info,
                    pageCount = info.pages.size,
                    statusBanner = "Applied $command"
                )
            }.onFailure { err ->
                _state.value = _state.value.copy(statusBanner = err.message ?: "Command failed")
            }
        }
    }

    fun insertWordText(text: String) {
        if (text.isBlank()) return
        val escaped = org.json.JSONObject.quote(text)
        runWordCommand("text.insert", """{"text":$escaped}""")
    }

    fun saveDocument() {
        viewModelScope.launch {
            val file = File(filePath)
            if (_state.value.isMarkdownOrText) {
                withContext(Dispatchers.IO) { file.writeText(_state.value.plainSource) }
                _state.value = _state.value.copy(statusBanner = "Saved ${file.name}")
                return@launch
            }
            val docId = nativeDocId ?: return@launch
            bridge.command { it.saveOffice(docId, file.absolutePath) }
                .onSuccess { _state.value = _state.value.copy(statusBanner = "Saved ${file.name}") }
                .onFailure { err -> _state.value = _state.value.copy(statusBanner = err.message ?: "Save failed") }
        }
    }

    fun exportPdf(shareAfter: Boolean) {
        viewModelScope.launch {
            val out = DocumentUriHelper.exportFile(context, "${File(filePath).nameWithoutExtension}.pdf")
            if (_state.value.isMarkdownOrText) {
                PdfDocumentTools.createPdfFromText(_state.value.title, _state.value.plainSource, out)
                    .onSuccess { f ->
                        _state.value = _state.value.copy(statusBanner = "Exported ${f.name}")
                        if (shareAfter) DocumentUriHelper.shareFile(context, f, "application/pdf")
                    }
                    .onFailure { err -> _state.value = _state.value.copy(statusBanner = err.message) }
                return@launch
            }
            val docId = nativeDocId ?: return@launch
            bridge.command { it.exportOffice(docId, "pdf", out.absolutePath) }
                .onSuccess {
                    _state.value = _state.value.copy(statusBanner = "Exported ${out.name}")
                    if (shareAfter) DocumentUriHelper.shareFile(context, out, "application/pdf")
                }
                .onFailure { err -> _state.value = _state.value.copy(statusBanner = err.message ?: "PDF export failed") }
        }
    }

    fun search(query: String) {
        _state.value = _state.value.copy(searchQuery = query)
        if (query.isBlank()) {
            _state.value = _state.value.copy(searchHits = emptyList())
            return
        }
        if (_state.value.isMarkdownOrText) {
            val hits = _state.value.plainSource.lines().mapIndexedNotNull { idx, line ->
                if (line.contains(query, ignoreCase = true)) idx else null
            }
            _state.value = _state.value.copy(searchHits = hits)
            return
        }
        val docId = nativeDocId ?: return
        viewModelScope.launch {
            val hits = mutableListOf<Int>()
            for (p in 0 until _state.value.pageCount) {
                val pageHits = bridge.command { it.findInPage(docId, p.toUInt(), query, false, false) }.getOrDefault(emptyList())
                if (pageHits.isNotEmpty()) hits.add(p)
            }
            _state.value = _state.value.copy(searchHits = hits)
        }
    }

    fun speakAllOrPage(pageIndex: Int = 0) {
        viewModelScope.launch {
            val text = if (_state.value.isMarkdownOrText) {
                _state.value.plainSource
            } else {
                val docId = nativeDocId ?: return@launch
                bridge.command { it.pagePlainText(docId, pageIndex.toUInt()) }.getOrDefault("")
            }
            if (text.isNotBlank()) ttsController.speak(text)
        }
    }

    fun clearBanner() {
        _state.value = _state.value.copy(statusBanner = null)
    }

    override fun onCleared() {
        ttsController.release()
        nativeDocId?.let { id -> runCatching { bridge.session?.close(id, true) } }
        super.onCleared()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordDocumentScreen(
    onBack: () -> Unit,
    viewModel: WordDocumentViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val ttsState by viewModel.ttsController.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val pageBitmaps = remember { mutableStateMapOf<Int, Bitmap>() }
    var showSearchSheet by remember { mutableStateOf(false) }
    var showInsertDialog by remember { mutableStateOf(false) }
    var insertTextInput by remember { mutableStateOf("") }

    LaunchedEffect(state.statusBanner) {
        state.statusBanner?.let {
            snackbar.showSnackbar(it)
            viewModel.clearBanner()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(state.title, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (state.isMarkdownOrText) {
                        IconButton(onClick = { viewModel.toggleEditMode() }) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit text")
                        }
                    } else {
                        IconButton(onClick = { showInsertDialog = true }) {
                            Icon(Icons.Default.Edit, contentDescription = "Insert text")
                        }
                    }
                    IconButton(onClick = { showSearchSheet = true }) {
                        Icon(Icons.Default.Search, contentDescription = "Find")
                    }
                    IconButton(onClick = {
                        if (ttsState.isSpeaking) viewModel.ttsController.stop() else viewModel.speakAllOrPage(0)
                    }) {
                        Icon(
                            if (ttsState.isSpeaking) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                            contentDescription = "Read aloud"
                        )
                    }
                    IconButton(onClick = { viewModel.saveDocument() }) {
                        Icon(Icons.Default.Save, contentDescription = "Save")
                    }
                    IconButton(onClick = { viewModel.exportPdf(shareAfter = true) }) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = "Export PDF")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (!state.isMarkdownOrText && state.docInfo != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = {
                        pageBitmaps.clear()
                        viewModel.runWordCommand("format.bold")
                    }) { Icon(Icons.Default.FormatBold, contentDescription = "Bold") }
                    IconButton(onClick = {
                        pageBitmaps.clear()
                        viewModel.runWordCommand("format.italic")
                    }) { Icon(Icons.Default.FormatItalic, contentDescription = "Italic") }
                    IconButton(onClick = {
                        pageBitmaps.clear()
                        viewModel.runWordCommand("edit.undo")
                    }) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo") }
                    IconButton(onClick = {
                        pageBitmaps.clear()
                        viewModel.runWordCommand("edit.redo")
                    }) { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo") }
                    val docPath = state.docInfo?.path?.takeIf { it.isNotBlank() }
                    FilterChip(
                        selected = false,
                        enabled = docPath != null,
                        onClick = { docPath?.let { DocumentUriHelper.shareFile(context, File(it), "application/octet-stream") } },
                        label = { Text("Share Original") }
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    state.error != null -> Text(
                        text = state.error ?: "Error",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.align(Alignment.Center).padding(20.dp)
                    )
                    state.isMarkdownOrText && state.isEditingPlain -> {
                        OutlinedTextField(
                            value = state.plainSource,
                            onValueChange = viewModel::updatePlainSource,
                            label = { Text("Markdown / Plain Text Editor") },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(12.dp)
                        )
                    }
                    state.isMarkdownOrText -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            state.markdownBlocks.forEach { block ->
                                when (block) {
                                    is MarkdownViewBlock.Heading -> Text(
                                        text = block.text,
                                        style = when (block.level) {
                                            1 -> MaterialTheme.typography.headlineMedium
                                            2 -> MaterialTheme.typography.headlineSmall
                                            else -> MaterialTheme.typography.titleMedium
                                        },
                                        fontWeight = FontWeight.Bold
                                    )
                                    is MarkdownViewBlock.TaskItem -> Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.clickable { viewModel.toggleMarkdownTask(block.lineIndex) }
                                    ) {
                                        Checkbox(
                                            checked = block.checked,
                                            onCheckedChange = { viewModel.toggleMarkdownTask(block.lineIndex) }
                                        )
                                        Text(
                                            text = block.text,
                                            textDecoration = if (block.checked) TextDecoration.LineThrough else TextDecoration.None
                                        )
                                    }
                                    is MarkdownViewBlock.BulletItem -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("•", fontWeight = FontWeight.Bold)
                                        Text(block.text)
                                    }
                                    is MarkdownViewBlock.Quote -> Surface(
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = block.text,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                    is MarkdownViewBlock.CodeBlock -> Surface(
                                        color = Color(0xFF0F172A),
                                        shape = RoundedCornerShape(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = block.code,
                                            color = Color(0xFFE2E8F0),
                                            fontFamily = FontFamily.Monospace,
                                            modifier = Modifier.padding(12.dp)
                                        )
                                    }
                                    is MarkdownViewBlock.Divider -> HorizontalDivider(Modifier.padding(vertical = 4.dp))
                                    is MarkdownViewBlock.Paragraph -> Text(block.text, style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            contentPadding = PaddingValues(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFFF1F5F9))
                        ) {
                            items((0 until state.pageCount).toList(), key = { it }) { pageIdx ->
                                val gen = state.docInfo?.generation ?: 0uL
                                LaunchedEffect(pageIdx, gen) {
                                    viewModel.renderWordPage(pageIdx)?.let { pageBitmaps[pageIdx] = it }
                                }
                                val bmp = pageBitmaps[pageIdx]
                                Surface(
                                    shadowElevation = 2.dp,
                                    color = Color.White,
                                    shape = RoundedCornerShape(4.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(
                                            if (bmp != null && bmp.height > 0) bmp.width.toFloat() / bmp.height.toFloat() else 0.707f
                                        )
                                ) {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Page ${pageIdx + 1}",
                                            contentScale = ContentScale.FillBounds,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            CircularProgressIndicator()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSearchSheet) {
        ModalBottomSheet(onDismissRequest = { showSearchSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Search Document", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::search,
                    label = { Text("Find text") },
                    modifier = Modifier.fillMaxWidth()
                )
                Text("${state.searchHits.size} matching ${if (state.isMarkdownOrText) "lines" else "pages"}")
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showInsertDialog) {
        AlertDialog(
            onDismissRequest = { showInsertDialog = false },
            title = { Text("Insert Text at Caret") },
            text = {
                OutlinedTextField(
                    value = insertTextInput,
                    onValueChange = { insertTextInput = it },
                    label = { Text("Text to insert") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pageBitmaps.clear()
                    viewModel.insertWordText(insertTextInput)
                    insertTextInput = ""
                    showInsertDialog = false
                }) { Text("Insert") }
            },
            dismissButton = {
                TextButton(onClick = { showInsertDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (state.needsPassword) {
        var passwordDraft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onBack,
            title = { Text("Password Required") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = state.passwordError ?: "This document is encrypted. Enter password to open.",
                        color = if (state.passwordError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = passwordDraft,
                        onValueChange = { passwordDraft = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.submitPassword(passwordDraft) },
                    enabled = passwordDraft.isNotEmpty()
                ) { Text("Unlock") }
            },
            dismissButton = {
                TextButton(onClick = onBack) { Text("Cancel") }
            }
        )
    }
}
