package com.cloudshelf.reader.core.rustbridge

import android.content.Context
import android.graphics.Bitmap
import android.system.Os
import com.cloudshelf.reader.core.rustbridge.gen.MobileException
import com.cloudshelf.reader.core.rustbridge.gen.MobileSession
import com.cloudshelf.reader.core.rustbridge.gen.PhotoEditor
import com.cloudshelf.reader.core.rustbridge.gen.RenderedImage
import com.cloudshelf.reader.core.rustbridge.gen.engineVersion
import com.cloudshelf.reader.core.rustbridge.gen.initLogging
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Thread-safe bridge to the integrated Rust engine (`libartefact.so`: PdfCraft, WordCraft,
 * GridCraft, DeckCraft, LightCraft, and pulldown-cmark) with clean fallback detection when built
 * with `-Pcloudshelf.skipRust=true` or when running on JVM unit tests.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class ArtefactNativeBridge @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    /** Commands execute sequentially so edit state, undo stacks, and open document handles stay serialized. */
    val commands: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1)

    /** Concurrent page/slide tile rendering (unlocked inside Rust). */
    val renders: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(2)

    /** Dedicated single-lane dispatcher for file thumbnails and OCR preparation. */
    val thumbnails: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1)

    val isNativeAvailable: Boolean by lazy {
        runCatching {
            System.loadLibrary("artefact")
            initLogging()
            engineVersion() != "stub"
        }.getOrDefault(false)
    }

    val session: MobileSession? by lazy {
        if (!isNativeAvailable) {
            null
        } else {
            runCatching {
                MobileSession().apply {
                    setLocale(Locale.getDefault().toLanguageTag())
                }
            }.getOrNull()
        }
    }

    val photoEditor: PhotoEditor? by lazy {
        if (!isNativeAvailable) null else runCatching { PhotoEditor() }.getOrNull()
    }

    @Volatile
    private var ocrPrepared = false

    suspend fun <T> command(block: (MobileSession) -> T): Result<T> = withContext(commands) {
        val active = session ?: return@withContext Result.failure(
            MobileException.Open("Native document engine unavailable in this build")
        )
        runCatching { block(active) }
    }

    suspend fun tool(name: String, args: Map<String, Any?> = emptyMap()): Result<JSONObject> = command { active ->
        val out = active.execute(name, toJson(args).toString())
        val trimmed = out.trimStart()
        if (trimmed.startsWith("{")) JSONObject(trimmed) else JSONObject().put("result", out)
    }

    suspend fun prepareOcrModels(): Boolean = withContext(Dispatchers.IO) {
        if (!isNativeAvailable) return@withContext false
        if (ocrPrepared) return@withContext true
        val names = runCatching { context.assets.list("models")?.toList() }.getOrNull().orEmpty()
        if (names.none { it.endsWith(".rten") }) return@withContext false
        val dir = File(context.filesDir, "models").apply { mkdirs() }
        for (name in names) {
            val target = File(dir, name)
            if (target.isFile && target.length() > 0) continue
            val tmp = File(dir, "$name.part")
            context.assets.open("models/$name").use { input ->
                tmp.outputStream().use { input.copyTo(it) }
            }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        }
        runCatching { Os.setenv("PDFCRAFT_MODELS", dir.absolutePath, true) }
        ocrPrepared = true
        true
    }

    suspend fun openFirstPagePreview(
        path: String,
        maxWidthPx: Int = 900,
        password: String? = null,
    ): Pair<Bitmap?, Int?> = withContext(commands) {
        val active = session ?: return@withContext null to null
        val opened = runCatching { active.open(path, password) }.getOrNull()
        if (opened != null) {
            try {
                val first = opened.pages.firstOrNull()
                val bmp = if (first != null) {
                    val scale = (maxWidthPx.toFloat() / first.width.coerceAtLeast(1f)).coerceIn(0.2f, 3.5f)
                    runCatching { active.renderPage(opened.id, 0u, scale, null).toBitmap() }.getOrNull()
                } else null
                return@withContext bmp to opened.pages.size
            } finally {
                runCatching { active.close(opened.id, true) }
            }
        }
        val thumb = runCatching {
            com.cloudshelf.reader.core.rustbridge.gen.fileThumbnail(path, maxWidthPx.coerceAtLeast(64).toUInt()).toBitmap()
        }.getOrNull()
        thumb to null
    }

    fun trimMemory() {
        runCatching { session?.releaseMemory() }
        runCatching { photoEditor?.release() }
    }

    companion object {
        fun toJson(value: Any?): Any = when (value) {
            null -> JSONObject.NULL
            is Map<*, *> -> JSONObject().apply {
                for ((k, v) in value) {
                    if (v != null) put(k.toString(), toJson(v))
                }
            }
            is Iterable<*> -> JSONArray().apply { value.forEach { put(toJson(it)) } }
            is IntArray -> JSONArray().apply { value.forEach { put(it) } }
            is DoubleArray -> JSONArray().apply { value.forEach { put(it) } }
            is FloatArray -> JSONArray().apply { value.forEach { put(it.toDouble()) } }
            is Array<*> -> JSONArray().apply { value.forEach { put(toJson(it)) } }
            is Float -> value.toDouble()
            is UInt -> value.toLong()
            is ULong -> value.toLong()
            else -> value
        }
    }
}

fun RenderedImage.toBitmap(): Bitmap {
    val w = width.toInt().coerceAtLeast(1)
    val h = height.toInt().coerceAtLeast(1)
    return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
        if (rgba.size >= bmp.byteCount) {
            bmp.copyPixelsFromBuffer(ByteBuffer.wrap(rgba))
        }
    }
}

fun Throwable.userFriendlyEngineMessage(): String = when (this) {
    is MobileException.NeedsPassword -> "This document is password-protected."
    is MobileException.WrongPassword -> "Incorrect password. Please try again."
    else -> message?.takeIf { it.isNotBlank() } ?: "Unable to process document."
}
