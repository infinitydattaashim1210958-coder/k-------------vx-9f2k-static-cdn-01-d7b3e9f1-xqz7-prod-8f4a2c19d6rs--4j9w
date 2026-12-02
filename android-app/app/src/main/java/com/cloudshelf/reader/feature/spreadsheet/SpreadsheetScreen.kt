package com.cloudshelf.reader.feature.spreadsheet

import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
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
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cloudshelf.reader.core.document.DocumentUriHelper
import com.cloudshelf.reader.core.rustbridge.ArtefactNativeBridge
import com.cloudshelf.reader.core.rustbridge.gen.CellSpan
import com.cloudshelf.reader.core.rustbridge.gen.CellView
import com.cloudshelf.reader.core.rustbridge.gen.MobileException
import com.cloudshelf.reader.core.rustbridge.gen.SheetInfo
import com.cloudshelf.reader.core.rustbridge.gen.SheetStats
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

/**
 * Pure-Kotlin RFC-4180 CSV/TSV parser and serializer enabling instant CSV/TSV viewing and editing
 * even when compiled without the Rust native engine (`-Pcloudshelf.skipRust=true`).
 */
object CsvSpreadsheetParser {
    fun parse(content: String, delimiter: Char = ','): List<List<String>> {
        if (content.isEmpty()) return emptyList()
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < content.length) {
            val ch = content[i]
            when {
                inQuotes -> {
                    if (ch == '"') {
                        if (i + 1 < content.length && content[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        field.append(ch)
                    }
                }
                ch == '"' -> inQuotes = true
                ch == delimiter -> {
                    currentRow.add(field.toString())
                    field.setLength(0)
                }
                ch == '\r' -> {
                    if (i + 1 < content.length && content[i + 1] == '\n') i++
                    currentRow.add(field.toString())
                    field.setLength(0)
                    rows.add(currentRow)
                    currentRow = mutableListOf()
                }
                ch == '\n' -> {
                    currentRow.add(field.toString())
                    field.setLength(0)
                    rows.add(currentRow)
                    currentRow = mutableListOf()
                }
                else -> field.append(ch)
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            rows.add(currentRow)
        }
        return rows
    }

    fun serialize(rows: List<List<String>>, delimiter: Char = ','): String {
        return rows.joinToString("\n") { row ->
            row.joinToString(delimiter.toString()) { cell ->
                val needsQuotes = cell.contains(delimiter) || cell.contains('"') || cell.contains('\n') || cell.contains('\r')
                if (needsQuotes) "\"${cell.replace("\"", "\"\"")}\"" else cell
            }
        }
    }

    fun columnLabel(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.append(('A'.code + (n % 26)).toChar())
            n = n / 26 - 1
        }
        return sb.reverse().toString()
    }
}

data class GridCellUi(
    val row: Int,
    val col: Int,
    val text: String,
    val bold: Boolean = false,
    val align: String = "l",
    val fillRgb: Long? = null,
    val inkRgb: Long = 0xFF0F172A
)

data class SpreadsheetUiState(
    val isLoading: Boolean = true,
    val title: String = "Spreadsheet",
    val sheets: List<SheetInfo> = emptyList(),
    val activeSheetIndex: Int = 0,
    val rowCount: Int = 20,
    val colCount: Int = 8,
    val cells: Map<Pair<Int, Int>, GridCellUi> = emptyMap(),
    val selectedRow: Int = 0,
    val selectedCol: Int = 0,
    val formulaInput: String = "",
    val stats: SheetStats? = null,
    val searchQuery: String = "",
    val searchHits: List<Pair<Int, Int>> = emptyList(),
    val isCsvFallback: Boolean = false,
    val needsPassword: Boolean = false,
    val passwordError: String? = null,
    val error: String? = null,
    val statusBanner: String? = null
)

