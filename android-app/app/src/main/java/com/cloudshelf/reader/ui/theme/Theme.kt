package com.cloudshelf.reader.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.cloudshelf.reader.core.design.GlassSettings

@Immutable
data class CloudShelfPalette(
    val dark: Boolean,
    val sapphire: Color,
    val cobaltAccent: Color,
    val sapphireGlow: Color,
    val canvas: Color,
    val auroraStops: List<Color>,
    val solidPanel: Color,
    val glassWash: Color,
    val glassBorder: Color,
    val ink: Color,
    val mutedInk: Color,
    val tealAccent: Color,
    val amberAccent: Color,
    val coralAccent: Color,
    val violetAccent: Color,
)

private val LightPalette = CloudShelfPalette(
    dark = false,
    sapphire = Color(0xFF1B6EF3),
    cobaltAccent = Color(0xFF3E8BF8),
    sapphireGlow = Color(0xFF7CB7FF),
    canvas = Color(0xFFF4F7FC),
    auroraStops = listOf(Color(0xFFEEF4FF), Color(0xFFF6F9FF), Color(0xFFF9FBFF)),
    solidPanel = Color(0xFFFFFFFF),
    glassWash = Color(0x99FFFFFF),
    glassBorder = Color(0xB3D8E3F2),
    ink = Color(0xFF14181F),
    mutedInk = Color(0xFF5A6577),
    tealAccent = Color(0xFF0E9F8B),
    amberAccent = Color(0xFFD9820B),
    coralAccent = Color(0xFFD94A5A),
    violetAccent = Color(0xFF6B5CE7),
)

private val DarkPalette = CloudShelfPalette(
    dark = true,
    sapphire = Color(0xFF90CAF9),
    cobaltAccent = Color(0xFF5FA8F5),
    sapphireGlow = Color(0xFF2860B8),
    canvas = Color(0xFF0D131A),
    auroraStops = listOf(Color(0xFF0C1422), Color(0xFF0F1722), Color(0xFF121A24)),
    solidPanel = Color(0xFF18202B),
    glassWash = Color(0x991A2330),
    glassBorder = Color(0x66405068),
    ink = Color(0xFFE9EEF5),
    mutedInk = Color(0xFF9CA9BC),
    tealAccent = Color(0xFF4FD1C5),
    amberAccent = Color(0xFFF6AD55),
    coralAccent = Color(0xFFFC8181),
    violetAccent = Color(0xFFA393F5),
)

val LocalCloudShelfColors = staticCompositionLocalOf { LightPalette }

val cloudColors: CloudShelfPalette
    @Composable
    @ReadOnlyComposable
    get() = LocalCloudShelfColors.current

private val LightColors = lightColorScheme(
    primary = Color(0xFF1B6EF3),
    onPrimary = Color.White,
    secondary = Color(0xFF5B6B7C),
    background = Color(0xFFF4F7FC),
    surface = Color.White,
    surfaceVariant = Color(0xFFEAF0F9),
    onSurface = Color(0xFF14181F),
    onSurfaceVariant = Color(0xFF5A6577),
    error = Color(0xFFBA1A1A),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF90CAF9),
    onPrimary = Color(0xFF003258),
    secondary = Color(0xFFB0BEC5),
    background = Color(0xFF0D131A),
    surface = Color(0xFF18202B),
    surfaceVariant = Color(0xFF222D3C),
    onSurface = Color(0xFFE9EEF5),
    onSurfaceVariant = Color(0xFF9CA9BC),
    error = Color(0xFFFFB4AB),
)

@Composable
fun CloudShelfTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val cleanMode = GlassSettings.cleanAppearance
    val colorScheme = when {
        dynamicColor && !cleanMode && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            runCatching {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }.getOrElse {
                if (darkTheme) DarkColors else LightColors
            }
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    val palette = remember(darkTheme, cleanMode, colorScheme.primary) {
        val base = if (darkTheme) DarkPalette else LightPalette
        val tunedPrimary = if (cleanMode) base.sapphire else colorScheme.primary
        if (cleanMode) {
            base.copy(
                sapphire = tunedPrimary,
                auroraStops = listOf(base.canvas, base.canvas),
                glassWash = base.solidPanel,
            )
        } else {
            base.copy(sapphire = tunedPrimary)
        }
    }
    CompositionLocalProvider(LocalCloudShelfColors provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
