/*
 * Adapted from Artefact (https://github.com/Chethan616/Artefact)
 * Licensed under the MIT License. Modified for CloudShelf.
 */

package com.cloudshelf.reader.core.design

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/**
 * Reads system accessibility preferences to seed sensible defaults on first launch.
 * Explicit user overrides in CloudShelf Settings always take precedence.
 */
object SystemAccessibility {
    fun animationsOff(context: Context): Boolean = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }.getOrDefault(false)

    fun highContrast(context: Context): Boolean {
        val textContrast = runCatching {
            Settings.Secure.getInt(context.contentResolver, "high_text_contrast_enabled", 0) == 1
        }.getOrDefault(false)
        if (textContrast) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val ui = context.getSystemService(UiModeManager::class.java)
            if (ui != null && runCatching { ui.contrast }.getOrDefault(0f) >= 0.5f) return true
        }
        return false
    }
}

@Immutable
data class MotionStyle(
    val bounce: Float = 0.75f,
    val speed: Float = 0.92f,
    val press: Float = 1.3f,
    val wobble: Float = 1.6f,
    val stretch: Float = 1.2f,
    val bloom: Float = 1.2f,
) {
    companion object {
        val Normal = MotionStyle(bounce = 0.5f, speed = 1f, press = 1f, wobble = 1f, stretch = 1f, bloom = 1f)
        val Calm = MotionStyle(bounce = 0.2f, speed = 1.45f, press = 0.6f, wobble = 0f, stretch = 0.5f, bloom = 0.5f)
        val Bouncy = MotionStyle()
        val Jelly = MotionStyle(bounce = 0.95f, speed = 0.82f, press = 1.6f, wobble = 2.2f, stretch = 1.5f, bloom = 1.5f)
        val Presets = listOf(Calm, Normal, Bouncy, Jelly)
        val Default = Bouncy
    }
}

@Immutable
data class EaseCurve(val x1: Float, val y1: Float, val x2: Float, val y2: Float) {
    val easing: Easing get() = CubicBezierEasing(x1, y1, x2, y2)

    companion object {
        val Drawer = EaseCurve(0.32f, 0.72f, 0f, 1f)
        val Standard = EaseCurve(0.4f, 0f, 0.2f, 1f)
        val Emphasized = EaseCurve(0.05f, 0.7f, 0.1f, 1f)
        val EaseInOut = EaseCurve(0.42f, 0f, 0.58f, 1f)
        val Linear = EaseCurve(0f, 0f, 1f, 1f)
        val Presets = listOf(Drawer, Standard, Emphasized, EaseInOut, Linear)
    }
}

object MotionSettings {
    private const val PREFS = "cloudshelf_glass"

    var style: MotionStyle by mutableStateOf(MotionStyle.Default)
        private set
    var curve: EaseCurve by mutableStateOf(EaseCurve.Drawer)
        private set
    var duration: Float by mutableFloatStateOf(1f)
        private set
    var animationsEnabled: Boolean by mutableStateOf(true)
        private set

    val easing: Easing
        get() = curve.easing

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val defaultStyle = if (!p.contains("motion_bounce") && SystemAccessibility.animationsOff(context)) {
            MotionStyle.Calm
        } else {
            MotionStyle.Default
        }
        style = MotionStyle(
            bounce = p.getFloat("motion_bounce", defaultStyle.bounce),
            speed = p.getFloat("motion_speed", defaultStyle.speed),
            press = p.getFloat("motion_press", defaultStyle.press),
            wobble = p.getFloat("motion_wobble", defaultStyle.wobble),
            stretch = p.getFloat("motion_stretch", defaultStyle.stretch),
            bloom = p.getFloat("motion_bloom", defaultStyle.bloom),
        )
        curve = EaseCurve(
            x1 = p.getFloat("motion_x1", EaseCurve.Drawer.x1),
            y1 = p.getFloat("motion_y1", EaseCurve.Drawer.y1),
            x2 = p.getFloat("motion_x2", EaseCurve.Drawer.x2),
            y2 = p.getFloat("motion_y2", EaseCurve.Drawer.y2),
        )
        duration = p.getFloat("motion_duration", 1f).coerceIn(0.3f, 3f)
        animationsEnabled = p.getBoolean("motion_enabled", !SystemAccessibility.animationsOff(context))
    }

    fun update(context: Context, s: MotionStyle) {
        style = s
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("motion_bounce", s.bounce)
            .putFloat("motion_speed", s.speed)
            .putFloat("motion_press", s.press)
            .putFloat("motion_wobble", s.wobble)
            .putFloat("motion_stretch", s.stretch)
            .putFloat("motion_bloom", s.bloom)
            .apply()
    }

    fun updateCurve(context: Context, c: EaseCurve) {
        curve = c
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("motion_x1", c.x1)
            .putFloat("motion_y1", c.y1)
            .putFloat("motion_x2", c.x2)
            .putFloat("motion_y2", c.y2)
            .apply()
    }

    fun updateDuration(context: Context, d: Float) {
        val clamped = d.coerceIn(0.3f, 3f)
        duration = clamped
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat("motion_duration", clamped)
            .apply()
    }

    fun updateAnimationsEnabled(context: Context, enabled: Boolean) {
        animationsEnabled = enabled
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("motion_enabled", enabled)
            .apply()
    }

    fun damping(designed: Float): Float =
        (designed * (1f + (0.5f - style.bounce) * 1.2f)).coerceIn(0.12f, 0.98f)

    fun stiffness(designed: Float): Float =
        designed * style.speed.coerceIn(0.4f, 2.5f)
}

