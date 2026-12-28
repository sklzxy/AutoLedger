package com.autoledger.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/** 一组已经计算好的玻璃配色。滚动时仅绘制渐变，不做照片取色或逐卡实时模糊。 */
@Immutable
internal data class GlassStyle(
    val start: Color,
    val end: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val accent: Color,
    val text: Color,
    val muted: Color,
    val outline: Color,
    val dark: Boolean,
    val transparency: Int
) {
    val opacity: Float get() = cardOpacity(transparency)
}

internal fun cardOpacity(transparency: Int): Float = 1f - transparency.coerceIn(0, 100) / 100f
internal val LocalGlassStyle = staticCompositionLocalOf<GlassStyle?> { null }

@Composable
internal fun rememberGlassStyle(bg: BgConfig, dark: Boolean): GlassStyle? {
    val palette by produceState<PhotoPalette?>(null, bg.path, bg.photoRevision, bg.enabled) {
        value = null
        if (bg.active && bg.hasPhoto) value = PhotoPaletteStore.load(bg.path, bg.photoRevision)
    }
    return remember(bg, dark, palette) {
        if (bg.active) makeGlassStyle(bg, dark, palette) else null
    }
}

/** 四个预设使用固定协调色；相册照片使用本机提取出的两个主色。 */
internal fun makeGlassStyle(bg: BgConfig, systemDark: Boolean, palette: PhotoPalette?): GlassStyle {
    val tones = if (bg.hasPhoto && palette != null) {
        Color(palette.primaryArgb) to Color(palette.secondaryArgb)
    } else when (bg.preset) {
        1 -> Color(0xFFEAB18F) to Color(0xFFCBA1CB)
        2 -> Color(0xFF7ABDB3) to Color(0xFFA7ABD9)
        3 -> Color(0xFF6265AC) to Color(0xFF8880B3)
        else -> Color(0xFFA4B1DE) to Color(0xFFD6B2C9)
    }
    val dim = 1f - bg.dim.coerceIn(0, 80) / 100f * if (systemDark) 0.72f else 0.55f
    val dark = systemDark || (!bg.hasPhoto && bg.preset == 3) ||
        (bg.hasPhoto && palette != null && tones.first.luminance() * dim * dim < 0.13f)
    // 把照片主色调成低饱和、可读的玻璃色，而不是直接把鲜艳原色铺满卡片。
    val base = if (dark) Color(0xFF10141E) else Color(0xFFFAFBFF)
    val start = lerp(base, tones.first, if (dark) 0.27f else 0.34f)
    val end = lerp(base, tones.second, if (dark) 0.23f else 0.27f)
    val heroStart = lerp(base, tones.first, if (dark) 0.43f else 0.51f)
    val heroEnd = lerp(base, tones.second, if (dark) 0.35f else 0.43f)
    val accent = if (dark) lerp(tones.first, Color.White, 0.56f)
        else lerp(tones.first, Color(0xFF17203D), 0.64f)
    val text = if (dark) Color(0xFFF3F5FC) else Color(0xFF182032)
    val muted = if (dark) Color(0xFFCED3E2) else Color(0xFF444F65)
    val outline = if (dark) lerp(tones.second, Color.White, 0.48f) else lerp(tones.first, Color.White, 0.65f)
    return GlassStyle(start, end, heroStart, heroEnd, accent, text, muted, outline, dark, bg.cardTransparency)
}

@Composable
internal fun AdaptiveAppearance(
    style: GlassStyle?,
    baseColors: androidx.compose.material3.ColorScheme = MaterialTheme.colorScheme,
    content: @Composable () -> Unit
) {
    val original = baseColors
    val colors = remember(original, style) {
        if (style == null) original else original.copy(
            primary = style.accent,
            onPrimary = if (style.accent.luminance() > 0.179f) Color(0xFF101827) else Color.White,
            primaryContainer = lerp(style.start, style.accent, 0.22f),
            onPrimaryContainer = style.text,
            secondary = style.accent,
            surface = style.start,
            onSurface = style.text,
            surfaceVariant = lerp(style.end, style.accent, 0.12f),
            onSurfaceVariant = style.muted,
            background = if (style.dark) Color(0xFF11141D) else Color(0xFFF3F5FA),
            onBackground = style.text,
            outline = style.outline.copy(alpha = 0.8f),
            outlineVariant = style.outline.copy(alpha = 0.5f)
        )
    }
    MaterialTheme(colorScheme = colors) {
        CompositionLocalProvider(LocalGlassStyle provides style, LocalContentColor provides colors.onBackground) {
            content()
        }
    }
}

@Composable
internal fun pageBackgroundColor(): Color = if (LocalGlassStyle.current != null) Color.Transparent
    else MaterialTheme.colorScheme.background

/** 柔和双色渐变 + 高光细边。无逐卡截图/实时背景模糊，避免列表 GPU 开销随卡片数增长。 */
@Composable
internal fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    fallbackColor: Color = MaterialTheme.colorScheme.surface,
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val style = LocalGlassStyle.current
    val brush = remember(style, fallbackColor, highlighted) {
        if (style == null) Brush.linearGradient(listOf(fallbackColor, fallbackColor)) else {
            val first = if (highlighted) style.heroStart else style.start
            val last = if (highlighted) style.heroEnd else style.end
            Brush.linearGradient(listOf(first.copy(alpha = style.opacity), last.copy(alpha = style.opacity)))
        }
    }
    val rim = remember(style) {
        val color = style?.outline ?: Color.White
        Brush.linearGradient(listOf(color.copy(alpha = 0.86f), color.copy(alpha = 0.18f), color.copy(alpha = 0.50f)))
    }
    val border = if (style != null) Modifier.border(BorderStroke(1.dp, rim), shape) else Modifier
    CompositionLocalProvider(LocalContentColor provides (style?.text ?: MaterialTheme.colorScheme.onSurface)) {
        Column(modifier.clip(shape).background(brush).then(border), content = content)
    }
}

/** 底部导航独立保持适度磨砂：不随卡片滑杆变成不可见，也不遮住背景。 */
@Composable
internal fun Modifier.glassNavigation(): Modifier {
    val style = LocalGlassStyle.current
    val first = style?.start ?: MaterialTheme.colorScheme.surface
    val end = style?.end ?: MaterialTheme.colorScheme.surfaceVariant
    val shape = RoundedCornerShape(26.dp)
    val brush = remember(style, first, end) {
        Brush.linearGradient(listOf(first.copy(alpha = 0.68f), end.copy(alpha = 0.48f)))
    }
    val rim = remember(style, first) {
        val light = style?.outline ?: Color.White
        Brush.linearGradient(listOf(light.copy(alpha = 0.95f), light.copy(alpha = 0.45f), light.copy(alpha = 0.82f)))
    }
    return clip(shape).background(brush).border(BorderStroke(1.4.dp, rim), shape)
}

/** 小型日历/分类/数字键共用的轻量协调渐变。 */
@Composable
internal fun Modifier.glassTile(fallback: Color, selected: Boolean = false, shape: Shape = RoundedCornerShape(12.dp)): Modifier {
    val style = LocalGlassStyle.current
    val brush = remember(style, fallback, selected) {
        if (style == null) Brush.linearGradient(listOf(fallback, fallback)) else {
            val start = if (selected) lerp(style.start, style.accent, 0.24f) else style.start
            Brush.linearGradient(listOf(start.copy(alpha = style.opacity), style.end.copy(alpha = style.opacity)))
        }
    }
    return background(brush, shape)
}
