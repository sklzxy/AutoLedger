package com.autoledger.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemBarsTest {
    @Test
    fun brightBackgroundUsesDarkIcons() {
        assertTrue(useDarkStatusBarIcons(1f))
        assertTrue(useDarkStatusBarIcons(0.9f))
    }

    @Test
    fun darkBackgroundUsesLightIcons() {
        assertFalse(useDarkStatusBarIcons(0f))
        assertFalse(useDarkStatusBarIcons(0.05f))
    }

    @Test
    fun brightCenterDoesNotHideIconsOnDarkEdges() {
        val sampledLuminance = StatusBarSampleFractions.map { fraction ->
            if (fraction in (1f / 3f)..(2f / 3f)) 1f else 0f
        }.average().toFloat()
        assertFalse(useDarkStatusBarIcons(sampledLuminance))
        assertTrue(StatusBarSampleFractions.any { it < 0.25f })
        assertTrue(StatusBarSampleFractions.any { it > 0.75f })
    }

    @Test
    fun switchesAtBlackWhiteContrastBoundary() {
        assertFalse(useDarkStatusBarIcons(0.179f))
        assertTrue(useDarkStatusBarIcons(0.18f))
    }
}
