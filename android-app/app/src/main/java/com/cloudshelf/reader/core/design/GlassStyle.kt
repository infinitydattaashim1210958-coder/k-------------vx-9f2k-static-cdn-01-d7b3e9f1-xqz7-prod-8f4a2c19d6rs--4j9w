/*
 * Adapted from Artefact (https://github.com/Chethan616/Artefact)
 * Licensed under the MIT License. Modified for CloudShelf.
 */

package com.cloudshelf.reader.core.design

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Immutable
data class GlassStyle(
    val blur: Float = 1f,
    val refractionHeight: Float = 1f,
    val refractionAmount: Float = 1f,
    val depthEffect: Boolean = false,
    val chromaticAberration: Boolean = false,
    val saturation: Float = 1.45f,
    val brightness: Float = 0f,
    val tint: Float = 1f,
    val highlight: Float = 1f,
) {
    companion object {
        val Default = GlassStyle()
        val Frosted = GlassStyle(blur = 2.4f, tint = 1.8f, refractionAmount = 0.7f, saturation = 1.3f)
        val Crystal = GlassStyle(
            blur = 0.35f,
            refractionHeight = 1.4f,
            refractionAmount = 1.5f,
            depthEffect = true,
            chromaticAberration = true,
            tint = 0.65f,
            saturation = 1.65f,
        )
        val Lite = GlassStyle(blur = 0f, refractionHeight = 0f, refractionAmount = 0f, tint = 1.35f, saturation = 1.15f)
        val MenuFrost = GlassStyle(blur = 1.5f, refractionHeight = 0f, refractionAmount = 0f, tint = 1f, saturation = 1.2f, brightness = 0.08f)
        val MenuFrostDark = MenuFrost.copy(brightness = -0.3f)
        val Presets = listOf(Default, Frosted, Crystal, Lite)

        fun nameOf(style: GlassStyle): String = when (style) {
            Frosted -> "Frosted"
            Crystal -> "Crystal"
            Lite -> "Lite"
            else -> "Standard"
        }

        fun fromName(name: String): GlassStyle = when (name) {
            "Frosted" -> Frosted
            "Crystal" -> Crystal
            "Lite" -> Lite
            else -> Default
        }
    }
}

enum class Wallpaper {
    SapphireAurora,
    LiquidMist,
    Custom,
}

object GlassSettings {
    private const val PREFS = "cloudshelf_glass"
    private const val CUSTOM_FILE = "wallpaper_custom.jpg"

    var wallpaper: Wallpaper by mutableStateOf(Wallpaper.SapphireAurora)
        private set
    var customWallpaper: ImageBitmap? by mutableStateOf(null)
        private set
    var style: GlassStyle by mutableStateOf(GlassStyle.Default)
        private set
    var haptics: Boolean by mutableStateOf(true)
        private set
    var adaptive: Boolean by mutableStateOf(false)
        private set
    var reduceTransparency: Boolean by mutableStateOf(false)
        private set
    var cleanAppearance: Boolean by mutableStateOf(false)
        private set

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val savedPreset = p.getString("glass_preset", "Standard") ?: "Standard"
        style = GlassStyle.fromName(savedPreset)
        haptics = p.getBoolean("haptics", true)
        adaptive = p.getBoolean("adaptive", false)
        reduceTransparency = p.getBoolean("reduce_transparency", false)
        val defaultClean = SystemAccessibility.highContrast(context)
        cleanAppearance = p.getBoolean("clean_appearance", defaultClean)
        val wpName = p.getString("wallpaper", Wallpaper.SapphireAurora.name) ?: Wallpaper.SapphireAurora.name
        wallpaper = runCatching { Wallpaper.valueOf(wpName) }.getOrDefault(Wallpaper.SapphireAurora)
        loadCustomWallpaper(context)
        MotionSettings.load(context)
    }

    fun updateStyle(context: Context, next: GlassStyle) {
        style = next
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("glass_preset", GlassStyle.nameOf(next))
            .apply()
    }

    fun updateWallpaper(context: Context, next: Wallpaper) {
        wallpaper = next
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("wallpaper", next.name)
            .apply()
    }

    fun updateHaptics(context: Context, enabled: Boolean) {
        haptics = enabled
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("haptics", enabled)
            .apply()
    }

    fun updateAdaptive(context: Context, enabled: Boolean) {
        adaptive = enabled
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("adaptive", enabled)
            .apply()
    }

    fun updateReduceTransparency(context: Context, enabled: Boolean) {
        reduceTransparency = enabled
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("reduce_transparency", enabled)
            .apply()
    }

    fun updateCleanAppearance(context: Context, enabled: Boolean) {
        cleanAppearance = enabled
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("clean_appearance", enabled)
            .apply()
    }

    suspend fun setCustomWallpaper(context: Context, uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val bitmap: Bitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    val w = info.size.width
                    val h = info.size.height
                    val scale = minOf(1f, 1600f / maxOf(w, h).coerceAtLeast(1))
                    decoder.setTargetSize(
                        (w * scale).toInt().coerceAtLeast(1),
                        (h * scale).toInt().coerceAtLeast(1),
                    )
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                // API 26-27 fallback using two-pass BitmapFactory sampling
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
                while (maxDim / sample > 1600) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                    ?: error("Cannot decode image")
            }
            File(context.filesDir, CUSTOM_FILE).outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            val img = bitmap.asImageBitmap()
            withContext(Dispatchers.Main) {
                customWallpaper = img
                updateWallpaper(context, Wallpaper.Custom)
            }
            true
        }.getOrDefault(false)
    }

    private fun loadCustomWallpaper(context: Context) {
        val file = File(context.filesDir, CUSTOM_FILE)
        customWallpaper = if (file.isFile) {
            runCatching { BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap() }.getOrNull()
        } else {
            null
        }
    }
}
