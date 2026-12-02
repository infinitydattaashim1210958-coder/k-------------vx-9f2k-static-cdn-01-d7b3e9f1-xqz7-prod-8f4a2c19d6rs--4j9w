package com.cloudshelf.reader.feature.scanner

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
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
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Serializable scan session state so process death during the system camera intent preserves
 * pending shots, retake index, scan title, and all captured pages with detected corners.
 */
data class ScanSessionState(
    val shot: String?,
    val retake: Int?,
    val forImage: Boolean,
    val name: String,
    val pages: List<Page>,
) {
    class Page(val path: String, val corners: FloatArray, val found: FloatArray?)

    fun encode(): String = buildString {
        append(HEADER).append('\n')
        append("shot\t").append(shot.orEmpty()).append('\n')
        append("retake\t").append(retake?.toString().orEmpty()).append('\n')
        append("image\t").append(if (forImage) "1" else "0").append('\n')
        append("name\t").append(name.replace('\n', ' ').replace('\t', ' ')).append('\n')
        for (p in pages) {
            append("page\t").append(p.path).append('\t').append(p.corners.joinToString(","))
            append('\t').append(p.found?.joinToString(",").orEmpty()).append('\n')
        }
    }

    companion object {
        private const val HEADER = "pdfcraft-scan 1"
        val WHOLE = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)

        fun decode(text: String?): ScanSessionState? {
            val lines = text?.lines() ?: return null
            if (lines.firstOrNull() != HEADER) return null
            var shot: String? = null
            var retake: Int? = null
            var forImage = false
            var name = ""
            val pages = mutableListOf<Page>()
            for (line in lines.drop(1)) {
                val parts = line.split('\t')
                val value = parts.getOrNull(1).orEmpty()
                when (parts.first()) {
                    "shot" -> shot = value.ifEmpty { null }
                    "retake" -> retake = value.toIntOrNull()
                    "image" -> forImage = value == "1"
                    "name" -> name = value
                    "page" -> {
                        val corners = corners(parts.getOrNull(2)) ?: continue
                        if (value.isNotEmpty()) pages += Page(value, corners, corners(parts.getOrNull(3)))
                    }
                }
            }
            return ScanSessionState(shot, retake, forImage, name, pages)
        }

        private fun corners(text: String?): FloatArray? {
            val values = text?.split(',')?.map { it.toFloatOrNull() ?: return null } ?: return null
            if (values.size != 8 || values.any { !it.isFinite() }) return null
            return values.toFloatArray()
        }
    }
}

enum class ScanFilterPreset(val label: String, val mode: String, val defaultLevel: Int) {
    AUTO_COLOR("Auto Color", "colour", 50),
    ORIGINAL("Original", "original", 0),
    WHITEBOARD("Whiteboard", "colour", 85),
    GREYSCALE("Greyscale", "greyscale", 40),
    LIGHT_TEXT("B&W Text", "bw", 60),
}

data class ScannedPageItem(
    val file: File,
    val thumb: ImageBitmap,
    val corners: FloatArray,
    val detectedCorners: FloatArray? = null,
)

data class DocumentScannerUiState(
    val pages: List<ScannedPageItem> = emptyList(),
    val scanName: String = "Scan ${SimpleDateFormat("yyyy-MM-dd HH.mm", Locale.US).format(Date())}",
    val filter: ScanFilterPreset = ScanFilterPreset.AUTO_COLOR,
    val level: Int = ScanFilterPreset.AUTO_COLOR.defaultLevel,
    val runOcr: Boolean = true,
    val isBusy: Boolean = false,
    val savedFile: File? = null,
    val message: String? = null,
    val nativeReady: Boolean = false,
)

