package com.cloudshelf.reader.core.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.cloudshelf.reader.core.rustbridge.ArtefactNativeBridge
import com.cloudshelf.reader.core.rustbridge.gen.AttachmentInfo
import com.cloudshelf.reader.core.rustbridge.gen.CommentInfo
import com.cloudshelf.reader.core.rustbridge.gen.DocumentInfo
import com.cloudshelf.reader.core.rustbridge.gen.MobileException
import com.cloudshelf.reader.core.rustbridge.gen.OutlineEntry
import com.cloudshelf.reader.core.rustbridge.gen.ReadingBlock
import com.cloudshelf.reader.core.rustbridge.gen.TextRange
import com.cloudshelf.reader.core.rustbridge.gen.TileRect
import com.cloudshelf.reader.core.rustbridge.gen.WidgetInfo
import com.cloudshelf.reader.core.rustbridge.toBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Dual-mode PDF backend:
 * 1) Uses the integrated Rust `pdfcraft` engine via [ArtefactNativeBridge] when `libartefact.so` is loaded
 *    (providing full text search, outline, text selection, form widgets, OCR, digital signatures, and PDF page tools).
 * 2) Automatically falls back to Android's platform [PdfRenderer] with Mutex serialization and bounded LRU caching
 *    when running in stub/JVM-only mode (`-Pcloudshelf.skipRust=true`).
 */
