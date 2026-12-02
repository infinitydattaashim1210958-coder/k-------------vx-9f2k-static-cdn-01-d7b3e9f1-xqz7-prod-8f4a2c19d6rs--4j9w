package com.cloudshelf.reader.feature.presentation

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SpeakerNotes
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
import com.cloudshelf.reader.feature.reader.ReaderTtsController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class PresentationUiState(
    val isLoading: Boolean = true,
    val title: String = "Presentation",
    val docInfo: DocumentInfo? = null,
    val slideCount: Int = 0,
    val currentSlide: Int = 0,
    val speakerNotes: String = "",
    val isFullscreen: Boolean = false,
    val needsPassword: Boolean = false,
    val passwordError: String? = null,
    val error: String? = null,
    val statusBanner: String? = null
)

@HiltViewModel
class PresentationViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val bridge: ArtefactNativeBridge
) : ViewModel() {

    private val filePath: String = checkNotNull(savedStateHandle["filePath"])
    private val titleArg: String = savedStateHandle.get<String>("title").orEmpty()

    private val _state = MutableStateFlow(PresentationUiState(title = titleArg.ifBlank { File(filePath).name }))
    val state: StateFlow<PresentationUiState> = _state.asStateFlow()

    val ttsController = ReaderTtsController(context)
    private var nativeDocId: ULong? = null

    init {
        openDeck()
    }

    fun submitPassword(password: String) {
        openDeck(password)
    }

    private fun openDeck(password: String? = null) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, needsPassword = false, passwordError = null, error = null)
            val file = File(filePath)
            if (!file.isFile) {
                _state.value = _state.value.copy(isLoading = false, error = "Presentation not found")
                return@launch
            }
            if (!bridge.isNativeAvailable) {
                _state.value = _state.value.copy(
                    isLoading = false,
                    error = "PowerPoint (.pptx/.ppt) rendering requires the native DeckCraft engine (libartefact.so)."
                )
                return@launch
            }
            bridge.command { it.open(file.absolutePath, password) }
                .onSuccess { info ->
                    nativeDocId = info.id
                    _state.value = _state.value.copy(
                        isLoading = false,
                        docInfo = info,
                        slideCount = info.pages.size,
                        needsPassword = false,
                        passwordError = null
                    )
                    loadSlideNotes(0)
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
                            error = err.message ?: "Unable to open presentation"
                        )
                    }
                }
        }
    }

    suspend fun renderSlide(slideIndex: Int, widthPx: Int = 1280): Bitmap? {
        val docId = nativeDocId ?: return null
        val page = _state.value.docInfo?.pages?.getOrNull(slideIndex) ?: return null
        val session = bridge.session ?: return null
        val scale = (widthPx.toFloat() / page.width.coerceAtLeast(1f)).coerceIn(0.2f, 3.5f)
        return withContext(bridge.renders) {
            runCatching { session.renderPage(docId, slideIndex.toUInt(), scale, null).toBitmap() }.getOrNull()
        }
    }

    fun selectSlide(index: Int) {
        if (index !in 0 until _state.value.slideCount) return
        _state.value = _state.value.copy(currentSlide = index)
        loadSlideNotes(index)
    }

    private fun loadSlideNotes(slideIndex: Int) {
        val docId = nativeDocId ?: return
        viewModelScope.launch {
            val notes = bridge.command { it.slideNotes(docId, slideIndex.toUInt()) }.getOrDefault("")
            _state.value = _state.value.copy(speakerNotes = notes)
        }
    }

    fun toggleFullscreen() {
        _state.value = _state.value.copy(isFullscreen = !_state.value.isFullscreen)
    }

    fun speakSlide() {
        val docId = nativeDocId ?: return
        val idx = _state.value.currentSlide
        viewModelScope.launch {
            val slideText = bridge.command { it.pagePlainText(docId, idx.toUInt()) }.getOrDefault("")
            val combined = buildString {
                if (slideText.isNotBlank()) append(slideText)
                if (_state.value.speakerNotes.isNotBlank()) {
                    if (isNotEmpty()) append(". Speaker notes: ")
                    append(_state.value.speakerNotes)
                }
            }
            if (combined.isNotBlank()) ttsController.speak(combined)
        }
    }

    fun exportPdf() {
        val docId = nativeDocId ?: return
        viewModelScope.launch {
            val out = DocumentUriHelper.exportFile(context, "${File(filePath).nameWithoutExtension}.pdf")
            bridge.command { it.exportOffice(docId, "pdf", out.absolutePath) }
                .onSuccess {
                    _state.value = _state.value.copy(statusBanner = "Exported ${out.name}")
                    DocumentUriHelper.shareFile(context, out, "application/pdf")
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(statusBanner = err.message ?: "Export failed")
                }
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
fun PresentationScreen(
    onBack: () -> Unit,
    viewModel: PresentationViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val ttsState by viewModel.ttsController.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val slideBitmaps = remember { mutableStateMapOf<Int, Bitmap>() }
    val pagerState = rememberPagerState(initialPage = state.currentSlide) { state.slideCount.coerceAtLeast(1) }
    val scope = rememberCoroutineScope()
    var showNotesSheet by remember { mutableStateOf(false) }

    LaunchedEffect(state.statusBanner) {
        state.statusBanner?.let {
            snackbar.showSnackbar(it)
            viewModel.clearBanner()
        }
    }

    LaunchedEffect(pagerState.currentPage, state.slideCount) {
        if (state.slideCount > 0 && pagerState.currentPage != state.currentSlide) {
            viewModel.selectSlide(pagerState.currentPage)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            if (!state.isFullscreen) {
                TopAppBar(
                    title = {
                        Column {
                            Text(state.title, maxLines = 1, style = MaterialTheme.typography.titleSmall)
                            if (state.slideCount > 0) {
                                Text("Slide ${state.currentSlide + 1} / ${state.slideCount}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        IconButton(onClick = { showNotesSheet = true }) {
                            Icon(Icons.Default.SpeakerNotes, contentDescription = "Speaker notes")
                        }
                        IconButton(onClick = {
                            if (ttsState.isSpeaking) viewModel.ttsController.stop() else viewModel.speakSlide()
                        }) {
                            Icon(
                                if (ttsState.isSpeaking) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                contentDescription = "Read slide"
                            )
                        }
                        IconButton(onClick = { viewModel.exportPdf() }) {
                            Icon(Icons.Default.PictureAsPdf, contentDescription = "Export PDF")
                        }
                        IconButton(onClick = { viewModel.toggleFullscreen() }) {
                            Icon(Icons.Default.Fullscreen, contentDescription = "Present")
                        }
                    }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(if (state.isFullscreen) Color.Black else Color(0xFF0F172A))
                .padding(padding)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                when {
                    state.isLoading -> CircularProgressIndicator()
                    state.error != null -> Text(
                        text = state.error ?: "Error",
                        color = Color.White,
                        modifier = Modifier.padding(20.dp)
                    )
                    state.slideCount > 0 -> {
                        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { idx ->
                            LaunchedEffect(idx) {
                                if (!slideBitmaps.containsKey(idx)) {
                                    viewModel.renderSlide(idx)?.let { slideBitmaps[idx] = it }
                                }
                            }
                            val bmp = slideBitmaps[idx]
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(if (state.isFullscreen) 4.dp else 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shadowElevation = 4.dp,
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color.White,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(
                                            if (bmp != null && bmp.height > 0) bmp.width.toFloat() / bmp.height.toFloat() else 16f / 9f
                                        )
                                ) {
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Slide ${idx + 1}",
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

                if (state.isFullscreen) {
                    IconButton(
                        onClick = { viewModel.toggleFullscreen() },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(16.dp)
                            .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                    ) {
                        Icon(Icons.Default.FullscreenExit, contentDescription = "Exit presentation", tint = Color.White)
                    }
                }
            }

            if (state.slideCount > 1 && !state.isFullscreen) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items((0 until state.slideCount).toList(), key = { it }) { idx ->
                        val isCurrent = idx == state.currentSlide
                        val thumb = slideBitmaps[idx]
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else Color(0xFF1E293B),
                            modifier = Modifier
                                .border(
                                    width = if (isCurrent) 2.dp else 1.dp,
                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.4f),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable {
                                    scope.launch { pagerState.animateScrollToPage(idx) }
                                    viewModel.selectSlide(idx)
                                }
                                .padding(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (thumb != null) {
                                    Image(
                                        bitmap = thumb.asImageBitmap(),
                                        contentDescription = "Slide thumb ${idx + 1}",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.size(width = 48.dp, height = 30.dp)
                                    )
                                }
                                Text(
                                    text = "${idx + 1}",
                                    color = if (isCurrent) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNotesSheet) {
        ModalBottomSheet(onDismissRequest = { showNotesSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Speaker Notes · Slide ${state.currentSlide + 1}", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = state.speakerNotes.ifBlank { "No speaker notes for this slide." },
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (state.needsPassword) {
        var passwordDraft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onBack,
            title = { Text("Password Required") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = state.passwordError ?: "This presentation is encrypted. Enter password to unlock.",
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