@HiltViewModel
class DocumentScannerViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val bridge: ArtefactNativeBridge,
) : ViewModel() {

    private val _state = MutableStateFlow(DocumentScannerUiState(nativeReady = bridge.isNativeAvailable))
    val state: StateFlow<DocumentScannerUiState> = _state.asStateFlow()

    fun setScanName(name: String) {
        if (name.isNotBlank()) _state.value = _state.value.copy(scanName = name.trim())
    }

    fun selectFilter(preset: ScanFilterPreset) {
        _state.value = _state.value.copy(filter = preset, level = preset.defaultLevel)
    }

    fun setFilterLevel(level: Int) {
        _state.value = _state.value.copy(level = level.coerceIn(0, 100))
    }

    fun setRunOcr(enabled: Boolean) {
        _state.value = _state.value.copy(runOcr = enabled)
    }

    fun restoreSessionIfNeeded(encoded: String?) {
        if (_state.value.pages.isNotEmpty()) return
        val restored = ScanSessionState.decode(encoded) ?: return
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                restored.pages.mapNotNull { p ->
                    val file = File(p.path)
                    if (!file.isFile) return@mapNotNull null
                    val thumb = decodeThumbnail(file)?.asImageBitmap() ?: return@mapNotNull null
                    ScannedPageItem(file = file, thumb = thumb, corners = p.corners, detectedCorners = p.found)
                }
            }
            if (loaded.isNotEmpty() || restored.name.isNotBlank()) {
                _state.value = _state.value.copy(
                    scanName = restored.name.ifBlank { _state.value.scanName },
                    pages = loaded
                )
            }
        }
    }

    fun encodeSession(pendingShotPath: String?, retakeIndex: Int?): String {
        val current = _state.value
        return ScanSessionState(
            shot = pendingShotPath,
            retake = retakeIndex,
            forImage = false,
            name = current.scanName,
            pages = current.pages.map { ScanSessionState.Page(it.file.absolutePath, it.corners, it.detectedCorners) }
        ).encode()
    }

    fun addCapturedFile(file: File, replaceIndex: Int? = null, onAddedIndex: (Int) -> Unit = {}) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val item = withContext(Dispatchers.IO) {
                buildScannedItem(file)
            }
            if (item == null) {
                _state.value = _state.value.copy(isBusy = false, message = "Could not decode captured photo")
                return@launch
            }
            val current = _state.value.pages.toMutableList()
            val targetIndex = if (replaceIndex != null && replaceIndex in current.indices) {
                current[replaceIndex] = item
                replaceIndex
            } else {
                current.add(item)
                current.lastIndex
            }
            _state.value = _state.value.copy(isBusy = false, pages = current, savedFile = null)
            onAddedIndex(targetIndex)
        }
    }

    fun addGalleryUris(uris: List<Uri>, onLastIndex: (Int) -> Unit = {}) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val items = withContext(Dispatchers.IO) {
                val scanDir = File(context.cacheDir, "scans").apply { mkdirs() }
                uris.mapNotNull { uri ->
                    val dest = File(scanDir, "gallery_${System.currentTimeMillis()}_${uri.hashCode()}.jpg")
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            FileOutputStream(dest).use { output -> input.copyTo(output) }
                        } ?: return@mapNotNull null
                        buildScannedItem(dest)
                    }.getOrNull()
                }
            }
            val updated = _state.value.pages + items
            _state.value = _state.value.copy(
                isBusy = false,
                pages = updated,
                savedFile = null,
                message = if (items.isEmpty()) "No readable images found" else null
            )
            if (updated.isNotEmpty()) onLastIndex(updated.lastIndex)
        }
    }

    private suspend fun buildScannedItem(file: File): ScannedPageItem? {
        val thumbBmp = decodeThumbnail(file) ?: return null
        val foundPts = PdfDocumentTools.detectDocumentCorners(bridge, file.absolutePath)?.toFloatArray()
        val corners = if (foundPts != null && foundPts.size == 8 && convexQuad(foundPts)) {
            foundPts.copyOf()
        } else {
            ScanSessionState.WHOLE.copyOf()
        }
        return ScannedPageItem(
            file = file,
            thumb = thumbBmp.asImageBitmap(),
            corners = corners,
            detectedCorners = foundPts
        )
    }

    fun updatePageCorners(index: Int, corners: FloatArray) {
        val list = _state.value.pages.toMutableList()
        val item = list.getOrNull(index) ?: return
        list[index] = item.copy(corners = corners.copyOf())
        _state.value = _state.value.copy(pages = list, savedFile = null)
    }

    fun movePage(index: Int, delta: Int, onMoved: (Int) -> Unit) {
        val list = _state.value.pages.toMutableList()
        val target = index + delta
        if (index !in list.indices || target !in list.indices) return
        val item = list.removeAt(index)
        list.add(target, item)
        _state.value = _state.value.copy(pages = list, savedFile = null)
        onMoved(target)
    }

    fun removePage(index: Int, onNextIndex: (Int) -> Unit) {
        val list = _state.value.pages.toMutableList()
        if (index !in list.indices) return
        list.removeAt(index)
        _state.value = _state.value.copy(pages = list, savedFile = null)
        onNextIndex((index - 1).coerceAtLeast(0))
    }

    suspend fun renderPreviewBitmap(page: ScannedPageItem, mode: String, level: Int): ImageBitmap? {
        val bmp = PdfDocumentTools.renderScanPreview(
            bridge = bridge,
            imageFile = page.file,
            cornersNormalized = page.corners,
            mode = mode,
            level = level
        )
        return bmp?.asImageBitmap()
    }

    fun saveScannedPdf(onSaved: (File) -> Unit = {}) {
        val current = _state.value
        if (current.pages.isEmpty()) return
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true, savedFile = null)
            val safeName = DocumentUriHelper.sanitizeFileName(current.scanName, "scan")
            val out = DocumentUriHelper.exportFile(context, "$safeName.pdf")
            PdfDocumentTools.saveScannedPdf(
                bridge = bridge,
                pages = current.pages.map { PdfDocumentTools.ScanPageInput(it.file, it.corners) },
                mode = current.filter.mode,
                level = current.level,
                title = current.scanName,
                runOcr = current.runOcr && bridge.isNativeAvailable,
                outputFile = out
            ).onSuccess { file ->
                _state.value = _state.value.copy(
                    isBusy = false,
                    savedFile = file,
                    message = "Saved ${file.name} (${file.length() / 1024} KB)"
                )
                onSaved(file)
            }.onFailure { err ->
                _state.value = _state.value.copy(
                    isBusy = false,
                    message = err.message ?: "Failed to build scanned PDF"
                )
            }
        }
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }

    private fun decodeThumbnail(file: File, maxSide: Int = 1024): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        val longest = max(opts.outWidth, opts.outHeight)
        if (longest <= 0) return null
        var sample = 1
        while (longest / (sample * 2) >= maxSide) sample *= 2
        return BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}

