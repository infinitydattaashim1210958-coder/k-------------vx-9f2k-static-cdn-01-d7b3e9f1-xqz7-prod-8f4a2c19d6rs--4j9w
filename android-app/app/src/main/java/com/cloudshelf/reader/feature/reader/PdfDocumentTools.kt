package com.cloudshelf.reader.feature.reader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.cloudshelf.reader.core.engine.DocumentEngine
import com.cloudshelf.reader.core.rustbridge.ArtefactNativeBridge
import com.cloudshelf.reader.domain.model.AnnotationPayload
import com.cloudshelf.reader.domain.model.AnnotationTool
import com.cloudshelf.reader.domain.model.RenderedAnnotation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Full PDF Document & Page Operations suite combining CloudShelf's Android PdfDocument/PdfRenderer
 * pipelines with Artefact's native Rust `pdfcraft` automation tools when `libartefact.so` is loaded.
 */
object PdfDocumentTools {

    /**
     * Parses a human-friendly 1-based page specification like "1-3, 5, 7-9" into unique 0-based indices.
     */
    fun parsePageRanges(spec: String, totalPages: Int): List<Int> {
        if (totalPages <= 0) return emptyList()
        val trimmed = spec.trim()
        if (trimmed.isBlank()) return (0 until totalPages).toList()
        val result = linkedSetOf<Int>()
        for (part in trimmed.split(",")) {
            val token = part.trim()
            if (token.isEmpty()) continue
            if ('-' in token) {
                val pieces = token.split("-", limit = 2)
                val start = pieces[0].trim().toIntOrNull()?.coerceIn(1, totalPages) ?: continue
                val end = pieces[1].trim().toIntOrNull()?.coerceIn(1, totalPages) ?: continue
                val range = if (start <= end) start..end else start downTo end
                for (p in range) result.add(p - 1)
            } else {
                token.toIntOrNull()?.takeIf { it in 1..totalPages }?.let { result.add(it - 1) }
            }
        }
        return result.toList()
    }

    fun printDocument(
        context: Context,
        jobName: String,
        engine: DocumentEngine
    ) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(jobName)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(engine.pageCount)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                val outPdf = PdfDocument()
                try {
                    for (pageIndex in 0 until engine.pageCount) {
                        if (cancellationSignal?.isCanceled == true) {
                            callback.onWriteCancelled()
                            return
                        }
                        val bmp: Bitmap = runBlocking {
                            engine.renderPage(pageIndex, targetWidthPx = 1240, rotationDegrees = 0)
                        }
                        val pageInfo = PdfDocument.PageInfo.Builder(bmp.width, bmp.height, pageIndex + 1).create()
                        val page = outPdf.startPage(pageInfo)
                        page.canvas.drawBitmap(bmp, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                        outPdf.finishPage(page)
                    }
                    FileOutputStream(destination.fileDescriptor).use { out ->
                        outPdf.writeTo(out)
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                } finally {
                    outPdf.close()
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
    }

    suspend fun exportSelectedPagesToPdf(
        sourceDescriptor: ParcelFileDescriptor,
        pageOrder: List<Int>,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        val outPdf = PdfDocument()
        PdfRenderer(sourceDescriptor).use { renderer ->
            pageOrder.forEachIndexed { outIdx, srcIdx ->
                if (srcIdx in 0 until renderer.pageCount) {
                    renderer.openPage(srcIdx).use { srcPage ->
                        val w = srcPage.width.coerceAtLeast(1)
                        val h = srcPage.height.coerceAtLeast(1)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        srcPage.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        val pageInfo = PdfDocument.PageInfo.Builder(w, h, outIdx + 1).create()
                        val destPage = outPdf.startPage(pageInfo)
                        destPage.canvas.drawBitmap(bmp, 0f, 0f, null)
                        outPdf.finishPage(destPage)
                        bmp.recycle()
                    }
                }
            }
        }
        FileOutputStream(outputFile).use { outPdf.writeTo(it) }
        outPdf.close()
        outputFile
    }

    /**
     * Bakes all vector, highlight, text, popup note, stamp, and image annotations into a new PDF file
     * so shared/exported PDFs display edits accurately in any viewer.
     */
    suspend fun saveAnnotatedPdf(
        engine: DocumentEngine,
        annotations: List<RenderedAnnotation>,
        outputFile: File,
        rotationDegrees: Int = 0
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val outPdf = PdfDocument()
            try {
                for (pageIndex in 0 until engine.pageCount) {
                    val bmp = engine.renderPage(pageIndex, targetWidthPx = 1440, rotationDegrees = rotationDegrees)
                    val pageInfo = PdfDocument.PageInfo.Builder(bmp.width, bmp.height, pageIndex + 1).create()
                    val page = outPdf.startPage(pageInfo)
                    page.canvas.drawBitmap(bmp, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                    drawAnnotationsToCanvas(
                        canvas = page.canvas,
                        width = bmp.width.toFloat(),
                        height = bmp.height.toFloat(),
                        annotations = annotations.filter { it.pageNumber == pageIndex }
                    )
                    outPdf.finishPage(page)
                }
                outputFile.parentFile?.mkdirs()
                FileOutputStream(outputFile).use { outPdf.writeTo(it) }
                outputFile
            } finally {
                outPdf.close()
            }
        }
    }

    suspend fun mergePdfs(
        bridge: ArtefactNativeBridge?,
        inputs: List<File>,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(inputs.size >= 2) { "Select at least two PDF files to merge" }
            if (bridge?.isNativeAvailable == true) {
                val res = bridge.tool(
                    "doc_combine",
                    mapOf(
                        "paths" to inputs.map { it.absolutePath },
                        "out" to outputFile.absolutePath
                    )
                )
                if (res.isSuccess && outputFile.isFile && outputFile.length() > 0) return@runCatching outputFile
            }

            val outPdf = PdfDocument()
            var outPageNumber = 1
            try {
                inputs.forEach { file ->
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer ->
                            for (i in 0 until renderer.pageCount) {
                                renderer.openPage(i).use { page ->
                                    val w = (page.width * 2).coerceIn(240, 1800)
                                    val h = (page.height * 2).coerceIn(240, 2400)
                                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                    Canvas(bmp).drawColor(Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                    val info = PdfDocument.PageInfo.Builder(w, h, outPageNumber++).create()
                                    val outPage = outPdf.startPage(info)
                                    outPage.canvas.drawBitmap(bmp, 0f, 0f, null)
                                    outPdf.finishPage(outPage)
                                    bmp.recycle()
                                }
                            }
                        }
                    }
                }
                outputFile.parentFile?.mkdirs()
                FileOutputStream(outputFile).use { outPdf.writeTo(it) }
                outputFile
            } finally {
                outPdf.close()
            }
        }
    }

