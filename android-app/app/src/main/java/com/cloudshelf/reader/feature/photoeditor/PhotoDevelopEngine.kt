package com.cloudshelf.reader.feature.photoeditor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import com.cloudshelf.reader.core.rustbridge.ArtefactNativeBridge
import com.cloudshelf.reader.core.rustbridge.gen.PhotoEditor
import com.cloudshelf.reader.core.rustbridge.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import kotlin.math.pow

data class PhotoDevelopParams(
    val exposure: Float = 0f,     // -2.0 .. +2.0 EV
    val contrast: Float = 0f,     // -100 .. +100
    val highlights: Float = 0f,   // -100 .. +100
    val shadows: Float = 0f,      // -100 .. +100
    val vibrance: Float = 0f,     // -100 .. +100
    val saturation: Float = 0f,   // -100 .. +100
    val rotationDeg: Int = 0,     // 0, 90, 180, 270
    val cropInsetFrac: Float = 0f // 0 .. 0.35
) {
    fun toLightCraftJson(): String {
        val light = JSONObject().apply {
            put("exposure", exposure.toDouble())
            put("contrast", contrast.toDouble())
            put("highlights", highlights.toDouble())
            put("shadows", shadows.toDouble())
        }
        val color = JSONObject().apply {
            put("vibrance", vibrance.toDouble())
            put("saturation", saturation.toDouble())
        }
        return JSONObject().apply {
            put("light", light)
            put("color", color)
        }.toString()
    }
}

data class PhotoMarkupStroke(
    val pointsNorm: List<Pair<Float, Float>>,
    val colorArgb: Long,
    val widthPx: Float
)

/**
 * Dual-mode photo development engine:
 * - Uses LightCraft (`PhotoEditor` via UniFFI) when `libartefact.so` is present
 * - Automatically falls back to Android ColorMatrix + Canvas rendering when running in stub mode
 */
class PhotoDevelopEngine(private val bridge: ArtefactNativeBridge) {
    private var nativeEditor: PhotoEditor? = null

    private fun getNativeEditor(): PhotoEditor? {
        if (!bridge.isNativeAvailable) return null
        return nativeEditor ?: runCatching { PhotoEditor() }.getOrNull()?.also { nativeEditor = it }
    }

    suspend fun renderPreview(
        sourceFile: File,
        params: PhotoDevelopParams,
        strokes: List<PhotoMarkupStroke>
    ): Bitmap? = withContext(Dispatchers.Default) {
        val editor = getNativeEditor()
        val developed: Bitmap? = if (editor != null) {
            runCatching {
                editor.render(sourceFile.absolutePath, params.toLightCraftJson(), 1280u).toBitmap()
            }.getOrNull()
        } else null

        val base = developed ?: decodeAndApplyAndroidPipeline(sourceFile, params, maxSide = 1280)
            ?: return@withContext null

        val croppedRotated = applyCropAndRotation(base, params)
        drawMarkupStrokes(croppedRotated, strokes)
        croppedRotated
    }

