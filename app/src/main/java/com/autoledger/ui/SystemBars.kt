package com.autoledger.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.core.view.WindowCompat
import kotlin.math.max
import kotlin.math.min

/** 上下系统栏都透明，背景连续；仅改变图标明暗，不隐藏系统信息。 */
@Composable
internal fun AppSystemBars(background: Color, config: BgConfig?, dark: Boolean, bitmap: ImageBitmap?, backgroundSize: IntSize) {
    val view = LocalView.current
    val density = LocalDensity.current
    val width = backgroundSize.width.toFloat().coerceAtLeast(1f)
    val height = backgroundSize.height.toFloat().coerceAtLeast(1f)
    val statusHeight = WindowInsets.statusBars.getTop(density).toFloat()
    val navigationHeight = WindowInsets.navigationBars.getBottom(density).toFloat()
    // 卡片透明度变化不会触发重新取样。
    val appearance = remember(config?.path, config?.photoRevision, config?.preset, config?.dim, config?.fit,
        config?.offsetX, config?.offsetY, config?.photoScale,
        bitmap, dark, background, width, height, statusHeight, navigationHeight) {
        fun lightAt(y: Float): Boolean {
            if (config == null) return useDarkStatusBarIcons(background.luminance())
            val photo = bitmap?.asAndroidBitmap()
            val preset = BG_PRESETS.getOrNull(config.preset) ?: BG_PRESETS[0]
            val colors = if (dark) preset.colors.map { Color(it.red * 0.45f, it.green * 0.45f, it.blue * 0.5f) } else preset.colors
            val shade = Color.Black.copy(alpha = config.dim.coerceIn(0, 80) / 100f * if (dark) 0.72f else 0.55f)
            var luminance = 0f
            for (fraction in StatusBarSampleFractions) {
                val x = fraction * width
                val base = if (photo != null) {
                    val cover = if (config.fit == 1) min(width / photo.width, height / photo.height)
                        else max(width / photo.width, height / photo.height)
                    if (config.fit == 1) {
                        val px = (x - (width - photo.width * cover) / 2f) / cover
                        val py = (y - (height - photo.height * cover) / 2f) / cover
                        if (px >= 0f && py >= 0f && px < photo.width && py < photo.height) Color(photo.getPixel(px.toInt(), py.toInt())) else background
                    } else {
                        // 与 BackgroundPhoto 相同的缩放 + 平移，保证取样落在用户实际看到的区域
                        val zoom = config.photoScale.coerceIn(MIN_PHOTO_SCALE, MAX_PHOTO_SCALE)
                        val limit = (zoom - 1f) / 2f
                        val tx = config.offsetX.coerceIn(-limit, limit) * width
                        val ty = config.offsetY.coerceIn(-limit, limit) * height
                        val preX = width / 2f + (x - width / 2f - tx) / zoom
                        val preY = height / 2f + (y - height / 2f - ty) / zoom
                        val px = (preX - (width - photo.width * cover) / 2f) / cover
                        val py = (preY - (height - photo.height * cover) / 2f) / cover
                        if (px >= 0f && py >= 0f && px < photo.width && py < photo.height) Color(photo.getPixel(px.toInt(), py.toInt())) else background
                    }
                } else {
                    val progress = ((x * width + y * height) / (width * width + height * height)).coerceIn(0f, 1f)
                    val stop = progress * (colors.size - 1)
                    val index = stop.toInt().coerceAtMost(colors.lastIndex - 1)
                    lerp(colors[index], colors[index + 1], stop - index)
                }
                luminance += shade.compositeOver(base).luminance()
            }
            return useDarkStatusBarIcons(luminance / StatusBarSampleFractions.size)
        }
        lightAt(statusHeight / 2f) to lightAt(height - navigationHeight / 2f - 1f)
    }
    SideEffect {
        val window = view.context.findActivity()?.window ?: return@SideEffect
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) window.navigationBarDividerColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = appearance.first
            isAppearanceLightNavigationBars = appearance.second
        }
    }
}

internal val StatusBarSampleFractions = listOf(0.04f, 0.08f, 0.12f, 0.16f, 0.20f, 0.24f, 0.76f, 0.80f, 0.84f, 0.88f, 0.92f, 0.96f)
internal fun useDarkStatusBarIcons(backgroundLuminance: Float): Boolean = backgroundLuminance > 0.179f
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
