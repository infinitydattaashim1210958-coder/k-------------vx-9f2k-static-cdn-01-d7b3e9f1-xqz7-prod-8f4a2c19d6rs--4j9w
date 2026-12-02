package com.cloudshelf.reader.feature.photoeditor

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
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
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

private enum class PhotoAdjustment(val label: String, val min: Float, val max: Float) {
    EXPOSURE("Exposure", -2.0f, 2.0f),
    CONTRAST("Contrast", -100f, 100f),
    HIGHLIGHTS("Highlights", -100f, 100f),
    SHADOWS("Shadows", -100f, 100f),
    VIBRANCE("Vibrance", -100f, 100f),
    SATURATION("Saturation", -100f, 100f),
    CROP("Crop Inset", 0f, 0.35f)
}

@HiltViewModel
class PhotoEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    bridge: ArtefactNativeBridge
) : ViewModel() {

    private val developEngine = PhotoDevelopEngine(bridge)
    private val _sourceFile = MutableStateFlow<File?>(null)
    val sourceFile: StateFlow<File?> = _sourceFile.asStateFlow()

    private val _params = MutableStateFlow(PhotoDevelopParams())
    val params: StateFlow<PhotoDevelopParams> = _params.asStateFlow()

    private val _previewBitmap = MutableStateFlow<Bitmap?>(null)
    val previewBitmap: StateFlow<Bitmap?> = _previewBitmap.asStateFlow()

    private val _strokes = MutableStateFlow<List<PhotoMarkupStroke>>(emptyList())
    val strokes: StateFlow<List<PhotoMarkupStroke>> = _strokes.asStateFlow()

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status.asStateFlow()

    init {
        val path = savedStateHandle.get<String>("filePath")
        if (!path.isNullOrBlank()) {
            val f = File(path)
            if (f.isFile) {
                _sourceFile.value = f
                refreshPreview()
            }
        }
    }

    fun loadUri(uri: Uri) {
        viewModelScope.launch {
            DocumentUriHelper.stageUri(context, uri)
                .onSuccess { staged ->
                    _sourceFile.value = staged.file
                    _params.value = PhotoDevelopParams()
                    _strokes.value = emptyList()
                    refreshPreview()
                }
                .onFailure { _status.value = it.message ?: "Failed to load image" }
        }
    }

    fun updateParams(transform: (PhotoDevelopParams) -> PhotoDevelopParams) {
        _params.value = transform(_params.value)
        refreshPreview()
    }

    fun addStroke(stroke: PhotoMarkupStroke) {
        _strokes.value = _strokes.value + stroke
        refreshPreview()
    }

    fun undoStroke() {
        val list = _strokes.value
        if (list.isNotEmpty()) {
            _strokes.value = list.dropLast(1)
            refreshPreview()
        }
    }

    fun resetAll() {
        _params.value = PhotoDevelopParams()
        _strokes.value = emptyList()
        refreshPreview()
    }

    private fun refreshPreview() {
        val file = _sourceFile.value ?: return
        viewModelScope.launch {
            _previewBitmap.value = developEngine.renderPreview(file, _params.value, _strokes.value)
        }
    }

    fun exportJpeg(shareAfter: Boolean) {
        val file = _sourceFile.value ?: return
        viewModelScope.launch {
            val out = DocumentUriHelper.exportFile(context, "${file.nameWithoutExtension}_edited.jpg")
            developEngine.exportJpeg(file, _params.value, _strokes.value, out)
                .onSuccess { saved ->
                    _status.value = "Exported ${saved.name}"
                    if (shareAfter) DocumentUriHelper.shareFile(context, saved, "image/jpeg", "Share Edited Photo")
                }
                .onFailure { err ->
                    _status.value = err.message ?: "Export failed"
                }
        }
    }

    fun clearStatus() { _status.value = null }

    override fun onCleared() {
        developEngine.release()
        super.onCleared()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoEditorScreen(
    onBack: () -> Unit,
    viewModel: PhotoEditorViewModel = hiltViewModel()
) {
    val sourceFile by viewModel.sourceFile.collectAsState()
    val params by viewModel.params.collectAsState()
    val preview by viewModel.previewBitmap.collectAsState()
    val status by viewModel.status.collectAsState()
    val snackbar = remember { SnackbarHostState() }

    var activeAdj by remember { mutableStateOf(PhotoAdjustment.EXPOSURE) }
    var drawMode by remember { mutableStateOf(false) }
    var liveStroke by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    val drawColor by remember { mutableStateOf(0xFFEF4444L) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.loadUri(uri)
    }

    LaunchedEffect(status) {
        status?.let {
            snackbar.showSnackbar(it)
            viewModel.clearStatus()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(sourceFile?.name ?: "Photo Editor", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { picker.launch("image/*") }) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Pick image")
                    }
                    IconButton(onClick = { viewModel.undoStroke() }) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo stroke")
                    }
                    IconButton(onClick = { viewModel.resetAll() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Reset edits")
                    }
                    IconButton(onClick = { viewModel.exportJpeg(shareAfter = false) }, enabled = sourceFile != null) {
                        Icon(Icons.Default.Save, contentDescription = "Save JPEG")
                    }
                    IconButton(onClick = { viewModel.exportJpeg(shareAfter = true) }, enabled = sourceFile != null) {
                        Icon(Icons.Default.Share, contentDescription = "Share JPEG")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0B1120))
                .padding(padding)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                when {
                    sourceFile == null -> Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("CloudShelf Photo Studio", color = Color.White, style = MaterialTheme.typography.titleMedium)
                        Button(onClick = { picker.launch("image/*") }) { Text("Select Image") }
                    }

                    preview == null -> CircularProgressIndicator()

                    else -> {
                        val bmp = preview!!
                        val ratio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.4f, 2.5f)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(ratio)
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Edited photo",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (drawMode) {
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(drawMode) {
                                            detectDragGestures(
                                                onDragStart = { off ->
                                                    liveStroke = listOf(
                                                        (off.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f) to
                                                            (off.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                                    )
                                                },
                                                onDrag = { change, _ ->
                                                    change.consume()
                                                    liveStroke = liveStroke + (
                                                        (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f) to
                                                            (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                                        )
                                                },
                                                onDragEnd = {
                                                    if (liveStroke.size >= 2) {
                                                        viewModel.addStroke(PhotoMarkupStroke(liveStroke, drawColor, 6f))
                                                    }
                                                    liveStroke = emptyList()
                                                },
                                                onDragCancel = { liveStroke = emptyList() }
                                            )
                                        }
                                ) {
                                    if (liveStroke.size >= 2) {
                                        val path = Path().apply {
                                            moveTo(liveStroke.first().first * size.width, liveStroke.first().second * size.height)
                                            for (i in 1 until liveStroke.size) {
                                                lineTo(liveStroke[i].first * size.width, liveStroke[i].second * size.height)
                                            }
                                        }
                                        drawPath(
                                            path = path,
                                            color = Color(drawColor),
                                            style = Stroke(width = 8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (sourceFile != null) {
                Surface(
                    color = Color(0xFF111827),
                    shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            FilterChip(
                                selected = drawMode,
                                onClick = { drawMode = !drawMode },
                                label = { Text("Markup Draw") },
                                leadingIcon = { Icon(Icons.Default.Draw, contentDescription = null) }
                            )
                            IconButton(onClick = {
                                viewModel.updateParams { it.copy(rotationDeg = (it.rotationDeg + 90) % 360) }
                            }) {
                                Icon(Icons.Default.RotateRight, contentDescription = "Rotate 90", tint = Color.White)
                            }
                            PhotoAdjustment.entries.forEach { adj ->
                                FilterChip(
                                    selected = !drawMode && activeAdj == adj,
                                    onClick = { drawMode = false; activeAdj = adj },
                                    label = { Text(adj.label) }
                                )
                            }
                        }

                        if (!drawMode) {
                            val currentVal = when (activeAdj) {
                                PhotoAdjustment.EXPOSURE -> params.exposure
                                PhotoAdjustment.CONTRAST -> params.contrast
                                PhotoAdjustment.HIGHLIGHTS -> params.highlights
                                PhotoAdjustment.SHADOWS -> params.shadows
                                PhotoAdjustment.VIBRANCE -> params.vibrance
                                PhotoAdjustment.SATURATION -> params.saturation
                                PhotoAdjustment.CROP -> params.cropInsetFrac
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Text(activeAdj.label, color = Color.White, fontWeight = FontWeight.Medium)
                                Text(
                                    text = if (activeAdj == PhotoAdjustment.EXPOSURE || activeAdj == PhotoAdjustment.CROP) "%.2f".format(currentVal) else currentVal.toInt().toString(),
                                    color = Color(0xFF93C5FD)
                                )
                            }
                            Slider(
                                value = currentVal,
                                onValueChange = { v ->
                                    viewModel.updateParams { p ->
                                        when (activeAdj) {
                                            PhotoAdjustment.EXPOSURE -> p.copy(exposure = v)
                                            PhotoAdjustment.CONTRAST -> p.copy(contrast = v)
                                            PhotoAdjustment.HIGHLIGHTS -> p.copy(highlights = v)
                                            PhotoAdjustment.SHADOWS -> p.copy(shadows = v)
                                            PhotoAdjustment.VIBRANCE -> p.copy(vibrance = v)
                                            PhotoAdjustment.SATURATION -> p.copy(saturation = v)
                                            PhotoAdjustment.CROP -> p.copy(cropInsetFrac = v)
                                        }
                                    }
                                },
                                valueRange = activeAdj.min..activeAdj.max
                            )
                        } else {
                            Text("Drag over the image to draw markup strokes.", color = Color(0xFF93C5FD), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
