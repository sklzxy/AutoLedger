package com.autoledger.ui

import org.junit.Assert.*
import org.junit.Test

class CropGeometryTest {
    @Test fun fixedFrameKeepsScreenAspectAndCoversWithImage() {
        val g = CropGeometry.create(4000f, 2000f, 1080f, 1600f, 0.45f)
        val p = g.initial()
        assertEquals(0.45f, g.frameWidth / g.frameHeight, 0.0001f)
        // 选框接近屏幕高度，不因原图是横图而缩小
        assertTrue(g.frameHeight >= g.canvasHeight * 0.6f)
        // 初始状态横向照片按高度铺满选框，允许左右超出由用户平移
        assertTrue(g.imageHeight * p.scale >= g.frameHeight - 0.01f)
        assertTrue(g.imageWidth * p.scale >= g.frameWidth - 0.01f)
    }
    @Test fun zoomOutToMinimumStillCoversFrame() {
        val g = CropGeometry.create(4000f, 2000f, 1080f, 1600f, 0.45f)
        val p = g.transform(g.initial(), 540f, 800f, 0f, 0f, 0.001f)
        assertTrue(g.imageHeight * p.scale >= g.frameHeight - 0.01f)
        assertTrue(g.imageWidth * p.scale >= g.frameWidth - 0.01f)
    }
    @Test fun imageMovesWhileFrameStaysFixed() {
        val g = CropGeometry.create(4000f, 2000f, 1080f, 1600f, 0.45f)
        val p = g.initial()
        val before = g.region(p)
        val next = g.transform(p, 540f, 800f, 200f, 0f, 1f)
        assertTrue(g.region(next).left < before.left)
        assertEquals(g.frameWidth, g.region(next).width * g.imageWidth * next.scale, 0.01f)
    }
    @Test fun pinchCenterPreservesTheTouchedSourcePoint() {
        val g = CropGeometry.create(3000f, 5000f, 1080f, 1700f, 0.45f)
        val old = g.initial()
        val cx = 500f; val cy = 750f
        val next = g.transform(old, cx, cy, 0f, 0f, 1.7f)
        val beforeX = (cx - 540f - old.x) / old.scale
        val afterX = (cx - 540f - next.x) / next.scale
        assertEquals(beforeX, afterX, 0.01f)
        assertEquals(1.7f, next.scale / old.scale, 0.0001f)
    }
    @Test fun extremeDragsNeverSelectOutsideOriginal() {
        for ((w,h) in listOf(4000f to 2000f, 1200f to 9000f, 1000f to 1000f)) {
            val g = CropGeometry.create(w,h,1080f,1600f,0.45f)
            for (zoom in listOf(0.01f,1f,4f,100f)) for (sign in listOf(-1f,1f)) {
                val p = g.transform(g.initial(), 540f, 800f, sign*100000f, sign*100000f, zoom)
                val r = g.region(p)
                assertTrue(r.left >= 0f && r.top >= 0f)
                assertTrue(r.left + r.width <= 1.0001f && r.top + r.height <= 1.0001f)
                assertEquals(0.45f, r.width*w/(r.height*h),0.0001f)
            }
        }
    }
    @Test fun savedRegionReopensInTheSamePlace() {
        val g = CropGeometry.create(3000f,4000f,1080f,1600f,0.45f)
        val p = g.transform(g.initial(), 450f,750f,100f,-120f,2.1f)
        val r = g.region(p)
        val restored = g.region(g.restore(r))
        assertEquals(r.left, restored.left,0.0001f)
        assertEquals(r.top, restored.top,0.0001f)
        assertEquals(r.width, restored.width,0.0001f)
        assertEquals(r.height, restored.height,0.0001f)
    }
}
