package com.autoledger.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.autoledger.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** 一张内置渐变，不用照片也能换个心情 */
data class BgPreset(val name: String, val colors: List<Color>)

val BG_PRESETS: List<BgPreset> = listOf(
    BgPreset("晨雾", listOf(Color(0xFFC7D2FE), Color(0xFFFBCFE8), Color(0xFFA7F3D0))),
    BgPreset("暖霞", listOf(Color(0xFFFDBA74), Color(0xFFF9A8D4), Color(0xFFC4B5FD))),
    BgPreset("青瓷", listOf(Color(0xFF99F6E4), Color(0xFFBFDBFE), Color(0xFFDDD6FE))),
    BgPreset("深空", listOf(Color(0xFF1B1B3A), Color(0xFF2A2A5E), Color(0xFF101024)))
)

data class BgConfig(
    val enabled: Boolean = false,
    val path: String = "",
    val preset: Int = 0,
    val dim: Int = 30,
    val blur: Int = 0,
    val fit: Int = 0,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
    val photoScale: Float = 1f,
    val scope: Int = 1,
    val cardTransparency: Int = 28,
    val photoRevision: Long = 0L
) {
    // 路径在载入配置/导入时验证；绘制和滑动过程中不访问文件系统。
    val hasPhoto: Boolean get() = path.isNotEmpty()

    /** 有可用背景：开关打开且至少有一张照片或一个预设 */
    val active: Boolean get() = enabled && (hasPhoto || preset >= 0)
}

fun readBgConfig(ctx: Context): BgConfig = BgConfig(
    enabled = Prefs.bgEnabled(ctx),
    path = Prefs.bgPath(ctx).takeIf { it.isNotEmpty() && File(it).isFile } ?: "",
    preset = Prefs.bgPreset(ctx),
    dim = Prefs.bgDim(ctx),
    blur = Prefs.bgBlur(ctx),
    fit = Prefs.bgFit(ctx),
    offsetX = Prefs.bgOffsetX(ctx),
    offsetY = Prefs.bgOffsetY(ctx),
    photoScale = Prefs.bgPhotoScale(ctx),
    scope = Prefs.bgScope(ctx),
    cardTransparency = Prefs.bgCardTransparency(ctx),
    photoRevision = Prefs.bgPhotoRevision(ctx)
)

fun resetBgConfig(ctx: Context) {
    Prefs.setBgEnabled(ctx, false)
    Prefs.setBgPath(ctx, "")
    Prefs.setBgDim(ctx, 34)
    Prefs.setBgBlur(ctx, 0)
    Prefs.setBgFit(ctx, 0)
    Prefs.setBgOffsetX(ctx, 0f)
    Prefs.setBgOffsetY(ctx, 0f)
    Prefs.setBgPhotoScale(ctx, 1f)
    Prefs.setBgScope(ctx, 1)
    Prefs.setBgTranslucentCards(ctx, true)
    Prefs.setBgCardTransparency(ctx, 28)
}

/** 把相册里选中的照片压到合适尺寸存进应用私有目录，避免占空间和权限问题 */
object BgStore {

    private const val FILE_NAME = "bg_custom.jpg"
    private const val MAX_SIDE = 2000

    fun importImage(ctx: Context, uri: Uri): String? {
        val bitmap = runCatching { decodeRotated(ctx, uri) }.getOrNull() ?: return null
        val file = File.createTempFile("bg_custom_", ".jpg", ctx.filesDir)
        return try {
            FileOutputStream(file).use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out))
            }
            file.absolutePath
        } catch (_: Exception) {
            file.delete()
            null
        } finally {
            bitmap.recycle()
        }
    }

    fun clearImage(ctx: Context) = discardImage(ctx, Prefs.bgPath(ctx))

    fun discardImage(ctx: Context, path: String) {
        if (path.isEmpty()) return
        runCatching {
            val file = File(path)
            if (file.parentFile?.canonicalFile == ctx.filesDir.canonicalFile && file.name.startsWith("bg_custom")) {
                file.delete()
                File("$path.palette").delete()
            }
        }
    }

    private fun decodeRotated(ctx: Context, uri: Uri): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val w = bounds.outWidth
        val h = bounds.outHeight
        if (w <= 0 || h <= 0) return null

        var sample = 1
        while (w / sample > MAX_SIDE || h / sample > MAX_SIDE) sample *= 2

        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return null

        val degrees = runCatching {
            ctx.contentResolver.openInputStream(uri)?.use { stream ->
                when (ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
        }.getOrDefault(0f)

        if (degrees == 0f) return raw
        val matrix = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        if (rotated !== raw) raw.recycle()
        return rotated
    }
}

