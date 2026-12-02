package com.cloudshelf.reader.feature.reader

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.ListAlt
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudshelf.reader.core.design.GlassSurfaceCard
import com.cloudshelf.reader.core.design.cloudGlass
import com.cloudshelf.reader.core.document.DocumentUriHelper
import com.cloudshelf.reader.core.engine.DocumentEngine
import com.cloudshelf.reader.core.engine.DocumentEngineRegistry
import com.cloudshelf.reader.core.engine.PdfDocumentEngine
import com.cloudshelf.reader.core.pdf.OnlinePdfCacheManager
import com.cloudshelf.reader.core.rustbridge.ArtefactNativeBridge
import com.cloudshelf.reader.core.rustbridge.gen.MobileException
import com.cloudshelf.reader.core.rustbridge.gen.WidgetInfo
import com.cloudshelf.reader.core.security.DigitalIdStore
import com.cloudshelf.reader.core.security.OfflineVaultManager
import com.cloudshelf.reader.data.local.ReaderPreferenceEntity
import com.cloudshelf.reader.domain.model.AnnotationPayload
import com.cloudshelf.reader.domain.model.AnnotationTool
import com.cloudshelf.reader.domain.model.Bookmark
import com.cloudshelf.reader.domain.model.DigitalIdRecord
import com.cloudshelf.reader.domain.model.NormalizedPoint
import com.cloudshelf.reader.domain.model.ReadingProgress
import com.cloudshelf.reader.domain.model.RenderedAnnotation
import com.cloudshelf.reader.domain.repository.LibraryRepository
import com.cloudshelf.reader.domain.repository.UserActivityRepository
import com.cloudshelf.reader.feature.pdfeditor.PdfFormPageOverlay
import com.cloudshelf.reader.feature.pdfeditor.PdfFormSheet
import com.cloudshelf.reader.feature.pdfeditor.SignatureStudioSheet
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File
import java.util.UUID
import javax.inject.Inject

