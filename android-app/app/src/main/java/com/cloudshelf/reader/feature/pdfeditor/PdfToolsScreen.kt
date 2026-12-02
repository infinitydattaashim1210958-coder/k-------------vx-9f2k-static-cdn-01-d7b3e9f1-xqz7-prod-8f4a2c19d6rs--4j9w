package com.cloudshelf.reader.feature.pdfeditor

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.HideSource
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Output
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Policy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.runtime.mutableFloatStateOf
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
    val reportTitle: String? = null,
    val reportBody: String? = null,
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

    fun convertOfficeToPdf(uri: Uri) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = DocumentUriHelper.stageUri(context, uri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            val out = DocumentUriHelper.exportFile(context, "${staged.file.nameWithoutExtension}.pdf")
            PdfDocumentTools.createPdfFromOffice(bridge, staged.file, out)
                .onSuccess { file ->
                    _state.value = _state.value.copy(
                        isBusy = false,
                        lastOutputFiles = listOf(file),
                        statusMessage = "Converted ${staged.displayName} -> ${file.name}"
                    )
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Office conversion failed")
                }
        }
    }

    fun exportPdfToOffice(uri: Uri, extension: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = DocumentUriHelper.stageUri(context, uri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            val ext = extension.lowercase().trimStart('.')
            val out = DocumentUriHelper.exportFile(context, "${staged.file.nameWithoutExtension}.$ext")
            PdfDocumentTools.exportToOffice(bridge, staged.file, out)
                .onSuccess { file ->
                    _state.value = _state.value.copy(
                        isBusy = false,
                        lastOutputFiles = listOf(file),
                        statusMessage = "Exported ${file.name}"
                    )
                }
                .onFailure { err ->
                    _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Export failed")
                }
        }
    }

    fun addWatermark(uri: Uri, text: String, opacity: Float, rotation: Float, behind: Boolean) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = DocumentUriHelper.stageUri(context, uri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            val out = DocumentUriHelper.exportFile(context, "${staged.file.nameWithoutExtension}_watermarked.pdf")
            PdfDocumentTools.watermarkPdf(
                bridge = bridge,
                inputFile = staged.file,
                text = text,
                opacity = opacity.toDouble(),
                rotationDeg = rotation.toDouble(),
                behind = behind,
                outputFile = out
            ).onSuccess { file ->
                _state.value = _state.value.copy(
                    isBusy = false,
                    lastOutputFiles = listOf(file),
                    statusMessage = "Watermark added: ${file.name}"
                )
            }.onFailure { err ->
                _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Watermark failed")
            }
        }
    }

    fun addHeaderFooter(
        uri: Uri,
        headerLeft: String,
        headerCenter: String,
        headerRight: String,
        footerLeft: String,
        footerCenter: String,
        footerRight: String,
        shrink: Boolean
    ) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = DocumentUriHelper.stageUri(context, uri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            val out = DocumentUriHelper.exportFile(context, "${staged.file.nameWithoutExtension}_header_footer.pdf")
            PdfDocumentTools.headerFooterPdf(
                bridge = bridge,
                inputFile = staged.file,
                headerLeft = headerLeft,
                headerCenter = headerCenter,
                headerRight = headerRight,
                footerLeft = footerLeft,
                footerCenter = footerCenter,
                footerRight = footerRight,
                shrinkContent = shrink,
                outputFile = out
            ).onSuccess { file ->
                _state.value = _state.value.copy(
                    isBusy = false,
                    lastOutputFiles = listOf(file),
                    statusMessage = "Headers/footers added: ${file.name}"
                )
            }.onFailure { err ->
                _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Header/footer failed")
            }
        }
    }

    fun addPageNumbers(uri: Uri, fromPage: Int, toPage: Int, style: String, prefix: String, startNumber: Int) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = DocumentUriHelper.stageUri(context, uri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            val out = DocumentUriHelper.exportFile(context, "${staged.file.nameWithoutExtension}_numbered.pdf")
            PdfDocumentTools.pageNumberPdf(
                bridge = bridge,
                inputFile = staged.file,
                fromPageOneBased = fromPage,
                toPageOneBased = toPage,
                style = style,
                prefix = prefix,
                startNumber = startNumber,
                outputFile = out
            ).onSuccess { file ->
                _state.value = _state.value.copy(
                    isBusy = false,
                    lastOutputFiles = listOf(file),
                    statusMessage = "Page numbers added: ${file.name}"
                )
            }.onFailure { err ->
                _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Page numbering failed")
            }
        }
    }

    fun flattenPdf(uri: Uri, comments: Boolean, fields: Boolean) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = DocumentUriHelper.stageUri(context, uri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            val out = DocumentUriHelper.exportFile(context, "${staged.file.nameWithoutExtension}_flattened.pdf")
            PdfDocumentTools.flattenPdf(bridge, staged.file, comments, fields, out)
                .onSuccess { file ->
                    _state.value = _state.value.copy(
                        isBusy = false,
                        lastOutputFiles = listOf(file),
                        statusMessage = "Flattened PDF: ${file.name}"
                    )
                }.onFailure { err ->
                    _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Flatten failed")
                }
        }
    }

    fun sanitizeHiddenInfo(uri: Uri, inspectFirst: Boolean = false) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = DocumentUriHelper.stageUri(context, uri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            if (inspectFirst) {
                PdfDocumentTools.inspectHiddenInfo(bridge, staged.file)
                    .onSuccess { info ->
                        val summary = buildString {
                            val keys = info.keys()
                            while (keys.hasNext()) {
                                val k = keys.next()
                                append(k).append(": ").append(info.opt(k)).append('\n')
                            }
                        }.ifBlank { info.toString(2) }
                        _state.value = _state.value.copy(
                            isBusy = false,
                            reportTitle = "Hidden Information Report (${staged.displayName})",
                            reportBody = summary
                        )
                    }.onFailure { err ->
                        _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Inspection failed")
                    }
            } else {
                val out = DocumentUriHelper.exportFile(context, "${staged.file.nameWithoutExtension}_sanitized.pdf")
                PdfDocumentTools.removeHiddenInfo(bridge, staged.file, emptyList(), out)
                    .onSuccess { file ->
                        _state.value = _state.value.copy(
                            isBusy = false,
                            lastOutputFiles = listOf(file),
                            statusMessage = "Sanitized PDF saved: ${file.name}"
                        )
                    }.onFailure { err ->
                        _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Sanitize failed")
                    }
            }
        }
    }

    fun redactPdf(uri: Uri, query: String, pattern: String?, overlay: String) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = DocumentUriHelper.stageUri(context, uri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            val out = DocumentUriHelper.exportFile(context, "${staged.file.nameWithoutExtension}_redacted.pdf")
            PdfDocumentTools.redactPdf(
                bridge = bridge,
                inputFile = staged.file,
                query = query.ifBlank { null },
                pattern = pattern?.ifBlank { null },
                overlay = overlay.ifBlank { null },
                outputFile = out
            ).onSuccess { file ->
                _state.value = _state.value.copy(
                    isBusy = false,
                    lastOutputFiles = listOf(file),
                    statusMessage = "Redacted PDF saved: ${file.name}"
                )
            }.onFailure { err ->
                _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Redaction failed")
            }
        }
    }

    fun auditRedactions(uri: Uri) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = DocumentUriHelper.stageUri(context, uri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            PdfDocumentTools.auditRedactions(bridge, staged.file)
                .onSuccess { json ->
                    val findings = json.optJSONArray("findings")
                    val text = if (findings == null || findings.length() == 0) {
                        "No faux redactions or unapplied redaction marks found."
                    } else {
                        buildString {
                            append("Found ${findings.length()} issue(s):\n\n")
                            for (i in 0 until findings.length().coerceAtMost(40)) {
                                val item = findings.optJSONObject(i) ?: continue
                                append("• Page ${item.optInt("page")} [${item.optString("kind")}]: ${item.optString("text")}\n")
                            }
                        }
                    }
                    _state.value = _state.value.copy(
                        isBusy = false,
                        reportTitle = "Redaction Security Audit",
                        reportBody = text
                    )
                }.onFailure { err ->
                    _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Audit failed")
                }
        }
    }

    fun comparePdfs(newerUri: Uri, olderUri: Uri) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val newer = DocumentUriHelper.stageUri(context, newerUri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            val older = DocumentUriHelper.stageUri(context, olderUri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            val ts = System.currentTimeMillis()
            val markedOut = DocumentUriHelper.exportFile(context, "compare_marked_$ts.pdf")
            val reportOut = DocumentUriHelper.exportFile(context, "compare_report_$ts.pdf")
            PdfDocumentTools.comparePdfs(bridge, newer.file, older.file, markedOut, reportOut)
                .onSuccess { result ->
                    val outputs = listOfNotNull(result.reportPdf, result.markedPdf)
                    val summaryText = buildString {
                        append("Compared:\nNewer: ${newer.displayName}\nOlder: ${older.displayName}\n\n")
                        val changes = result.summary.optJSONArray("changes")
                        append("Detected ${changes?.length() ?: 0} text change(s).\n")
                        if (changes != null) {
                            for (i in 0 until changes.length().coerceAtMost(25)) {
                                val ch = changes.optJSONObject(i) ?: continue
                                append("• Page ${ch.optInt("page")} (${ch.optString("kind")}): ${ch.optString("old")} -> ${ch.optString("new")}\n")
                            }
                        }
                    }
                    _state.value = _state.value.copy(
                        isBusy = false,
                        lastOutputFiles = outputs,
                        reportTitle = "PDF Comparison Summary",
                        reportBody = summaryText,
                        statusMessage = if (outputs.isNotEmpty()) "Generated comparison report & marked PDF" else "Comparison completed"
                    )
                }.onFailure { err ->
                    _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "Compare failed")
                }
        }
    }

    fun ocrPdf(uri: Uri) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isBusy = true)
            val staged = DocumentUriHelper.stageUri(context, uri).getOrElse {
                _state.value = _state.value.copy(isBusy = false, statusMessage = it.message)
                return@launch
            }
            val out = DocumentUriHelper.exportFile(context, "${staged.file.nameWithoutExtension}_ocr.pdf")
            PdfDocumentTools.ocrFile(bridge, staged.file, skipTextPages = true, outputFile = out)
                .onSuccess { file ->
                    _state.value = _state.value.copy(
                        isBusy = false,
                        lastOutputFiles = listOf(file),
                        statusMessage = "Searchable OCR PDF saved: ${file.name}"
                    )
                }.onFailure { err ->
                    _state.value = _state.value.copy(isBusy = false, statusMessage = err.message ?: "OCR failed")
                }
        }
    }

    fun dismissReport() {
        _state.value = _state.value.copy(reportTitle = null, reportBody = null)
    }

    fun clearMessage() {
        _state.value = _state.value.copy(statusMessage = null)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfToolsScreen(
    onOpenOrganizer: (filePath: String?) -> Unit,
    onOpenScanner: () -> Unit = {},
    onOpenPdfFile: (filePath: String, title: String) -> Unit = { _, _ -> },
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

    var pendingExportOfficeUri by remember { mutableStateOf<Uri?>(null) }
    var selectedExportExt by remember { mutableStateOf("docx") }

    var pendingWatermarkUri by remember { mutableStateOf<Uri?>(null) }
    var watermarkText by remember { mutableStateOf("CONFIDENTIAL") }
    var watermarkOpacity by remember { mutableFloatStateOf(0.4f) }
    var watermarkRotation by remember { mutableFloatStateOf(45f) }
    var watermarkBehind by remember { mutableStateOf(false) }

    var pendingHeaderFooterUri by remember { mutableStateOf<Uri?>(null) }
    var hfHeaderLeft by remember { mutableStateOf("") }
    var hfHeaderCenter by remember { mutableStateOf("") }
    var hfHeaderRight by remember { mutableStateOf("<<yyyy-mm-dd>>") }
    var hfFooterLeft by remember { mutableStateOf("") }
    var hfFooterCenter by remember { mutableStateOf("<<Page 1 of n>>") }
    var hfFooterRight by remember { mutableStateOf("") }
    var hfShrink by remember { mutableStateOf(true) }

    var pendingPageNumUri by remember { mutableStateOf<Uri?>(null) }
    var pnFrom by remember { mutableStateOf("1") }
    var pnTo by remember { mutableStateOf("999") }
    var pnStyle by remember { mutableStateOf("decimal") }
    var pnPrefix by remember { mutableStateOf("") }
    var pnStart by remember { mutableStateOf("1") }

    var pendingFlattenUri by remember { mutableStateOf<Uri?>(null) }
    var flattenComments by remember { mutableStateOf(true) }
    var flattenFields by remember { mutableStateOf(true) }

    var pendingRedactUri by remember { mutableStateOf<Uri?>(null) }
    var redactQuery by remember { mutableStateOf("") }
    var redactPattern by remember { mutableStateOf<String?>(null) }
    var redactOverlay by remember { mutableStateOf("REDACTED") }

    var compareNewerUri by remember { mutableStateOf<Uri?>(null) }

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
    val officeToPdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.convertOfficeToPdf(uri)
    }
    val exportOfficeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingExportOfficeUri = uri
    }
    val watermarkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingWatermarkUri = uri
    }
    val headerFooterLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingHeaderFooterUri = uri
    }
    val pageNumLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingPageNumUri = uri
    }
    val flattenLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingFlattenUri = uri
    }
    val inspectHiddenLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.sanitizeHiddenInfo(uri, inspectFirst = true)
    }
    val sanitizeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.sanitizeHiddenInfo(uri, inspectFirst = false)
    }
    val redactLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingRedactUri = uri
    }
    val auditRedactLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.auditRedactions(uri)
    }
    val compareOlderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { olderUri ->
        val newer = compareNewerUri
        compareNewerUri = null
        if (newer != null && olderUri != null) viewModel.comparePdfs(newer, olderUri)
    }
    val compareNewerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { newerUri ->
        if (newerUri != null) {
            compareNewerUri = newerUri
            compareOlderLauncher.launch(arrayOf("application/pdf"))
        }
    }
    val ocrLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.ocrPdf(uri)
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
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(onClick = {
                                    val mime = when (first.extension.lowercase()) {
                                        "png" -> "image/png"
                                        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                                        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                                        "rtf" -> "application/rtf"
                                        "html" -> "text/html"
                                        else -> "application/pdf"
                                    }
                                    DocumentUriHelper.shareFile(context, first, mime)
                                }) {
                                    Icon(Icons.Default.Share, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Share")
                                }
                                if (first.extension.equals("pdf", true)) {
                                    Button(onClick = { onOpenPdfFile(first.absolutePath, first.nameWithoutExtension) }) {
                                        Text("Open PDF")
                                    }
                                    OutlinedButton(onClick = { onOpenOrganizer(first.absolutePath) }) {
                                        Text("Organize")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Text("Scan & Create", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }

            item {
                ToolRowCard(
                    icon = Icons.Default.DocumentScanner,
                    title = "Document Scanner",
                    subtitle = "Capture pages, auto-detect corners, straighten, enhance & OCR to PDF",
                    onClick = onOpenScanner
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
                    icon = Icons.Default.PictureAsPdf,
                    title = "Convert Office File to PDF",
                    subtitle = if (state.nativeReady) "Convert DOCX, XLSX, PPTX, or RTF into PDF" else "Requires native libartefact.so build",
                    onClick = {
                        officeToPdfLauncher.launch(
                            arrayOf(
                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                "application/rtf",
                                "*/*"
                            )
                        )
                    }
                )
            }

            item { Spacer(Modifier.height(4.dp)) }
            item { Text("Organize, Export & Enhance", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }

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
                    icon = Icons.Default.Output,
                    title = "Export PDF to Word, Excel, PowerPoint, HTML or RTF",
                    subtitle = if (state.nativeReady) "Convert PDF into editable Office or web formats" else "Requires native libartefact.so build",
                    onClick = { exportOfficeLauncher.launch(arrayOf("application/pdf")) }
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
                    icon = Icons.Default.TextFields,
                    title = "Make PDF Searchable (OCR)",
                    subtitle = if (state.nativeReady) "Recognize text on scanned pages with bundled OCR models" else "Requires native libartefact.so build",
                    onClick = { ocrLauncher.launch(arrayOf("application/pdf")) }
                )
            }

            item { Spacer(Modifier.height(4.dp)) }
            item { Text("Marks, Numbering & Comparison", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }

            item {
                ToolRowCard(
                    icon = Icons.Default.BrandingWatermark,
                    title = "Add Watermark",
                    subtitle = "Stamp diagonal text watermarks with custom opacity & layer position",
                    onClick = { watermarkLauncher.launch(arrayOf("application/pdf")) }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.Title,
                    title = "Headers, Footers & Bates Numbering",
                    subtitle = "Insert <<Page 1 of n>>, dates, or Bates stamps across pages",
                    onClick = { headerFooterLauncher.launch(arrayOf("application/pdf")) }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.FormatListNumbered,
                    title = "Add Page Numbers",
                    subtitle = "Add decimal, roman, or alphabetic page numbering across a range",
                    onClick = { pageNumLauncher.launch(arrayOf("application/pdf")) }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.Compare,
                    title = "Compare Two PDFs",
                    subtitle = "Pick Newer then Older PDF to generate diff summary, report & marked PDF",
                    onClick = { compareNewerLauncher.launch(arrayOf("application/pdf")) }
                )
            }

            item { Spacer(Modifier.height(4.dp)) }
            item { Text("Security, Redaction & Sanitization", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }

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
            item {
                ToolRowCard(
                    icon = Icons.Default.HideSource,
                    title = "Redact Sensitive Text Permanently",
                    subtitle = "Search text or PII patterns (SSN/Email/Phone/Card) & purge underlying content",
                    onClick = { redactLauncher.launch(arrayOf("application/pdf")) }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.Policy,
                    title = "Audit Faux Redactions",
                    subtitle = "Detect black boxes covering extractable text or unapplied redaction marks",
                    onClick = { auditRedactLauncher.launch(arrayOf("application/pdf")) }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.LayersClear,
                    title = "Flatten Comments & Form Fields",
                    subtitle = "Burn annotations and AcroForm fields permanently into page content",
                    onClick = { flattenLauncher.launch(arrayOf("application/pdf")) }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.CleaningServices,
                    title = "Sanitize Document (Remove Hidden Info)",
                    subtitle = "Strip metadata, embedded scripts, hidden layers & private data",
                    onClick = { sanitizeLauncher.launch(arrayOf("application/pdf")) }
                )
            }
            item {
                ToolRowCard(
                    icon = Icons.Default.Policy,
                    title = "Inspect Hidden Information",
                    subtitle = "Audit metadata, scripts, attachments, hidden text & layers before sharing",
                    onClick = { inspectHiddenLauncher.launch(arrayOf("application/pdf")) }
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

    pendingExportOfficeUri?.let { uri ->
        val options = listOf("docx" to "Word (.docx)", "xlsx" to "Excel (.xlsx)", "pptx" to "PowerPoint (.pptx)", "rtf" to "RTF (.rtf)", "html" to "HTML (.html)")
        AlertDialog(
            onDismissRequest = { pendingExportOfficeUri = null },
            title = { Text("Export PDF As") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        options.forEach { (ext, label) ->
                            FilterChip(
                                selected = selectedExportExt == ext,
                                onClick = { selectedExportExt = ext },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.exportPdfToOffice(uri, selectedExportExt)
                    pendingExportOfficeUri = null
                }) { Text("Export") }
            },
            dismissButton = {
                TextButton(onClick = { pendingExportOfficeUri = null }) { Text("Cancel") }
            }
        )
    }

    pendingWatermarkUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingWatermarkUri = null },
            title = { Text("Add Watermark") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = watermarkText,
                        onValueChange = { watermarkText = it },
                        label = { Text("Watermark Text") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Opacity ${(watermarkOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                    Slider(value = watermarkOpacity, onValueChange = { watermarkOpacity = it }, valueRange = 0.1f..1f)
                    Text("Angle ${watermarkRotation.toInt()}°", style = MaterialTheme.typography.labelMedium)
                    Slider(value = watermarkRotation, onValueChange = { watermarkRotation = it }, valueRange = -90f..90f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = watermarkBehind, onCheckedChange = { watermarkBehind = it })
                        Text("Place behind page content")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.addWatermark(uri, watermarkText, watermarkOpacity, watermarkRotation, watermarkBehind)
                        pendingWatermarkUri = null
                    },
                    enabled = watermarkText.isNotBlank()
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { pendingWatermarkUri = null }) { Text("Cancel") }
            }
        )
    }

    pendingHeaderFooterUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingHeaderFooterUri = null },
            title = { Text("Headers, Footers & Bates") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "Tokens: <<1>>, <<n>>, <<Page 1 of n>>, <<yyyy-mm-dd>>, <<Bates Number#6#1#PREFIX#>>",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(hfHeaderLeft, { hfHeaderLeft = it }, label = { Text("Header Left") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(hfHeaderCenter, { hfHeaderCenter = it }, label = { Text("Header Center") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(hfHeaderRight, { hfHeaderRight = it }, label = { Text("Header Right") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(hfFooterLeft, { hfFooterLeft = it }, label = { Text("Footer Left") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(hfFooterCenter, { hfFooterCenter = it }, label = { Text("Footer Center") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(hfFooterRight, { hfFooterRight = it }, label = { Text("Footer Right") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("Shrink page to prevent overlap", modifier = Modifier.weight(1f))
                        Switch(checked = hfShrink, onCheckedChange = { hfShrink = it })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.addHeaderFooter(uri, hfHeaderLeft, hfHeaderCenter, hfHeaderRight, hfFooterLeft, hfFooterCenter, hfFooterRight, hfShrink)
                    pendingHeaderFooterUri = null
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { pendingHeaderFooterUri = null }) { Text("Cancel") }
            }
        )
    }

    pendingPageNumUri?.let { uri ->
        val styles = listOf("decimal" to "1, 2, 3", "roman_lower" to "i, ii, iii", "roman_upper" to "I, II, III", "alpha_lower" to "a, b, c")
        AlertDialog(
            onDismissRequest = { pendingPageNumUri = null },
            title = { Text("Add Page Numbers") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        styles.forEach { (id, label) ->
                            FilterChip(selected = pnStyle == id, onClick = { pnStyle = id }, label = { Text(label) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(pnFrom, { pnFrom = it.filter(Char::isDigit) }, label = { Text("From Page") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(pnTo, { pnTo = it.filter(Char::isDigit) }, label = { Text("To Page") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(pnPrefix, { pnPrefix = it }, label = { Text("Prefix (e.g. A-)") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(pnStart, { pnStart = it.filter(Char::isDigit) }, label = { Text("Start #") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.addPageNumbers(
                        uri = uri,
                        fromPage = pnFrom.toIntOrNull() ?: 1,
                        toPage = pnTo.toIntOrNull() ?: 999,
                        style = pnStyle,
                        prefix = pnPrefix,
                        startNumber = pnStart.toIntOrNull() ?: 1
                    )
                    pendingPageNumUri = null
                }) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { pendingPageNumUri = null }) { Text("Cancel") }
            }
        )
    }

    pendingFlattenUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { pendingFlattenUri = null },
            title = { Text("Flatten PDF") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = flattenComments, onCheckedChange = { flattenComments = it })
                        Text("Flatten annotations & comments")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = flattenFields, onCheckedChange = { flattenFields = it })
                        Text("Flatten form field values")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.flattenPdf(uri, flattenComments, flattenFields)
                        pendingFlattenUri = null
                    },
                    enabled = flattenComments || flattenFields
                ) { Text("Flatten") }
            },
            dismissButton = {
                TextButton(onClick = { pendingFlattenUri = null }) { Text("Cancel") }
            }
        )
    }

    pendingRedactUri?.let { uri ->
        val patterns = listOf(null to "Text match", "email" to "Emails", "phone" to "Phones", "ssn" to "SSNs", "card" to "Cards")
        AlertDialog(
            onDismissRequest = { pendingRedactUri = null },
            title = { Text("Permanent Redaction") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        patterns.forEach { (pat, label) ->
                            FilterChip(selected = redactPattern == pat, onClick = { redactPattern = pat }, label = { Text(label) })
                        }
                    }
                    if (redactPattern == null) {
                        OutlinedTextField(
                            value = redactQuery,
                            onValueChange = { redactQuery = it },
                            label = { Text("Exact word or phrase to redact") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = redactOverlay,
                        onValueChange = { redactOverlay = it },
                        label = { Text("Overlay Label (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.redactPdf(uri, redactQuery, redactPattern, redactOverlay)
                        pendingRedactUri = null
                    },
                    enabled = redactPattern != null || redactQuery.isNotBlank()
                ) { Text("Redact & Save") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRedactUri = null }) { Text("Cancel") }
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

    if (state.reportTitle != null && state.reportBody != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissReport,
            title = { Text(state.reportTitle!!) },
            text = {
                Text(
                    text = state.reportBody!!,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissReport) { Text("Close") }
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