/** 限制长边尺寸；全尺寸背景和设置预览共享最多两张解码图。 */
private fun decodeSampledBitmap(path: String): ImageBitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
    var sample = 1
    while (bounds.outWidth / sample > 2200 || bounds.outHeight / sample > 2200) sample *= 2
    BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}.getOrNull()

private object BackgroundImages {
    private val mutex = kotlinx.coroutines.sync.Mutex()
    private val cache = object : LinkedHashMap<String, ImageBitmap>(3, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?): Boolean = size > 2
    }
    suspend fun load(path: String, revision: Long): ImageBitmap? = withContext(Dispatchers.IO) {
        mutex.lock()
        try {
            val key = "$path@$revision"
            cache[key] ?: decodeSampledBitmap(path)?.also { cache[key] = it }
        } finally { mutex.unlock() }
    }
}

@Composable
internal fun rememberBgBitmap(path: String, revision: Long = 0L): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(initialValue = null, path, revision) {
        value = null
        if (path.isNotEmpty()) value = BackgroundImages.load(path, revision)
    }
    return bitmap
}

/**
 * 铺满整屏的背景层：照片或渐变 + 压暗 + 可选模糊。
 * 放在最底层，内容画在它上面。
 */
@Composable
fun AppBackground(
    config: BgConfig,
    dark: Boolean,
    modifier: Modifier = Modifier,
    bitmap: ImageBitmap? = if (config.hasPhoto) rememberBgBitmap(config.path, config.photoRevision) else null
) {
    Box(modifier.fillMaxSize()) {
        if (config.hasPhoto) {
            if (bitmap != null) {
                val base = if (config.blur > 0) Modifier.blur(config.blur.dp) else Modifier
                if (config.fit == 1) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().then(base)
                    )
                } else {
                    // 手动框选过位置/缩放的照片，按用户选择的取景绘制
                    BackgroundPhoto(
                        bitmap = bitmap,
                        offsetX = config.offsetX,
                        offsetY = config.offsetY,
                        scale = config.photoScale,
                        modifier = Modifier.fillMaxSize().then(base)
                    )
                }
            } else {
                BrushBackground(config, dark)
            }
        } else {
            BrushBackground(config, dark)
        }

        // 压暗，保证文字和卡片可读
        val dimAlpha = (config.dim.coerceIn(0, 80)) / 100f
        if (dimAlpha > 0f) {
            Box(
                Modifier.fillMaxSize().background(
                    Color.Black.copy(alpha = dimAlpha * if (dark) 0.72f else 0.55f)
                )
            )
        }
    }
}

/**
 * 按「铺满 + 用户缩放 + 用户平移」绘制照片，并将平移限制在照片范围内，避免露出空白边。
 * 设置里的取景预览和主界面共用同一套计算，保证所见即所得。
 */
@Composable
internal fun BackgroundPhoto(
    bitmap: ImageBitmap,
    offsetX: Float,
    offsetY: Float,
    scale: Float,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier.clipToBounds()) {
        val density = LocalDensity.current
        val boxW = with(density) { maxWidth.toPx() }
        val boxH = with(density) { maxHeight.toPx() }
        if (boxW > 0f && boxH > 0f) {
            val zoom = scale.coerceIn(MIN_PHOTO_SCALE, MAX_PHOTO_SCALE)
            // Image + ContentScale.Crop 已经把画面铺满容器；能移动的余量只来自缩放，
            // 所以上限是 (zoom-1)/2，避免拖动后露出黑边。
            val limit = (zoom - 1f) / 2f
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                    translationX = offsetX.coerceIn(-limit, limit) * boxW
                    translationY = offsetY.coerceIn(-limit, limit) * boxH
                }
            )
        }
    }
}

internal const val MIN_PHOTO_SCALE = 1f
internal const val MAX_PHOTO_SCALE = 4f

@Composable
private fun BrushBackground(config: BgConfig, dark: Boolean) {    val preset = BG_PRESETS.getOrNull(config.preset) ?: BG_PRESETS[0]
    val colors = if (dark) {
        preset.colors.map { c -> Color(c.red * 0.45f, c.green * 0.45f, c.blue * 0.5f) }
    } else preset.colors
    Box(
        Modifier.fillMaxSize().background(
            Brush.linearGradient(colors)
        )
    )
}
