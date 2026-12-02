@file:Suppress("unused", "UNUSED_PARAMETER")

package com.cloudshelf.reader.core.rustbridge.gen

import java.io.Closeable

/**
 * Compile-time fallback stub matching UniFFI 0.32.2 Kotlin bindings generated from `engine/mobile`.
 * Compiled ONLY when `-Pcloudshelf.skipRust=true`; normal builds compile the generated UniFFI
 * bindings from `build/generated/uniffi/java` and `libartefact.so`.
 */
sealed class MobileException(message: String) : Exception(message) {
    class Command(message: String) : MobileException(message)
    class Open(message: String) : MobileException(message)
    class NeedsPassword(message: String = "The document is protected by a password") : MobileException(message)
    class WrongPassword(message: String = "The password is incorrect") : MobileException(message)
    class Render(message: String) : MobileException(message)
    class NoDocument(message: String = "Document is not open") : MobileException(message)
}

enum class DocumentKind {
    PDF,
    WORD,
    SLIDES,
    SHEETS,
}

data class PageInfo(
    val width: Float,
    val height: Float,
    val label: String,
    val rotation: UShort,
)

data class DocumentInfo(
    val id: ULong,
    val kind: DocumentKind,
    val name: String,
    val path: String?,
    val pages: List<PageInfo>,
    val title: String?,
    val author: String?,
    val subject: String?,
    val keywords: String?,
    val creator: String?,
    val producer: String?,
    val pdfVersion: String,
    val fileSize: ULong,
    val encrypted: Boolean,
    val tagged: Boolean,
    val readOnlyReason: String?,
    val allowsPrinting: Boolean,
    val allowsCopying: Boolean,
    val allowsAnnotation: Boolean,
    val allowsFormFilling: Boolean,
    val allowsAssembly: Boolean,
    val dirty: Boolean,
    val undo: String?,
    val redo: String?,
    val fields: UInt,
    val hasOutline: Boolean,
    val attachments: UInt,
    val signed: Boolean,
    val commentsHidden: Boolean,
    val generation: ULong,
)

data class OutlineEntry(
    val title: String,
    val level: UInt,
    val page: UInt?,
    val children: UInt,
)

data class TileRect(
    val x: UInt,
    val y: UInt,
    val width: UInt,
    val height: UInt,
)

data class RenderedImage(
    val width: UInt,
    val height: UInt,
    val rgba: ByteArray,
)

data class ToolInfo(
    val name: String,
    val title: String,
    val description: String,
    val inputSchema: String,
    val readOnly: Boolean,
)

data class DigitalIdInfo(
    val name: String,
    val issuer: String,
    val email: String?,
    val validFrom: Long,
    val validTo: Long,
    val selfSigned: Boolean,
    val sha256: String,
    val problem: String?,
)

data class TextRange(
    val page: UInt,
    val start: UInt,
    val end: UInt,
)

data class ReadingBlock(
    val text: String,
    val range: TextRange,
    val glyphOfChar: List<UInt>,
)

data class SearchHit(
    val range: TextRange,
    val rects: List<Float>,
    val context: String,
)

data class LinkInfo(
    val rect: List<Float>,
    val uri: String?,
    val page: UInt?,
    val top: Float?,
)

data class CommentInfo(
    val page: UInt,
    val index: UInt,
    val subtype: String,
    val kind: String,
    val author: String?,
    val contents: String?,
    val modified: String?,
    val rect: List<Float>,
    val color: UInt?,
    val name: String?,
    val replyTo: String?,
    val state: String?,
    val locked: Boolean,
    val fillSign: Boolean,
    val opacity: Float,
    val width: Float?,
)

data class WidgetInfo(
    val field: String,
    val kind: String,
    val page: UInt,
    val rect: List<Float>,
    val export: String?,
    val on: Boolean,
    val value: String?,
    val options: List<String>,
    val readOnly: Boolean,
    val multiline: Boolean,
    val password: Boolean,
    val maxLength: UInt?,
    val editable: Boolean,
    val multiSelect: Boolean,
)

data class AttachmentInfo(
    val name: String,
    val description: String?,
    val size: ULong?,
    val onPage: Boolean,
)

data class SheetInfo(
    val name: String,
    val rows: UInt,
    val cols: UInt,
    val frozenRows: UInt,
    val frozenCols: UInt,
    val gridlines: Boolean,
    val hidden: Boolean,
    val tabColor: UInt?,
)