object Fluid {
    val Ease: Easing get() = MotionSettings.easing
    val Soft: Easing = CubicBezierEasing(0.25f, 0.1f, 0.25f, 1f)
    private val Leave: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.5f)

    private fun ms(designed: Int): Int {
        if (!MotionSettings.animationsEnabled) return 1
        return (designed * MotionSettings.duration.coerceIn(0.3f, 3f)).roundToInt().coerceAtLeast(1)
    }

    fun <T> push(): TweenSpec<T> = tween(ms(420), easing = Ease)
    fun <T> pop(): TweenSpec<T> = tween(ms(360), easing = Ease)
    fun <T> rise(): TweenSpec<T> = tween(ms(400), easing = Ease)
    fun <T> dismiss(): TweenSpec<T> = tween(ms(260), easing = Ease)
    fun <T> sheetLeave(): TweenSpec<T> = tween(ms(240), easing = Leave)
    fun <T> quick(): TweenSpec<T> = tween(ms(260), easing = Ease)
    fun <T> fade(): TweenSpec<T> = tween(ms(200), easing = Soft)
    fun <T> follow(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 520f)
    fun <T> pressIn(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 1800f)
    fun <T> pressOut(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 420f)

    const val PressedScale = 0.97f
}

object GlassMotion {
    private const val REST = 0.0005f
    private const val SHAPE_MIN_DAMPING = 0.46f
    private const val MORPH_MIN_DAMPING = 0.3f
    const val MinPressMillis = 90L

    fun <T> settle(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)
    fun unfold(): SpringSpec<Float> = spring(MotionSettings.damping(0.68f), MotionSettings.stiffness(420f), REST)
    fun unfoldLag(): SpringSpec<Float> = spring(MotionSettings.damping(0.6f), MotionSettings.stiffness(340f), REST)
    fun morph(): SpringSpec<Float> = spring(MotionSettings.damping(0.58f), MotionSettings.stiffness(420f), REST)
    fun pop(): SpringSpec<Float> = spring(MotionSettings.damping(0.45f), MotionSettings.stiffness(500f), REST)
    fun fold(): SpringSpec<Float> = spring(1f, MotionSettings.stiffness(900f), REST)
    fun shape(): SpringSpec<Float> = spring(maxOf(MotionSettings.damping(0.6f), SHAPE_MIN_DAMPING), MotionSettings.stiffness(105f), REST)
    fun shapeBack(): SpringSpec<Float> = spring(maxOf(MotionSettings.damping(0.62f), SHAPE_MIN_DAMPING), MotionSettings.stiffness(125f), REST)
    fun morphOpen(): SpringSpec<Float> = spring(maxOf(MotionSettings.damping(0.6f), MORPH_MIN_DAMPING), MotionSettings.stiffness(150f), REST)
    fun morphClose(): SpringSpec<Float> = spring(1f, MotionSettings.stiffness(150f), 0.01f)
    fun morphChosen(): SpringSpec<Float> = spring(1f, MotionSettings.stiffness(300f), 0.03f)
}