@HiltViewModel
class PdfReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val appContext: Context,
    private val libraryRepository: LibraryRepository,
    private val userActivityRepository: UserActivityRepository,
    private val onlineCache: OnlinePdfCacheManager,
    private val vaultManager: OfflineVaultManager,
    private val engineRegistry: DocumentEngineRegistry,
    private val nativeBridge: ArtefactNativeBridge,
    private val digitalIdStore: DigitalIdStore,
) : ViewModel() {
    private val bookId: String = savedStateHandle.get<String>("bookId") ?: "local_doc"
    private val offline: Boolean = savedStateHandle["offline"] ?: false
    private val localPathArg: String? = savedStateHandle.get<String>("localPath")?.takeIf { it.isNotBlank() }
    private val localTitleArg: String? = savedStateHandle.get<String>("title")?.takeIf { it.isNotBlank() }

    private val _state = MutableStateFlow(ReaderControllerState())
    val state: StateFlow<ReaderControllerState> = _state.asStateFlow()

    private val history = ReaderNavigationHistory()
    private val undoRedo = AnnotationUndoRedoManager()
    private var engine: DocumentEngine? = null
    private var sessionStartMs = System.currentTimeMillis()
    val ttsController = ReaderTtsController(appContext)

    val bookmarks: StateFlow<List<Bookmark>> = userActivityRepository
        .observeBookmarks(bookId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val annotations: StateFlow<List<RenderedAnnotation>> = userActivityRepository
        .observeAnnotations(bookId)
        .map { list -> list.mapNotNull { AnnotationEngine.fromDomainItem(it) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val digitalIds: StateFlow<List<DigitalIdRecord>> = digitalIdStore
        .observeDigitalIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _signatureListJson = MutableStateFlow<JSONObject?>(null)
    val signatureListJson: StateFlow<JSONObject?> = _signatureListJson.asStateFlow()

    private val _activeTool = MutableStateFlow(AnnotationTool.NONE)
    val activeTool: StateFlow<AnnotationTool> = _activeTool.asStateFlow()

    private val _activeColor = MutableStateFlow(0xFF1B6EF3L)
    val activeColor: StateFlow<Long> = _activeColor.asStateFlow()

    private val _activeStrokeWidth = MutableStateFlow(5f)
    val activeStrokeWidth: StateFlow<Float> = _activeStrokeWidth.asStateFlow()

    private val _activeAlpha = MutableStateFlow(1f)
    val activeAlpha: StateFlow<Float> = _activeAlpha.asStateFlow()

    private val _selectedAnnotationId = MutableStateFlow<String?>(null)
    val selectedAnnotationId: StateFlow<String?> = _selectedAnnotationId.asStateFlow()

    private val _lastExportedFile = MutableStateFlow<File?>(null)
    val lastExportedFile: StateFlow<File?> = _lastExportedFile.asStateFlow()

    val isNativeEngineAvailable: Boolean
        get() = nativeBridge.isNativeAvailable

    init {
        openDocument()
    }

    fun submitDocumentPassword(password: String) {
        openDocument(password = password)
    }

    private fun openDocument(password: String? = null) {
        viewModelScope.launch {
            try {
                _state.value = ReaderControllerState(isLoading = true)
                val isLocal = localPathArg != null
                val title: String
                val format: com.cloudshelf.reader.core.engine.DocumentFormat
                val docEngine: DocumentEngine
                val descriptor: ParcelFileDescriptor

                if (isLocal) {
                    val file = File(localPathArg!!)
                    require(file.isFile) { "Document file not found" }
                    title = localTitleArg ?: file.name
                    format = engineRegistry.detectFormat(file.name)
                    docEngine = engineRegistry.create(format)
                    descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                } else {
                    val book = libraryRepository.getBook(bookId)
                        ?: throw IllegalStateException("Book not found")
                    title = book.title
                    format = engineRegistry.detectFormat(book.assetName.ifBlank { book.downloadUrl })
                    docEngine = engineRegistry.create(format)
                    descriptor = if (offline) {
                        vaultManager.openDecryptedDescriptor(bookId)
                    } else {
                        onlineCache.openOnlineSeekableDescriptor(
                            bookId = book.id,
                            downloadUrl = book.downloadUrl,
                            expectedSize = book.fileSize,
                            expectedSha256 = book.sha256
                        ) { progress ->
                            _state.value = _state.value.copy(loadProgress = progress)
                        }
                    }
                }

                engine = docEngine
                if (docEngine is PdfDocumentEngine) {
                    docEngine.open(descriptor, title, password)
                } else {
                    docEngine.open(descriptor, title)
                }
                val count = docEngine.pageCount

                // P0 fix: directly fetch persisted reading progress instead of defaulting to 0
                val savedProgress = userActivityRepository.getProgressOnce(bookId)
                    ?: userActivityRepository.observeProgress(bookId).firstOrNull()
                val restoredPage = ReaderPageRestoration.resolveInitialPage(savedProgress?.lastPage, count)
                history.reset(restoredPage)

                val savedPrefs = userActivityRepository.observeReaderPreference(bookId).firstOrNull()
                val metadata = docEngine.getMetadata()
                val outline = docEngine.getOutline()
                val pdfEngine = docEngine as? PdfDocumentEngine
                val widgets = pdfEngine?.getFormWidgets().orEmpty()
                val workingPath = localPathArg ?: pdfEngine?.workingFilePath()

                _state.value = ReaderControllerState(
                    isLoading = false,
                    bookTitle = title,
                    format = format,
                    capabilities = docEngine.capabilities,
                    pageCount = count,
                    currentPage = restoredPage,
                    layoutMode = savedPrefs?.let {
                        runCatching { ReaderLayoutMode.valueOf(it.layoutMode) }.getOrNull()
                    } ?: ReaderLayoutMode.CONTINUOUS_VERTICAL,
                    zoomMode = savedPrefs?.let {
                        runCatching { ReaderZoomMode.valueOf(it.zoomMode) }.getOrNull()
                    } ?: ReaderZoomMode.FIT_WIDTH,
                    themeMode = savedPrefs?.let {
                        runCatching { ReaderThemeMode.valueOf(it.readerTheme) }.getOrNull()
                    } ?: ReaderThemeMode.LIGHT,
                    pageSpacingDp = savedPrefs?.pageSpacingDp ?: 12,
                    rotationDegrees = savedPrefs?.rotationDegrees ?: 0,
                    metadata = metadata,
                    outline = outline,
                    formWidgets = widgets,
                    workingFilePath = workingPath,
                    isLocalDocument = isLocal
                )
            } catch (_: MobileException.NeedsPassword) {
                _state.value = ReaderControllerState(
                    isLoading = false,
                    bookTitle = localTitleArg ?: bookId,
                    needsPassword = true,
                    passwordError = null
                )
            } catch (_: MobileException.WrongPassword) {
                _state.value = ReaderControllerState(
                    isLoading = false,
                    bookTitle = localTitleArg ?: bookId,
                    needsPassword = true,
                    passwordError = "Incorrect password. Please try again."
                )
            } catch (e: Exception) {
                _state.value = ReaderControllerState(
                    isLoading = false,
                    error = e.message ?: "Failed to open document"
                )
            }
        }
    }

    suspend fun renderPage(pageIndex: Int, widthPx: Int = 1080, isThumbnail: Boolean = false): Bitmap? {
        val docEngine = engine ?: return null
        return runCatching {
            docEngine.renderPage(
                pageIndex = pageIndex,
                targetWidthPx = widthPx,
                rotationDegrees = _state.value.rotationDegrees,
                isThumbnail = isThumbnail
            )
        }.getOrNull()
    }

    suspend fun getPagePointDimensions(pageIndex: Int): Pair<Float, Float> {
        val pdf = engine as? PdfDocumentEngine
        val p = pdf?.nativeDocInfo?.pages?.getOrNull(pageIndex)
        if (p != null) return p.width to p.height
        val info = runCatching { engine?.getPageInfo(pageIndex) }.getOrNull()
        return (info?.widthPx?.toFloat() ?: 612f) to (info?.heightPx?.toFloat() ?: 792f)
    }

    fun goToPage(page: Int, recordHistory: Boolean = true) {
        val count = _state.value.pageCount
        if (count == 0) return
        val target = page.coerceIn(0, count - 1)
        history.navigateTo(target, recordHistory)
        _state.value = _state.value.copy(
            currentPage = target,
            canGoBack = history.canGoBack,
            canGoForward = history.canGoForward,
            selectedText = null,
            selectedTextRects = emptyList()
        )
        if (_state.value.isReadingMode) loadReadingModeText(target)
        persistProgress(target, count)
    }

    fun nextPage() = goToPage(_state.value.currentPage + 1)
    fun prevPage() = goToPage(_state.value.currentPage - 1)

    fun navigateBack() {
        history.back()?.let { target ->
            _state.value = _state.value.copy(
                currentPage = target,
                canGoBack = history.canGoBack,
                canGoForward = history.canGoForward
            )
            persistProgress(target, _state.value.pageCount)
        }
    }

    fun navigateForward() {
        history.forward()?.let { target ->
            _state.value = _state.value.copy(
                currentPage = target,
                canGoBack = history.canGoBack,
                canGoForward = history.canGoForward
            )
            persistProgress(target, _state.value.pageCount)
        }
    }

    fun setLayoutMode(mode: ReaderLayoutMode) {
        _state.value = _state.value.copy(layoutMode = mode)
        persistPreferences()
    }

    fun setZoomMode(mode: ReaderZoomMode, zoomPercent: Int = _state.value.zoomPercent) {
        _state.value = _state.value.copy(
            zoomMode = mode,
            zoomPercent = when (mode) {
                ReaderZoomMode.ACTUAL_SIZE -> 100
                ReaderZoomMode.CUSTOM -> zoomPercent.coerceIn(25, 400)
                else -> zoomPercent
            }
        )
        persistPreferences()
    }

    fun rotate90() {
        val next = (_state.value.rotationDegrees + 90) % 360
        _state.value = _state.value.copy(rotationDegrees = next)
        persistPreferences()
    }

    fun cycleThemeMode() {
        val order = ReaderThemeMode.entries
        val next = order[(_state.value.themeMode.ordinal + 1) % order.size]
        setThemeMode(next)
    }

    fun setThemeMode(mode: ReaderThemeMode) {
        _state.value = _state.value.copy(themeMode = mode)
        persistPreferences()
    }

    fun toggleFullscreen() {
        _state.value = _state.value.copy(isFullscreen = !_state.value.isFullscreen)
    }

    fun toggleReadingMode() {
        val next = !_state.value.isReadingMode
        _state.value = _state.value.copy(isReadingMode = next)
        if (next) loadReadingModeText(_state.value.currentPage)
    }

    fun adjustReadingFontSize(delta: Float) {
        val next = (_state.value.readingModeFontSizeSp + delta).coerceIn(12f, 30f)
        _state.value = _state.value.copy(readingModeFontSizeSp = next)
    }

    private fun loadReadingModeText(pageIndex: Int) {
        viewModelScope.launch {
            val pdf = engine as? PdfDocumentEngine
            val blocks = pdf?.getReadingBlocks(pageIndex).orEmpty()
            val text = if (blocks.isNotEmpty()) {
                blocks.joinToString("\n\n") { it.text.trim() }
            } else {
                engine?.extractPageText(pageIndex).orEmpty()
            }
            _state.value = _state.value.copy(
                readingModeText = text.ifBlank { "No extractable text on page ${pageIndex + 1}. Run OCR if this is a scanned PDF." }
            )
        }
    }

    fun selectWordAt(pageIndex: Int, norm: NormalizedPoint) {
        val pdf = engine as? PdfDocumentEngine ?: return
        viewModelScope.launch {
            val found = pdf.selectWordAt(pageIndex, norm.x, norm.y) ?: return@launch
            val (range, word) = found
            val rects = pdf.getTextRectsNorm(range)
            _state.value = _state.value.copy(
                selectedText = word,
                selectedTextRects = rects
            )
        }
    }

    fun clearSelection() {
        _state.value = _state.value.copy(selectedText = null, selectedTextRects = emptyList())
    }

    fun applySelectionMarkup(tool: AnnotationTool, pageIndex: Int) {
        val rects = _state.value.selectedTextRects
        if (rects.isEmpty()) return
        val color = if (tool == AnnotationTool.HIGHLIGHT_AREA) 0xFFFACC15L else _activeColor.value
        rects.forEach { r ->
            createAnnotation(
                pageNumber = pageIndex,
                payload = AnnotationPayload.ShapeItem(
                    shapeType = tool,
                    start = NormalizedPoint(r[0], r[1]),
                    end = NormalizedPoint(r[2], r[3]),
                    strokeColor = color,
                    fillColor = if (tool == AnnotationTool.HIGHLIGHT_AREA) color else null,
                    strokeWidth = 3f,
                    alpha = if (tool == AnnotationTool.HIGHLIGHT_AREA) 0.35f else 0.95f
                )
            )
        }
        clearSelection()
    }

    fun runOcrOnDocument() {
        val pdf = engine as? PdfDocumentEngine ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(ocrRunning = true, statusBanner = "Running OCR text recognition...")
            pdf.runOcrOnDocument()
                .onSuccess {
                    _state.value = _state.value.copy(
                        ocrRunning = false,
                        statusBanner = "OCR completed. Text search & selection are now active."
                    )
                    if (_state.value.isReadingMode) loadReadingModeText(_state.value.currentPage)
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(
                        ocrRunning = false,
                        statusBanner = err.message ?: "OCR unavailable"
                    )
                }
        }
    }

    fun submitFormValues(values: Map<String, Any>) {
        val pdf = engine as? PdfDocumentEngine ?: return
        viewModelScope.launch {
            pdf.executeTool("form_fill", mapOf("values" to values))
                .onSuccess {
                    val widgets = pdf.getFormWidgets()
                    _state.value = _state.value.copy(
                        formWidgets = widgets,
                        statusBanner = "Updated form fields"
                    )
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(statusBanner = err.message ?: "Form update failed")
                }
        }
    }

    fun resetFormFields() {
        val pdf = engine as? PdfDocumentEngine ?: return
        viewModelScope.launch {
            pdf.executeTool("form_reset")
                .onSuccess {
                    val widgets = pdf.getFormWidgets()
                    _state.value = _state.value.copy(formWidgets = widgets, statusBanner = "Form fields reset")
                }
        }
    }

    fun refreshSignatures() {
        val pdf = engine as? PdfDocumentEngine ?: return
        viewModelScope.launch {
            digitalIdStore.syncTrustedCertificatesWithEngine()
            pdf.executeTool("sign_list")
                .onSuccess { _signatureListJson.value = it }
                .onFailure { _signatureListJson.value = null }
        }
    }

    fun importPkcs12(uri: Uri, password: String) {
        viewModelScope.launch {
            digitalIdStore.importPkcs12(uri, password)
                .onSuccess { rec ->
                    _state.value = _state.value.copy(statusBanner = "Imported Digital ID: ${rec.displayName}")
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(statusBanner = err.message ?: "Import failed")
                }
        }
    }

    fun createSelfSignedId(cn: String, org: String, email: String, password: String) {
        viewModelScope.launch {
            digitalIdStore.createSelfSignedId(cn, org, email, password)
                .onSuccess { rec ->
                    _state.value = _state.value.copy(statusBanner = "Created Digital ID: ${rec.displayName}")
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(statusBanner = err.message ?: "ID creation failed")
                }
        }
    }

    fun signWithDigitalId(
        record: DigitalIdRecord,
        password: String,
        reason: String,
        location: String,
        strokesNorm: List<List<Pair<Float, Float>>>?,
        typedName: String?
    ) {
        val pdf = engine as? PdfDocumentEngine ?: return
        viewModelScope.launch {
            val out = DocumentUriHelper.exportFile(
                appContext,
                "${DocumentUriHelper.sanitizeFileName(_state.value.bookTitle, "document")}_signed.pdf"
            )
            val page = _state.value.currentPage + 1
            val args = buildMap<String, Any?> {
                put("id", record.pkcs12Path)
                put("password", password)
                put("page", page)
                put("rect", listOf(72.0, 620.0, 290.0, 695.0))
                put("out", out.absolutePath)
                if (reason.isNotBlank()) put("reason", reason)
                if (location.isNotBlank()) put("location", location)
                if (!strokesNorm.isNullOrEmpty()) {
                    put(
                        "graphic",
                        mapOf("strokes" to strokesNorm.map { s -> s.map { listOf(it.first.toDouble(), it.second.toDouble()) } })
                    )
                } else if (!typedName.isNullOrBlank()) {
                    put("graphic", mapOf("text" to typedName))
                }
            }
            pdf.executeTool("sign_document", args)
                .onSuccess {
                    _lastExportedFile.value = out
                    _state.value = _state.value.copy(
                        workingFilePath = out.absolutePath,
                        statusBanner = "Signed & saved: ${out.name}"
                    )
                    refreshSignatures()
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(statusBanner = err.message ?: "Signing failed")
                }
        }
    }

    fun trustSigner(fieldName: String) {
        val pdf = engine as? PdfDocumentEngine ?: return
        viewModelScope.launch {
            pdf.trustSignerCertificate(fieldName, appContext.cacheDir)
                .onSuccess {
                    _state.value = _state.value.copy(statusBanner = "Trusted signer certificate for $fieldName")
                    refreshSignatures()
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(statusBanner = err.message ?: "Failed to trust certificate")
                }
        }
    }

    fun saveAndExportAnnotatedPdf(shareAfterSave: Boolean = false) {
        val docEngine = engine ?: return
        viewModelScope.launch {
            val safeName = DocumentUriHelper.sanitizeFileName(_state.value.bookTitle, "document")
            val out = DocumentUriHelper.exportFile(appContext, "${safeName}_annotated.pdf")
            _state.value = _state.value.copy(statusBanner = "Exporting PDF...")
            PdfDocumentTools.saveAnnotatedPdf(
                engine = docEngine,
                annotations = annotations.value,
                outputFile = out,
                rotationDegrees = _state.value.rotationDegrees
            ).onSuccess { saved ->
                _lastExportedFile.value = saved
                _state.value = _state.value.copy(statusBanner = "Saved ${saved.name}")
                if (shareAfterSave) {
                    DocumentUriHelper.shareFile(appContext, saved, "application/pdf", "Share PDF")
                }
            }.onFailure { err ->
                _state.value = _state.value.copy(statusBanner = err.message ?: "Export failed")
            }
        }
    }

    fun insertImageAnnotation(pageNumber: Int, anchor: NormalizedPoint, uri: Uri) {
        viewModelScope.launch {
            val staged = DocumentUriHelper.stageUri(appContext, uri).getOrNull() ?: return@launch
            createAnnotation(
                pageNumber = pageNumber,
                payload = AnnotationPayload.ImageStampItem(
                    topLeft = anchor,
                    widthNorm = 0.28f,
                    heightNorm = 0.16f,
                    imagePath = staged.file.absolutePath
                )
            )
        }
    }

    fun addBookmark(label: String = "Page ${_state.value.currentPage + 1}", note: String? = null) {
        viewModelScope.launch {
            userActivityRepository.addBookmark(
                Bookmark(
                    bookId = bookId,
                    pageNumber = _state.value.currentPage,
                    label = label,
                    note = note,
                    createdAtEpochMs = System.currentTimeMillis()
                )
            )
            _state.value = _state.value.copy(statusBanner = "Bookmarked page ${_state.value.currentPage + 1}")
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { userActivityRepository.deleteBookmark(id) }
    }

    fun search(query: String) {
        viewModelScope.launch {
            val matches = engine?.search(query).orEmpty()
            _state.value = _state.value.copy(
                searchQuery = query,
                searchMatches = matches,
                activeSearchIndex = if (matches.isNotEmpty()) 0 else -1
            )
            matches.firstOrNull()?.let { goToPage(it.pageIndex) }
        }
    }

    fun nextSearchMatch() {
        val list = _state.value.searchMatches
        if (list.isEmpty()) return
        val nextIdx = (_state.value.activeSearchIndex + 1) % list.size
        _state.value = _state.value.copy(activeSearchIndex = nextIdx)
        goToPage(list[nextIdx].pageIndex)
    }

    fun prevSearchMatch() {
        val list = _state.value.searchMatches
        if (list.isEmpty()) return
        val prevIdx = (_state.value.activeSearchIndex - 1 + list.size) % list.size
        _state.value = _state.value.copy(activeSearchIndex = prevIdx)
        goToPage(list[prevIdx].pageIndex)
    }

    fun setTool(tool: AnnotationTool) { _activeTool.value = tool }
    fun setColor(colorArgb: Long) { _activeColor.value = colorArgb }
    fun setStrokeWidth(width: Float) { _activeStrokeWidth.value = width.coerceIn(1f, 24f) }
    fun setAlpha(alpha: Float) { _activeAlpha.value = alpha.coerceIn(0.15f, 1f) }
    fun selectAnnotation(id: String?) { _selectedAnnotationId.value = id }

    fun createAnnotation(pageNumber: Int, payload: AnnotationPayload) {
        viewModelScope.launch {
            undoRedo.recordBeforeMutation(annotations.value)
            val created = RenderedAnnotation(
                id = UUID.randomUUID().toString(),
                bookId = bookId,
                pageNumber = pageNumber,
                payload = payload
            )
            userActivityRepository.upsertAnnotation(AnnotationEngine.toDomainItem(created))
        }
    }

    fun moveAnnotation(id: String, dxNorm: Float, dyNorm: Float) {
        val target = annotations.value.firstOrNull { it.id == id } ?: return
        val moved = target.copy(
            payload = AnnotationEngine.translate(target.payload, dxNorm, dyNorm),
            updatedAtEpochMs = System.currentTimeMillis()
        )
        viewModelScope.launch {
            userActivityRepository.upsertAnnotation(AnnotationEngine.toDomainItem(moved))
        }
    }

    fun eraseAt(pageNumber: Int, point: NormalizedPoint) {
        val hit = annotations.value
            .filter { it.pageNumber == pageNumber }
            .lastOrNull { AnnotationEngine.hitTest(it.payload, point) } ?: return
        deleteAnnotation(hit.id)
    }

    fun deleteAnnotation(id: String) {
        viewModelScope.launch {
            undoRedo.recordBeforeMutation(annotations.value)
            userActivityRepository.deleteAnnotation(id)
            if (_selectedAnnotationId.value == id) _selectedAnnotationId.value = null
        }
    }

    fun undoAnnotation() {
        val restored = undoRedo.undo(annotations.value) ?: return
        syncAnnotationsSnapshot(restored)
    }

    fun redoAnnotation() {
        val restored = undoRedo.redo(annotations.value) ?: return
        syncAnnotationsSnapshot(restored)
    }

    private fun syncAnnotationsSnapshot(targetList: List<RenderedAnnotation>) {
        viewModelScope.launch {
            val currentIds = annotations.value.map { it.id }.toSet()
            val targetIds = targetList.map { it.id }.toSet()
            (currentIds - targetIds).forEach { userActivityRepository.deleteAnnotation(it) }
            targetList.forEach { userActivityRepository.upsertAnnotation(AnnotationEngine.toDomainItem(it)) }
        }
    }

    fun speakCurrentPage() {
        viewModelScope.launch {
            val text = engine?.extractPageText(_state.value.currentPage).orEmpty()
            if (text.isNotBlank()) {
                ReadAloudService.controls = object : ReadAloudService.Controls {
                    override fun play() { speakCurrentPage() }
                    override fun pause() { stopReadAloud() }
                    override fun skip(forward: Boolean) {
                        if (forward) nextPage() else prevPage()
                        speakCurrentPage()
                    }
                    override fun stop() { stopReadAloud() }
                }
                ttsController.speak(text)
                ReadAloudService.show(appContext, _state.value.bookTitle, playing = true)
            } else {
                _state.value = _state.value.copy(statusBanner = "No text on this page to read aloud")
            }
        }
    }

    fun stopReadAloud() {
        ttsController.stop()
        ReadAloudService.hide(appContext)
    }

    fun printCurrentDocument(context: Context) {
        val docEngine = engine ?: return
        PdfDocumentTools.printDocument(context, _state.value.bookTitle, docEngine)
    }

    fun clearStatusBanner() {
        _state.value = _state.value.copy(statusBanner = null)
    }

    private fun persistProgress(page: Int, total: Int) {
        viewModelScope.launch {
            val elapsed = System.currentTimeMillis() - sessionStartMs
            userActivityRepository.saveProgress(
                ReadingProgress(
                    bookId = bookId,
                    lastPage = page,
                    totalPages = total,
                    scrollOffsetRatio = 0f,
                    totalReadingTimeMs = elapsed,
                    lastReadEpochMs = System.currentTimeMillis()
                )
            )
        }
    }

    private fun persistPreferences() {
        viewModelScope.launch {
            val s = _state.value
            userActivityRepository.saveReaderPreference(
                ReaderPreferenceEntity(
                    scopeKey = bookId,
                    layoutMode = s.layoutMode.name,
                    zoomMode = s.zoomMode.name,
                    readerTheme = s.themeMode.name,
                    pageSpacingDp = s.pageSpacingDp,
                    rotationDegrees = s.rotationDegrees,
                    speechRate = ttsController.state.value.speechRate,
                    updatedAtEpochMs = System.currentTimeMillis()
                )
            )
        }
    }

    override fun onCleared() {
        ReadAloudService.controls = null
        ReadAloudService.hide(appContext)
        ttsController.release()
        engine?.close()
        super.onCleared()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfReaderScreen(
    onBack: () -> Unit,
    onOpenOrganizer: ((String) -> Unit)? = null,
    viewModel: PdfReaderViewModel = hiltViewModel()
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val state by viewModel.state.collectAsState()
    val bookmarks by viewModel.bookmarks.collectAsState()
    val annotations by viewModel.annotations.collectAsState()
    val digitalIds by viewModel.digitalIds.collectAsState()
    val signatureListJson by viewModel.signatureListJson.collectAsState()
    val activeTool by viewModel.activeTool.collectAsState()
    val activeColor by viewModel.activeColor.collectAsState()
    val activeStrokeWidth by viewModel.activeStrokeWidth.collectAsState()
    val activeAlpha by viewModel.activeAlpha.collectAsState()
    val selectedAnnotationId by viewModel.selectedAnnotationId.collectAsState()
    val ttsState by viewModel.ttsController.state.collectAsState()

    var showAnnotationBar by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var showOutlineSheet by remember { mutableStateOf(false) }
    var showSearchSheet by remember { mutableStateOf(false) }
    var showPageJumpDialog by remember { mutableStateOf(false) }
    var showMetadataDialog by remember { mutableStateOf(false) }
    var showFormsSheet by remember { mutableStateOf(false) }
    var focusedFormField by remember { mutableStateOf<String?>(null) }
    var showSignaturesSheet by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }

    var pageJumpInput by remember { mutableStateOf("") }
    var pendingTextAnchor by remember { mutableStateOf<Pair<Int, Pair<NormalizedPoint, Boolean>>?>(null) }
    var pendingImageAnchor by remember { mutableStateOf<Pair<Int, NormalizedPoint>?>(null) }
    var textDialogInput by remember { mutableStateOf("") }

    var gestureScale by remember { mutableFloatStateOf(1f) }
    var gestureOffsetX by remember { mutableFloatStateOf(0f) }
    var gestureOffsetY by remember { mutableFloatStateOf(0f) }

    val pageBitmaps = remember { mutableStateMapOf<Int, Bitmap>() }
    val thumbBitmaps = remember { mutableStateMapOf<Int, Bitmap>() }
    val pageDims = remember { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val listState = rememberLazyListState()
    val pagerState = rememberPagerState(initialPage = state.currentPage) { state.pageCount.coerceAtLeast(1) }
    val snackbarHost = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val imageStampPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val target = pendingImageAnchor
        pendingImageAnchor = null
        if (uri != null && target != null) {
            viewModel.insertImageAnnotation(target.first, target.second, uri)
        }
    }

    val readerBg = when (state.themeMode) {
        ReaderThemeMode.LIGHT -> Color(0xFFF1F5F9)
        ReaderThemeMode.SEPIA -> Color(0xFFF3E9D2)
        ReaderThemeMode.DARK -> Color(0xFF0F1419)
        ReaderThemeMode.HIGH_CONTRAST -> Color.Black
    }

    val pageColorFilter = when (state.themeMode) {
        ReaderThemeMode.DARK -> ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    -0.88f, 0f, 0f, 0f, 232f,
                    0f, -0.88f, 0f, 0f, 236f,
                    0f, 0f, -0.88f, 0f, 244f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        ReaderThemeMode.HIGH_CONTRAST -> ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    -1f, 0f, 0f, 0f, 255f,
                    0f, -1f, 0f, 0f, 255f,
                    0f, 0f, -1f, 0f, 255f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        ReaderThemeMode.SEPIA -> ColorFilter.colorMatrix(
            ColorMatrix(
                floatArrayOf(
                    0.96f, 0.04f, 0f, 0f, 0f,
                    0.02f, 0.90f, 0f, 0f, 0f,
                    0f, 0.02f, 0.78f, 0f, 0f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        ReaderThemeMode.LIGHT -> null
    }

    LaunchedEffect(state.statusBanner) {
        state.statusBanner?.let { msg ->
            snackbarHost.showSnackbar(msg)
            viewModel.clearStatusBanner()
        }
    }

    LaunchedEffect(state.currentPage, state.layoutMode, state.rotationDegrees, state.pageCount) {
        if (state.pageCount > 0) {
            if (state.layoutMode == ReaderLayoutMode.CONTINUOUS_VERTICAL) {
                listState.scrollToItem(state.currentPage)
            } else if (pagerState.currentPage != state.currentPage) {
                pagerState.scrollToPage(state.currentPage)
            }
            val start = (state.currentPage - 1).coerceAtLeast(0)
            val end = (state.currentPage + 1).coerceAtMost(state.pageCount - 1)
            for (idx in start..end) {
                viewModel.renderPage(idx)?.let { pageBitmaps[idx] = it }
                if (!pageDims.containsKey(idx)) {
                    pageDims[idx] = viewModel.getPagePointDimensions(idx)
                }
            }
        }
    }

    LaunchedEffect(pagerState.currentPage, state.layoutMode) {
        if (state.pageCount > 0 &&
            state.layoutMode != ReaderLayoutMode.CONTINUOUS_VERTICAL &&
            pagerState.currentPage != state.currentPage
        ) {
            viewModel.goToPage(pagerState.currentPage, recordHistory = false)
        }
    }

    DisposableEffect(Unit) {
        onDispose { ReadAloudService.hide(context) }
    }

    Scaffold(
            snackbarHost = { SnackbarHost(snackbarHost) },
            topBar = {
                if (!state.isFullscreen) {
                    TopAppBar(
                        title = {
                            Column(
                                modifier = Modifier.clickable(enabled = state.pageCount > 0) {
                                    pageJumpInput = (state.currentPage + 1).toString()
                                    showPageJumpDialog = true
                                }
                            ) {
                                Text(
                                    text = state.bookTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1
                                )
                                if (state.pageCount > 0) {
                                    Text(
                                        text = "Page ${state.currentPage + 1} / ${state.pageCount} · ${(gestureScale * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                        },
                        actions = {
                            if (state.canGoBack) {
                                IconButton(onClick = { viewModel.navigateBack() }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "History back")
                                }
                            }
                            if (state.canGoForward) {
                                IconButton(onClick = { viewModel.navigateForward() }) {
                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "History forward")
                                }
                            }
                            IconButton(onClick = { showAnnotationBar = !showAnnotationBar }) {
                                Icon(Icons.Default.Draw, contentDescription = "Toggle annotation tools")
                            }
                            if (state.capabilities.supportsSearch) {
                                IconButton(onClick = { showSearchSheet = true }) {
                                    Icon(Icons.Default.Search, contentDescription = "Search inside document")
                                }
                            }
                            IconButton(onClick = { showOverflowMenu = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "More tools")
                            }
                            DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text(if (state.isReadingMode) "Exit Reading Mode" else "Reflow Reading Mode") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null) },
                                    onClick = { viewModel.toggleReadingMode(); showOverflowMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Theme: ${state.themeMode.name}") },
                                    leadingIcon = { Icon(Icons.Default.DarkMode, contentDescription = null) },
                                    onClick = { viewModel.cycleThemeMode(); showOverflowMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Bookmarks (${bookmarks.size})") },
                                    leadingIcon = { Icon(Icons.Default.Bookmarks, contentDescription = null) },
                                    onClick = { showBookmarksSheet = true; showOverflowMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Table of Contents (${state.outline.size})") },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.FormatListBulleted, contentDescription = null) },
                                    onClick = { showOutlineSheet = true; showOverflowMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Fill Form Fields (${state.formWidgets.size})") },
                                    leadingIcon = { Icon(Icons.Default.ListAlt, contentDescription = null) },
                                    onClick = { focusedFormField = null; showFormsSheet = true; showOverflowMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Signatures & PKCS#12") },
                                    leadingIcon = { Icon(Icons.Default.EditNote, contentDescription = null) },
                                    onClick = { showSignaturesSheet = true; showOverflowMenu = false }
                                )
                                if (state.capabilities.supportsOcr) {
                                    DropdownMenuItem(
                                        text = { Text("Run OCR Text Recognition") },
                                        leadingIcon = { Icon(Icons.Default.DocumentScanner, contentDescription = null) },
                                        onClick = { viewModel.runOcrOnDocument(); showOverflowMenu = false }
                                    )
                                }
                                state.workingFilePath?.let { wp ->
                                    if (onOpenOrganizer != null) {
                                        DropdownMenuItem(
                                            text = { Text("Organize / Reorder Pages") },
                                            leadingIcon = { Icon(Icons.Default.ViewModule, contentDescription = null) },
                                            onClick = { showOverflowMenu = false; onOpenOrganizer(wp) }
                                        )
                                    }
                                }
                                DropdownMenuItem(
                                    text = { Text("Save Annotated PDF") },
                                    leadingIcon = { Icon(Icons.Default.Save, contentDescription = null) },
                                    onClick = { viewModel.saveAndExportAnnotatedPdf(false); showOverflowMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export & Share PDF") },
                                    leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) },
                                    onClick = { viewModel.saveAndExportAnnotatedPdf(true); showOverflowMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Rotate 90°") },
                                    leadingIcon = { Icon(Icons.Default.RotateRight, contentDescription = null) },
                                    onClick = { viewModel.rotate90(); showOverflowMenu = false }
                                )
                                if (state.capabilities.supportsPrint) {
                                    DropdownMenuItem(
                                        text = { Text("Print Document") },
                                        leadingIcon = { Icon(Icons.Default.Print, contentDescription = null) },
                                        onClick = { viewModel.printCurrentDocument(context); showOverflowMenu = false }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Document Info") },
                                    leadingIcon = { Icon(Icons.Default.Info, contentDescription = null) },
                                    onClick = { showMetadataDialog = true; showOverflowMenu = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Fullscreen") },
                                    leadingIcon = { Icon(Icons.Default.Fullscreen, contentDescription = null) },
                                    onClick = { viewModel.toggleFullscreen(); showOverflowMenu = false }
                                )
                            }
                        }
                    )
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(readerBg)
                    .padding(padding)
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            event.key == Key.DirectionRight || event.key == Key.J -> {
                                viewModel.nextPage(); true
                            }
                            event.key == Key.DirectionLeft || event.key == Key.K -> {
                                viewModel.prevPage(); true
                            }
                            event.key == Key.F && event.isCtrlPressed -> {
                                showSearchSheet = true; true
                            }
                            event.key == Key.Z && event.isCtrlPressed -> {
                                viewModel.undoAnnotation(); true
                            }
                            event.key == Key.Y && event.isCtrlPressed -> {
                                viewModel.redoAnnotation(); true
                            }
                            event.key == Key.R -> {
                                viewModel.rotate90(); true
                            }
                            else -> false
                        }
                    }
            ) {
                if (state.ocrRunning) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (!state.isFullscreen) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                            .cloudGlass(shape = RoundedCornerShape(18.dp))
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = state.layoutMode == ReaderLayoutMode.CONTINUOUS_VERTICAL && !state.isReadingMode,
                            onClick = {
                                if (state.isReadingMode) viewModel.toggleReadingMode()
                                viewModel.setLayoutMode(ReaderLayoutMode.CONTINUOUS_VERTICAL)
                            },
                            label = { Text("Scroll") }
                        )
                        FilterChip(
                            selected = state.layoutMode == ReaderLayoutMode.SINGLE_PAGE && !state.isReadingMode,
                            onClick = {
                                if (state.isReadingMode) viewModel.toggleReadingMode()
                                viewModel.setLayoutMode(ReaderLayoutMode.SINGLE_PAGE)
                            },
                            label = { Text("Horizontal") }
                        )
                        FilterChip(
                            selected = state.layoutMode == ReaderLayoutMode.FACING_PAGES && !state.isReadingMode,
                            onClick = {
                                if (state.isReadingMode) viewModel.toggleReadingMode()
                                viewModel.setLayoutMode(ReaderLayoutMode.FACING_PAGES)
                            },
                            label = { Text("Facing") }
                        )
                        FilterChip(
                            selected = state.isReadingMode,
                            onClick = { viewModel.toggleReadingMode() },
                            label = { Text("Reading Mode") }
                        )
                        IconButton(onClick = {
                            val nextZoom = ((gestureScale * 100).toInt() - 25).coerceAtLeast(50)
                            gestureScale = nextZoom / 100f
                            viewModel.setZoomMode(ReaderZoomMode.CUSTOM, nextZoom)
                        }) {
                            Icon(Icons.Default.ZoomOut, contentDescription = "Zoom out")
                        }
                        IconButton(onClick = {
                            val nextZoom = ((gestureScale * 100).toInt() + 25).coerceAtMost(350)
                            gestureScale = nextZoom / 100f
                            viewModel.setZoomMode(ReaderZoomMode.CUSTOM, nextZoom)
                        }) {
                            Icon(Icons.Default.ZoomIn, contentDescription = "Zoom in")
                        }
                        IconButton(onClick = { viewModel.addBookmark() }) {
                            Icon(Icons.Default.BookmarkAdd, contentDescription = "Add bookmark")
                        }
                        IconButton(onClick = {
                            if (ttsState.isSpeaking) viewModel.stopReadAloud() else viewModel.speakCurrentPage()
                        }) {
                            Icon(
                                if (ttsState.isSpeaking) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                contentDescription = "Read aloud"
                            )
                        }
                    }
                }

                if (showAnnotationBar && !state.isFullscreen) {
                    AnnotationToolbarStrip(
                        activeTool = activeTool,
                        activeColor = activeColor,
                        activeStrokeWidth = activeStrokeWidth,
                        activeAlpha = activeAlpha,
                        selectedAnnotationId = selectedAnnotationId,
                        onToolChange = viewModel::setTool,
                        onColorChange = viewModel::setColor,
                        onWidthChange = viewModel::setStrokeWidth,
                        onAlphaChange = viewModel::setAlpha,
                        onUndo = viewModel::undoAnnotation,
                        onRedo = viewModel::redoAnnotation,
                        onDeleteSelected = {
                            selectedAnnotationId?.let { viewModel.deleteAnnotation(it) }
                        }
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        state.isLoading -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            if (state.loadProgress > 0f) {
                                Text(
                                    text = "${(state.loadProgress * 100).toInt()}%",
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                            }
                        }

                        state.error != null -> Text(
                            text = state.error ?: "Error",
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(16.dp)
                        )

                        state.isReadingMode -> {
                            val readingBg = when (state.themeMode) {
                                ReaderThemeMode.LIGHT -> Color(0xFFFAFBFD)
                                ReaderThemeMode.SEPIA -> Color(0xFFF5ECD8)
                                ReaderThemeMode.DARK -> Color(0xFF141B24)
                                ReaderThemeMode.HIGH_CONTRAST -> Color.Black
                            }
                            val readingInk = when (state.themeMode) {
                                ReaderThemeMode.LIGHT, ReaderThemeMode.SEPIA -> Color(0xFF1E293B)
                                ReaderThemeMode.DARK, ReaderThemeMode.HIGH_CONTRAST -> Color(0xFFF1F5F9)
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(readingBg)
                                    .verticalScroll(rememberScrollState())
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Reading Mode · Page ${state.currentPage + 1}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = readingInk.copy(alpha = 0.7f)
                                    )
                                    Row {
                                        TextButton(onClick = { viewModel.adjustReadingFontSize(-2f) }) { Text("A-") }
                                        TextButton(onClick = { viewModel.adjustReadingFontSize(2f) }) { Text("A+") }
                                    }
                                }
                                Text(
                                    text = state.readingModeText,
                                    color = readingInk,
                                    fontSize = state.readingModeFontSizeSp.sp,
                                    lineHeight = (state.readingModeFontSizeSp * 1.55f).sp
                                )
                            }
                        }

                        state.layoutMode == ReaderLayoutMode.CONTINUOUS_VERTICAL -> {
                            LazyColumn(
                                state = listState,
                                contentPadding = PaddingValues(12.dp),
                                verticalArrangement = Arrangement.spacedBy(state.pageSpacingDp.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items((0 until state.pageCount).toList(), key = { it }) { pageIdx ->
                                    LaunchedEffect(pageIdx, state.rotationDegrees) {
                                        if (!pageBitmaps.containsKey(pageIdx)) {
                                            viewModel.renderPage(pageIdx)?.let { pageBitmaps[pageIdx] = it }
                                        }
                                        if (!pageDims.containsKey(pageIdx)) {
                                            pageDims[pageIdx] = viewModel.getPagePointDimensions(pageIdx)
                                        }
                                    }
                                    val dims = pageDims[pageIdx] ?: (612f to 792f)
                                    ReaderPageSurface(
                                        pageIndex = pageIdx,
                                        bitmap = pageBitmaps[pageIdx],
                                        colorFilter = pageColorFilter,
                                        annotations = annotations.filter { it.pageNumber == pageIdx },
                                        selectedTextRects = if (pageIdx == state.currentPage) state.selectedTextRects else emptyList(),
                                        widgets = state.formWidgets,
                                        pageWidthPts = dims.first,
                                        pageHeightPts = dims.second,
                                        activeTool = activeTool,
                                        activeColor = activeColor,
                                        activeStrokeWidth = activeStrokeWidth,
                                        activeAlpha = activeAlpha,
                                        selectedAnnotationId = selectedAnnotationId,
                                        onSelectAnnotation = viewModel::selectAnnotation,
                                        onCreateAnnotation = { payload -> viewModel.createAnnotation(pageIdx, payload) },
                                        onMoveAnnotation = viewModel::moveAnnotation,
                                        onEraseAt = { pt -> viewModel.eraseAt(pageIdx, pt) },
                                        onRequestTextInput = { pt, isNote -> pendingTextAnchor = pageIdx to (pt to isNote) },
                                        onRequestImageInput = { pt ->
                                            pendingImageAnchor = pageIdx to pt
                                            imageStampPicker.launch("image/*")
                                        },
                                        onLongPressWord = { pt -> viewModel.selectWordAt(pageIdx, pt) },
                                        onWidgetClick = { w ->
                                            if (w.kind.lowercase() == "checkbox" && !w.readOnly) {
                                                viewModel.submitFormValues(mapOf(w.field to !w.on))
                                            } else {
                                                focusedFormField = w.field
                                                showFormsSheet = true
                                            }
                                        },
                                        onDoubleTapZoom = {
                                            gestureScale = if (gestureScale > 1.2f) 1f else 2.1f
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .graphicsLayer(scaleX = gestureScale, scaleY = gestureScale)
                                    )
                                }
                            }
                        }

                        else -> {
                            HorizontalPager(
                                state = pagerState,
                                userScrollEnabled = gestureScale <= 1.05f && activeTool == AnnotationTool.NONE,
                                modifier = Modifier.fillMaxSize()
                            ) { pageIdx ->
                                LaunchedEffect(pageIdx, state.rotationDegrees) {
                                    if (!pageBitmaps.containsKey(pageIdx)) {
                                        viewModel.renderPage(pageIdx)?.let { pageBitmaps[pageIdx] = it }
                                    }
                                    if (!pageDims.containsKey(pageIdx)) {
                                        pageDims[pageIdx] = viewModel.getPagePointDimensions(pageIdx)
                                    }
                                    if (state.layoutMode == ReaderLayoutMode.FACING_PAGES && pageIdx + 1 < state.pageCount) {
                                        viewModel.renderPage(pageIdx + 1)?.let { pageBitmaps[pageIdx + 1] = it }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(activeTool) {
                                            if (activeTool == AnnotationTool.NONE) {
                                                detectTransformGestures { _, pan, zoom, _ ->
                                                    val nextScale = (gestureScale * zoom).coerceIn(0.6f, 4f)
                                                    gestureScale = nextScale
                                                    if (nextScale > 1.05f) {
                                                        gestureOffsetX += pan.x
                                                        gestureOffsetY += pan.y
                                                    } else {
                                                        gestureOffsetX = 0f
                                                        gestureOffsetY = 0f
                                                    }
                                                }
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    val dims = pageDims[pageIdx] ?: (612f to 792f)
                                    if (state.layoutMode == ReaderLayoutMode.FACING_PAGES && pageIdx + 1 < state.pageCount) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(8.dp)
                                                .graphicsLayer(
                                                    scaleX = gestureScale,
                                                    scaleY = gestureScale,
                                                    translationX = gestureOffsetX,
                                                    translationY = gestureOffsetY
                                                ),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            ReaderPageSurface(
                                                pageIndex = pageIdx,
                                                bitmap = pageBitmaps[pageIdx],
                                                colorFilter = pageColorFilter,
                                                annotations = annotations.filter { it.pageNumber == pageIdx },
                                                selectedTextRects = if (pageIdx == state.currentPage) state.selectedTextRects else emptyList(),
                                                widgets = state.formWidgets,
                                                pageWidthPts = dims.first,
                                                pageHeightPts = dims.second,
                                                activeTool = activeTool,
                                                activeColor = activeColor,
                                                activeStrokeWidth = activeStrokeWidth,
                                                activeAlpha = activeAlpha,
                                                selectedAnnotationId = selectedAnnotationId,
                                                onSelectAnnotation = viewModel::selectAnnotation,
                                                onCreateAnnotation = { payload -> viewModel.createAnnotation(pageIdx, payload) },
                                                onMoveAnnotation = viewModel::moveAnnotation,
                                                onEraseAt = { pt -> viewModel.eraseAt(pageIdx, pt) },
                                                onRequestTextInput = { pt, isNote -> pendingTextAnchor = pageIdx to (pt to isNote) },
                                                onRequestImageInput = { pt ->
                                                    pendingImageAnchor = pageIdx to pt
                                                    imageStampPicker.launch("image/*")
                                                },
                                                onLongPressWord = { pt -> viewModel.selectWordAt(pageIdx, pt) },
                                                onWidgetClick = { w ->
                                                    if (w.kind.lowercase() == "checkbox" && !w.readOnly) {
                                                        viewModel.submitFormValues(mapOf(w.field to !w.on))
                                                    } else {
                                                        focusedFormField = w.field
                                                        showFormsSheet = true
                                                    }
                                                },
                                                onDoubleTapZoom = {
                                                    gestureScale = if (gestureScale > 1.2f) 1f else 2.0f
                                                    if (gestureScale == 1f) { gestureOffsetX = 0f; gestureOffsetY = 0f }
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                            val rightDims = pageDims[pageIdx + 1] ?: (612f to 792f)
                                            ReaderPageSurface(
                                                pageIndex = pageIdx + 1,
                                                bitmap = pageBitmaps[pageIdx + 1],
                                                colorFilter = pageColorFilter,
                                                annotations = annotations.filter { it.pageNumber == pageIdx + 1 },
                                                selectedTextRects = emptyList(),
                                                widgets = state.formWidgets,
                                                pageWidthPts = rightDims.first,
                                                pageHeightPts = rightDims.second,
                                                activeTool = activeTool,
                                                activeColor = activeColor,
                                                activeStrokeWidth = activeStrokeWidth,
                                                activeAlpha = activeAlpha,
                                                selectedAnnotationId = selectedAnnotationId,
                                                onSelectAnnotation = viewModel::selectAnnotation,
                                                onCreateAnnotation = { payload -> viewModel.createAnnotation(pageIdx + 1, payload) },
                                                onMoveAnnotation = viewModel::moveAnnotation,
                                                onEraseAt = { pt -> viewModel.eraseAt(pageIdx + 1, pt) },
                                                onRequestTextInput = { pt, isNote -> pendingTextAnchor = (pageIdx + 1) to (pt to isNote) },
                                                onRequestImageInput = { pt ->
                                                    pendingImageAnchor = (pageIdx + 1) to pt
                                                    imageStampPicker.launch("image/*")
                                                },
                                                onLongPressWord = { pt -> viewModel.selectWordAt(pageIdx + 1, pt) },
                                                onWidgetClick = { w ->
                                                    if (w.kind.lowercase() == "checkbox" && !w.readOnly) {
                                                        viewModel.submitFormValues(mapOf(w.field to !w.on))
                                                    } else {
                                                        focusedFormField = w.field
                                                        showFormsSheet = true
                                                    }
                                                },
                                                onDoubleTapZoom = {
                                                    gestureScale = if (gestureScale > 1.2f) 1f else 2.0f
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    } else {
                                        ReaderPageSurface(
                                            pageIndex = pageIdx,
                                            bitmap = pageBitmaps[pageIdx],
                                            colorFilter = pageColorFilter,
                                            annotations = annotations.filter { it.pageNumber == pageIdx },
                                            selectedTextRects = if (pageIdx == state.currentPage) state.selectedTextRects else emptyList(),
                                            widgets = state.formWidgets,
                                            pageWidthPts = dims.first,
                                            pageHeightPts = dims.second,
                                            activeTool = activeTool,
                                            activeColor = activeColor,
                                            activeStrokeWidth = activeStrokeWidth,
                                            activeAlpha = activeAlpha,
                                            selectedAnnotationId = selectedAnnotationId,
                                            onSelectAnnotation = viewModel::selectAnnotation,
                                            onCreateAnnotation = { payload -> viewModel.createAnnotation(pageIdx, payload) },
                                            onMoveAnnotation = viewModel::moveAnnotation,
                                            onEraseAt = { pt -> viewModel.eraseAt(pageIdx, pt) },
                                            onRequestTextInput = { pt, isNote -> pendingTextAnchor = pageIdx to (pt to isNote) },
                                            onRequestImageInput = { pt ->
                                                pendingImageAnchor = pageIdx to pt
                                                imageStampPicker.launch("image/*")
                                            },
                                            onLongPressWord = { pt -> viewModel.selectWordAt(pageIdx, pt) },
                                            onWidgetClick = { w ->
                                                if (w.kind.lowercase() == "checkbox" && !w.readOnly) {
                                                    viewModel.submitFormValues(mapOf(w.field to !w.on))
                                                } else {
                                                    focusedFormField = w.field
                                                    showFormsSheet = true
                                                }
                                            },
                                            onDoubleTapZoom = {
                                                gestureScale = if (gestureScale > 1.2f) 1f else 2.2f
                                                if (gestureScale == 1f) { gestureOffsetX = 0f; gestureOffsetY = 0f }
                                            },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp)
                                                .graphicsLayer(
                                                    scaleX = gestureScale,
                                                    scaleY = gestureScale,
                                                    translationX = gestureOffsetX,
                                                    translationY = gestureOffsetY
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Floating selection action + magnifier capsule when text is selected
                    state.selectedText?.takeIf { it.isNotBlank() }?.let { word ->
                        GlassSurfaceCard(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = word.take(28),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(end = 4.dp)
                                )
                                IconButton(onClick = {
                                    clipboard.setText(AnnotatedString(word))
                                    viewModel.clearSelection()
                                }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = "Copy text")
                                }
                                TextButton(onClick = { viewModel.applySelectionMarkup(AnnotationTool.HIGHLIGHT_AREA, state.currentPage) }) {
                                    Text("Highlight")
                                }
                                TextButton(onClick = { viewModel.applySelectionMarkup(AnnotationTool.UNDERLINE, state.currentPage) }) {
                                    Text("Underline")
                                }
                                TextButton(onClick = { viewModel.applySelectionMarkup(AnnotationTool.STRIKEOUT, state.currentPage) }) {
                                    Text("Strike")
                                }
                                TextButton(onClick = {
                                    viewModel.ttsController.speak(word)
                                    viewModel.clearSelection()
                                }) {
                                    Text("Speak")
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
                            Icon(
                                Icons.Default.FullscreenExit,
                                contentDescription = "Exit fullscreen",
                                tint = Color.White
                            )
                        }
                    }
                }

                // Thumbnail navigation strip
                if (state.pageCount > 1 && !state.isFullscreen) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        items((0 until state.pageCount).toList(), key = { "thumb_$it" }) { idx ->
                            LaunchedEffect(idx, state.rotationDegrees) {
                                if (!thumbBitmaps.containsKey(idx)) {
                                    viewModel.renderPage(idx, widthPx = 140, isThumbnail = true)?.let {
                                        thumbBitmaps[idx] = it
                                    }
                                }
                            }
                            val isCurrent = idx == state.currentPage
                            val thumb = thumbBitmaps[idx]
                            Surface(
                                tonalElevation = if (isCurrent) 4.dp else 1.dp,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier
                                    .border(
                                        width = if (isCurrent) 2.dp else 1.dp,
                                        color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.3f),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        viewModel.goToPage(idx)
                                        scope.launch {
                                            if (state.layoutMode == ReaderLayoutMode.CONTINUOUS_VERTICAL) {
                                                listState.animateScrollToItem(idx)
                                            }
                                        }
                                    }
                                    .padding(4.dp)
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    if (thumb != null) {
                                        Image(
                                            bitmap = thumb.asImageBitmap(),
                                            contentDescription = "Thumb ${idx + 1}",
                                            modifier = Modifier.size(width = 34.dp, height = 46.dp),
                                            contentScale = ContentScale.Crop
                                        )
                                    }
                                    Text(
                                        text = "${idx + 1}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

    pendingTextAnchor?.let { (pageIdx, pair) ->
        val (anchor, isPopupNote) = pair
        AlertDialog(
            onDismissRequest = { pendingTextAnchor = null; textDialogInput = "" },
            title = { Text(if (isPopupNote) "Add Sticky Note" else "Add Text Box") },
            text = {
                OutlinedTextField(
                    value = textDialogInput,
                    onValueChange = { textDialogInput = it },
                    label = { Text("Content") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = textDialogInput.trim()
                    if (trimmed.isNotEmpty()) {
                        val payload = if (isPopupNote) {
                            AnnotationPayload.PopupNoteItem(anchor = anchor, text = trimmed, color = activeColor)
                        } else {
                            AnnotationPayload.TextItem(topLeft = anchor, text = trimmed, color = activeColor)
                        }
                        viewModel.createAnnotation(pageIdx, payload)
                    }
                    pendingTextAnchor = null
                    textDialogInput = ""
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { pendingTextAnchor = null; textDialogInput = "" }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showPageJumpDialog) {
        AlertDialog(
            onDismissRequest = { showPageJumpDialog = false },
            title = { Text("Go to Page (1 – ${state.pageCount})") },
            text = {
                OutlinedTextField(
                    value = pageJumpInput,
                    onValueChange = { pageJumpInput = it.filter(Char::isDigit) },
                    label = { Text("Page number") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = pageJumpInput.toIntOrNull()
                    if (target != null && target in 1..state.pageCount) {
                        viewModel.goToPage(target - 1)
                    }
                    showPageJumpDialog = false
                }) { Text("Jump") }
            },
            dismissButton = {
                TextButton(onClick = { showPageJumpDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showOutlineSheet) {
        ModalBottomSheet(onDismissRequest = { showOutlineSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Table of Contents (${state.outline.size})", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                if (state.outline.isEmpty()) {
                    Text("No outline entries in this document.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    LazyColumn(modifier = Modifier.height(340.dp)) {
                        items(state.outline, key = { it.id }) { node ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.goToPage(node.pageIndex)
                                        showOutlineSheet = false
                                    }
                                    .padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(node.title, modifier = Modifier.weight(1f))
                                Text("P${node.pageIndex + 1}", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    if (showBookmarksSheet) {
        ModalBottomSheet(onDismissRequest = { showBookmarksSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Bookmarks (${bookmarks.size})", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(12.dp))
                if (bookmarks.isEmpty()) {
                    Text("No bookmarks added yet.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    bookmarks.forEach { bm ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.goToPage(bm.pageNumber)
                                    showBookmarksSheet = false
                                }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(bm.label, fontWeight = FontWeight.Medium)
                                Text("Page ${bm.pageNumber + 1}", style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick = { viewModel.deleteBookmark(bm.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete bookmark")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showSearchSheet) {
        ModalBottomSheet(onDismissRequest = { showSearchSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Text("Find in Document", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::search,
                    label = { Text("Search text") },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Text("${state.searchMatches.size} matches")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = viewModel::prevSearchMatch) { Text("Previous Match") }
                    TextButton(onClick = viewModel::nextSearchMatch) { Text("Next Match") }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showFormsSheet) {
        PdfFormSheet(
            widgets = state.formWidgets,
            initialFocusField = focusedFormField,
            onDismiss = { showFormsSheet = false },
            onSubmitValues = viewModel::submitFormValues,
            onResetForm = viewModel::resetFormFields
        )
    }

    if (showSignaturesSheet) {
        SignatureStudioSheet(
            currentPageZeroBased = state.currentPage,
            nativeEngineAvailable = viewModel.isNativeEngineAvailable,
            digitalIds = digitalIds,
            signatureListJson = signatureListJson,
            onRefreshSignatures = viewModel::refreshSignatures,
            onInsertSignatureImage = { imgPath ->
                viewModel.createAnnotation(
                    pageNumber = state.currentPage,
                    payload = AnnotationPayload.ImageStampItem(
                        topLeft = NormalizedPoint(0.28f, 0.72f),
                        widthNorm = 0.34f,
                        heightNorm = 0.12f,
                        imagePath = imgPath
                    )
                )
            },
            onSignWithDigitalId = { record, pw, reason, location, strokesNorm, typedName ->
                viewModel.signWithDigitalId(record, pw, reason, location, strokesNorm, typedName)
            },
            onImportPkcs12 = viewModel::importPkcs12,
            onCreateSelfSignedId = viewModel::createSelfSignedId,
            onTrustSigner = viewModel::trustSigner,
            onDismiss = { showSignaturesSheet = false }
        )
    }

    if (state.needsPassword) {
        var docPasswordInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onBack,
            title = { Text("Password Required") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = state.passwordError ?: "This document is encrypted. Enter its password to unlock.",
                        color = if (state.passwordError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = docPasswordInput,
                        onValueChange = { docPasswordInput = it },
                        label = { Text("Document password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.submitDocumentPassword(docPasswordInput) },
                    enabled = docPasswordInput.isNotEmpty()
                ) { Text("Unlock") }
            },
            dismissButton = {
                TextButton(onClick = onBack) { Text("Cancel") }
            }
        )
    }

    if (showMetadataDialog) {
        val meta = state.metadata
        AlertDialog(
            onDismissRequest = { showMetadataDialog = false },
            title = { Text("Document Metadata") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Title: ${meta?.title ?: state.bookTitle}")
                    if (!meta?.author.isNullOrBlank()) Text("Author: ${meta?.author}")
                    Text("Format: ${state.format.name}")
                    Text("Pages: ${state.pageCount}")
                    Text("Annotations: ${annotations.size}")
                    Text("Form Fields: ${state.formWidgets.size}")
                    Text("Signed: ${if (meta?.hasDigitalSignature == true) "Yes" else "No"}")
                    Text("Encrypted: ${if (meta?.isPasswordProtected == true) "Yes" else "No"}")
                }
            },
            confirmButton = {
                TextButton(onClick = { showMetadataDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun ReaderPageSurface(
    pageIndex: Int,
    bitmap: Bitmap?,
    colorFilter: ColorFilter?,
    annotations: List<RenderedAnnotation>,
    selectedTextRects: List<FloatArray>,
    widgets: List<WidgetInfo>,
    pageWidthPts: Float,
    pageHeightPts: Float,
    activeTool: AnnotationTool,
    activeColor: Long,
    activeStrokeWidth: Float,
    activeAlpha: Float,
    selectedAnnotationId: String?,
    onSelectAnnotation: (String?) -> Unit,
    onCreateAnnotation: (AnnotationPayload) -> Unit,
    onMoveAnnotation: (String, Float, Float) -> Unit,
    onEraseAt: (NormalizedPoint) -> Unit,
    onRequestTextInput: (NormalizedPoint, Boolean) -> Unit,
    onRequestImageInput: (NormalizedPoint) -> Unit,
    onLongPressWord: (NormalizedPoint) -> Unit,
    onWidgetClick: (WidgetInfo) -> Unit,
    onDoubleTapZoom: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ratio = if (bitmap != null && bitmap.height > 0) {
        bitmap.width.toFloat() / bitmap.height.toFloat()
    } else {
        0.707f
    }

    Surface(
        shadowElevation = 2.dp,
        shape = RoundedCornerShape(4.dp),
        color = Color.White,
        modifier = modifier
            .aspectRatio(ratio)
            .semantics { contentDescription = "Document page ${pageIndex + 1}" }
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(activeTool, pageIndex) {
                    if (activeTool == AnnotationTool.NONE) {
                        detectTapGestures(
                            onDoubleTap = { onDoubleTapZoom() },
                            onLongPress = { offset ->
                                val norm = NormalizedPoint(
                                    x = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                                    y = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                )
                                onLongPressWord(norm)
                            }
                        )
                    }
                }
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Page ${pageIndex + 1}",
                    contentScale = ContentScale.FillBounds,
                    colorFilter = colorFilter,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp))
                }
            }

            if (selectedTextRects.isNotEmpty()) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    selectedTextRects.forEach { r ->
                        val left = r[0] * size.width
                        val top = r[1] * size.height
                        val right = r[2] * size.width
                        val bottom = r[3] * size.height
                        drawRect(
                            color = Color(0xFF1B6EF3).copy(alpha = 0.28f),
                            topLeft = Offset(left, top),
                            size = androidx.compose.ui.geometry.Size(
                                (right - left).coerceAtLeast(4f),
                                (bottom - top).coerceAtLeast(4f)
                            )
                        )
                    }
                }
            }

            PdfFormPageOverlay(
                pageIndex = pageIndex,
                pageWidthPts = pageWidthPts,
                pageHeightPts = pageHeightPts,
                widgets = widgets,
                onWidgetClick = onWidgetClick
            )

            AnnotationCanvasOverlay(
                annotations = annotations,
                activeTool = activeTool,
                activeColorArgb = activeColor,
                activeStrokeWidth = activeStrokeWidth,
                activeAlpha = activeAlpha,
                selectedAnnotationId = selectedAnnotationId,
                onSelectAnnotation = onSelectAnnotation,
                onCreateAnnotation = onCreateAnnotation,
                onMoveAnnotation = onMoveAnnotation,
                onEraseAt = onEraseAt,
                onRequestTextInput = onRequestTextInput,
                onRequestImageInput = onRequestImageInput
            )
        }
    }
}

@Composable
private fun AnnotationToolbarStrip(
    activeTool: AnnotationTool,
    activeColor: Long,
    activeStrokeWidth: Float,
    activeAlpha: Float,
    selectedAnnotationId: String?,
    onToolChange: (AnnotationTool) -> Unit,
    onColorChange: (Long) -> Unit,
    onWidthChange: (Float) -> Unit,
    onAlphaChange: (Float) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onDeleteSelected: () -> Unit
) {
    val tools = listOf(
        AnnotationTool.NONE to "Read",
        AnnotationTool.SELECT to "Select",
        AnnotationTool.PEN to "Pen",
        AnnotationTool.HIGHLIGHTER_STROKE to "Highlighter",
        AnnotationTool.HIGHLIGHT_AREA to "Area",
        AnnotationTool.UNDERLINE to "Underline",
        AnnotationTool.STRIKEOUT to "Strike",
        AnnotationTool.RECTANGLE to "Rect",
        AnnotationTool.ELLIPSE to "Ellipse",
        AnnotationTool.LINE to "Line",
        AnnotationTool.ARROW to "Arrow",
        AnnotationTool.TEXT_BOX to "Text",
        AnnotationTool.POPUP_NOTE to "Note",
        AnnotationTool.STAMP to "Stamp",
        AnnotationTool.IMAGE_STAMP to "Image",
        AnnotationTool.ERASER to "Eraser"
    )
    val palette = listOf(0xFF1B6EF3L, 0xFFDC2626L, 0xFF16A34AL, 0xFFF59E0BL, 0xFF1A1C1EL)

    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                tools.forEach { (tool, label) ->
                    FilterChip(
                        selected = activeTool == tool,
                        onClick = { onToolChange(tool) },
                        label = { Text(label) }
                    )
                }
                IconButton(onClick = onUndo) {
                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo annotation")
                }
                IconButton(onClick = onRedo) {
                    Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo annotation")
                }
                if (selectedAnnotationId != null) {
                    IconButton(onClick = onDeleteSelected) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete selected annotation")
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 6.dp)
            ) {
                palette.forEach { argb ->
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                width = if (activeColor == argb) 2.dp else 0.dp,
                                color = MaterialTheme.colorScheme.onSurface,
                                shape = CircleShape
                            )
                            .clickable { onColorChange(argb) }
                    )
                }
                Text("W:${activeStrokeWidth.toInt()}", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = activeStrokeWidth,
                    onValueChange = onWidthChange,
                    valueRange = 2f..18f,
                    modifier = Modifier.width(96.dp)
                )
                Text("A:${(activeAlpha * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = activeAlpha,
                    onValueChange = onAlphaChange,
                    valueRange = 0.2f..1f,
                    modifier = Modifier.width(96.dp)
                )
            }
        }
    }
}
