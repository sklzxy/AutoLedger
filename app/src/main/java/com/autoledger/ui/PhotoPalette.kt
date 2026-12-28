package com.autoledger.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.LinkedHashMap
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/** A deterministic pair of representative opaque ARGB colors extracted from a photo. */
data class PhotoPalette(val primaryArgb: Int, val secondaryArgb: Int)

/**
 * Extracts a palette without Android APIs. RGB is accumulated in a 5-bit-per-channel
 * quantized histogram, avoiding an expensive whole-image clustering pass.
 */
fun extractPhotoPalette(pixels: IntArray): PhotoPalette {
    data class Bin(var count: Int = 0, var r: Long = 0, var g: Long = 0, var b: Long = 0) {
        fun color(): Rgb = Rgb((r / count).toInt(), (g / count).toInt(), (b / count).toInt())
    }
    val histogram = HashMap<Int, Bin>()
    var visible = 0
    for (pixel in pixels) {
        if ((pixel ushr 24) == 0) continue
        val red = (pixel ushr 16) and 255
        val green = (pixel ushr 8) and 255
        val blue = pixel and 255
        val key = ((red ushr 3) shl 10) or ((green ushr 3) shl 5) or (blue ushr 3)
        val bin = histogram.getOrPut(key) { Bin() }
        bin.count++
        bin.r += red.toLong()
        bin.g += green.toLong()
        bin.b += blue.toLong()
        visible++
    }
    if (visible == 0) return PhotoPalette(OPAQUE_NEUTRAL, OPAQUE_NEUTRAL)

    val entries = histogram.values.map { it to it.color() }
    val chromatic = entries.any { (_, c) -> c.saturation >= CHROMATIC_THRESHOLD }
    // A small saturation preference lets vivid colors stand out, but cannot overturn
    // a clearly more populous color. In a neutral image, use plain population counts.
    val primary = entries.maxBy { (bin, color) ->
        bin.count * (if (chromatic) 1.0 + color.saturation * 0.12 else 1.0)
    }
    val mainColor = primary.second

    val secondary = entries.asSequence().filter { (bin, _) -> bin !== primary.first && bin.count >= max(1, visible / 100) }
        .maxByOrNull { (bin, color) ->
            val proportion = bin.count.toDouble() / visible
            val separation = if (chromatic && mainColor.saturation >= CHROMATIC_THRESHOLD && color.saturation >= CHROMATIC_THRESHOLD) {
                // Favor a distinct hue, while preserving enough weight for visible accents.
                val distance = hueDistance(mainColor, color)
                0.20 + distance * 0.80
            } else {
                // Neutral palettes distinguish shades by luminance instead of invented hue.
                0.35 + abs(mainColor.luminance - color.luminance) * 0.65
            }
            proportion * separation * (if (chromatic) 0.65 + color.saturation * 0.35 else 1.0)
        }

    return PhotoPalette(
        primary.second.argb(),
        secondary?.second?.argb() ?: primary.second.argb()
    )
}

private data class Rgb(val r: Int, val g: Int, val b: Int) {
    val maxChannel get() = max(r, max(g, b))
    val minChannel get() = min(r, min(g, b))
    val saturation: Double get() = if (maxChannel == 0) 0.0 else (maxChannel - minChannel).toDouble() / maxChannel
    val luminance: Double get() = (0.2126 * r + 0.7152 * g + 0.0722 * b) / 255.0
    val hue: Double get() {
        val delta = (maxChannel - minChannel).toDouble()
        if (delta == 0.0) return 0.0
        val h = when (maxChannel) {
            r -> ((g - b) / delta) % 6.0
            g -> (b - r) / delta + 2.0
            else -> (r - g) / delta + 4.0
        }
        return (h * 60.0 + 360.0) % 360.0
    }
    fun argb() = (0xff shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
}

private fun hueDistance(a: Rgb, b: Rgb): Double {
    val radians = Math.toRadians(a.hue - b.hue)
    return (1.0 - cos(radians)).coerceIn(0.0, 2.0) / 2.0
}

private const val CHROMATIC_THRESHOLD = 0.16
private const val OPAQUE_NEUTRAL = -0x1

/** Sidecar-backed photo palette cache. Photos and sidecars are expected to be app-private. */
object PhotoPaletteStore {
    private const val MAGIC = 0x50414c54 // PALT
    private const val ALGORITHM_VERSION = 1
    private const val MAX_EDGE = 128
    private data class CacheKey(val path: String, val revision: Long)

    private val memory = object : LinkedHashMap<CacheKey, PhotoPalette>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, PhotoPalette>?): Boolean = size > 4
    }

    suspend fun load(path: String, revision: Long): PhotoPalette? = withContext(Dispatchers.IO) {
        val key = CacheKey(path, revision)
        synchronized(memory) { memory[key]?.let { return@withContext it } }
        val photo = File(path)
        if (!photo.isFile) return@withContext null
        val sidecar = File(path + ".palette")
        readSidecar(sidecar, revision)?.let { palette ->
            synchronized(memory) { memory[key] = palette }
            return@withContext palette
        }

        var bitmap: Bitmap? = null
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(photo.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
            var sample = 1
            while (max(bounds.outWidth / sample, bounds.outHeight / sample) > MAX_EDGE * 2) sample *= 2
            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            bitmap = BitmapFactory.decodeFile(photo.absolutePath, options) ?: return@withContext null
            val decoded = bitmap!!
            val longest = max(decoded.width, decoded.height)
            val sampled = if (longest > MAX_EDGE) {
                Bitmap.createScaledBitmap(decoded, max(1, decoded.width * MAX_EDGE / longest), max(1, decoded.height * MAX_EDGE / longest), true)
            } else decoded
            val pixels = IntArray(sampled.width * sampled.height)
            sampled.getPixels(pixels, 0, sampled.width, 0, 0, sampled.width, sampled.height)
            val palette = extractPhotoPalette(pixels)
            if (sampled !== decoded) sampled.recycle()
            synchronized(memory) { memory[key] = palette }
            writeSidecar(sidecar, revision, palette)
            palette
        } catch (_: Exception) {
            null
        } finally {
            bitmap?.recycle()
        }
    }

    private fun readSidecar(file: File, revision: Long): PhotoPalette? { return try {
        if (!file.isFile || file.length() != 24L) return null
        DataInputStream(file.inputStream().buffered()).use { input ->
            if (input.readInt() != MAGIC || input.readInt() != ALGORITHM_VERSION || input.readLong() != revision) null
            else PhotoPalette(input.readInt(), input.readInt())
        }
    } catch (_: Exception) { null }
    }

    private fun writeSidecar(file: File, revision: Long, palette: PhotoPalette) {
        val temporary = File(file.parentFile, file.name + ".tmp")
        try {
            DataOutputStream(FileOutputStream(temporary).buffered()).use { output ->
                output.writeInt(MAGIC)
                output.writeInt(ALGORITHM_VERSION)
                output.writeLong(revision)
                output.writeInt(palette.primaryArgb)
                output.writeInt(palette.secondaryArgb)
            }
            if (!temporary.renameTo(file)) temporary.delete()
        } catch (_: Exception) { temporary.delete() }
    }
}
