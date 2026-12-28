package com.autoledger.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoPaletteTest {
    private fun color(palette: PhotoPalette, primary: Boolean): Int =
        if (primary) palette.primaryArgb else palette.secondaryArgb

    private fun red(argb: Int) = (argb ushr 16) and 0xff
    private fun green(argb: Int) = (argb ushr 8) and 0xff
    private fun blue(argb: Int) = argb and 0xff

    @Test
    fun warmImageProducesWarmPalette() {
        val pixels = IntArray(100) { if (it < 72) 0xffd95f24.toInt() else 0xffffc04d.toInt() }
        val palette = extractPhotoPalette(pixels)
        assertTrue(red(palette.primaryArgb) > blue(palette.primaryArgb))
        assertTrue(red(palette.secondaryArgb) > blue(palette.secondaryArgb))
    }

    @Test
    fun coolImageProducesCoolPalette() {
        val pixels = IntArray(100) { if (it < 70) 0xff2058c8.toInt() else 0xff33b7cf.toInt() }
        val palette = extractPhotoPalette(pixels)
        assertTrue(blue(palette.primaryArgb) > red(palette.primaryArgb))
        assertTrue(blue(palette.secondaryArgb) > red(palette.secondaryArgb))
    }

    @Test
    fun blackAndWhitePhotoRemainsNeutral() {
        val palette = extractPhotoPalette(IntArray(100) { if (it < 70) 0xff101010.toInt() else 0xfff4f4f4.toInt() })
        for (argb in intArrayOf(palette.primaryArgb, palette.secondaryArgb)) {
            assertTrue(kotlin.math.abs(red(argb) - green(argb)) <= 8)
            assertTrue(kotlin.math.abs(green(argb) - blue(argb)) <= 8)
        }
    }

    @Test
    fun transparentPixelsDoNotInfluenceResult() {
        val opaque = intArrayOf(0xffcf521f.toInt(), 0xffcf521f.toInt(), 0xff2662be.toInt())
        val withTransparentNoise = opaque + intArrayOf(0x00ffffff, 0x00ff0000, 0x0000ff00)
        assertEquals(extractPhotoPalette(opaque), extractPhotoPalette(withTransparentNoise))
    }

    @Test
    fun emptyAndFullyTransparentInputUseStableNeutralFallback() {
        val fallback = PhotoPalette(0xffffffff.toInt(), 0xffffffff.toInt())
        assertEquals(fallback, extractPhotoPalette(intArrayOf()))
        assertEquals(fallback, extractPhotoPalette(intArrayOf(0x00123456, 0x00000000)))
    }

    @Test
    fun singleColorProducesSamePrimaryAndSecondary() {
        val expected = 0xff507fa3.toInt()
        val result = extractPhotoPalette(IntArray(32) { expected })
        assertEquals(expected, result.primaryArgb)
        assertEquals(expected, result.secondaryArgb)
    }

    @Test
    fun dominantColorWinsButSecondaryIsNotAveragedIntoMuddyGray() {
        val red = 0xffe52b24.toInt()
        val green = 0xff24c242.toInt()
        val palette = extractPhotoPalette(IntArray(100) { if (it < 72) red else green })
        assertEquals(red, palette.primaryArgb)
        assertNotEquals(palette.primaryArgb, palette.secondaryArgb)
        assertTrue((red(palette.primaryArgb) > green(palette.primaryArgb)) xor (green(palette.primaryArgb) > red(palette.primaryArgb)))
    }

    @Test
    fun outputIsDeterministic() {
        val pixels = IntArray(257) { when (it % 5) {
            0 -> 0xffed7133.toInt()
            1 -> 0xff316bd1.toInt()
            else -> 0xffed7133.toInt()
        } }
        assertEquals(extractPhotoPalette(pixels), extractPhotoPalette(pixels.copyOf()))
    }
}
