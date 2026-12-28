package com.autoledger.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Paths belong to this app; source retains the exact bytes supplied by the content provider. */
data class CropSource(val sourcePath: String, val previewPath: String)

/** Blocking disk/bitmap work: callers must use Dispatchers.IO, not the UI thread. */
object BackgroundCropStore {
    private const val MAX_SOURCE_BYTES = 50L * 1024 * 1024
    private const val PREVIEW_EDGE = 2000
    private const val CROP_EDGE = 2200

    fun importSource(ctx: Context, uri: Uri): CropSource {
        val source = File.createTempFile("bg_custom_source_", "", ctx.filesDir)
        var preview: File? = null
        try {
            val input = ctx.contentResolver.openInputStream(uri)
                ?: throw IOException("读取图片失败")
            input.use { stream ->
                source.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var count = 0L
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        count += read
                        if (count > MAX_SOURCE_BYTES) throw IOException("图片超过 50MB")
                        output.write(buffer, 0, read)
                    }
                    if (count == 0L) throw IOException("图片文件为空")
                }
            }
            val image = inspect(source)
            preview = File.createTempFile("bg_custom_preview_", ".jpg", ctx.filesDir)
            render(source, image, Box(0.0, 0.0, image.uprightWidth, image.uprightHeight),
                PREVIEW_EDGE, preview)
            return CropSource(source.absolutePath, preview.absolutePath)
        } catch (failure: Throwable) {
            source.delete()
            preview?.delete()
            throw failure
        }
    }

    fun crop(
        ctx: Context,
        sourcePath: String,
        left: Float,
        top: Float,
        width: Float,
        height: Float
    ): String {
        require(left.isFinite() && top.isFinite() && width.isFinite() && height.isFinite()) {
            "裁剪坐标须为有限数值"
        }
        require(left >= 0f && top >= 0f && width > 0f && height > 0f &&
            left <= 1f && top <= 1f && width <= 1f && height <= 1f &&
            left.toDouble() + width <= 1.000001 && top.toDouble() + height <= 1.000001) {
            "裁剪区域须在图片的 0..1 范围内"
        }
        val source = managedFile(ctx, sourcePath)
            ?.takeIf { it.isFile }
            ?: throw IOException("原始图片不存在")
        val image = inspect(source)
        // Normalized coordinates always describe the visually upright image, never EXIF raw axes.
        val box = Box(
            left.toDouble() * image.uprightWidth,
            top.toDouble() * image.uprightHeight,
            min(1.0, left.toDouble() + width) * image.uprightWidth,
            min(1.0, top.toDouble() + height) * image.uprightHeight
        )
        val output = File.createTempFile("bg_custom_crop_", ".jpg", ctx.filesDir)
        try {
            render(source, image, box, CROP_EDGE, output)
            return output.absolutePath
        } catch (failure: Throwable) {
            output.delete()
            throw failure
        }
    }

    /** Only a direct filesDir child with our prefix (including its .palette sidecar) is removed. */
    fun discard(ctx: Context, path: String) {
        val file = managedFile(ctx, path) ?: return
        if (file.isFile) file.delete()
        if (!file.name.endsWith(".palette")) {
            val sidecar = managedFile(ctx, file.absolutePath + ".palette")
            if (sidecar?.isFile == true) sidecar.delete()
        }
    }

    private fun managedFile(ctx: Context, path: String): File? {
        if (path.isBlank()) return null
        val file = File(path).canonicalFile
        return file.takeIf {
            it.parentFile == ctx.filesDir.canonicalFile && it.name.startsWith("bg_custom_")
        }
    }

    private data class Box(val left: Double, val top: Double, val right: Double, val bottom: Double) {
        val width: Double get() = right - left
        val height: Double get() = bottom - top
    }

    private data class ImageInfo(val width: Int, val height: Int, val orientation: Int) {
        val swapped: Boolean get() = orientation in 5..8
        val uprightWidth: Double get() = (if (swapped) height else width).toDouble()
        val uprightHeight: Double get() = (if (swapped) width else height).toDouble()

        // Coordinates are pixel EDGES, not pixel centres: reflections use W/H, not W-1/H-1.
        // EXIF raw -> upright: 1 identity, 2 mirror X, 3 rotate 180, 4 mirror Y,
        // 5 transpose, 6 rotate 90 CW, 7 transverse, 8 rotate 270 CW.
        fun forward(x: Double, y: Double): Pair<Double, Double> = when (orientation) {
            2 -> Pair(width - x, y)
            3 -> Pair(width - x, height - y)
            4 -> Pair(x, height - y)
            5 -> Pair(y, x)
            6 -> Pair(height - y, x)
            7 -> Pair(height - y, width - x)
            8 -> Pair(y, width - x)
            else -> Pair(x, y)
        }

        fun inverse(x: Double, y: Double): Pair<Double, Double> = when (orientation) {
            2 -> Pair(width - x, y)
            3 -> Pair(width - x, height - y)
            4 -> Pair(x, height - y)
            5 -> Pair(y, x)
            6 -> Pair(y, height - x)
            7 -> Pair(width - y, height - x)
            8 -> Pair(width - y, x)
            else -> Pair(x, y)
        }
    }

    private fun inspect(file: File): ImageInfo {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0 ||
            bounds.outMimeType?.startsWith("image/") != true) {
            throw IOException("文件不是可解码的图片")
        }
        // Platform EXIF has no extra Gradle dependency. Formats without EXIF are already upright.
        val orientation = try {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
            ).takeIf { it in 1..8 } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: IOException) {
            ExifInterface.ORIENTATION_NORMAL
        }
        return ImageInfo(bounds.outWidth, bounds.outHeight, orientation)
    }

    @Suppress("DEPRECATION")
    private fun render(file: File, info: ImageInfo, roi: Box, maxEdge: Int, output: File) {
        require(roi.width > 0 && roi.height > 0) { "裁剪区域为空" }
        val scale = min(1.0, maxEdge.toDouble() / max(roi.width, roi.height))
        val outputWidth = max(1, (roi.width * scale).roundToInt()).coerceAtMost(maxEdge)
        val outputHeight = max(1, (roi.height * scale).roundToInt()).coerceAtMost(maxEdge)

        // Inverse-map ALL FOUR upright ROI corners into original-file coordinates. All eight
        // EXIF transforms are axis-aligned isometries, so their enclosing rectangle is exact.
        // Round outwards only for decoding; the final Canvas transform clips the fractional
        // remainder, so surrounding pixels never enlarge the requested output rectangle.
        val corners = arrayOf(
            info.inverse(roi.left, roi.top), info.inverse(roi.right, roi.top),
            info.inverse(roi.left, roi.bottom), info.inverse(roi.right, roi.bottom)
        )
        val raw = Rect(
            floor(corners.minOf { it.first }).toInt().coerceIn(0, info.width - 1),
            floor(corners.minOf { it.second }).toInt().coerceIn(0, info.height - 1),
            ceil(corners.maxOf { it.first }).toInt().coerceIn(1, info.width),
            ceil(corners.maxOf { it.second }).toInt().coerceIn(1, info.height)
        )
        val decoder = BitmapRegionDecoder.newInstance(file.absolutePath, false)
            ?: throw IOException("此图片格式不支持区域解码")
        try {
            var sample = 1
            // Power-of-two sampling retains >= output resolution when memory permits; huge
            // panoramas and low-heap devices receive stronger sampling, never a full-size decode.
            val rawLong = max(raw.width(), raw.height()).toLong()
            while (rawLong / (sample.toLong() * 2) >= max(outputWidth, outputHeight)) {
                sample *= 2
            }
            val outputBytes = outputWidth.toLong() * outputHeight * 4
            val decodeBudget = max(1024L * 1024,
                min(64L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 4) - outputBytes)
            while (estimatedBytes(raw, sample) > decodeBudget && sample < rawLong) {
                sample *= 2
            }
            while (true) {
                try {
                    drawAndSave(decoder, raw, sample, info, roi, outputWidth, outputHeight, output)
                    break
                } catch (oom: OutOfMemoryError) {
                    // drawAndSave recycles every successful allocation before a lower-memory retry.
                    if (sample.toLong() >= rawLong || sample > Int.MAX_VALUE / 2) {
                        throw IOException("图片处理内存不足，请选择较小的裁剪区域", oom)
                    }
                    sample *= 2
                }
            }
        } finally {
            decoder.recycle()
        }
    }

    private fun estimatedBytes(rect: Rect, sample: Int): Long =
        ((rect.width().toLong() + sample - 1) / sample) *
            ((rect.height().toLong() + sample - 1) / sample) * 4

    private fun drawAndSave(
        decoder: BitmapRegionDecoder,
        raw: Rect,
        sample: Int,
        info: ImageInfo,
        roi: Box,
        width: Int,
        height: Int,
        output: File
    ) {
        var decoded: Bitmap? = null
        var result: Bitmap? = null
        try {
            val bitmap = decoder.decodeRegion(raw, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }) ?: throw IOException("图片区域解码失败")
            decoded = bitmap
            val target = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            result = target
            val canvas = Canvas(target)
            canvas.drawColor(Color.WHITE)
            // Three corners determine the full affine map: decoded region -> raw -> upright
            // -> crop-local output. Mirrors/rotations happen while drawing, without another bitmap.
            val src = floatArrayOf(0f, 0f, bitmap.width.toFloat(), 0f, 0f, bitmap.height.toFloat())
            val points = arrayOf(
                info.forward(raw.left.toDouble(), raw.top.toDouble()),
                info.forward(raw.right.toDouble(), raw.top.toDouble()),
                info.forward(raw.left.toDouble(), raw.bottom.toDouble())
            )
            val dst = FloatArray(6)
            points.forEachIndexed { index, point ->
                dst[index * 2] = ((point.first - roi.left) * width / roi.width).toFloat()
                dst[index * 2 + 1] = ((point.second - roi.top) * height / roi.height).toFloat()
            }
            val matrix = Matrix()
            check(matrix.setPolyToPoly(src, 0, dst, 0, 3)) { "图片坐标变换失败" }
            canvas.drawBitmap(bitmap, matrix, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            output.outputStream().buffered().use { stream ->
                if (!target.compress(Bitmap.CompressFormat.JPEG, 94, stream)) {
                    throw IOException("保存裁剪图片失败")
                }
            }
        } finally {
            result?.recycle()
            decoded?.recycle()
        }
    }
}
