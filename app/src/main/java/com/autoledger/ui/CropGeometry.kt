package com.autoledger.ui

import kotlin.math.max
import kotlin.math.min

/** 纯坐标计算：整张正向原图在画布中移动，固定选框映射回原图，不先做居中裁剪。 */
internal data class CropRegion(val left: Float, val top: Float, val width: Float, val height: Float)
internal data class CropPlacement(val scale: Float, val x: Float = 0f, val y: Float = 0f)
internal data class CropGeometry(
    val imageWidth: Float, val imageHeight: Float,
    val canvasWidth: Float, val canvasHeight: Float,
    val frameWidth: Float, val frameHeight: Float
) {
    val frameLeft get() = (canvasWidth - frameWidth) / 2f
    val frameTop get() = (canvasHeight - frameHeight) / 2f
    val fitScale get() = min(canvasWidth / imageWidth, canvasHeight / imageHeight) * 0.92f
    val minScale get() = max(frameWidth / imageWidth, frameHeight / imageHeight)
    val baseScale get() = max(fitScale, minScale)
    val maxScale get() = baseScale * 8f

    fun clamp(placement: CropPlacement): CropPlacement {
        val scale = placement.scale.coerceIn(minScale, maxScale)
        val mx = max(0f, (imageWidth * scale - frameWidth) / 2f)
        val my = max(0f, (imageHeight * scale - frameHeight) / 2f)
        return CropPlacement(scale, placement.x.coerceIn(-mx, mx), placement.y.coerceIn(-my, my))
    }

    fun initial() = clamp(CropPlacement(baseScale))

    /** 缩放以手指中心为锚点，避免捏合时主体跳到画布中心。 */
    fun transform(old: CropPlacement, centerX: Float, centerY: Float, panX: Float, panY: Float, zoom: Float): CropPlacement {
        val nextScale = (old.scale * zoom).coerceIn(minScale, maxScale)
        val factor = nextScale / old.scale
        return clamp(CropPlacement(nextScale,
            (old.x - (centerX - canvasWidth / 2f)) * factor + centerX - canvasWidth / 2f + panX,
            (old.y - (centerY - canvasHeight / 2f)) * factor + centerY - canvasHeight / 2f + panY))
    }

    fun region(placement: CropPlacement): CropRegion {
        val p = clamp(placement)
        val displayWidth = imageWidth * p.scale
        val displayHeight = imageHeight * p.scale
        val width = (frameWidth / displayWidth).coerceIn(0f, 1f)
        val height = (frameHeight / displayHeight).coerceIn(0f, 1f)
        return CropRegion(((displayWidth - frameWidth) / 2f - p.x).div(displayWidth).coerceIn(0f, 1f - width),
            ((displayHeight - frameHeight) / 2f - p.y).div(displayHeight).coerceIn(0f, 1f - height), width, height)
    }

    fun restore(region: CropRegion): CropPlacement {
        val scale = frameWidth / (imageWidth * region.width.coerceAtLeast(0.0001f))
        return clamp(CropPlacement(scale,
            (0.5f - region.left - region.width / 2f) * imageWidth * scale,
            (0.5f - region.top - region.height / 2f) * imageHeight * scale))
    }

    companion object {
        fun create(imageWidth: Float, imageHeight: Float, canvasWidth: Float, canvasHeight: Float, targetAspect: Float): CropGeometry {
            require(imageWidth > 0 && imageHeight > 0 && canvasWidth > 0 && canvasHeight > 0 && targetAspect > 0)
            val height = minOf(canvasHeight * 0.82f, canvasWidth * 0.82f / targetAspect)
            val width = height * targetAspect
            return CropGeometry(imageWidth, imageHeight, canvasWidth, canvasHeight, width, height)
        }
    }
}
