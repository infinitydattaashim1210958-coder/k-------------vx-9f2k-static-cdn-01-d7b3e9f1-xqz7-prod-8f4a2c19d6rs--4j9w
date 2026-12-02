package com.cloudshelf.reader.feature.pdfeditor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudshelf.reader.core.document.DocumentUriHelper
import com.cloudshelf.reader.core.rustbridge.ArtefactNativeBridge
import com.cloudshelf.reader.feature.reader.PdfDocumentTools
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

data class OrganizerPageSlot(
    val uid: String,
    val originalIndex: Int, // -1 means inserted blank page
    val rotationDeg: Int = 0
)

data class OrganizerUiState(
    val file: File? = null,
    val title: String = "Page Organizer",
    val pages: List<OrganizerPageSlot> = emptyList(),
    val selectedUids: Set<String> = emptySet(),
    val isBusy: Boolean = false,
    val lastExportedFile: File? = null,
    val message: String? = null
)

@HiltViewModel
class PdfPageOrganizerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val bridge: ArtefactNativeBridge
) : ViewModel() {

    private val _state = MutableStateFlow(OrganizerUiState())
    val state: StateFlow<OrganizerUiState> = _state.asStateFlow()

    private var blankCounter = 0

    init {
        val initialPath = savedStateHandle.get<String>("filePath")
        if (!initialPath.isNullOrBlank()) {
            val f = File(initialPath)
            if (f.isFile) loadPdfFile(f, f.name)
        }
    }

    fun openUri(uri: Uri) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            DocumentUriHelper.stageUri(context, uri)
                .onSuccess { staged -> loadPdfFile(staged.file, staged.displayName) }
                .onFailure { err ->
                    _state.value = _state.value.copy(isBusy = false, message = err.message ?: "Unable to open PDF")
                }
        }
    }

    private fun loadPdfFile(file: File, title: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true, file = file, title = title)
            val count = withContext(Dispatchers.IO) {
                runCatching {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { it.pageCount }
                    }
                }.getOrDefault(0)
            }
            val slots = (0 until count).map { idx ->
                OrganizerPageSlot(uid = "p_$idx", originalIndex = idx, rotationDeg = 0)
            }
            _state.value = _state.value.copy(
                isBusy = false,
                pages = slots,
                selectedUids = emptySet(),
                lastExportedFile = null
            )
        }
    }

    suspend fun renderThumbnail(slot: OrganizerPageSlot): Bitmap? = withContext(Dispatchers.IO) {
        if (slot.originalIndex == -1) {
            return@withContext Bitmap.createBitmap(240, 340, Bitmap.Config.ARGB_8888).apply {
                eraseColor(Color.WHITE)
            }
        }
        val file = _state.value.file ?: return@withContext null
        runCatching {
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    renderer.openPage(slot.originalIndex).use { page ->
                        val w = 260
                        val h = (page.height.toFloat() / page.width.coerceAtLeast(1) * w).toInt().coerceIn(120, 420)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        if (slot.rotationDeg == 0) bmp else {
                            val m = Matrix().apply { postRotate(slot.rotationDeg.toFloat()) }
                            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also {
                                if (it !== bmp) bmp.recycle()
                            }
                        }
                    }
                }
            }
        }.getOrNull()
    }

    fun toggleSelect(uid: String) {
        val current = _state.value.selectedUids
        _state.value = _state.value.copy(
            selectedUids = if (uid in current) current - uid else current + uid
        )
    }

    fun rotateSelected() {
        val sel = _state.value.selectedUids
        if (sel.isEmpty()) return
        _state.value = _state.value.copy(
            pages = _state.value.pages.map { slot ->
                if (slot.uid in sel) slot.copy(rotationDeg = (slot.rotationDeg + 90) % 360) else slot
            }
        )
    }

    fun moveSelected(delta: Int) {
        val sel = _state.value.selectedUids
        if (sel.size != 1) return
        val list = _state.value.pages.toMutableList()
        val idx = list.indexOfFirst { it.uid == sel.first() }
        if (idx < 0) return
        val target = (idx + delta).coerceIn(0, list.lastIndex)
        if (target == idx) return
        val item = list.removeAt(idx)
        list.add(target, item)
        _state.value = _state.value.copy(pages = list)
    }

    fun deleteSelected() {
        val sel = _state.value.selectedUids
        if (sel.isEmpty()) return
        val remaining = _state.value.pages.filterNot { it.uid in sel }
        if (remaining.isEmpty()) {
            _state.value = _state.value.copy(message = "At least one page must remain")
            return
        }
        _state.value = _state.value.copy(pages = remaining, selectedUids = emptySet())
    }

    fun insertBlankPage() {
        val list = _state.value.pages.toMutableList()
        val sel = _state.value.selectedUids.firstOrNull()
        val insertIdx = if (sel != null) (list.indexOfFirst { it.uid == sel } + 1).coerceAtLeast(0) else list.size
        list.add(insertIdx, OrganizerPageSlot(uid = "blank_${++blankCounter}", originalIndex = -1))
        _state.value = _state.value.copy(pages = list)
    }

    fun saveOrganized(extractOnlySelected: Boolean) {
        val file = _state.value.file ?: return
        val targetSlots = if (extractOnlySelected && _state.value.selectedUids.isNotEmpty()) {
            _state.value.pages.filter { it.uid in _state.value.selectedUids }
        } else {
            _state.value.pages
        }
        if (targetSlots.isEmpty()) return

        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val suffix = if (extractOnlySelected) "extracted" else "organized"
            val out = DocumentUriHelper.exportFile(context, "${file.nameWithoutExtension}_$suffix.pdf")
            val rotations = targetSlots.filter { it.originalIndex >= 0 }.associate { it.originalIndex to it.rotationDeg }
            PdfDocumentTools.extractOrReorderPages(
                bridge = bridge,
                inputFile = file,
                pageOrderZeroBased = targetSlots.map { it.originalIndex },
                rotationsBySourcePage = rotations,
                outputFile = out
            ).onSuccess { saved ->
                _state.value = _state.value.copy(
                    isBusy = false,
                    lastExportedFile = saved,
                    message = "Saved ${saved.name} (${targetSlots.size} pages)"
                )
            }.onFailure { err ->
                _state.value = _state.value.copy(isBusy = false, message = err.message ?: "Save failed")
            }
        }
    }

    fun cropSelectedPages(marginFrac: Float) {
        val file = _state.value.file ?: return
        val targetIndices = _state.value.pages
            .filter { it.uid in _state.value.selectedUids && it.originalIndex >= 0 }
            .map { it.originalIndex }
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val out = DocumentUriHelper.exportFile(context, "${file.nameWithoutExtension}_cropped.pdf")
            PdfDocumentTools.cropPages(
                bridge = bridge,
                inputFile = file,
                pagesZeroBased = targetIndices,
                leftMarginFrac = marginFrac,
                topMarginFrac = marginFrac,
                rightMarginFrac = marginFrac,
                bottomMarginFrac = marginFrac,
                outputFile = out
            ).onSuccess { saved ->
                _state.value = _state.value.copy(
                    isBusy = false,
                    lastExportedFile = saved,
                    message = "Cropped PDF saved: ${saved.name}"
                )
            }.onFailure { err ->
                _state.value = _state.value.copy(isBusy = false, message = err.message ?: "Crop failed")
            }
        }
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfPageOrganizerScreen(
    onBack: () -> Unit,
    viewModel: PdfPageOrganizerViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val thumbCache = remember { mutableStateMapOf<String, Bitmap>() }
    var showCropDialog by remember { mutableStateOf(false) }
    var cropMargin by remember { mutableFloatStateOf(0.08f) }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            thumbCache.clear()
            viewModel.openUri(uri)
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(state.title, maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { pdfPicker.launch(arrayOf("application/pdf")) }) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Open PDF")
                    }
                    state.lastExportedFile?.let { file ->
                        IconButton(onClick = { DocumentUriHelper.shareFile(context, file, "application/pdf", "Share PDF") }) {
                            Icon(Icons.Default.Share, contentDescription = "Share saved PDF")
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (state.pages.isNotEmpty()) {
                BottomAppBar {
                    IconButton(onClick = { viewModel.moveSelected(-1) }, enabled = state.selectedUids.size == 1) {
                        Icon(Icons.Default.ArrowUpward, contentDescription = "Move earlier")
                    }
                    IconButton(onClick = { viewModel.moveSelected(1) }, enabled = state.selectedUids.size == 1) {
                        Icon(Icons.Default.ArrowDownward, contentDescription = "Move later")
                    }
                    IconButton(onClick = { viewModel.rotateSelected() }, enabled = state.selectedUids.isNotEmpty()) {
                        Icon(Icons.Default.RotateRight, contentDescription = "Rotate")
                    }
                    IconButton(onClick = { viewModel.insertBlankPage() }) {
                        Icon(Icons.Default.Add, contentDescription = "Insert blank page")
                    }
                    IconButton(onClick = { showCropDialog = true }) {
                        Icon(Icons.Default.Crop, contentDescription = "Crop margins")
                    }
                    IconButton(onClick = { viewModel.deleteSelected() }, enabled = state.selectedUids.isNotEmpty()) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete selected")
                    }
                    IconButton(onClick = { viewModel.saveOrganized(extractOnlySelected = true) }, enabled = state.selectedUids.isNotEmpty()) {
                        Icon(Icons.Default.ContentCut, contentDescription = "Extract selected")
                    }
                    IconButton(onClick = { viewModel.saveOrganized(extractOnlySelected = false) }) {
                        Icon(Icons.Default.Save, contentDescription = "Save organized PDF")
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (state.file == null && !state.isBusy) {
                Column(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Organize PDF Pages", style = MaterialTheme.typography.titleMedium)
                    Text("Reorder, rotate, crop, delete, extract, or insert blank pages.", style = MaterialTheme.typography.bodyMedium)
                    Button(onClick = { pdfPicker.launch(arrayOf("application/pdf")) }) {
                        Text("Choose PDF File")
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(112.dp),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(state.pages, key = { _, slot -> slot.uid }) { idx, slot ->
                        val isSelected = slot.uid in state.selectedUids
                        val cacheKey = "${slot.uid}_${slot.rotationDeg}"
                        LaunchedEffect(cacheKey, state.file) {
                            if (!thumbCache.containsKey(cacheKey)) {
                                viewModel.renderThumbnail(slot)?.let { thumbCache[cacheKey] = it }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            tonalElevation = if (isSelected) 4.dp else 1.dp,
                            border = BorderStroke(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.toggleSelect(slot.uid) }
                        ) {
                            Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(0.72f)
                                        .background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(6.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val bmp = thumbCache[cacheKey]
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Page ${idx + 1}",
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                                    }
                                    if (isSelected) {
                                        Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(4.dp)
                                                .background(androidx.compose.ui.graphics.Color.White, CircleShape)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (slot.originalIndex == -1) "Blank (${idx + 1})" else "Page ${idx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                )
                            }
                        }
                    }
                }
            }

            if (state.isBusy) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
        }
    }

    if (showCropDialog) {
        AlertDialog(
            onDismissRequest = { showCropDialog = false },
            title = { Text("Crop Page Margins") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Trim ${(cropMargin * 100).toInt()}% from each edge (${if (state.selectedUids.isEmpty()) "all pages" else "${state.selectedUids.size} selected"})")
                    Slider(value = cropMargin, onValueChange = { cropMargin = it }, valueRange = 0.02f..0.28f)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.cropSelectedPages(cropMargin)
                    showCropDialog = false
                }) { Text("Crop & Export") }
            },
            dismissButton = {
                TextButton(onClick = { showCropDialog = false }) { Text("Cancel") }
            }
        )
    }
}
