package com.cloudshelf.reader.core.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cloudshelf.reader.ui.theme.cloudColors

/**
 * Ambient wallpaper canvas behind CloudShelf screens, feeding [LocalBackdrop] so floating bars,
 * chips, and tool surfaces refract live background color without sacrificing contrast.
 */
@Composable
fun CloudShelfWallpaperHost(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = rememberGlassBackdrop()
    val palette = cloudColors
    val wp = GlassSettings.wallpaper
    val customImg = GlassSettings.customWallpaper

    ProvideBackdrop(backdrop) {
        Box(modifier = modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (backdrop != null) {
                            Modifier.recordGlassBackdrop()
                        } else {
                            Modifier
                        }
                    )
            ) {
                when {
                    wp == Wallpaper.Custom && customImg != null -> {
                        Image(
                            bitmap = customImg,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(palette.canvas.copy(alpha = if (palette.dark) 0.56f else 0.42f))
                        )
                    }
                    wp == Wallpaper.LiquidMist && !GlassSettings.cleanAppearance -> {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawRect(
                                brush = Brush.verticalGradient(palette.auroraStops)
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(palette.sapphireGlow.copy(alpha = 0.28f), Color.Transparent),
                                    center = Offset(size.width * 0.18f, size.height * 0.16f),
                                    radius = size.minDimension * 0.72f,
                                ),
                                center = Offset(size.width * 0.18f, size.height * 0.16f),
                                radius = size.minDimension * 0.72f,
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(palette.cobaltAccent.copy(alpha = 0.22f), Color.Transparent),
                                    center = Offset(size.width * 0.85f, size.height * 0.58f),
                                    radius = size.minDimension * 0.65f,
                                ),
                                center = Offset(size.width * 0.85f, size.height * 0.58f),
                                radius = size.minDimension * 0.65f,
                            )
                        }
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Brush.verticalGradient(palette.auroraStops))
                        )
                    }
                }
            }
            content()
        }
    }
}

@Composable
fun GlassSurfaceCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScopeContent.() -> Unit,
) {
    val view = LocalView.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null && MotionSettings.animationsEnabled) Fluid.PressedScale else 1f,
        animationSpec = if (pressed) Fluid.pressIn() else Fluid.pressOut(),
        label = "glassCardScale",
    )
    val shape = glassSquircleShape(cornerRadius)
    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .cloudGlass(shape = shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Button,
                    ) {
                        GlassHaptics.tap(view)
                        onClick()
                    }
                } else {
                    Modifier
                }
            )
            .padding(contentPadding),
        content = content,
    )
}

typealias ColumnScopeContent = androidx.compose.foundation.layout.ColumnScope

@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    active: Boolean = false,
    size: Dp = 42.dp,
) {
    val view = LocalView.current
    val palette = cloudColors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && MotionSettings.animationsEnabled) 0.92f else 1f,
        animationSpec = if (pressed) Fluid.pressIn() else Fluid.pressOut(),
        label = "glassIconScale",
    )
    val wash = if (active) palette.sapphire.copy(alpha = 0.22f) else palette.glassWash
    val iconColor by animateColorAsState(
        targetValue = if (active) palette.sapphire else tint,
        animationSpec = Fluid.quick(),
        label = "glassIconTint",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .cloudGlass(shape = CircleShape, wash = wash, blurRadius = 8.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = contentDescription,
            ) {
                GlassHaptics.tap(view)
                onClick()
            },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconColor,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun GlassPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    accent: Color = cloudColors.sapphire,
) {
    val view = LocalView.current
    val palette = cloudColors
    val wash = if (selected) accent.copy(alpha = if (palette.dark) 0.28f else 0.18f) else palette.glassWash
    val textColor = if (selected) accent else palette.ink
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .height(36.dp)
            .cloudGlass(
                shape = CapsuleShape,
                wash = wash,
                borderColor = if (selected) accent.copy(alpha = 0.55f) else palette.glassBorder,
                blurRadius = 6.dp,
            )
            .clickable(role = Role.Tab) {
                GlassHaptics.tap(view)
                onClick()
            }
            .padding(horizontal = 14.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = textColor,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

data class MorphMenuItem(
    val label: String,
    val icon: ImageVector,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Floating adaptive button that smoothly reveals a Liquid Glass action menu when tapped.
 */
@Composable
fun MorphActionButton(
    icon: ImageVector,
    contentDescription: String,
    items: List<MorphMenuItem>,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val palette = cloudColors
    Box(modifier = modifier) {
        GlassIconButton(
            icon = icon,
            contentDescription = contentDescription,
            active = expanded,
            onClick = { expanded = !expanded },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier
                .widthIn(min = 196.dp)
                .background(if (palette.dark) Color(0xFF1A222D) else Color(0xFFFDFEFF)),
        ) {
            items.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = item.label,
                            color = if (item.destructive) MaterialTheme.colorScheme.error else palette.ink,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = if (item.destructive) MaterialTheme.colorScheme.error else palette.sapphire,
                        )
                    },
                    onClick = {
                        expanded = false
                        item.onClick()
                    },
                )
            }
        }
    }
}

@Composable
fun GlassLoader(
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    color: Color = cloudColors.sapphire,
    label: String? = null,
) {
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        appear.animateTo(1f, tween(240, easing = EaseOut))
    }
    val infinite = rememberInfiniteTransition(label = "glassLoaderSpin")
    val sweepAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1050, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "glassLoaderAngle",
    )
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.graphicsLayer {
            val s = 0.85f + 0.15f * appear.value
            scaleX = s
            scaleY = s
            alpha = appear.value
        },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .cloudGlass(shape = CircleShape, blurRadius = 8.dp),
        ) {
            Canvas(modifier = Modifier.size(size * 0.6f)) {
                drawArc(
                    color = color.copy(alpha = 0.2f),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                )
                drawArc(
                    color = color,
                    startAngle = sweepAngle,
                    sweepAngle = 110f,
                    useCenter = false,
                    style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
                )
            }
        }
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = cloudColors.mutedInk,
            )
        }
    }
}

@Composable
fun GlassBannerBar(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    leading: (@Composable RowScope.() -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val palette = cloudColors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .cloudGlass(shape = glassRoundedShape(20.dp), blurRadius = 10.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(10.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.mutedInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (actions != null) {
            Spacer(Modifier.width(8.dp))
            actions()
        }
    }
}