    suspend fun extractOrReorderPages(
        bridge: ArtefactNativeBridge?,
        inputFile: File,
        pageOrderZeroBased: List<Int>,
        rotationsBySourcePage: Map<Int, Int> = emptyMap(),
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(pageOrderZeroBased.isNotEmpty()) { "At least one page must be kept" }
            if (bridge?.isNativeAvailable == true && -1 !in pageOrderZeroBased) {
                val opened = bridge.command { it.open(inputFile.absolutePath, null) }.getOrNull()
                if (opened != null) {
                    try {
                        val allZeroRot = rotationsBySourcePage.values.all { it == 0 }
                        if (allZeroRot) {
                            val oneBased = pageOrderZeroBased.map { it + 1 }
                            val res = bridge.tool(
                                "page_extract",
                                mapOf("doc" to opened.id, "pages" to oneBased, "out" to outputFile.absolutePath)
                            )
                            if (res.isSuccess && outputFile.isFile && outputFile.length() > 0) {
                                return@runCatching outputFile
                            }
                        } else {
                            // Apply per-page rotations on a staging copy then extract in order cleanly.
                            val tempRot = File(outputFile.parentFile, ".rot_${System.currentTimeMillis()}.pdf")
                            rotationsBySourcePage.forEach { (pageIdx, deg) ->
                                val norm = ((deg % 360) + 360) % 360
                                if (norm != 0) {
                                    bridge.tool("page_rotate", mapOf("doc" to opened.id, "pages" to listOf(pageIdx + 1), "degrees" to norm))
                                }
                            }
                            val oneBased = pageOrderZeroBased.map { it + 1 }
                            val res = bridge.tool(
                                "page_extract",
                                mapOf("doc" to opened.id, "pages" to oneBased, "out" to outputFile.absolutePath)
                            )
                            tempRot.delete()
                            if (res.isSuccess && outputFile.isFile && outputFile.length() > 0) {
                                return@runCatching outputFile
                            }
                        }
                    } finally {
                        runCatching { bridge.session?.close(opened.id, true) }
                    }
                }
            }

            val outPdf = PdfDocument()
            try {
                ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        pageOrderZeroBased.forEachIndexed { idx, srcPageIdx ->
                            if (srcPageIdx == -1) {
                                // Insert blank A4 page
                                val pageInfo = PdfDocument.PageInfo.Builder(1240, 1754, idx + 1).create()
                                val blank = outPdf.startPage(pageInfo)
                                blank.canvas.drawColor(Color.WHITE)
                                outPdf.finishPage(blank)
                            } else if (srcPageIdx in 0 until renderer.pageCount) {
                                renderer.openPage(srcPageIdx).use { page ->
                                    val w = (page.width * 2).coerceIn(240, 1800)
                                    val h = (page.height * 2).coerceIn(240, 2400)
                                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                    Canvas(bmp).drawColor(Color.WHITE)
                                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                    val rot = ((rotationsBySourcePage[srcPageIdx] ?: 0) % 360 + 360) % 360
                                    val finalBmp = if (rot == 0) bmp else {
                                        val m = Matrix().apply { postRotate(rot.toFloat()) }
                                        Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also {
                                            if (it !== bmp) bmp.recycle()
                                        }
                                    }
                                    val info = PdfDocument.PageInfo.Builder(finalBmp.width, finalBmp.height, idx + 1).create()
                                    val dest = outPdf.startPage(info)
                                    dest.canvas.drawBitmap(finalBmp, 0f, 0f, null)
                                    outPdf.finishPage(dest)
                                    finalBmp.recycle()
                                }
                            }
                        }
                    }
                }
                outputFile.parentFile?.mkdirs()
                FileOutputStream(outputFile).use { outPdf.writeTo(it) }
                outputFile
            } finally {
                outPdf.close()
            }
        }
    }

    suspend fun splitPdfEveryNPages(
        bridge: ArtefactNativeBridge?,
        inputFile: File,
        pagesPerPart: Int,
        outputDir: File,
        baseName: String
    ): Result<List<File>> = withContext(Dispatchers.IO) {
        runCatching {
            val chunk = pagesPerPart.coerceAtLeast(1)
            outputDir.mkdirs()
            if (bridge?.isNativeAvailable == true) {
                val opened = bridge.command { it.open(inputFile.absolutePath, null) }.getOrNull()
                if (opened != null) {
                    try {
                        val beforeSet = outputDir.listFiles()?.map { it.absolutePath }?.toSet().orEmpty()
                        val res = bridge.tool(
                            "doc_split",
                            mapOf("doc" to opened.id, "every" to chunk, "out_dir" to outputDir.absolutePath)
                        )
                        if (res.isSuccess) {
                            val generated = outputDir.listFiles { f ->
                                f.isFile && f.extension.equals("pdf", ignoreCase = true) && f.absolutePath !in beforeSet
                            }?.sortedBy { it.name }.orEmpty()
                            if (generated.isNotEmpty()) return@runCatching generated
                        }
                    } finally {
                        runCatching { bridge.session?.close(opened.id, true) }
                    }
                }
            }
            val totalPages = ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { it.pageCount }
            }
            val files = mutableListOf<File>()
            val chunks = (0 until totalPages).chunked(chunk)
            chunks.forEachIndexed { idx, pages ->
                val out = File(outputDir, "${baseName}_part_${idx + 1}.pdf")
                extractOrReorderPages(bridge, inputFile, pages, emptyMap(), out).getOrThrow()
                files.add(out)
            }
            files
        }
    }

    suspend fun cropPages(
        inputFile: File,
        pagesZeroBased: List<Int>,
        leftMarginFrac: Float,
        topMarginFrac: Float,
        rightMarginFrac: Float,
        bottomMarginFrac: Float,
        outputFile: File,
        bridge: ArtefactNativeBridge? = null
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val l = leftMarginFrac.coerceIn(0f, 0.4f)
            val t = topMarginFrac.coerceIn(0f, 0.4f)
            val r = rightMarginFrac.coerceIn(0f, 0.4f)
            val b = bottomMarginFrac.coerceIn(0f, 0.4f)
            if (bridge?.isNativeAvailable == true) {
                val opened = bridge.command { it.open(inputFile.absolutePath, null) }.getOrNull()
                if (opened != null) {
                    try {
                        val targetIndices = if (pagesZeroBased.isEmpty()) opened.pages.indices.toList() else pagesZeroBased
                        val firstPage = opened.pages.getOrNull(targetIndices.firstOrNull() ?: 0)
                        if (firstPage != null) {
                            // PDF margins in page_set_box are [left, bottom, right, top] in points.
                            val margins = listOf(
                                (firstPage.width * l).toDouble(),
                                (firstPage.height * b).toDouble(),
                                (firstPage.width * r).toDouble(),
                                (firstPage.height * t).toDouble()
                            )
                            val args = buildMap<String, Any?> {
                                put("doc", opened.id)
                                put("box", "crop")
                                put("margins", margins)
                                if (pagesZeroBased.isNotEmpty()) put("pages", pagesZeroBased.map { it + 1 })
                            }
                            bridge.tool("page_set_box", args).getOrThrow()
                            bridge.tool("doc_save", mapOf("doc" to opened.id, "path" to outputFile.absolutePath, "full" to true)).getOrThrow()
                            if (outputFile.isFile && outputFile.length() > 0) return@runCatching outputFile
                        }
                    } finally {
                        runCatching { bridge.session?.close(opened.id, true) }
                    }
                }
            }
            val targets = pagesZeroBased.toSet()
            val outPdf = PdfDocument()
            try {
                ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        for (i in 0 until renderer.pageCount) {
                            renderer.openPage(i).use { page ->
                                val w = (page.width * 2).coerceIn(240, 1800)
                                val h = (page.height * 2).coerceIn(240, 2400)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                Canvas(bmp).drawColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                val finalBmp = if (targets.isEmpty() || i in targets) {
                                    val cx = (w * l).toInt()
                                    val cy = (h * t).toInt()
                                    val cw = (w * (1f - l - r)).toInt().coerceAtLeast(32)
                                    val ch = (h * (1f - t - b)).toInt().coerceAtLeast(32)
                                    Bitmap.createBitmap(bmp, cx, cy, cw, ch).also {
                                        if (it !== bmp) bmp.recycle()
                                    }
                                } else {
                                    bmp
                                }
                                val info = PdfDocument.PageInfo.Builder(finalBmp.width, finalBmp.height, i + 1).create()
                                val dest = outPdf.startPage(info)
                                dest.canvas.drawBitmap(finalBmp, 0f, 0f, null)
                                outPdf.finishPage(dest)
                                finalBmp.recycle()
                            }
                        }
                    }
                }
                FileOutputStream(outputFile).use { outPdf.writeTo(it) }
                outputFile
            } finally {
                outPdf.close()
            }
        }
    }

    suspend fun compressPdf(
        bridge: ArtefactNativeBridge?,
        inputFile: File,
        jpegQuality: Int,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (bridge?.isNativeAvailable == true) {
                val opened = bridge.command { it.open(inputFile.absolutePath, null) }.getOrNull()
                if (opened != null) {
                    try {
                        bridge.tool("doc_optimize", mapOf("doc" to opened.id)).getOrThrow()
                        bridge.tool("doc_save", mapOf("doc" to opened.id, "path" to outputFile.absolutePath)).getOrThrow()
                        if (outputFile.isFile && outputFile.length() > 0) return@runCatching outputFile
                    } finally {
                        runCatching { bridge.session?.close(opened.id, true) }
                    }
                }
            }
            val quality = jpegQuality.coerceIn(25, 95)
            val outPdf = PdfDocument()
            try {
                ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        for (i in 0 until renderer.pageCount) {
                            renderer.openPage(i).use { page ->
                                val w = page.width.coerceIn(480, 1200)
                                val h = (page.height.toFloat() / page.width.coerceAtLeast(1) * w).toInt().coerceAtLeast(100)
                                val raw = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                Canvas(raw).drawColor(Color.WHITE)
                                page.render(raw, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                val stream = ByteArrayOutputStream()
                                raw.compress(Bitmap.CompressFormat.JPEG, quality, stream)
                                raw.recycle()
                                val compressed = BitmapFactory.decodeByteArray(stream.toByteArray(), 0, stream.size())
                                val info = PdfDocument.PageInfo.Builder(compressed.width, compressed.height, i + 1).create()
                                val dest = outPdf.startPage(info)
                                dest.canvas.drawBitmap(compressed, 0f, 0f, null)
                                outPdf.finishPage(dest)
                                compressed.recycle()
                            }
                        }
                    }
                }
                FileOutputStream(outputFile).use { outPdf.writeTo(it) }
                outputFile
            } finally {
                outPdf.close()
            }
        }
    }

    suspend fun exportPagesAsImages(
        inputFile: File,
        pagesZeroBased: List<Int>,
        outputDir: File,
        baseName: String
    ): Result<List<File>> = withContext(Dispatchers.IO) {
        runCatching {
            outputDir.mkdirs()
            val outFiles = mutableListOf<File>()
            ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val targets = if (pagesZeroBased.isEmpty()) (0 until renderer.pageCount).toList() else pagesZeroBased
                    targets.forEach { idx ->
                        if (idx in 0 until renderer.pageCount) {
                            renderer.openPage(idx).use { page ->
                                val w = (page.width * 2).coerceIn(480, 2048)
                                val h = (page.height * 2).coerceIn(480, 2600)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                Canvas(bmp).drawColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                                val out = File(outputDir, "${baseName}_page_${idx + 1}.png")
                                FileOutputStream(out).use { fos -> bmp.compress(Bitmap.CompressFormat.PNG, 95, fos) }
                                bmp.recycle()
                                outFiles.add(out)
                            }
                        }
                    }
                }
            }
            outFiles
        }
    }

    suspend fun createPdfFromImages(
        bridge: ArtefactNativeBridge?,
        imageFiles: List<File>,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(imageFiles.isNotEmpty()) { "Select at least one image" }
            if (bridge?.isNativeAvailable == true) {
                val created = bridge.tool(
                    "doc_create",
                    mapOf(
                        "from" to "images",
                        "paths" to imageFiles.map { it.absolutePath }
                    )
                ).getOrNull()
                val docId = created?.optLong("doc", -1L)?.takeIf { it > 0 }?.toULong()
                if (docId != null) {
                    try {
                        outputFile.parentFile?.mkdirs()
                        val saveRes = bridge.tool(
                            "doc_save",
                            mapOf("doc" to docId, "path" to outputFile.absolutePath, "full" to true)
                        )
                        if (saveRes.isSuccess && outputFile.isFile && outputFile.length() > 0) {
                            return@runCatching outputFile
                        }
                    } finally {
                        runCatching { bridge.session?.close(docId, true) }
                    }
                }
            }
            val outPdf = PdfDocument()
            try {
                imageFiles.forEachIndexed { idx, imgFile ->
                    val bmp = BitmapFactory.decodeFile(imgFile.absolutePath) ?: return@forEachIndexed
                    val info = PdfDocument.PageInfo.Builder(bmp.width.coerceAtLeast(1), bmp.height.coerceAtLeast(1), idx + 1).create()
                    val page = outPdf.startPage(info)
                    page.canvas.drawBitmap(bmp, 0f, 0f, null)
                    outPdf.finishPage(page)
                    bmp.recycle()
                }
                outputFile.parentFile?.mkdirs()
                FileOutputStream(outputFile).use { outPdf.writeTo(it) }
                outputFile
            } finally {
                outPdf.close()
            }
        }
    }

    suspend fun createPdfFromText(
        title: String,
        bodyText: String,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val pageW = 1240
            val pageH = 1754
            val margin = 96
            val contentW = pageW - margin * 2
            val outPdf = PdfDocument()
            try {
                val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#0F172A")
                    textSize = 36f
                    isFakeBoldText = true
                }
                val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#1E293B")
                    textSize = 24f
                }
                val combined = if (title.isNotBlank()) "$title\n\n$bodyText" else bodyText
                val fullLayout = StaticLayout.Builder.obtain(combined, 0, combined.length, bodyPaint, contentW)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(6f, 1.15f)
                    .build()

                var pageNumber = 1
                var startLine = 0
                val maxTextHeight = pageH - margin * 2
                while (startLine < fullLayout.lineCount) {
                    val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, pageNumber++).create()
                    val page = outPdf.startPage(pageInfo)
                    page.canvas.drawColor(Color.WHITE)

                    var endLine = startLine
                    val topOffset = fullLayout.getLineTop(startLine)
                    while (endLine < fullLayout.lineCount && fullLayout.getLineBottom(endLine) - topOffset <= maxTextHeight) {
                        endLine++
                    }
                    if (endLine == startLine) endLine++
                    val startChar = fullLayout.getLineStart(startLine)
                    val endChar = fullLayout.getLineEnd(endLine - 1)
                    val sliceText = combined.substring(startChar, endChar)
                    val paintToUse = if (startLine == 0 && title.isNotBlank()) bodyPaint else bodyPaint
                    val sliceLayout = StaticLayout.Builder.obtain(sliceText, 0, sliceText.length, paintToUse, contentW)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .setLineSpacing(6f, 1.15f)
                        .build()
                    page.canvas.save()
                    page.canvas.translate(margin.toFloat(), margin.toFloat())
                    sliceLayout.draw(page.canvas)
                    page.canvas.restore()
                    if (pageNumber == 2 && title.isNotBlank()) {
                        // Title already included; ensure subtitle polish via top rule
                        val rulePaint = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 2f }
                        page.canvas.drawLine(margin.toFloat(), margin - 18f, (pageW - margin).toFloat(), margin - 18f, rulePaint)
                        titlePaint.textSize = 18f
                    }
                    outPdf.finishPage(page)
                    startLine = endLine
                }
                outputFile.parentFile?.mkdirs()
                FileOutputStream(outputFile).use { outPdf.writeTo(it) }
                outputFile
            } finally {
                outPdf.close()
            }
        }
    }

    suspend fun protectPdf(
        bridge: ArtefactNativeBridge,
        inputFile: File,
        userPassword: String,
        ownerPassword: String,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) {
            return@withContext Result.failure(IllegalStateException("Native PDF encryption requires libartefact.so"))
        }
        runCatching {
            val opened = bridge.command { it.open(inputFile.absolutePath, null) }.getOrThrow()
            try {
                val protectArgs = buildMap<String, Any?> {
                    put("doc", opened.id)
                    if (userPassword.isNotBlank()) put("open_password", userPassword)
                    if (ownerPassword.isNotBlank()) put("permissions_password", ownerPassword)
                }
                bridge.tool("doc_protect", protectArgs).getOrThrow()
                bridge.tool("doc_save", mapOf("doc" to opened.id, "path" to outputFile.absolutePath, "full" to true)).getOrThrow()
                outputFile
            } finally {
                runCatching { bridge.session?.close(opened.id, true) }
            }
        }
    }

    suspend fun unlockPdf(
        bridge: ArtefactNativeBridge,
        inputFile: File,
        currentPassword: String,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) {
            return@withContext Result.failure(IllegalStateException("Native PDF decryption requires libartefact.so"))
        }
        runCatching {
            val opened = bridge.command { it.open(inputFile.absolutePath, currentPassword) }.getOrThrow()
            try {
                bridge.tool("doc_unprotect", mapOf("doc" to opened.id)).getOrThrow()
                bridge.tool("doc_save", mapOf("doc" to opened.id, "path" to outputFile.absolutePath, "full" to true)).getOrThrow()
                outputFile
            } finally {
                runCatching { bridge.session?.close(opened.id, true) }
            }
        }
    }

    suspend fun exportToOffice(
        bridge: ArtefactNativeBridge,
        inputFile: File,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) {
            return@withContext Result.failure(IllegalStateException("Exporting PDF to Office/HTML/RTF requires libartefact.so"))
        }
        runCatching {
            val opened = bridge.command { it.open(inputFile.absolutePath, null) }.getOrThrow()
            try {
                outputFile.parentFile?.mkdirs()
                bridge.tool("doc_export_office", mapOf("doc" to opened.id, "path" to outputFile.absolutePath)).getOrThrow()
                outputFile
            } finally {
                runCatching { bridge.session?.close(opened.id, true) }
            }
        }
    }

    suspend fun createPdfFromOffice(
        bridge: ArtefactNativeBridge,
        inputFile: File,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) {
            return@withContext Result.failure(IllegalStateException("Converting Office files to PDF requires libartefact.so"))
        }
        runCatching {
            val res = bridge.tool("doc_create", mapOf("from" to "office", "path" to inputFile.absolutePath)).getOrThrow()
            val newDocId = res.optLong("doc", -1L).takeIf { it > 0 }?.toULong()
                ?: error("Native engine did not return created document id")
            try {
                outputFile.parentFile?.mkdirs()
                bridge.tool("doc_save", mapOf("doc" to newDocId, "path" to outputFile.absolutePath, "full" to true)).getOrThrow()
                outputFile
            } finally {
                runCatching { bridge.session?.close(newDocId, true) }
            }
        }
    }

    suspend fun watermarkPdf(
        bridge: ArtefactNativeBridge,
        inputFile: File,
        text: String,
        opacity: Double = 0.45,
        rotationDeg: Double = 45.0,
        behind: Boolean = false,
        colorHex: String = "#64748B",
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) {
            return@withContext Result.failure(IllegalStateException("Watermarking PDFs requires libartefact.so"))
        }
        runCatching {
            val opened = bridge.command { it.open(inputFile.absolutePath, null) }.getOrThrow()
            try {
                bridge.tool(
                    "doc_watermark",
                    mapOf(
                        "doc" to opened.id,
                        "text" to text,
                        "opacity" to opacity.coerceIn(0.05, 1.0),
                        "rotation" to rotationDeg,
                        "behind" to behind,
                        "color" to colorHex
                    )
                ).getOrThrow()
                bridge.tool("doc_save", mapOf("doc" to opened.id, "path" to outputFile.absolutePath, "full" to true)).getOrThrow()
                outputFile
            } finally {
                runCatching { bridge.session?.close(opened.id, true) }
            }
        }
    }

    suspend fun headerFooterPdf(
        bridge: ArtefactNativeBridge,
        inputFile: File,
        headerLeft: String = "",
        headerCenter: String = "",
        headerRight: String = "",
        footerLeft: String = "",
        footerCenter: String = "<<Page 1 of n>>",
        footerRight: String = "",
        shrinkContent: Boolean = true,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) {
            return@withContext Result.failure(IllegalStateException("Adding headers & footers requires libartefact.so"))
        }
        runCatching {
            val opened = bridge.command { it.open(inputFile.absolutePath, null) }.getOrThrow()
            try {
                val args = buildMap<String, Any?> {
                    put("doc", opened.id)
                    if (headerLeft.isNotBlank()) put("header_left", headerLeft)
                    if (headerCenter.isNotBlank()) put("header_center", headerCenter)
                    if (headerRight.isNotBlank()) put("header_right", headerRight)
                    if (footerLeft.isNotBlank()) put("footer_left", footerLeft)
                    if (footerCenter.isNotBlank()) put("footer_center", footerCenter)
                    if (footerRight.isNotBlank()) put("footer_right", footerRight)
                    put("shrink", shrinkContent)
                }
                bridge.tool("doc_header_footer", args).getOrThrow()
                bridge.tool("doc_save", mapOf("doc" to opened.id, "path" to outputFile.absolutePath, "full" to true)).getOrThrow()
                outputFile
            } finally {
                runCatching { bridge.session?.close(opened.id, true) }
            }
        }
    }

    suspend fun pageNumberPdf(
        bridge: ArtefactNativeBridge,
        inputFile: File,
        fromPageOneBased: Int,
        toPageOneBased: Int,
        style: String = "decimal",
        prefix: String = "",
        startNumber: Int = 1,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) {
            return@withContext Result.failure(IllegalStateException("Page numbering requires libartefact.so"))
        }
        runCatching {
            val opened = bridge.command { it.open(inputFile.absolutePath, null) }.getOrThrow()
            try {
                val args = buildMap<String, Any?> {
                    put("doc", opened.id)
                    put("from", fromPageOneBased.coerceAtLeast(1))
                    put("to", toPageOneBased.coerceAtLeast(fromPageOneBased.coerceAtLeast(1)))
                    put("style", style)
                    if (prefix.isNotBlank()) put("prefix", prefix)
                    put("start", startNumber.coerceAtLeast(1))
                }
                bridge.tool("page_number", args).getOrThrow()
                bridge.tool("doc_save", mapOf("doc" to opened.id, "path" to outputFile.absolutePath, "full" to true)).getOrThrow()
                outputFile
            } finally {
                runCatching { bridge.session?.close(opened.id, true) }
            }
        }
    }

    suspend fun flattenPdf(
        bridge: ArtefactNativeBridge,
        inputFile: File,
        flattenComments: Boolean = true,
        flattenFields: Boolean = true,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) {
            return@withContext Result.failure(IllegalStateException("Flattening PDF requires libartefact.so"))
        }
        runCatching {
            val opened = bridge.command { it.open(inputFile.absolutePath, null) }.getOrThrow()
            try {
                bridge.tool(
                    "doc_flatten",
                    mapOf("doc" to opened.id, "comments" to flattenComments, "fields" to flattenFields)
                ).getOrThrow()
                bridge.tool("doc_save", mapOf("doc" to opened.id, "path" to outputFile.absolutePath, "full" to true)).getOrThrow()
                outputFile
            } finally {
                runCatching { bridge.session?.close(opened.id, true) }
            }
        }
    }

    suspend fun inspectHiddenInfo(
        bridge: ArtefactNativeBridge,
        inputFile: File
    ): Result<org.json.JSONObject> = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) {
            return@withContext Result.failure(IllegalStateException("Inspecting hidden info requires libartefact.so"))
        }
        runCatching {
            val opened = bridge.command { it.open(inputFile.absolutePath, null) }.getOrThrow()
            try {
                bridge.tool("doc_hidden_info", mapOf("doc" to opened.id)).getOrThrow()
            } finally {
                runCatching { bridge.session?.close(opened.id, true) }
            }
        }
    }

    suspend fun removeHiddenInfo(
        bridge: ArtefactNativeBridge,
        inputFile: File,
        categories: List<String> = emptyList(),
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) {
            return@withContext Result.failure(IllegalStateException("Sanitizing PDF requires libartefact.so"))
        }
        runCatching {
            val opened = bridge.command { it.open(inputFile.absolutePath, null) }.getOrThrow()
            try {
                val args = buildMap<String, Any?> {
                    put("doc", opened.id)
                    if (categories.isNotEmpty()) put("categories", categories)
                }
                bridge.tool("doc_remove_hidden", args).getOrThrow()
                bridge.tool("doc_save", mapOf("doc" to opened.id, "path" to outputFile.absolutePath, "full" to true)).getOrThrow()
                outputFile
            } finally {
                runCatching { bridge.session?.close(opened.id, true) }
            }
        }
    }

    suspend fun auditRedactions(
        bridge: ArtefactNativeBridge,
        inputFile: File
    ): Result<org.json.JSONObject> = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) {
            return@withContext Result.failure(IllegalStateException("Auditing redactions requires libartefact.so"))
        }
        runCatching {
            val opened = bridge.command { it.open(inputFile.absolutePath, null) }.getOrThrow()
            try {
                bridge.tool("doc_audit_redactions", mapOf("doc" to opened.id)).getOrThrow()
            } finally {
                runCatching { bridge.session?.close(opened.id, true) }
            }
        }
    }

    suspend fun redactPdf(
        bridge: ArtefactNativeBridge,
        inputFile: File,
        query: String? = null,
        pattern: String? = null,
        overlay: String? = null,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) {
            return@withContext Result.failure(IllegalStateException("Permanent PDF redaction requires libartefact.so"))
        }
        runCatching {
            val opened = bridge.command { it.open(inputFile.absolutePath, null) }.getOrThrow()
            try {
                val markArgs = buildMap<String, Any?> {
                    put("doc", opened.id)
                    if (!query.isNullOrBlank()) put("find", query)
                    if (!pattern.isNullOrBlank()) put("pattern", pattern)
                    if (!overlay.isNullOrBlank()) put("overlay", overlay)
                }
                bridge.tool("redact_mark", markArgs).getOrThrow()
                bridge.tool("redact_apply", mapOf("doc" to opened.id)).getOrThrow()
                bridge.tool("doc_save", mapOf("doc" to opened.id, "path" to outputFile.absolutePath, "full" to true)).getOrThrow()
                outputFile
            } finally {
                runCatching { bridge.session?.close(opened.id, true) }
            }
        }
    }

    data class PdfCompareOutput(
        val summary: org.json.JSONObject,
        val markedPdf: File?,
        val reportPdf: File?
    )

    suspend fun comparePdfs(
        bridge: ArtefactNativeBridge,
        newerFile: File,
        olderFile: File,
        markedPdfOut: File,
        reportPdfOut: File
    ): Result<PdfCompareOutput> = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) {
            return@withContext Result.failure(IllegalStateException("PDF Compare requires libartefact.so"))
        }
        runCatching {
            val newer = bridge.command { it.open(newerFile.absolutePath, null) }.getOrThrow()
            val older = bridge.command { it.open(olderFile.absolutePath, null) }.getOrThrow()
            try {
                val summary = bridge.tool(
                    "doc_compare",
                    mapOf("doc" to newer.id, "other" to older.id, "visual" to true)
                ).getOrThrow()
                val reportRes = bridge.tool(
                    "doc_compare_report",
                    mapOf("doc" to newer.id, "other" to older.id, "path" to reportPdfOut.absolutePath)
                )
                val markRes = bridge.tool("doc_compare_mark", mapOf("doc" to newer.id, "other" to older.id))
                var savedMarked: File? = null
                if (markRes.isSuccess) {
                    val saveRes = bridge.tool(
                        "doc_save",
                        mapOf("doc" to newer.id, "path" to markedPdfOut.absolutePath, "full" to true)
                    )
                    if (saveRes.isSuccess && markedPdfOut.isFile) savedMarked = markedPdfOut
                }
                PdfCompareOutput(
                    summary = summary,
                    markedPdf = savedMarked,
                    reportPdf = if (reportRes.isSuccess && reportPdfOut.isFile) reportPdfOut else null
                )
            } finally {
                runCatching { bridge.session?.close(older.id, true) }
                runCatching { bridge.session?.close(newer.id, true) }
            }
        }
    }

    suspend fun detectDocumentCorners(
        bridge: ArtefactNativeBridge,
        imagePath: String
    ): List<Float>? = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) return@withContext null
        val res = bridge.tool("photo_find_document", mapOf("path" to imagePath)).getOrNull() ?: return@withContext null
        if (!res.optBoolean("found", false)) return@withContext null
        val arr = res.optJSONArray("corners") ?: return@withContext null
        if (arr.length() < 8) return@withContext null
        List(8) { idx -> arr.optDouble(idx, 0.0).toFloat() }
    }

    suspend fun ocrFile(
        bridge: ArtefactNativeBridge,
        inputFile: File,
        skipTextPages: Boolean = true,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        if (!bridge.isNativeAvailable) {
            return@withContext Result.failure(IllegalStateException("OCR text recognition requires libartefact.so"))
        }
        runCatching {
            bridge.prepareOcrModels()
            val opened = bridge.command { it.open(inputFile.absolutePath, null) }.getOrThrow()
            try {
                bridge.tool(
                    "ocr_recognize",
                    mapOf("doc" to opened.id, "skip_text_pages" to skipTextPages)
                ).getOrThrow()
                bridge.tool(
                    "doc_save",
                    mapOf("doc" to opened.id, "path" to outputFile.absolutePath, "full" to true)
                ).getOrThrow()
                outputFile
            } finally {
                runCatching { bridge.session?.close(opened.id, true) }
            }
        }
    }

    data class ScanPageInput(
        val imageFile: File,
        val cornersNormalized: FloatArray
    )

    suspend fun renderScanPreview(
        bridge: ArtefactNativeBridge?,
        imageFile: File,
        cornersNormalized: FloatArray,
        mode: String,
        level: Int,
        maxSidePx: Int = 960
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (bridge?.isNativeAvailable == true) {
            val created = bridge.tool(
                "doc_create",
                mapOf("from" to "images", "paths" to listOf(imageFile.absolutePath))
            ).getOrNull()
            val docId = created?.optLong("doc", -1L)?.takeIf { it > 0 }?.toULong()
            if (docId != null) {
                try {
                    val info = bridge.tool("doc_info", mapOf("doc" to docId)).getOrNull()
                    val first = info?.optJSONArray("pages")?.optJSONObject(0)
                    val w = first?.optDouble("width", 0.0) ?: 0.0
                    val h = first?.optDouble("height", 0.0) ?: 0.0
                    if (w > 0 && h > 0) {
                        val whole = cornersNormalized.contentEquals(floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f))
                        if (!whole || mode != "original") {
                            val cornersPts = cornersNormalized.mapIndexed { k, v ->
                                v * if (k % 2 == 0) w else h
                            }
                            bridge.tool(
                                "page_enhance_camera",
                                mapOf(
                                    "doc" to docId,
                                    "page" to 1,
                                    "corners" to cornersPts,
                                    "mode" to mode,
                                    "level" to level.coerceIn(0, 100)
                                )
                            )
                        }
                        val updatedInfo = bridge.tool("doc_info", mapOf("doc" to docId)).getOrNull()
                        val uw = updatedInfo?.optJSONArray("pages")?.optJSONObject(0)?.optDouble("width", w)?.toFloat() ?: w.toFloat()
                        val uh = updatedInfo?.optJSONArray("pages")?.optJSONObject(0)?.optDouble("height", h)?.toFloat() ?: h.toFloat()
                        val scale = (maxSidePx / max(uw, uh).coerceAtLeast(1f)).coerceIn(0.15f, 3f)
                        val rendered = bridge.command { it.renderPage(docId, 0u, scale, null) }.getOrNull()
                        if (rendered != null && rendered.width > 0u && rendered.height > 0u) {
                            val bmp = Bitmap.createBitmap(rendered.width.toInt(), rendered.height.toInt(), Bitmap.Config.ARGB_8888)
                            bmp.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(rendered.rgba))
                            return@withContext bmp
                        }
                    }
                } finally {
                    runCatching { bridge.session?.close(docId, true) }
                }
            }
        }
        // Fallback Android perspective warp + enhancement when libartefact.so is absent
        val raw = decodeSampledBitmap(imageFile, maxSidePx) ?: return@withContext null
        val warped = warpPerspectiveAndroid(raw, cornersNormalized)
        if (warped !== raw) raw.recycle()
        val enhanced = applyScanColorFilterAndroid(warped, mode, level)
        if (enhanced !== warped) warped.recycle()
        enhanced
    }

    suspend fun saveScannedPdf(
        bridge: ArtefactNativeBridge?,
        pages: List<ScanPageInput>,
        mode: String,
        level: Int,
        title: String,
        runOcr: Boolean,
        outputFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(pages.isNotEmpty()) { "Add at least one scanned page" }
            if (bridge?.isNativeAvailable == true) {
                val created = bridge.tool(
                    "doc_create",
                    mapOf("from" to "images", "paths" to pages.map { it.imageFile.absolutePath })
                ).getOrNull()
                val docId = created?.optLong("doc", -1L)?.takeIf { it > 0 }?.toULong()
                if (docId != null) {
                    try {
                        val sizes = bridge.tool("doc_info", mapOf("doc" to docId)).getOrNull()?.optJSONArray("pages")
                        val whole = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
                        pages.forEachIndexed { idx, p ->
                            if (!(p.cornersNormalized.contentEquals(whole) && mode == "original")) {
                                val sizeObj = sizes?.optJSONObject(idx)
                                if (sizeObj != null) {
                                    val w = sizeObj.optDouble("width")
                                    val h = sizeObj.optDouble("height")
                                    val cornersPts = p.cornersNormalized.mapIndexed { k, v -> v * if (k % 2 == 0) w else h }
                                    bridge.tool(
                                        "page_enhance_camera",
                                        mapOf(
                                            "doc" to docId,
                                            "page" to idx + 1,
                                            "corners" to cornersPts,
                                            "mode" to mode,
                                            "level" to level.coerceIn(0, 100)
                                        )
                                    )
                                }
                            }
                        }
                        if (runOcr) {
                            bridge.prepareOcrModels()
                            val avail = bridge.tool("ocr_status").getOrNull()?.optBoolean("available", false) == true
                            if (avail) {
                                bridge.tool("ocr_recognize", mapOf("doc" to docId, "skip_text_pages" to false))
                            }
                        }
                        if (title.isNotBlank()) {
                            bridge.tool("doc_set_info", mapOf("doc" to docId, "key" to "Title", "value" to title))
                        }
                        outputFile.parentFile?.mkdirs()
                        val saveRes = bridge.tool(
                            "doc_save",
                            mapOf("doc" to docId, "path" to outputFile.absolutePath, "full" to true)
                        )
                        if (saveRes.isSuccess && outputFile.isFile && outputFile.length() > 0) {
                            return@runCatching outputFile
                        }
                    } finally {
                        runCatching { bridge.session?.close(docId, true) }
                    }
                }
            }

            // Android fallback pipeline with perspective warp + tonal enhancement
            val outPdf = PdfDocument()
            try {
                pages.forEachIndexed { idx, pageInput ->
                    val raw = decodeSampledBitmap(pageInput.imageFile, 2200) ?: return@forEachIndexed
                    val warped = warpPerspectiveAndroid(raw, pageInput.cornersNormalized)
                    if (warped !== raw) raw.recycle()
                    val filtered = applyScanColorFilterAndroid(warped, mode, level)
                    if (filtered !== warped) warped.recycle()
                    val info = PdfDocument.PageInfo.Builder(
                        filtered.width.coerceAtLeast(1),
                        filtered.height.coerceAtLeast(1),
                        idx + 1
                    ).create()
                    val pdfPage = outPdf.startPage(info)
                    pdfPage.canvas.drawBitmap(filtered, 0f, 0f, null)
                    outPdf.finishPage(pdfPage)
                    filtered.recycle()
                }
                outputFile.parentFile?.mkdirs()
                FileOutputStream(outputFile).use { outPdf.writeTo(it) }
                outputFile
            } finally {
                outPdf.close()
            }
        }
    }

    private fun decodeSampledBitmap(file: File, maxSide: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        val longest = max(opts.outWidth, opts.outHeight)
        if (longest <= 0) return null
        var sample = 1
        while (longest / (sample * 2) >= maxSide) sample *= 2
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    }

    private fun warpPerspectiveAndroid(src: Bitmap, corners: FloatArray): Bitmap {
        if (corners.size != 8) return src
        val whole = floatArrayOf(0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f)
        if (corners.contentEquals(whole)) return src
        val w = src.width.toFloat()
        val h = src.height.toFloat()
        val sx0 = corners[0] * w; val sy0 = corners[1] * h
        val sx1 = corners[2] * w; val sy1 = corners[3] * h
        val sx2 = corners[4] * w; val sy2 = corners[5] * h
        val sx3 = corners[6] * w; val sy3 = corners[7] * h
        val topW = hypot(sx1 - sx0, sy1 - sy0)
        val botW = hypot(sx2 - sx3, sy2 - sy3)
        val leftH = hypot(sx3 - sx0, sy3 - sy0)
        val rightH = hypot(sx2 - sx1, sy2 - sy1)
        val dstW = max(topW, botW).roundToInt().coerceIn(64, 2400)
        val dstH = max(leftH, rightH).roundToInt().coerceIn(64, 3200)
        val srcPts = floatArrayOf(sx0, sy0, sx1, sy1, sx2, sy2, sx3, sy3)
        val dstPts = floatArrayOf(0f, 0f, dstW.toFloat(), 0f, dstW.toFloat(), dstH.toFloat(), 0f, dstH.toFloat())
        val matrix = Matrix()
        if (!matrix.setPolyToPoly(srcPts, 0, dstPts, 0, 4)) return src
        val out = Bitmap.createBitmap(dstW, dstH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(src, matrix, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    private fun applyScanColorFilterAndroid(src: Bitmap, mode: String, level: Int): Bitmap {
        if (mode == "original") return src
        val strength = (level / 100f).coerceIn(0f, 1f)
        val cm = ColorMatrix()
        when (mode) {
            "greyscale" -> {
                cm.setSaturation(0f)
                val contrast = 1f + strength * 0.45f
                val translate = (-0.5f * contrast + 0.5f) * 255f
                cm.postConcat(ColorMatrix(floatArrayOf(
                    contrast, 0f, 0f, 0f, translate,
                    0f, contrast, 0f, 0f, translate,
                    0f, 0f, contrast, 0f, translate,
                    0f, 0f, 0f, 1f, 0f
                )))
            }
            "bw" -> {
                cm.setSaturation(0f)
                val contrast = 2.2f + strength * 1.4f
                val translate = (-0.5f * contrast + 0.5f) * 255f + 22f
                cm.postConcat(ColorMatrix(floatArrayOf(
                    contrast, 0f, 0f, 0f, translate,
                    0f, contrast, 0f, 0f, translate,
                    0f, 0f, contrast, 0f, translate,
                    0f, 0f, 0f, 1f, 0f
                )))
            }
            else -> {
                val contrast = 1.08f + strength * 0.35f
                val translate = (-0.5f * contrast + 0.5f) * 255f + 8f * strength
                cm.set(floatArrayOf(
                    contrast, 0f, 0f, 0f, translate,
                    0f, contrast, 0f, 0f, translate,
                    0f, 0f, contrast, 0f, translate,
                    0f, 0f, 0f, 1f, 0f
                ))
            }
        }
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { colorFilter = ColorMatrixColorFilter(cm) }
        Canvas(out).drawBitmap(src, 0f, 0f, paint)
        return out
    }

    private fun drawAnnotationsToCanvas(
        canvas: Canvas,
        width: Float,
        height: Float,
        annotations: List<RenderedAnnotation>
    ) {
        annotations.forEach { item ->
            when (val p = item.payload) {
                is AnnotationPayload.FreehandStroke -> {
                    if (p.points.size < 2) return@forEach
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = p.color.toInt()
                        alpha = (p.alpha * 255).toInt().coerceIn(20, 255)
                        strokeWidth = p.strokeWidth
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                    }
                    val path = Path().apply {
                        moveTo(p.points.first().x * width, p.points.first().y * height)
                        for (i in 1 until p.points.size) {
                            lineTo(p.points[i].x * width, p.points[i].y * height)
                        }
                    }
                    canvas.drawPath(path, paint)
                }

                is AnnotationPayload.ShapeItem -> {
                    val x0 = p.start.x * width
                    val y0 = p.start.y * height
                    val x1 = p.end.x * width
                    val y1 = p.end.y * height
                    val left = min(x0, x1)
                    val top = min(y0, y1)
                    val right = max(x0, x1)
                    val bottom = max(y0, y1)
                    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = p.strokeColor.toInt()
                        alpha = (p.alpha * 255).toInt().coerceIn(20, 255)
                        strokeWidth = p.strokeWidth
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                    }
                    val fillPaint = p.fillColor?.let { fc ->
                        Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = fc.toInt()
                            alpha = (p.alpha * 255).toInt().coerceIn(20, 255)
                            style = Paint.Style.FILL
                        }
                    }
                    when (p.shapeType) {
                        AnnotationTool.RECTANGLE,
                        AnnotationTool.HIGHLIGHT_AREA -> {
                            fillPaint?.let { canvas.drawRect(left, top, right, bottom, it) }
                            if (p.shapeType == AnnotationTool.RECTANGLE) {
                                canvas.drawRect(left, top, right, bottom, strokePaint)
                            }
                        }
                        AnnotationTool.ELLIPSE -> {
                            fillPaint?.let { canvas.drawOval(RectF(left, top, right, bottom), it) }
                            canvas.drawOval(RectF(left, top, right, bottom), strokePaint)
                        }
                        AnnotationTool.LINE,
                        AnnotationTool.UNDERLINE,
                        AnnotationTool.STRIKEOUT -> {
                            val ly = if (p.shapeType == AnnotationTool.UNDERLINE) y1 else y0
                            canvas.drawLine(x0, ly, x1, y1, strokePaint)
                        }
                        AnnotationTool.ARROW -> {
                            canvas.drawLine(x0, y0, x1, y1, strokePaint)
                            val angle = atan2(y1 - y0, x1 - x0)
                            val len = 18f
                            val a1 = angle + Math.PI * 0.85
                            val a2 = angle - Math.PI * 0.85
                            canvas.drawLine(x1, y1, x1 + (len * cos(a1)).toFloat(), y1 + (len * sin(a1)).toFloat(), strokePaint)
                            canvas.drawLine(x1, y1, x1 + (len * cos(a2)).toFloat(), y1 + (len * sin(a2)).toFloat(), strokePaint)
                        }
                        else -> Unit
                    }
                }

                is AnnotationPayload.TextItem -> {
                    val left = p.topLeft.x * width
                    val top = p.topLeft.y * height
                    val boxW = (p.widthNorm * width).coerceAtLeast(120f)
                    val boxH = (p.heightNorm * height).coerceAtLeast(44f)
                    p.backgroundColor?.let { bg ->
                        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg.toInt(); style = Paint.Style.FILL }
                        canvas.drawRoundRect(RectF(left, top, left + boxW, top + boxH), 8f, 8f, bgPaint)
                    }
                    val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = p.color.toInt()
                        textSize = p.fontSizeSp * 2.2f
                    }
                    val layout = StaticLayout.Builder.obtain(p.text, 0, p.text.length, tp, (boxW - 16f).toInt().coerceAtLeast(40))
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .build()
                    canvas.save()
                    canvas.translate(left + 8f, top + 8f)
                    layout.draw(canvas)
                    canvas.restore()
                }

                is AnnotationPayload.PopupNoteItem -> {
                    val cx = p.anchor.x * width
                    val cy = p.anchor.y * height
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = p.color.toInt() }
                    canvas.drawRoundRect(RectF(cx - 14f, cy - 14f, cx + 14f, cy + 14f), 6f, 6f, paint)
                }

                is AnnotationPayload.StampItem -> {
                    val left = p.anchor.x * width
                    val top = p.anchor.y * height
                    val w = 0.18f * width
                    val h = 0.055f * height
                    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = p.color.toInt()
                        style = Paint.Style.STROKE
                        strokeWidth = 3f
                    }
                    canvas.drawRoundRect(RectF(left, top, left + w, top + h), 8f, 8f, stroke)
                    val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = p.color.toInt()
                        textSize = (h * 0.45f).coerceIn(16f, 36f)
                        isFakeBoldText = true
                    }
                    canvas.drawText(p.label, left + 12f, top + h * 0.68f, tp)
                }

                is AnnotationPayload.ImageStampItem -> {
                    val left = (p.topLeft.x * width).toInt()
                    val top = (p.topLeft.y * height).toInt()
                    val w = (p.widthNorm * width).toInt().coerceAtLeast(24)
                    val h = (p.heightNorm * height).toInt().coerceAtLeast(24)
                    val bmp = runCatching { BitmapFactory.decodeFile(p.imagePath) }.getOrNull()
                    if (bmp != null) {
                        canvas.drawBitmap(bmp, null, Rect(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
                        bmp.recycle()
                    }
                }
            }
        }
    }
}