data class SheetAxes(
    val colWidths: List<Float>,
    val rowHeights: List<Float>,
)

data class CellEdge(
    val weight: UByte,
    val color: UInt,
    val line: UByte,
)

data class SheetPicture(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val data: ByteArray,
)

data class SheetChart(
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val chartWidth: Float,
    val chartHeight: Float,
    val prims: String,
)

data class SheetStats(
    val filled: UInt,
    val numbers: UInt,
    val sum: Double,
    val min: Double,
    val max: Double,
)

data class CellView(
    val row: UInt,
    val col: UInt,
    val text: String,
    val fill: UInt?,
    val ink: UInt,
    val bold: Boolean,
    val italic: Boolean,
    val underline: Boolean,
    val strike: Boolean,
    val size: Float,
    val align: String,
    val valign: String,
    val wrap: Boolean,
    val face: UByte,
    val indent: UByte,
    val rotation: Short,
    val bar: Float,
    val barColor: UInt,
    val link: String?,
    val left: CellEdge,
    val top: CellEdge,
    val right: CellEdge,
    val bottom: CellEdge,
)

data class CellSpan(
    val row0: UInt,
    val col0: UInt,
    val row1: UInt,
    val col1: UInt,
)

data class WordCaret(
    val page: UInt,
    val x: Float,
    val top: Float,
    val height: Float,
    val selection: List<Float>,
)

data class WordParagraph(
    val text: String,
    val page: UInt,
    val x0: Float,
    val y0: Float,
    val x1: Float,
    val y1: Float,
)

enum class MdKind {
    HEADING,
    PARAGRAPH,
    ITEM,
    QUOTE,
    CODE,
    TABLE,
    IMAGE,
    RULE,
    RAW,
}

enum class MdAlign {
    NONE,
    LEFT,
    CENTER,
    RIGHT,
}

data class MdSpan(
    val text: String,
    val bold: Boolean,
    val italic: Boolean,
    val code: Boolean,
    val strike: Boolean,
    val link: String?,
)

data class MdCell(
    val row: UInt,
    val col: UInt,
    val header: Boolean,
    val spans: List<MdSpan>,
)

data class MdBlock(
    val kind: MdKind,
    val level: UInt,
    val depth: UInt,
    val spans: List<MdSpan>,
    val checked: Boolean?,
    val number: ULong?,
    val lang: String,
    val src: String,
    val alt: String,
    val columns: UInt,
    val aligns: List<MdAlign>,
    val cells: List<MdCell>,
    val edit: String,
    val start: UInt,
    val end: UInt,
)

data class MdDocument(
    val source: String,
    val blocks: List<MdBlock>,
    val focus: UInt?,
)

class MobileSession : Closeable {
    private fun unavailable(): Nothing =
        throw MobileException.Open("Native document engine not built in stub mode (-Pcloudshelf.skipRust=true)")

