package com.cloudshelf.reader.core.design

import android.content.Context
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudshelf.reader.ui.theme.cloudColors
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.shapes.RoundedRectangle
import com.kyant.shapes.RoundedCornerStyle

val CapsuleShape: Shape = com.kyant.shapes.Capsule(RoundedCornerStyle.Circular)
fun glassRoundedShape(radius: Dp): Shape = RoundedRectangle(radius, RoundedCornerStyle.Circular)
fun glassSquircleShape(radius: Dp): Shape = RoundedRectangle(radius, RoundedCornerStyle.Continuous)

val LocalBackdrop = staticCompositionLocalOf<Backdrop> { emptyBackdrop() }

@Composable
fun ProvideBackdrop(
    backdrop: Backdrop,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalBackdrop provides backdrop, content = content)
}

@Composable
fun rememberGlassBackdrop() = rememberLayerBackdrop()

@Composable
fun Modifier.recordGlassBackdrop(): Modifier {
    val backdrop = LocalBackdrop.current
    return if (backdrop is com.kyant.backdrop.backdrops.LayerBackdrop) {
        this.layerBackdrop(backdrop)
    } else {
        this
    }
}

val solidGlassMode: Boolean
    @Composable get() = GlassSettings.cleanAppearance || GlassSettings.reduceTransparency

/**
 * CloudShelf Liquid Glass surface modifier using `kyant/backdrop` RenderEffect + AGSL lens shaders
 * on Android 12+/13+ and clean translucent surface fallback on API 26–30 or Reduce Transparency mode.
 */
@Composable
fun Modifier.cloudGlass(
    shape: Shape = glassRoundedShape(24.dp),
    wash: Color = cloudColors.glassWash,
    borderColor: Color = cloudColors.glassBorder,
    blurRadius: Dp = 10.dp,
    lensHeight: Dp = 14.dp,
    lensAmount: Dp = 20.dp,
    styleOverride: GlassStyle? = null,
    highlightEnabled: Boolean = true,
): Modifier {
    val palette = cloudColors
    if (solidGlassMode || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        val fill = if (solidGlassMode) {
            palette.solidPanel
        } else {
            palette.solidPanel.copy(alpha = if (palette.dark) 0.88f else 0.90f)
        }
        return this
            .clip(shape)
            .background(fill, shape)
            .border(0.75.dp, borderColor, shape)
    }

    val backdrop = LocalBackdrop.current
    val style = styleOverride ?: GlassSettings.style
    if (backdrop === emptyBackdrop()) {
        val fill = palette.solidPanel.copy(alpha = if (palette.dark) 0.86f else 0.88f)
        return this
            .clip(shape)
            .background(fill, shape)
            .border(0.75.dp, borderColor, shape)
    }

    val tunedWash = wash.copy(alpha = (wash.alpha * style.tint).coerceIn(0f, 0.92f))
    val tunedHighlightAlpha = (if (palette.dark) 0.35f else 0.72f) * style.highlight

    return this
        .drawBackdrop(
            backdrop = backdrop,
            shape = { shape },
            effects = {
                if (style.blur > 0f && blurRadius > 0.dp) {
                    blur((blurRadius * style.blur).toPx())
                }
                vibrancy()
                colorControls(
                    brightness = style.brightness,
                    contrast = 1f,
                    saturation = style.saturation,
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    style.refractionHeight > 0f &&
                    style.refractionAmount > 0f
                ) {
                    lens(
                        refractionHeight = (lensHeight * style.refractionHeight).toPx(),
                        refractionAmount = (lensAmount * style.refractionAmount).toPx(),
                        depthEffect = style.depthEffect,
                        chromaticAberration = style.chromaticAberration,
                    )
                }
            },
            highlight = if (highlightEnabled) {
                { Highlight.Default.copy(alpha = tunedHighlightAlpha.coerceIn(0f, 1f)) }
            } else {
                null
            },
            shadow = null,
            onDrawSurface = {
                drawRect(tunedWash)
            },
        )
        .border(0.6.dp, borderColor.copy(alpha = if (palette.dark) 0.35f else 0.65f), shape)
}

@Composable
fun Modifier.cloudGlassPill(
    wash: Color = cloudColors.glassWash,
    blurRadius: Dp = 8.dp,
): Modifier = cloudGlass(
    shape = CapsuleShape,
    wash = wash,
    blurRadius = blurRadius,
    lensHeight = 10.dp,
    lensAmount = 14.dp,
)

@Composable
fun Modifier.cloudGlassField(
    shape: Shape = glassRoundedShape(16.dp),
): Modifier {
    val palette = cloudColors
    val fill = if (palette.dark) Color.White.copy(alpha = 0.08f) else Color(0xFFF0F4FA)
    return this
        .clip(shape)
        .background(fill, shape)
        .border(0.75.dp, palette.glassBorder.copy(alpha = 0.55f), shape)
}

object GlassHaptics {
    fun tap(view: View) {
        if (!GlassSettings.haptics) return
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    fun confirm(view: View) {
        if (!GlassSettings.haptics) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        } else {
            view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
    }

    fun longPress(haptic: HapticFeedback) {
        if (!GlassSettings.haptics) return
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }
}