@HiltViewModel
class SpreadsheetViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val bridge: ArtefactNativeBridge
) : ViewModel() {

    private val filePath: String = checkNotNull(savedStateHandle["filePath"])
    private val titleArg: String = savedStateHandle.get<String>("title").orEmpty()

    private val _state = MutableStateFlow(SpreadsheetUiState(title = titleArg.ifBlank { File(filePath).name }))
    val state: StateFlow<SpreadsheetUiState> = _state.asStateFlow()

    private var nativeDocId: ULong? = null
    private var csvRows = mutableListOf<MutableList<String>>()
    private var csvDelimiter = ','

    init {
        openWorkbook()
    }

    fun submitPassword(password: String) {
        openWorkbook(password)
    }

    private fun openWorkbook(password: String? = null) {
        viewModelScope.launch {
            _state.value = _state.value.copy(isLoading = true, needsPassword = false, passwordError = null, error = null)
            val file = File(filePath)
            if (!file.isFile) {
                _state.value = _state.value.copy(isLoading = false, error = "Spreadsheet not found")
                return@launch
            }
            val ext = file.extension.lowercase()
            if (bridge.isNativeAvailable) {
                val res = bridge.command { it.open(file.absolutePath, password) }
                if (res.isSuccess) {
                    val info = res.getOrThrow()
                    nativeDocId = info.id
                    loadNativeSheet(0)
                    return@launch
                }
                val err = res.exceptionOrNull()
                if (err is MobileException.NeedsPassword) {
                    _state.value = _state.value.copy(isLoading = false, needsPassword = true, passwordError = null)
                    return@launch
                }
                if (err is MobileException.WrongPassword) {
                    _state.value = _state.value.copy(isLoading = false, needsPassword = true, passwordError = "Incorrect password. Please try again.")
                    return@launch
                }
            }

            if (ext == "csv" || ext == "tsv") {
                csvDelimiter = if (ext == "tsv") '\t' else ','
                val raw = withContext(Dispatchers.IO) { file.readText() }
                val parsed = CsvSpreadsheetParser.parse(raw, csvDelimiter)
                csvRows = parsed.map { it.toMutableList() }.toMutableList()
                val maxCols = (csvRows.maxOfOrNull { it.size } ?: 6).coerceAtLeast(6)
                val rows = csvRows.size.coerceAtLeast(20)
                val cellMap = buildMap<Pair<Int, Int>, GridCellUi> {
                    csvRows.forEachIndexed { r, rowList ->
                        rowList.forEachIndexed { c, text ->
                            if (text.isNotEmpty()) {
                                put(r to c, GridCellUi(r, c, text, bold = r == 0))
                            }
                        }
                    }
                }
                _state.value = _state.value.copy(
                    isLoading = false,
                    isCsvFallback = true,
                    sheets = listOf(SheetInfo(file.nameWithoutExtension, rows.toUInt(), maxCols.toUInt(), 1u, 0u, true, false, null)),
                    activeSheetIndex = 0,
                    rowCount = rows,
                    colCount = maxCols,
                    cells = cellMap,
                    formulaInput = cellMap[0 to 0]?.text.orEmpty()
                )
            } else {
                _state.value = _state.value.copy(
                    isLoading = false,
                    error = "Opening .$ext spreadsheets requires the native GridCraft engine (libartefact.so)."
                )
            }
        }
    }

    fun selectSheet(index: Int) {
        if (_state.value.isCsvFallback) return
        viewModelScope.launch { loadNativeSheet(index) }
    }

    private suspend fun loadNativeSheet(sheetIndex: Int) {
        val docId = nativeDocId ?: return
        bridge.command { session ->
            val allSheets = session.sheets(docId)
            val safeIdx = sheetIndex.coerceIn(0, (allSheets.size - 1).coerceAtLeast(0))
            val info = allSheets.getOrNull(safeIdx)
            val rows = (info?.rows?.toInt() ?: 20).coerceIn(20, 250)
            val cols = (info?.cols?.toInt() ?: 8).coerceIn(8, 40)
            val rawCells: List<CellView> = session.sheetCells(docId, safeIdx.toUInt(), 0u, rows.toUInt(), 0u, cols.toUInt())
            val selRow = _state.value.selectedRow.coerceIn(0, rows - 1)
            val selCol = _state.value.selectedCol.coerceIn(0, cols - 1)
            val formula = session.sheetInput(docId, safeIdx.toUInt(), selRow.toUInt(), selCol.toUInt())
            val stats = session.sheetStats(docId, safeIdx.toUInt(), CellSpan(0u, 0u, (rows - 1).toUInt(), (cols - 1).toUInt()))
            Triple(allSheets, Triple(safeIdx, rows to cols, rawCells), formula to stats)
        }.onSuccess { (allSheets, gridTuple, metaPair) ->
            val (safeIdx, dims, rawCells) = gridTuple
            val (formula, stats) = metaPair
            val cellMap = rawCells.associate { c ->
                (c.row.toInt() to c.col.toInt()) to GridCellUi(
                    row = c.row.toInt(),
                    col = c.col.toInt(),
                    text = c.text,
                    bold = c.bold,
                    align = c.align,
                    fillRgb = c.fill?.let { 0xFF000000L or it.toLong() },
                    inkRgb = 0xFF000000L or c.ink.toLong()
                )
            }
            _state.value = _state.value.copy(
                isLoading = false,
                sheets = allSheets,
                activeSheetIndex = safeIdx,
                rowCount = dims.first,
                colCount = dims.second,
                cells = cellMap,
                formulaInput = formula,
                stats = stats
            )
        }.onFailure { err ->
            _state.value = _state.value.copy(isLoading = false, error = err.message ?: "Failed to load sheet")
        }
    }

    fun selectCell(row: Int, col: Int) {
        _state.value = _state.value.copy(selectedRow = row, selectedCol = col)
        if (_state.value.isCsvFallback) {
            _state.value = _state.value.copy(formulaInput = _state.value.cells[row to col]?.text.orEmpty())
            return
        }
        val docId = nativeDocId ?: return
        val sheet = _state.value.activeSheetIndex
        viewModelScope.launch {
            val formula = bridge.command { it.sheetInput(docId, sheet.toUInt(), row.toUInt(), col.toUInt()) }.getOrDefault("")
            _state.value = _state.value.copy(formulaInput = formula)
        }
    }

    fun updateFormulaDraft(value: String) {
        _state.value = _state.value.copy(formulaInput = value)
    }

    fun commitCellEdit() {
        val r = _state.value.selectedRow
        val c = _state.value.selectedCol
        val value = _state.value.formulaInput
        if (_state.value.isCsvFallback) {
            while (csvRows.size <= r) csvRows.add(mutableListOf())
            while (csvRows[r].size <= c) csvRows[r].add("")
            csvRows[r][c] = value
            val updated = _state.value.cells.toMutableMap()
            updated[r to c] = GridCellUi(r, c, value, bold = r == 0)
            _state.value = _state.value.copy(cells = updated, statusBanner = "Updated ${CsvSpreadsheetParser.columnLabel(c)}${r + 1}")
            return
        }
        val docId = nativeDocId ?: return
        val sheet = _state.value.activeSheetIndex
        viewModelScope.launch {
            bridge.command { it.sheetSetCell(docId, sheet.toUInt(), r.toUInt(), c.toUInt(), value) }
                .onSuccess { loadNativeSheet(sheet) }
                .onFailure { err -> _state.value = _state.value.copy(statusBanner = err.message ?: "Edit failed") }
        }
    }

    fun runSheetCommand(command: String, paramsJson: String = "{}") {
        val docId = nativeDocId ?: return
        val sheet = _state.value.activeSheetIndex
        val r = _state.value.selectedRow.toUInt()
        val c = _state.value.selectedCol.toUInt()
        viewModelScope.launch {
            bridge.command { it.sheetCommand(docId, sheet.toUInt(), CellSpan(r, c, r, c), command, paramsJson) }
                .onSuccess { loadNativeSheet(sheet) }
                .onFailure { err -> _state.value = _state.value.copy(statusBanner = err.message ?: "Command failed") }
        }
    }

    fun search(query: String) {
        _state.value = _state.value.copy(searchQuery = query)
        if (query.isBlank()) {
            _state.value = _state.value.copy(searchHits = emptyList())
            return
        }
        if (_state.value.isCsvFallback) {
            val hits = _state.value.cells.entries
                .filter { it.value.text.contains(query, ignoreCase = true) }
                .map { it.key }
            _state.value = _state.value.copy(searchHits = hits)
            hits.firstOrNull()?.let { selectCell(it.first, it.second) }
            return
        }
        val docId = nativeDocId ?: return
        val sheet = _state.value.activeSheetIndex
        viewModelScope.launch {
            val found = bridge.command { it.sheetFind(docId, sheet.toUInt(), query, false, 100u) }.getOrDefault(emptyList())
            val hits = found.map { it.row0.toInt() to it.col0.toInt() }
            _state.value = _state.value.copy(searchHits = hits)
            hits.firstOrNull()?.let { selectCell(it.first, it.second) }
        }
    }

    fun saveWorkbook() {
        viewModelScope.launch {
            val file = File(filePath)
            if (_state.value.isCsvFallback) {
                withContext(Dispatchers.IO) { file.writeText(CsvSpreadsheetParser.serialize(csvRows, csvDelimiter)) }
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
            if (_state.value.isCsvFallback) {
                val previewText = csvRows.joinToString("\n") { it.joinToString("  |  ") }
                PdfDocumentTools.createPdfFromText(_state.value.title, previewText, out)
                    .onSuccess { f ->
                        _state.value = _state.value.copy(statusBanner = "Exported ${f.name}")
                        if (shareAfter) DocumentUriHelper.shareFile(context, f, "application/pdf")
                    }
                return@launch
            }
            val docId = nativeDocId ?: return@launch
            bridge.command { it.exportOffice(docId, "pdf", out.absolutePath) }
                .onSuccess {
                    _state.value = _state.value.copy(statusBanner = "Exported ${out.name}")
                    if (shareAfter) DocumentUriHelper.shareFile(context, out, "application/pdf")
                }
                .onFailure { err -> _state.value = _state.value.copy(statusBanner = err.message ?: "Export failed") }
        }
    }

    fun clearBanner() {
        _state.value = _state.value.copy(statusBanner = null)
    }

    override fun onCleared() {
        nativeDocId?.let { id -> runCatching { bridge.session?.close(id, true) } }
        super.onCleared()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SpreadsheetScreen(
    onBack: () -> Unit,
    viewModel: SpreadsheetViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val hScroll = rememberScrollState()
    var showSearchSheet by remember { mutableStateOf(false) }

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
                    IconButton(onClick = { showSearchSheet = true }) {
                        Icon(Icons.Default.Search, contentDescription = "Find cell")
                    }
                    IconButton(onClick = { viewModel.saveWorkbook() }) {
                        Icon(Icons.Default.Save, contentDescription = "Save spreadsheet")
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
            if (state.sheets.size > 1) {
                ScrollableTabRow(selectedTabIndex = state.activeSheetIndex) {
                    state.sheets.forEachIndexed { idx, s ->
                        Tab(
                            selected = idx == state.activeSheetIndex,
                            onClick = { viewModel.selectSheet(idx) },
                            text = { Text(s.name, maxLines = 1) }
                        )
                    }
                }
            }

            // Formula & Value Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.padding(vertical = 2.dp)
                ) {
                    Text(
                        text = "${CsvSpreadsheetParser.columnLabel(state.selectedCol)}${state.selectedRow + 1}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
                OutlinedTextField(
                    value = state.formulaInput,
                    onValueChange = viewModel::updateFormulaDraft,
                    singleLine = true,
                    label = { Text("Formula / Value") },
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { viewModel.commitCellEdit() }) {
                    Icon(Icons.Default.Check, contentDescription = "Apply cell edit")
                }
            }

            if (!state.isCsvFallback && !state.isLoading && state.error == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.runSheetCommand("edit.undo") }) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                    }
                    IconButton(onClick = { viewModel.runSheetCommand("edit.redo") }) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
                    }
                    IconButton(onClick = { viewModel.runSheetCommand("format.bold") }) {
                        Icon(Icons.Default.FormatBold, contentDescription = "Bold")
                    }
                    IconButton(onClick = { viewModel.runSheetCommand("format.align", """{"h":"left"}""") }) {
                        Icon(Icons.AutoMirrored.Filled.FormatAlignLeft, contentDescription = "Align left")
                    }
                    IconButton(onClick = { viewModel.runSheetCommand("format.align", """{"h":"center"}""") }) {
                        Icon(Icons.Default.FormatAlignCenter, contentDescription = "Align center")
                    }
                    IconButton(onClick = { viewModel.runSheetCommand("format.align", """{"h":"right"}""") }) {
                        Icon(Icons.AutoMirrored.Filled.FormatAlignRight, contentDescription = "Align right")
                    }
                    FilterChip(
                        selected = false,
                        onClick = { viewModel.runSheetCommand("row.insert") },
                        label = { Text("+Row") }
                    )
                    FilterChip(
                        selected = false,
                        onClick = { viewModel.runSheetCommand("col.insert") },
                        label = { Text("+Col") }
                    )
                }
            }

            state.stats?.let { st ->
                if (st.numbers > 0u) {
                    Text(
                        text = "Filled: ${st.filled} · Numbers: ${st.numbers} · Sum: ${"%.2f".format(st.sum)} · Min: ${"%.2f".format(st.min)} · Max: ${"%.2f".format(st.max)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp)
                    )
                }
            }
            HorizontalDivider()

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.isLoading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    state.error != null -> Text(
                        text = state.error ?: "Error",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.align(Alignment.Center).padding(20.dp)
                    )
                    else -> {
                        LazyColumn(modifier = Modifier.fillMaxSize()) {
                            // Sticky-like Column Header Row
                            item {
                                Row(
                                    modifier = Modifier
                                        .horizontalScroll(hScroll)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(46.dp)
                                            .height(32.dp)
                                            .border(0.5.dp, Color.Gray.copy(alpha = 0.35f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("#", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    }
                                    for (c in 0 until state.colCount) {
                                        Box(
                                            modifier = Modifier
                                                .width(104.dp)
                                                .height(32.dp)
                                                .border(0.5.dp, Color.Gray.copy(alpha = 0.35f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = CsvSpreadsheetParser.columnLabel(c),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }

                            itemsIndexed((0 until state.rowCount).toList()) { _, r ->
                                Row(modifier = Modifier.horizontalScroll(hScroll)) {
                                    Box(
                                        modifier = Modifier
                                            .width(46.dp)
                                            .height(36.dp)
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
                                            .border(0.5.dp, Color.Gray.copy(alpha = 0.35f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text("${r + 1}", style = MaterialTheme.typography.labelSmall)
                                    }
                                    for (c in 0 until state.colCount) {
                                        val cell = state.cells[r to c]
                                        val isSelected = r == state.selectedRow && c == state.selectedCol
                                        val isHit = (r to c) in state.searchHits
                                        val cellBg = when {
                                            isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                            isHit -> Color(0xFFFDE047).copy(alpha = 0.45f)
                                            cell?.fillRgb != null -> Color(cell.fillRgb)
                                            else -> Color.White
                                        }
                                        Box(
                                            modifier = Modifier
                                                .width(104.dp)
                                                .height(36.dp)
                                                .background(cellBg)
                                                .border(
                                                    width = if (isSelected) 2.dp else 0.5.dp,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Gray.copy(alpha = 0.3f)
                                                )
                                                .clickable { viewModel.selectCell(r, c) }
                                                .padding(horizontal = 6.dp),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            Text(
                                                text = cell?.text.orEmpty(),
                                                color = cell?.let { Color(it.inkRgb) } ?: Color(0xFF0F172A),
                                                fontWeight = if (cell?.bold == true) FontWeight.Bold else FontWeight.Normal,
                                                textAlign = when (cell?.align) {
                                                    "r" -> TextAlign.End
                                                    "c" -> TextAlign.Center
                                                    else -> TextAlign.Start
                                                },
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.fillMaxWidth()
                                            )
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
                Text("Find in Sheet", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = viewModel::search,
                    label = { Text("Search cell text") },
                    modifier = Modifier.fillMaxWidth()
                )
                Text("${state.searchHits.size} matches found")
                Spacer(Modifier.height(12.dp))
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
                        text = state.passwordError ?: "This workbook is encrypted. Enter password to unlock.",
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