    fun setLocale(tag: String) {}
    fun open(path: String, password: String?): DocumentInfo = unavailable()
    fun close(doc: ULong, discardChanges: Boolean) {}
    fun documents(): List<ULong> = emptyList()
    fun document(doc: ULong): DocumentInfo = unavailable()
    fun slideNotes(doc: ULong, page: UInt): String = ""
    fun outline(doc: ULong): List<OutlineEntry> = emptyList()
    fun renderPage(doc: ULong, page: UInt, scale: Float, tile: TileRect?): RenderedImage = unavailable()
    fun execute(name: String, argsJson: String): String = unavailable()
    fun tools(): List<ToolInfo> = emptyList()
    fun links(doc: ULong, page: UInt): List<LinkInfo> = emptyList()
    fun comments(doc: ULong): List<CommentInfo> = emptyList()
    fun attachments(doc: ULong): List<AttachmentInfo> = emptyList()
    fun saveAttachment(doc: ULong, index: UInt, path: String): String = unavailable()
    fun saveSound(doc: ULong, page: UInt, index: UInt, path: String): Unit = unavailable()
    fun signerCertificate(doc: ULong, field: String): ByteArray? = null
    fun widgets(doc: ULong): List<WidgetInfo> = emptyList()
    fun exportOffice(doc: ULong, format: String, path: String): Unit = unavailable()
    fun exportFormats(doc: ULong): List<String> = emptyList()
    fun saveOffice(doc: ULong, path: String): Unit = unavailable()
    fun sheetCommand(doc: ULong, sheet: UInt, area: CellSpan, command: String, paramsJson: String): String = unavailable()
    fun wordCommand(doc: ULong, command: String, paramsJson: String): String = unavailable()
    fun wordParagraphAt(doc: ULong, page: UInt, x: Float, y: Float): WordParagraph? = null
    fun wordCaret(doc: ULong): WordCaret? = null
    fun sheetSetCell(doc: ULong, sheet: UInt, row: UInt, col: UInt, input: String): Unit = unavailable()
    fun sheetInput(doc: ULong, sheet: UInt, row: UInt, col: UInt): String = ""
    fun sheets(doc: ULong): List<SheetInfo> = emptyList()
    fun sheetAxes(doc: ULong, sheet: UInt, row0: UInt, rows: UInt, col0: UInt, cols: UInt): SheetAxes =
        SheetAxes(emptyList(), emptyList())
    fun sheetCells(doc: ULong, sheet: UInt, row0: UInt, rows: UInt, col0: UInt, cols: UInt): List<CellView> = emptyList()
    fun sheetPictures(doc: ULong, sheet: UInt): List<SheetPicture> = emptyList()
    fun sheetStats(doc: ULong, sheet: UInt, area: CellSpan): SheetStats = SheetStats(0u, 0u, 0.0, 0.0, 0.0)
    fun sheetCharts(doc: ULong, sheet: UInt): List<SheetChart> = emptyList()
    fun sheetMerges(doc: ULong, sheet: UInt): List<CellSpan> = emptyList()
    fun sheetFind(doc: ULong, sheet: UInt, query: String, caseSensitive: Boolean, limit: UInt): List<CellSpan> = emptyList()
    fun releaseMemory() {}
    fun wordAt(doc: ULong, page: UInt, x: Float, y: Float, slop: Float): TextRange? = null
    fun nearestGlyph(doc: ULong, page: UInt, x: Float, y: Float): UInt? = null
    fun glyphCount(doc: ULong, page: UInt): UInt = 0u
    fun textRects(doc: ULong, range: TextRange): List<Float> = emptyList()
    fun glyphRect(doc: ULong, page: UInt, index: UInt): List<Float> = emptyList()
    fun textOf(doc: ULong, range: TextRange): String = ""
    fun readingBlocks(doc: ULong, page: UInt): List<ReadingBlock> = emptyList()
    fun pagePlainText(doc: ULong, page: UInt): String = ""
    fun findInPage(doc: ULong, page: UInt, query: String, caseSensitive: Boolean, wholeWords: Boolean): List<SearchHit> =
        emptyList()

    override fun close() {}
}

class PhotoEditor : Closeable {
    fun render(path: String, settingsJson: String, maxSide: UInt): RenderedImage =
        throw MobileException.Open("Native photo engine not built in stub mode")

    fun exportJpeg(path: String, settingsJson: String, outPath: String, quality: UByte): Unit =
        throw MobileException.Open("Native photo engine not built in stub mode")

    fun release() {}
    override fun close() {}
}

fun fileThumbnail(path: String, maxSide: UInt): RenderedImage =
    throw MobileException.Open("Native thumbnail engine not built in stub mode")

fun digitalIdInfo(path: String, password: String): DigitalIdInfo =
    throw MobileException.Command("Native PKCS#12 parser not built in stub mode")

fun engineVersion(): String = "stub"

fun initLogging() {}

fun markdownOpen(source: String): MdDocument = MdDocument(source = source, blocks = emptyList(), focus = null)

fun markdownSetText(source: String, block: UInt, text: String): MdDocument =
    MdDocument(source = source, blocks = emptyList(), focus = block)

fun markdownToggleTask(source: String, block: UInt): MdDocument =
    MdDocument(source = source, blocks = emptyList(), focus = block)

fun markdownAddItem(source: String, block: UInt, text: String): MdDocument =
    MdDocument(source = source, blocks = emptyList(), focus = block)

fun markdownInsertParagraph(source: String, after: UInt?, text: String): MdDocument =
    MdDocument(source = source, blocks = emptyList(), focus = null)

fun markdownRemove(source: String, block: UInt): MdDocument =
    MdDocument(source = source, blocks = emptyList(), focus = null)