    suspend fun exportJpeg(
        sourceFile: File,
        params: PhotoDevelopParams,
        strokes: List<PhotoMarkupStroke>,
        outFile: File,
        quality: Int = 92
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val editor = getNativeEditor()
            val canDirectNative = editor != null &&
                strokes.isEmpty() &&
                params.rotationDeg == 0 &&
                params.cropInsetFrac == 0f
            if (canDirectNative) {
                editor!!.exportJpeg(
                    sourceFile.absolutePath,
                    params.toLightCraftJson(),
                    outFile.absolutePath,
                    quality.coerceIn(50, 100).toUByte()
                )
                return@runCatching outFile
            }
            val fullBase = if (editor != null) {
                runCatching { editor.render(sourceFile.absolutePath, params.toLightCraftJson(), 2048u).toBitmap() }.getOrNull()
            } else null
            val bmp = fullBase ?: decodeAndApplyAndroidPipeline(sourceFile, params, maxSide = 2400)
                ?: error("Unable to decode image")
            val transformed = applyCropAndRotation(bmp, params)
            drawMarkupStrokes(transformed, strokes)
            outFile.parentFile?.mkdirs()
            FileOutputStream(outFile).use { fos ->
                transformed.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(50, 100), fos)
            }
            transformed.recycle()
            outFile
        }
    }

    private fun decodeAndApplyAndroidPipeline(file: File, params: PhotoDevelopParams, maxSide: Int): Bitmap? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        var sample = 1
        val maxDim = maxOf(opts.outWidth, opts.outHeight)
        while (maxDim / sample > maxSide) sample *= 2
        val raw = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null

        val out = Bitmap.createBitmap(raw.width, raw.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        // Exposure gain + Contrast + Highlights/Shadows lift + Saturation/Vibrance
        val evGain = 2f.pow(params.exposure)
        val c = 1f + (params.contrast / 100f) * 0.65f
        val toneShift = ((params.shadows - params.highlights) / 100f) * 24f + (128f * (1f - c))
        val scale = evGain * c

        val toneMatrix = ColorMatrix(
            floatArrayOf(
                scale, 0f, 0f, 0f, toneShift,
                0f, scale, 0f, 0f, toneShift,
                0f, 0f, scale, 0f, toneShift,
                0f, 0f, 0f, 1f, 0f
            )
        )
        val satLevel = (1f + (params.saturation + params.vibrance * 0.6f) / 100f).coerceIn(0f, 2.2f)
        val satMatrix = ColorMatrix().apply { setSaturation(satLevel) }
        toneMatrix.postConcat(satMatrix)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(toneMatrix)
        }
        canvas.drawBitmap(raw, 0f, 0f, paint)
        raw.recycle()
        return out
    }

    private fun applyCropAndRotation(src: Bitmap, params: PhotoDevelopParams): Bitmap {
        var current = src
        val inset = params.cropInsetFrac.coerceIn(0f, 0.35f)
        if (inset > 0.005f) {
            val x = (current.width * inset).toInt()
            val y = (current.height * inset).toInt()
            val w = (current.width * (1f - 2f * inset)).toInt().coerceAtLeast(32)
            val h = (current.height * (1f - 2f * inset)).toInt().coerceAtLeast(32)
            val cropped = Bitmap.createBitmap(current, x, y, w, h)
            if (cropped !== current) current.recycle()
            current = cropped
        }
        val rot = ((params.rotationDeg % 360) + 360) % 360
        if (rot != 0) {
            val m = Matrix().apply { postRotate(rot.toFloat()) }
            val rotated = Bitmap.createBitmap(current, 0, 0, current.width, current.height, m, true)
            if (rotated !== current) current.recycle()
            current = rotated
        }
        if (!current.isMutable) {
            val copy = current.copy(Bitmap.Config.ARGB_8888, true)
            current.recycle()
            return copy
        }
        return current
    }

    private fun drawMarkupStrokes(target: Bitmap, strokes: List<PhotoMarkupStroke>) {
        if (strokes.isEmpty()) return
        val canvas = Canvas(target)
        strokes.forEach { s ->
            if (s.pointsNorm.size < 2) return@forEach
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = s.colorArgb.toInt()
                strokeWidth = s.widthPx * (target.width / 800f).coerceAtLeast(1f)
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
            val path = Path().apply {
                moveTo(s.pointsNorm.first().first * target.width, s.pointsNorm.first().second * target.height)
                for (i in 1 until s.pointsNorm.size) {
                    lineTo(s.pointsNorm[i].first * target.width, s.pointsNorm[i].second * target.height)
                }
            }
            canvas.drawPath(path, paint)
        }
    }

    fun release() {
        runCatching { nativeEditor?.release(); nativeEditor?.close() }
        nativeEditor = null
    }
}