class PdfDocumentEngine(
    private val nativeBridge: ArtefactNativeBridge? = null,
    private val stagingDir: File? = null,
) : DocumentEngine {

    override val format: DocumentFormat = DocumentFormat.PDF

    private val nativeActive: Boolean
        get() = nativeBridge?.isNativeAvailable == true && nativeDocId != null

    override val capabilities: DocumentCapabilities
        get() = DocumentCapabilities(
            supportsSearch = nativeActive,
            supportsOutline = nativeActive,
            supportsTextSelection = nativeActive,
            supportsAnnotations = true,
            supportsForms = nativeActive,
            supportsPrint = true,
            supportsExport = true,
            supportsPageOperations = true,
            supportsRotation = true,
            supportsTts = nativeActive,
            supportsOcr = nativeActive,
        )

    private val renderMutex = Mutex()
    private val bitmapCache = BoundedBitmapLruCache()
    private val activePageJobs = ConcurrentHashMap<Int, Job>()
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var descriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private var documentTitle: String = "Document"

    var nativeDocId: ULong? = null
        private set
    var nativeDocInfo: DocumentInfo? = null
        private set
    private var stagedFile: File? = null
    private var ownsStagedFile: Boolean = false

    override val pageCount: Int
        get() = nativeDocInfo?.pages?.size ?: renderer?.pageCount ?: 0

    override suspend fun open(descriptor: ParcelFileDescriptor, titleHint: String) {
        open(descriptor, titleHint, password = null)
    }

    suspend fun open(descriptor: ParcelFileDescriptor, titleHint: String, password: String?) {
        withContext(Dispatchers.IO) {
            renderMutex.withLock {
                closeLocked()
                this@PdfDocumentEngine.descriptor = descriptor
                this@PdfDocumentEngine.documentTitle = titleHint

                var openedNative = false
                if (nativeBridge?.isNativeAvailable == true && stagingDir != null) {
                    val tempFile = File(stagingDir, "cs_native_${UUID.randomUUID()}.pdf")
                    val copied = runCatching {
                        descriptor.dup().use { dup ->
                            ParcelFileDescriptor.AutoCloseInputStream(dup).use { input ->
                                tempFile.outputStream().use { out -> input.copyTo(out) }
                            }
                        }
                        true
                    }.getOrDefault(false)
                    if (copied) {
                        val openRes = nativeBridge.command { session ->
                            session.open(tempFile.absolutePath, password)
                        }
                        openRes.onSuccess { info ->
                            nativeDocInfo = info
                            nativeDocId = info.id
                            stagedFile = tempFile
                            ownsStagedFile = true
                            openedNative = true
                        }.onFailure { err ->
                            tempFile.delete()
                            if (err is MobileException.NeedsPassword || err is MobileException.WrongPassword) {
                                throw err
                            }
                        }
                    }
                }

                if (!openedNative) {
                    try {
                        renderer = PdfRenderer(descriptor)
                    } catch (sec: SecurityException) {
                        throw MobileException.NeedsPassword("This document is password-protected.")
                    }
                }
            }
        }
    }

    suspend fun openFileDirect(file: File, titleHint: String = file.name, password: String? = null): Result<DocumentInfo> =
        withContext(Dispatchers.IO) {
            renderMutex.withLock {
                closeLocked()
                documentTitle = titleHint
                val bridge = nativeBridge
                    ?: return@withLock Result.failure(IllegalStateException("Native bridge not provided"))
                val res = bridge.command { session -> session.open(file.absolutePath, password) }
                res.onSuccess { info ->
                    nativeDocInfo = info
                    nativeDocId = info.id
                    stagedFile = file
                    ownsStagedFile = false
                }
                res
            }
        }

    fun workingFilePath(): String? = nativeDocInfo?.path ?: stagedFile?.absolutePath

    suspend fun refreshNativeInfo(): DocumentInfo? {
        val bridge = nativeBridge ?: return null
        val id = nativeDocId ?: return null
        return bridge.command { it.document(id) }.getOrNull()?.also {
            nativeDocInfo = it
            bitmapCache.clear()
        }
    }

    override suspend fun getMetadata(): DocumentMetadata {
        val info = nativeDocInfo
        return if (info != null) {
            DocumentMetadata(
                title = info.title?.takeIf { it.isNotBlank() } ?: documentTitle,
                author = info.author.orEmpty(),
                format = DocumentFormat.PDF,
                pageCount = info.pages.size,
                creator = info.creator,
                producer = info.producer,
                isPasswordProtected = info.encrypted,
                hasDigitalSignature = info.signed,
            )
        } else {
            DocumentMetadata(
                title = documentTitle,
                format = DocumentFormat.PDF,
                pageCount = pageCount,
            )
        }
    }

    override suspend fun getPageInfo(pageIndex: Int): DocumentPageInfo {
        val info = nativeDocInfo
        if (info != null && info.pages.isNotEmpty()) {
            val safe = pageIndex.coerceIn(0, info.pages.lastIndex)
            val p = info.pages[safe]
            return DocumentPageInfo(
                pageIndex = safe,
                widthPx = p.width.toInt().coerceAtLeast(1),
                heightPx = p.height.toInt().coerceAtLeast(1),
                label = p.label.ifBlank { (safe + 1).toString() },
            )
        }
        return withContext(Dispatchers.Default) {
            renderMutex.withLock {
                val r = renderer ?: throw IllegalStateException("PdfDocumentEngine is not open")
                val safeIndex = pageIndex.coerceIn(0, (r.pageCount - 1).coerceAtLeast(0))
                r.openPage(safeIndex).use { page ->
                    DocumentPageInfo(
                        pageIndex = safeIndex,
                        widthPx = page.width.coerceAtLeast(1),
                        heightPx = page.height.coerceAtLeast(1),
                    )
                }
            }
        }
    }

    override suspend fun renderPage(
        pageIndex: Int,
        targetWidthPx: Int,
        rotationDegrees: Int,
        isThumbnail: Boolean,
    ): Bitmap {
        val normRotation = ((rotationDegrees % 360) + 360) % 360
        val clampedWidth = targetWidthPx.coerceIn(120, if (isThumbnail) 360 else 2048)
        val gen = nativeDocInfo?.generation ?: 0uL
        val cacheKey = "${gen}_${pageIndex}_${clampedWidth}_${normRotation}_${isThumbnail}"
        bitmapCache.get(cacheKey)?.let { return it }

        activePageJobs.remove(pageIndex)?.cancel(CancellationException("Superseded render request"))
        val job = currentCoroutineContext()[Job]
        if (job != null) {
            activePageJobs[pageIndex] = job
        }

        val info = nativeDocInfo
        val docId = nativeDocId
        val bridge = nativeBridge
        val session = bridge?.session
        if (info != null && docId != null && session != null) {
            return withContext(bridge.renders) {
                try {
                    currentCoroutineContext().ensureActive()
                    val pageMeta = info.pages.getOrNull(pageIndex)
                        ?: throw IndexOutOfBoundsException("Page $pageIndex out of bounds")
                    val scale = (clampedWidth.toFloat() / pageMeta.width.coerceAtLeast(1f)).coerceIn(0.15f, 4.0f)
                    val rendered = session.renderPage(docId, pageIndex.toUInt(), scale, null)
                    val base = rendered.toBitmap()
                    val finalBmp = rotateIfNeeded(base, normRotation)
                    bitmapCache.put(cacheKey, finalBmp)
                    finalBmp
                } finally {
                    if (job != null) activePageJobs.remove(pageIndex, job)
                }
            }
        }

        return withContext(Dispatchers.Default) {
            try {
                currentCoroutineContext().ensureActive()
                renderMutex.withLock {
                    currentCoroutineContext().ensureActive()
                    bitmapCache.get(cacheKey)?.let { return@withLock it }
                    val r = renderer ?: throw IllegalStateException("PdfDocumentEngine closed")
                    if (pageIndex < 0 || pageIndex >= r.pageCount) {
                        throw IndexOutOfBoundsException("Page $pageIndex out of range 0..${r.pageCount - 1}")
                    }
                    r.openPage(pageIndex).use { page ->
                        val pw = page.width.coerceAtLeast(1)
                        val ph = page.height.coerceAtLeast(1)
                        val scale = (clampedWidth.toFloat() / pw.toFloat()).coerceIn(0.2f, 2.5f)
                        val outW = (pw * scale).toInt().coerceIn(1, 2048)
                        val outH = (ph * scale).toInt().coerceIn(1, 2048)

                        val baseBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                        Canvas(baseBitmap).drawColor(Color.WHITE)
                        page.render(baseBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                        val finalBitmap = rotateIfNeeded(baseBitmap, normRotation)
                        bitmapCache.put(cacheKey, finalBitmap)
                        finalBitmap
                    }
                }
            } finally {
                if (job != null) {
                    activePageJobs.remove(pageIndex, job)
                }
            }
        }
    }

    suspend fun renderTile(pageIndex: Int, scale: Float, tile: TileRect): Bitmap? {
        val docId = nativeDocId ?: return null
        val bridge = nativeBridge ?: return null
        val session = bridge.session ?: return null
        return withContext(bridge.renders) {
            runCatching { session.renderPage(docId, pageIndex.toUInt(), scale, tile).toBitmap() }.getOrNull()
        }
    }

    override suspend fun extractPageText(pageIndex: Int): String {
        val docId = nativeDocId ?: return ""
        val bridge = nativeBridge ?: return ""
        return bridge.command { it.pagePlainText(docId, pageIndex.toUInt()) }.getOrDefault("")
    }

    suspend fun getReadingBlocks(pageIndex: Int): List<ReadingBlock> {
        val docId = nativeDocId ?: return emptyList()
        val bridge = nativeBridge ?: return emptyList()
        return bridge.command { it.readingBlocks(docId, pageIndex.toUInt()) }.getOrDefault(emptyList())
    }

    override suspend fun search(query: String): List<TextSearchMatch> {
        if (query.isBlank()) return emptyList()
        val docId = nativeDocId ?: return emptyList()
        val bridge = nativeBridge ?: return emptyList()
        val total = pageCount
        val out = mutableListOf<TextSearchMatch>()
        for (page in 0 until total) {
            val hits = bridge.command {
                it.findInPage(docId, page.toUInt(), query, caseSensitive = false, wholeWords = false)
            }.getOrDefault(emptyList())
            hits.forEachIndexed { idx, hit ->
                out.add(TextSearchMatch(pageIndex = page, snippet = hit.context.ifBlank { query }, matchIndexInPage = idx))
            }
            if (out.size >= 400) break
        }
        return out
    }

    override suspend fun getOutline(): List<DocumentOutlineNode> {
        val docId = nativeDocId ?: return emptyList()
        val bridge = nativeBridge ?: return emptyList()
        val entries: List<OutlineEntry> = bridge.command { it.outline(docId) }.getOrDefault(emptyList())
        return entries.mapIndexed { idx, entry ->
            DocumentOutlineNode(
                id = "outline_$idx",
                title = entry.title,
                pageIndex = entry.page?.toInt() ?: 0,
                children = emptyList(),
            )
        }
    }

    override suspend fun getPageLinks(pageIndex: Int): List<DocumentLink> {
        val docId = nativeDocId ?: return emptyList()
        val bridge = nativeBridge ?: return emptyList()
        val info = nativeDocInfo ?: return emptyList()
        val p = info.pages.getOrNull(pageIndex) ?: return emptyList()
        val pw = p.width.coerceAtLeast(1f)
        val ph = p.height.coerceAtLeast(1f)
        val links = bridge.command { it.links(docId, pageIndex.toUInt()) }.getOrDefault(emptyList())
        return links.mapNotNull { link ->
            if (link.rect.size < 4) return@mapNotNull null
            DocumentLink(
                pageIndex = pageIndex,
                leftNorm = (link.rect[0] / pw).coerceIn(0f, 1f),
                topNorm = (link.rect[1] / ph).coerceIn(0f, 1f),
                rightNorm = (link.rect[2] / pw).coerceIn(0f, 1f),
                bottomNorm = (link.rect[3] / ph).coerceIn(0f, 1f),
                destinationPageIndex = link.page?.toInt(),
                externalUrl = link.uri,
            )
        }
    }

    suspend fun selectWordAt(pageIndex: Int, normX: Float, normY: Float): Pair<TextRange, String>? {
        val docId = nativeDocId ?: return null
        val bridge = nativeBridge ?: return null
        val page = nativeDocInfo?.pages?.getOrNull(pageIndex) ?: return null
        val ptX = normX * page.width
        val ptY = normY * page.height
        return bridge.command { session ->
            val range = session.wordAt(docId, pageIndex.toUInt(), ptX, ptY, 12f) ?: return@command null
            val text = session.textOf(docId, range)
            range to text
        }.getOrNull()
    }

    suspend fun getTextRectsNorm(range: TextRange): List<FloatArray> {
        val docId = nativeDocId ?: return emptyList()
        val bridge = nativeBridge ?: return emptyList()
        val page = nativeDocInfo?.pages?.getOrNull(range.page.toInt()) ?: return emptyList()
        val pw = page.width.coerceAtLeast(1f)
        val ph = page.height.coerceAtLeast(1f)
        val raw = bridge.command { it.textRects(docId, range) }.getOrDefault(emptyList())
        return raw.chunked(4).mapNotNull { r ->
            if (r.size < 4) null
            else floatArrayOf(
                (r[0] / pw).coerceIn(0f, 1f),
                (r[1] / ph).coerceIn(0f, 1f),
                (r[2] / pw).coerceIn(0f, 1f),
                (r[3] / ph).coerceIn(0f, 1f),
            )
        }
    }

    suspend fun getFormWidgets(): List<WidgetInfo> {
        val docId = nativeDocId ?: return emptyList()
        val bridge = nativeBridge ?: return emptyList()
        return bridge.command { it.widgets(docId) }.getOrDefault(emptyList())
    }

    suspend fun getComments(): List<CommentInfo> {
        val docId = nativeDocId ?: return emptyList()
        val bridge = nativeBridge ?: return emptyList()
        return bridge.command { it.comments(docId) }.getOrDefault(emptyList())
    }

    suspend fun getAttachments(): List<AttachmentInfo> {
        val docId = nativeDocId ?: return emptyList()
        val bridge = nativeBridge ?: return emptyList()
        return bridge.command { it.attachments(docId) }.getOrDefault(emptyList())
    }

    suspend fun saveAttachmentToFile(index: Int, destFile: File): Result<File> = withContext(Dispatchers.IO) {
        val docId = nativeDocId ?: return@withContext Result.failure(IllegalStateException("Native PDF engine not active"))
        val bridge = nativeBridge ?: return@withContext Result.failure(IllegalStateException("Native bridge unavailable"))
        destFile.parentFile?.mkdirs()
        bridge.command { it.saveAttachment(docId, index.toUInt(), destFile.absolutePath) }.map { destFile }
    }

    suspend fun getDocInfoJson(): Result<JSONObject> {
        val docId = nativeDocId ?: return Result.failure(IllegalStateException("Native PDF engine not active"))
        val bridge = nativeBridge ?: return Result.failure(IllegalStateException("Native bridge unavailable"))
        return bridge.tool("doc_info", mapOf("doc" to docId))
    }

    suspend fun setLayerVisibility(layerOneBased: Int, visible: Boolean): Result<JSONObject> {
        val docId = nativeDocId ?: return Result.failure(IllegalStateException("Native PDF engine not active"))
        val bridge = nativeBridge ?: return Result.failure(IllegalStateException("Native bridge unavailable"))
        return bridge.tool("layer_set", mapOf("doc" to docId, "layer" to layerOneBased, "visible" to visible))
            .onSuccess { refreshNativeInfo() }
    }

    suspend fun setReadingColors(mode: String, textHex: String? = null, bgHex: String? = null): Result<JSONObject> {
        val docId = nativeDocId ?: return Result.failure(IllegalStateException("Native PDF engine not active"))
        val bridge = nativeBridge ?: return Result.failure(IllegalStateException("Native bridge unavailable"))
        val args = buildMap<String, Any?> {
            put("doc", docId)
            put("mode", mode)
            if (mode == "custom") {
                if (!textHex.isNullOrBlank()) put("text", textHex)
                if (!bgHex.isNullOrBlank()) put("background", bgHex)
            }
        }
        return bridge.tool("view_reading_colors", args).onSuccess { bitmapCache.clear() }
    }

    suspend fun setCommentsHidden(hidden: Boolean): Result<JSONObject> {
        val docId = nativeDocId ?: return Result.failure(IllegalStateException("Native PDF engine not active"))
        val bridge = nativeBridge ?: return Result.failure(IllegalStateException("Native bridge unavailable"))
        return bridge.tool("comments_hide", mapOf("doc" to docId, "hidden" to hidden))
            .onSuccess { refreshNativeInfo() }
    }

    suspend fun getGlyphRectNorm(pageIndex: Int, glyphIndex: UInt): FloatArray? {
        val docId = nativeDocId ?: return null
        val bridge = nativeBridge ?: return null
        val page = nativeDocInfo?.pages?.getOrNull(pageIndex) ?: return null
        val rect = bridge.command { it.glyphRect(docId, pageIndex.toUInt(), glyphIndex) }.getOrNull() ?: return null
        if (rect.size < 4) return null
        val pw = page.width.coerceAtLeast(1f)
        val ph = page.height.coerceAtLeast(1f)
        return floatArrayOf(
            (rect[0] / pw).coerceIn(0f, 1f),
            (rect[1] / ph).coerceIn(0f, 1f),
            (rect[2] / pw).coerceIn(0f, 1f),
            (rect[3] / ph).coerceIn(0f, 1f),
        )
    }

    suspend fun runOcrOnDocument(): Result<JSONObject> {
        val docId = nativeDocId ?: return Result.failure(IllegalStateException("Native PDF engine not active"))
        val bridge = nativeBridge ?: return Result.failure(IllegalStateException("Native bridge unavailable"))
        bridge.prepareOcrModels()
        return bridge.tool("ocr_recognize", mapOf("doc" to docId)).onSuccess {
            refreshNativeInfo()
        }
    }

    suspend fun executeTool(name: String, args: Map<String, Any?> = emptyMap()): Result<JSONObject> {
        val docId = nativeDocId ?: return Result.failure(IllegalStateException("Native PDF engine not active"))
        val bridge = nativeBridge ?: return Result.failure(IllegalStateException("Native bridge unavailable"))
        return bridge.tool(name, mapOf("doc" to docId) + args).onSuccess {
            refreshNativeInfo()
        }
    }

    suspend fun trustSignerCertificate(field: String, cacheDir: File): Result<Unit> {
        val docId = nativeDocId ?: return Result.failure(IllegalStateException("Native PDF engine not active"))
        val bridge = nativeBridge ?: return Result.failure(IllegalStateException("Native bridge unavailable"))
        val derBytes = bridge.command { it.signerCertificate(docId, field) }.getOrNull()
            ?: return Result.failure(IllegalStateException("Certificate data not found for $field"))
        val certFile = File(cacheDir, "trusted_${UUID.randomUUID()}.cer")
        withContext(Dispatchers.IO) { certFile.writeBytes(derBytes) }
        return bridge.tool("sign_trust", mapOf("paths" to listOf(certFile.absolutePath))).map { }
    }

    override fun cancelRender(pageIndex: Int) {
        activePageJobs.remove(pageIndex)?.cancel(CancellationException("Cancelled"))
    }

    override fun close() {
        engineScope.cancel()
        activePageJobs.values.forEach { it.cancel() }
        activePageJobs.clear()
        bitmapCache.clear()
        closeLocked()
    }

    private fun closeLocked() {
        val docId = nativeDocId
        val session = nativeBridge?.session
        if (docId != null && session != null) {
            runCatching { session.close(docId, true) }
        }
        nativeDocId = null
        nativeDocInfo = null
        if (ownsStagedFile) {
            runCatching { stagedFile?.delete() }
        }
        stagedFile = null
        ownsStagedFile = false
        runCatching { renderer?.close() }
        runCatching { descriptor?.close() }
        renderer = null
        descriptor = null
    }

    private fun rotateIfNeeded(baseBitmap: Bitmap, normRotation: Int): Bitmap {
        if (normRotation == 0) return baseBitmap
        val matrix = Matrix().apply { postRotate(normRotation.toFloat()) }
        val rotated = Bitmap.createBitmap(baseBitmap, 0, 0, baseBitmap.width, baseBitmap.height, matrix, true)
        if (rotated !== baseBitmap) baseBitmap.recycle()
        return rotated
    }
}