/** Whether 4 corner coordinates [x0,y0..x3,y3] form a non-degenerate convex quadrilateral. */
fun convexQuad(q: FloatArray): Boolean {
    if (q.size < 8) return false
    var sign = 0
    for (i in 0 until 4) {
        val ax = q[2 * i]
        val ay = q[2 * i + 1]
        val bx = q[2 * ((i + 1) % 4)]
        val by = q[2 * ((i + 1) % 4) + 1]
        val cx = q[2 * ((i + 2) % 4)]
        val cy = q[2 * ((i + 2) % 4) + 1]
        val cross = (bx - ax) * (cy - by) - (by - ay) * (cx - bx)
        val s = if (cross > 1e-6f) 1 else if (cross < -1e-6f) -1 else return false
        if (sign != 0 && s != sign) return false
        sign = s
    }
    return true
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentScannerScreen(
    onBack: () -> Unit,
    onOpenPdfInReader: (filePath: String, title: String) -> Unit,
    onOpenOrganizer: (filePath: String) -> Unit,
    viewModel: DocumentScannerViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    var currentIndex by rememberSaveable { mutableIntStateOf(0) }
    var croppingIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRetakeIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    var savedSessionEncoded by rememberSaveable { mutableStateOf<String?>(null) }
    val previewCache = remember { mutableStateMapOf<String, ImageBitmap>() }

    LaunchedEffect(Unit) {
        viewModel.restoreSessionIfNeeded(savedSessionEncoded)
    }

    LaunchedEffect(state.pages, state.scanName, pendingCameraPath, pendingRetakeIndex) {
        savedSessionEncoded = viewModel.encodeSession(pendingCameraPath, pendingRetakeIndex)
    }

    val takePictureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val path = pendingCameraPath
        val retake = pendingRetakeIndex
        pendingCameraPath = null
        pendingRetakeIndex = null
        if (captured && !path.isNullOrBlank()) {
            val file = File(path)
            if (file.isFile && file.length() > 0) {
                viewModel.addCapturedFile(file, replaceIndex = retake) { idx ->
                    currentIndex = idx
                }
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addGalleryUris(uris) { idx -> currentIndex = idx }
        }
    }

    fun launchCamera(retakeIndex: Int? = null) {
        val dir = File(context.cacheDir, "scans").apply { mkdirs() }
        val target = File(dir, "scan_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.exportprovider", target)
        pendingCameraPath = target.absolutePath
        pendingRetakeIndex = retakeIndex
        savedSessionEncoded = viewModel.encodeSession(target.absolutePath, retakeIndex)
        takePictureLauncher.launch(uri)
    }

    LaunchedEffect(state.message) {
        state.message?.let { msg ->
            snackbar.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val activeCropPage = croppingIndex?.let { state.pages.getOrNull(it) }
    if (activeCropPage != null && croppingIndex != null) {
        val cropIdx = croppingIndex!!
        var draftCorners by remember(cropIdx, activeCropPage.file.absolutePath) {
            mutableStateOf(activeCropPage.corners.copyOf())
        }
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("Adjust Document Crop") },
                    navigationIcon = {
                        IconButton(onClick = { croppingIndex = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel")
                        }
                    },
                    actions = {
                        TextButton(onClick = {
                            viewModel.updatePageCorners(cropIdx, draftCorners)
                            previewCache.keys.removeAll { it.startsWith("${activeCropPage.file.name}|") }
                            croppingIndex = null
                        }) {
                            Icon(Icons.Default.Check, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Apply")
                        }
                    }
                )
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    tonalElevation = 2.dp,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    ScanCornerEditorCanvas(
                        thumb = activeCropPage.thumb,
                        corners = draftCorners,
                        onMove = { draftCorners = it },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
                ) {
                    OutlinedButton(
                        onClick = { activeCropPage.detectedCorners?.let { draftCorners = it.copyOf() } },
                        enabled = activeCropPage.detectedCorners != null
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Auto-Detect")
                    }
                    OutlinedButton(onClick = { draftCorners = ScanSessionState.WHOLE.copyOf() }) {
                        Icon(Icons.Default.CropFree, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("No Crop")
                    }
                }
            }
        }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val subtitle = if (state.pages.isEmpty()) {
                        "Document Scanner"
                    } else {
                        "Page ${currentIndex.coerceIn(0, state.pages.lastIndex) + 1} of ${state.pages.size}"
                    }
                    Text(subtitle)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Button(
                        onClick = { viewModel.saveScannedPdf() },
                        enabled = state.pages.isNotEmpty() && !state.isBusy,
                        modifier = Modifier.padding(end = 8.dp)
                    ) {
                        Text("Save PDF")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.isBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // Document name & OCR row
            Surface(
                tonalElevation = 1.dp,
                shape = MaterialTheme.shapes.medium,
                onClick = { showRenameDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = state.scanName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (state.nativeReady) "Tap to rename · OCR ${if (state.runOcr) "ON" else "OFF"}" else "Tap to rename · Android scan pipeline",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Default.Edit, contentDescription = "Rename scan", modifier = Modifier.size(18.dp))
                }
            }

            if (state.nativeReady) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Recognize searchable text (OCR)", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = state.runOcr, onCheckedChange = viewModel::setRunOcr)
                }
            }

            // Saved PDF action banner
            state.savedFile?.let { file ->
                Surface(
                    tonalElevation = 3.dp,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = file.name,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { onOpenPdfInReader(file.absolutePath, file.nameWithoutExtension) }) {
                            Text("Open")
                        }
                        TextButton(onClick = { onOpenOrganizer(file.absolutePath) }) {
                            Text("Organize")
                        }
                        IconButton(onClick = { DocumentUriHelper.shareFile(context, file, "application/pdf") }) {
                            Icon(Icons.Default.Share, contentDescription = "Share")
                        }
                    }
                }
            }

            // Main preview pane
            Surface(
                tonalElevation = 2.dp,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                val safeIndex = currentIndex.coerceIn(0, (state.pages.size - 1).coerceAtLeast(0))
                val page = state.pages.getOrNull(safeIndex)
                if (page == null) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Default.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(48.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(12.dp))
                        Text("Capture pages with your camera or import photos", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Automatic edge detection, perspective straightening, enhancement filters & multi-page PDF export.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { launchCamera(null) }) {
                                Icon(Icons.Default.AddAPhoto, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Camera")
                            }
                            OutlinedButton(onClick = { galleryLauncher.launch("image/*") }) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Gallery")
                            }
                        }
                    }
                } else {
                    val key = "${page.file.name}|${state.filter.mode}|${state.level}|${page.corners.contentHashCode()}"
                    var shown by remember(key) { mutableStateOf(previewCache[key]) }
                    LaunchedEffect(key) {
                        if (previewCache[key] != null) {
                            shown = previewCache[key]
                        } else {
                            viewModel.renderPreviewBitmap(page, state.filter.mode, state.level)?.let { rendered ->
                                previewCache[key] = rendered
                                shown = rendered
                            }
                        }
                    }
                    Crossfade(targetState = shown, label = "scanPreview", modifier = Modifier.fillMaxSize()) { img ->
                        if (img != null) {
                            Image(
                                bitmap = img,
                                contentDescription = "Scanned page ${safeIndex + 1}",
                                modifier = Modifier.fillMaxSize().padding(12.dp),
                                contentScale = ContentScale.Fit
                            )
                        } else {
                            Box(Modifier.fillMaxSize()) {
                                ScanCornerEditorCanvas(page.thumb, page.corners, onMove = null, modifier = Modifier.fillMaxSize())
                                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                            }
                        }
                    }
                }
            }

            // Thumbnail strip + Add camera / gallery buttons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                state.pages.forEachIndexed { idx, p ->
                    val selected = idx == currentIndex
                    Box(
                        modifier = Modifier
                            .size(width = 56.dp, height = 74.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { currentIndex = idx }
                    ) {
                        Image(
                            bitmap = p.thumb,
                            contentDescription = "Page ${idx + 1}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                OutlinedButton(onClick = { launchCamera(null) }) {
                    Icon(Icons.Default.AddAPhoto, contentDescription = "Take photo", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Photo")
                }
                OutlinedButton(onClick = { galleryLauncher.launch("image/*") }) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = "Add from gallery", modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Gallery")
                }
            }

            // Filter preset chips + enhancement intensity slider
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ScanFilterPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = state.filter == preset,
                        onClick = { viewModel.selectFilter(preset) },
                        label = { Text(preset.label) }
                    )
                }
            }

            if (state.filter != ScanFilterPreset.ORIGINAL && state.pages.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Strength ${state.level}%", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = state.level.toFloat(),
                        onValueChange = { viewModel.setFilterLevel(it.roundToInt()) },
                        valueRange = 0f..100f,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Page actions row (Move, Retake, Crop, Delete)
            val safeCurrent = currentIndex.coerceIn(0, (state.pages.size - 1).coerceAtLeast(0))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { viewModel.movePage(safeCurrent, -1) { currentIndex = it } },
                    enabled = safeCurrent > 0
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Move page earlier")
                }
                IconButton(
                    onClick = { viewModel.movePage(safeCurrent, 1) { currentIndex = it } },
                    enabled = safeCurrent in 0 until state.pages.lastIndex
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Move page later")
                }
                OutlinedButton(
                    onClick = { launchCamera(safeCurrent) },
                    enabled = state.pages.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Retake", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                    onClick = { croppingIndex = safeCurrent },
                    enabled = state.pages.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Crop", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(
                    onClick = { viewModel.removePage(safeCurrent) { currentIndex = it } },
                    enabled = state.pages.isNotEmpty()
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete page", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    if (showRenameDialog) {
        var draft by remember(state.scanName) { mutableStateOf(state.scanName) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename Scan") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("PDF File Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setScanName(draft)
                        showRenameDialog = false
                    },
                    enabled = draft.isNotBlank()
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ScanCornerEditorCanvas(
    thumb: ImageBitmap,
    corners: FloatArray,
    onMove: ((FloatArray) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val density = LocalDensity.current
    BoxWithConstraints(modifier) {
        val pad = with(density) { (if (onMove != null) 24.dp else 12.dp).toPx() }
        val scale = minOf(
            (constraints.maxWidth - 2f * pad) / thumb.width.coerceAtLeast(1),
            (constraints.maxHeight - 2f * pad) / thumb.height.coerceAtLeast(1)
        ).coerceAtLeast(0.01f)
        val iw = thumb.width * scale
        val ih = thumb.height * scale
        val origin = Offset((constraints.maxWidth - iw) / 2f, (constraints.maxHeight - ih) / 2f)
        val latestCorners = rememberUpdatedState(corners)
        fun pointAt(q: FloatArray, i: Int): Offset =
            Offset(origin.x + q[2 * i] * iw, origin.y + q[2 * i + 1] * ih)

        val dragModifier = if (onMove == null) {
            Modifier
        } else {
            Modifier.pointerInput(thumb, iw, ih) {
                var held = -1
                val hitRadius = 48.dp.toPx()
                detectDragGestures(
                    onDragStart = { p ->
                        val q = latestCorners.value
                        held = (0..3).minByOrNull { (pointAt(q, it) - p).getDistance() }
                            ?.takeIf { (pointAt(q, it) - p).getDistance() < hitRadius }
                            ?: -1
                    },
                    onDragEnd = { held = -1 },
                    onDragCancel = { held = -1 }
                ) { change, delta ->
                    if (held < 0) return@detectDragGestures
                    change.consume()
                    val q = latestCorners.value.copyOf()
                    q[2 * held] = (q[2 * held] + delta.x / iw).coerceIn(0f, 1f)
                    q[2 * held + 1] = (q[2 * held + 1] + delta.y / ih).coerceIn(0f, 1f)
                    if (convexQuad(q)) onMove(q)
                }
            }
        }

        Canvas(Modifier.fillMaxSize().then(dragModifier)) {
            drawImage(
                image = thumb,
                dstOffset = IntOffset(origin.x.roundToInt(), origin.y.roundToInt()),
                dstSize = IntSize(iw.roundToInt().coerceAtLeast(1), ih.roundToInt().coerceAtLeast(1))
            )
            val quad = Path().apply {
                for (i in 0..3) {
                    val pt = pointAt(corners, i)
                    if (i == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                }
                close()
            }
            clipPath(quad, ClipOp.Difference) {
                drawRect(Color.Black.copy(alpha = 0.48f), origin, Size(iw, ih))
            }
            drawPath(quad, accent, style = Stroke(2.dp.toPx()))
            if (onMove != null) {
                for (i in 0..3) {
                    val pt = pointAt(corners, i)
                    drawCircle(Color.White, 11.dp.toPx(), pt)
                    drawCircle(accent, 11.dp.toPx(), pt, style = Stroke(2.5.dp.toPx()))
                }
            }
        }
    }
}
