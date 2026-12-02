package com.cloudshelf.reader.feature.pdfeditor

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudshelf.reader.core.document.DocumentUriHelper
import com.cloudshelf.reader.core.rustbridge.ArtefactNativeBridge
import com.cloudshelf.reader.feature.reader.PdfDocumentTools
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class PdfToolsUiState(
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val lastOutputFiles: List<File> = emptyList(),
    val nativeReady: Boolean = false
)

@HiltViewModel
class PdfToolsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bridge: ArtefactNativeBridge
) : ViewModel() {

    private val _state = MutableStateFlow(PdfToolsUiState(nativeReady = bridge.isNativeAvailable))
    val state: StateFlow<PdfToolsUiState> = _state.asStateFlow()

    fun mergePdfs(uris: List<Uri>) {
        if (uris.size < 2) {
            _state.value = _state.value.copy(statusMessage = "Pick at least 2 PDF files to merge")
            return
        }
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = uris.mapNotNull { DocumentUriHelper.stageUri(context, it).getOrNull()?.file }
            val out = DocumentUriHelper.exportFile(context, "merged_${System.currentTimeMillis()}.pdf")
            PdfDocumentTools.mergePdfs(bridge, staged, out)
                .onSuccess { file ->
                    _state.value = _state.value.copy(
                        isBusy = false,
                        lastOutputFiles = listOf(file),
                        statusMessage = "Merged ${staged.size} PDFs -> ${file.name}"
                    )
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Merge failed")
                }
        }
    }

    fun splitPdf(uri: Uri, pagesPerPart: Int) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = DocumentUriHelper.stageUri(context, uri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            val dir = File(context.cacheDir, "exports/split_${System.currentTimeMillis()}")
            PdfDocumentTools.splitPdfEveryNPages(bridge, staged.file, pagesPerPart, dir, staged.file.nameWithoutExtension)
                .onSuccess { files ->
                    _state.value = _state.value.copy(
                        isBusy = false,
                        lastOutputFiles = files,
                        statusMessage = "Split into ${files.size} PDF files"
                    )
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Split failed")
                }
        }
    }

    fun compressPdf(uri: Uri) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = DocumentUriHelper.stageUri(context, uri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            val out = DocumentUriHelper.exportFile(context, "${staged.file.nameWithoutExtension}_compressed.pdf")
            PdfDocumentTools.compressPdf(bridge, staged.file, jpegQuality = 68, outputFile = out)
                .onSuccess { file ->
                    _state.value = _state.value.copy(
                        isBusy = false,
                        lastOutputFiles = listOf(file),
                        statusMessage = "Compressed (${file.length() / 1024} KB)"
                    )
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Compress failed")
                }
        }
    }

    fun createFromImages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = uris.mapNotNull { DocumentUriHelper.stageUri(context, it).getOrNull()?.file }
            val out = DocumentUriHelper.exportFile(context, "images_${System.currentTimeMillis()}.pdf")
            PdfDocumentTools.createPdfFromImages(bridge, staged, out)
                .onSuccess { file ->
                    _state.value = _state.value.copy(
                        isBusy = false,
                        lastOutputFiles = listOf(file),
                        statusMessage = "Created ${file.name} from ${staged.size} images"
                    )
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Creation failed")
                }
        }
    }

    fun createFromText(title: String, body: String) {
        if (body.isBlank()) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val out = DocumentUriHelper.exportFile(context, "${DocumentUriHelper.sanitizeFileName(title, "notes")}.pdf")
            PdfDocumentTools.createPdfFromText(title, body, out)
                .onSuccess { file ->
                    _state.value = _state.value.copy(
                        isBusy = false,
                        lastOutputFiles = listOf(file),
                        statusMessage = "Created ${file.name}"
                    )
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Failed")
                }
        }
    }

    fun exportAsImages(uri: Uri) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = DocumentUriHelper.stageUri(context, uri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            val dir = File(context.cacheDir, "exports/images_${System.currentTimeMillis()}")
            PdfDocumentTools.exportPagesAsImages(staged.file, emptyList(), dir, staged.file.nameWithoutExtension)
                .onSuccess { files ->
                    _state.value = _state.value.copy(
                        isBusy = false,
                        lastOutputFiles = files,
                        statusMessage = "Exported ${files.size} PNG page images"
                    )
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Export failed")
                }
        }
    }

    fun protectPdf(uri: Uri, userPassword: String, ownerPassword: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = DocumentUriHelper.stageUri(context, uri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            val out = DocumentUriHelper.exportFile(context, "${staged.file.nameWithoutExtension}_protected.pdf")
            PdfDocumentTools.protectPdf(bridge, staged.file, userPassword, ownerPassword, out)
                .onSuccess { file ->
                    _state.value = _state.value.copy(
                        isBusy = false,
                        lastOutputFiles = listOf(file),
                        statusMessage = "Protected PDF saved: ${file.name}"
                    )
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Protection failed")
                }
        }
    }

    fun unlockPdf(uri: Uri, currentPassword: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = DocumentUriHelper.stageUri(context, uri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            val out = DocumentUriHelper.exportFile(context, "${staged.file.nameWithoutExtension}_unlocked.pdf")
            PdfDocumentTools.unlockPdf(bridge, staged.file, currentPassword, out)
                .onSuccess { file ->
                    _state.value = _state.value.copy(
                        isBusy = false,
                        lastOutputFiles = listOf(file),
                        statusMessage = "Unlocked PDF saved: ${file.name}"
                    )
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Unlock failed")
                }
        }
    }

    fun clearMessage() {
        _state.value = _state.value.copy(statusMessage = null)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfToolsScreen(
    onOpenOrganizer: (filePath: String?) -> Unit,
    onOpenOfficeOrLocalDoc: (uri: Uri) -> Unit,
    onOpenPhotoEditor: (uri: Uri) -> Unit,
    viewModel: PdfToolsViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    var showTextToPdfDialog by remember { mutableStateOf(false) }
    var textPdfTitle by remember { mutableStateOf("CloudShelf Document") }
    var textPdfBody by remember { mutableStateOf("") }

    var pendingSplitUri by remember { mutableStateOf<Uri?>(null) }
    var splitEveryText by remember { mutableStateOf("2") }

    var pendingProtectUri by remember { mutableStateOf<Uri?>(null) }
    var protectUserPw by remember { mutableStateOf("") }
    var protectOwnerPw by remember { mutableStateOf("") }

    var pendingUnlockUri by remember { mutableStateOf<Uri?>(null) }
    var unlockPw by remember { mutableStateOf("") }

    val mergeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) viewModel.mergePdfs(uris)
    }
    val splitLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingSplitUri = uri
    }
    val compressLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.compressPdf(uri)
    }
    val exportImgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.exportAsImages(uri)
    }
    val protectLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingProtectUri = uri
    }
    val unlockLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingUnlockUri = uri
    }
    val imagesToPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) viewModel.createFromImages(uris)
    }
    val openOfficeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onOpenOfficeOrLocalDoc(uri)
    }
    val openPhotoLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onOpenPhotoEditor(uri)
    }

    LaunchedEffect(state.statusMessage) {
        state.statusMessage?.let { msg ->
            snackbar.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Document & PDF Studio") })
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.isBusy) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            if (state.lastOutputFiles.isNotEmpty()) {
                item {
                    Surface(
                        tonalElevation = 2.dp,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Latest Output (${state.lastOutputFiles.size})", fontWeight = FontWeight.SemiBold)
                            val first = state.lastOutputFiles.first()
                            Text(first.name, style = MaterialTheme.typography.bodyMedium)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    val mime = if (first.extension.equals("png", true)) "image/png" else "application/pdf"
                                    DocumentUriHelper.shareFile(context, first, mime)
                                }) {
                                    Icon(Icons.Default.Share, contentDescription = null)
                                    Spacer(Modifier.padding(2.dp))
                                    Text("Share")
                                }
                                if (first.extension.equals("pdf", true)) {
                                    Button(onClick = { onOpenOrganizer(first.absolutePath) }) {
                                        Text("Organize Output")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Text("PDF Editing & Page Operations", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }

            item {
                ToolRowCard(
                    icon = Icons.Default.ViewModule,
                    title = "Organize, Reorder, Rotate & Crop Pages",
                    subtitle = "Visual thumbnail grid to move, rotate, crop, delete, or extract pages",
                    onClick = { onOpenOrganizer(null) }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.CallMerge,
                    title = "Merge Multiple PDFs",
                    subtitle = "Combine 2 or more PDF files in sequence into one document",
                    onClick = { mergeLauncher.launch(arrayOf("application/pdf")) }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.CallSplit,
                    title = "Split PDF",
                    subtitle = "Split a PDF every N pages into multiple documents",
                    onClick = { splitLauncher.launch(arrayOf("application/pdf")) }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.Compress,
                    title = "Compress PDF",
                    subtitle = "Optimize images and structure to reduce PDF file size",
                    onClick = { compressLauncher.launch(arrayOf("application/pdf")) }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.Image,
                    title = "Create PDF from Images",
                    subtitle = "Select photos or scans and combine into a single PDF",
                    onClick = { imagesToPdfLauncher.launch("image/*") }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.CreateNewFolder,
                    title = "Create PDF from Text",
                    subtitle = "Write or paste formatted text and export a paginated PDF",
                    onClick = { showTextToPdfDialog = true }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.PhotoLibrary,
                    title = "Export PDF Pages as PNG Images",
                    subtitle = "Render all pages of a PDF into high-resolution PNG files",
                    onClick = { exportImgLauncher.launch(arrayOf("application/pdf")) }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.Lock,
                    title = "Protect PDF with Password",
                    subtitle = if (state.nativeReady) "Encrypt with AES-256 open/permissions password" else "Requires native libartefact.so build",
                    onClick = { protectLauncher.launch(arrayOf("application/pdf")) }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.LockOpen,
                    title = "Remove PDF Password",
                    subtitle = if (state.nativeReady) "Unlock authorized PDF with current password" else "Requires native libartefact.so build",
                    onClick = { unlockLauncher.launch(arrayOf("application/pdf")) }
                )
            }

            item { Spacer(Modifier.height(4.dp)) }
            item { Text("Office & Image Studios", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }

            item {
                ToolRowCard(
                    icon = Icons.Default.Description,
                    title = "Open Word, Excel, PowerPoint, Markdown or PDF",
                    subtitle = "Supports DOCX, DOC, ODT, RTF, XLSX, CSV, PPTX, MD, TXT & PDF",
                    onClick = {
                        openOfficeLauncher.launch(
                            arrayOf(
                                "application/pdf",
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                "application/msword",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "application/vnd.ms-excel",
                                "text/csv",
                                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                "application/vnd.ms-powerpoint",
                                "text/markdown",
                                "text/plain",
                                "*/*"
                            )
                        )
                    }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.PhotoLibrary,
                    title = "Open Photo Editor",
                    subtitle = "Crop, rotate, exposure, highlights, vibrance, markup & JPEG export",
                    onClick = { openPhotoLauncher.launch("image/*") }
                )
            }
        }
    }

    if (showTextToPdfDialog) {
        AlertDialog(
            onDismissRequest = { showTextToPdfDialog = false },
            title = { Text("Create PDF from Text") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = textPdfTitle,
                        onValueChange = { textPdfTitle = it },
                        label = { Text("Document Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = textPdfBody,
                        onValueChange = { textPdfBody = it },
                        label = { Text("Body Text") },
                        minLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createFromText(textPdfTitle, textPdfBody)
                        showTextToPdfDialog = false
                    },
                    enabled = textPdfBody.isNotBlank()
                ) { Text("Create PDF") }
            },
            dismissButton = {
                TextButton(onClick = { showTextToPdfDialog = false }) { Text("Cancel") }
            }
        )
    }

    pendingSplitUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingSplitUri = null },
            title = { Text("Split PDF") },
            text = {
                OutlinedTextField(
                    value = splitEveryText,
                    onValueChange = { splitEveryText = it.filter(Char::isDigit) },
                    label = { Text("Pages per split file") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val count = splitEveryText.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    viewModel.splitPdf(uri, count)
                    pendingSplitUri = null
                }) { Text("Split") }
            },
            dismissButton = {
                TextButton(onClick = { pendingSplitUri = null }) { Text("Cancel") }
            }
        )
    }

    pendingProtectUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingProtectUri = null },
            title = { Text("Protect PDF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = protectUserPw,
                        onValueChange = { protectUserPw = it },
                        label = { Text("Open Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = protectOwnerPw,
                        onValueChange = { protectOwnerPw = it },
                        label = { Text("Permissions Password (optional)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.protectPdf(uri, protectUserPw, protectOwnerPw)
                        pendingProtectUri = null
                        protectUserPw = ""; protectOwnerPw = ""
                    },
                    enabled = protectUserPw.isNotBlank() || protectOwnerPw.isNotBlank()
                ) { Text("Encrypt") }
            },
            dismissButton = {
                TextButton(onClick = { pendingProtectUri = null }) { Text("Cancel") }
            }
        )
    }

    pendingUnlockUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingUnlockUri = null },
            title = { Text("Remove PDF Password") },
            text = {
                OutlinedTextField(
                    value = unlockPw,
                    onValueChange = { unlockPw = it },
                    label = { Text("Current Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.unlockPdf(uri, unlockPw)
                    pendingUnlockUri = null
                    unlockPw = ""
                }) { Text("Unlock") }
            },
            dismissButton = {
                TextButton(onClick = { pendingUnlockUri = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ToolRowCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        tonalElevation = 1.dp,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
