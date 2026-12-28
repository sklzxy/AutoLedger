package com.autoledger.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.*
import org.junit.Test

class GlassStyleTest {
    @Test fun transparencyEndpointsAndClamping() {
        assertEquals(1f, cardOpacity(0), 0.0001f)
        assertEquals(0f, cardOpacity(100), 0.0001f)
        assertEquals(0.72f, cardOpacity(28), 0.0001f)
        assertEquals(1f, cardOpacity(-5), 0.0001f)
        assertEquals(0f, cardOpacity(150), 0.0001f)
    }
    @Test fun presetsHaveDistinctGradients() {
        val styles = (0..3).map { makeGlassStyle(BgConfig(enabled = true, preset = it), false, null) }
        assertEquals(4, styles.map { it.start }.distinct().size)
        styles.forEach { assertNotEquals(it.start, it.end) }
        assertTrue(styles[3].dark)
        assertTrue(styles[3].text.luminance() > 0.8f)
    }
    @Test fun photoTonesAreNotFixedPresets() {
        val cfg = BgConfig(enabled = true, path = "private/photo.jpg", dim = 0)
        val warm = makeGlassStyle(cfg, false, PhotoPalette(0xFFF09C54.toInt(), 0xFFE5B387.toInt()))
        val cool = makeGlassStyle(cfg, false, PhotoPalette(0xFF489AD2.toInt(), 0xFF6EBAB0.toInt()))
        assertTrue(warm.start.red > warm.start.blue)
        assertTrue(cool.start.blue > cool.start.red)
        assertNotEquals(warm.start, cool.start)
        assertNotEquals(warm.heroStart, cool.heroStart)
    }
    @Test fun opaqueCardsHaveReadableTextForAllPresetsAndThemes() {
        for (dark in listOf(false, true)) for (preset in 0..3) {
            val style = makeGlassStyle(BgConfig(enabled = true, preset = preset, cardTransparency = 0), dark, null)
            for (base in listOf(style.start, style.end, style.heroStart, style.heroEnd)) {
                val a = base.luminance(); val b = style.text.luminance()
                val contrast = (maxOf(a,b)+0.05f)/(minOf(a,b)+0.05f)
                assertTrue("preset=$preset dark=$dark contrast=$contrast", contrast >= 4.5f)
            }
        }
    }
}
