package com.autoledger.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** 原图不在 Image 的 Crop 容器里裁掉：绘制整张图片，再叠固定比例的选框与框外遮罩。 */
@Composable
internal fun BackgroundCropDialog(
    session: BackgroundCropSession,
    targetAspect: Float,
    onCancel: () -> Unit,
    onSave: (CropRegion) -> Unit
) {
    val sourcePath = session.source?.previewPath
    val previewState by produceState<Pair<ImageBitmap?, String?>>(null to null, sourcePath) {
        value = null to null
        if (sourcePath != null) value = withContext(Dispatchers.IO) {
            try {
                val image = BitmapFactory.decodeFile(sourcePath)?.asImageBitmap()
                if (image == null) null to "预览文件读取失败，请取消后重新选择原图。" else image to null
            } catch (_: Exception) { null to "照片预览加载失败，请重新选择图片。" }
        }
    }
    val preview = previewState.first
    val previewError = previewState.second
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    val geometry = remember(preview, canvasSize, targetAspect) {
        preview?.let { image ->
            if (canvasSize.width > 0 && canvasSize.height > 0)
                CropGeometry.create(image.width.toFloat(), image.height.toFloat(), canvasSize.width.toFloat(),
                    canvasSize.height.toFloat(), targetAspect)
            else null
        }
    }
    var placement by remember(geometry) {
        mutableStateOf(geometry?.let { g -> session.previousRegion?.let(g::restore) ?: g.initial() })
    }
    val blocked = session.loading || session.saving
    val white = Color(0xFFF5F6FF)
    val dimWhite = Color(0xFFB8BCCB)
    Dialog(onDismissRequest = { if (!session.saving) onCancel() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF101217), contentColor = white) {
            Column(Modifier.fillMaxSize().padding(vertical = 12.dp)) {
                Text("框选背景", modifier = Modifier.padding(horizontal = 20.dp), fontSize = 20.sp, color = white)
                Spacer(Modifier.height(6.dp))
                Text("选框不动，双指缩放和移动原图；只保存框内部分。",
                    modifier = Modifier.padding(horizontal = 20.dp), color = dimWhite, fontSize = 12.sp)
                Text("原图会保留，之后可重新框选其他位置。",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = dimWhite, fontSize = 12.sp)
                Canvas(Modifier.weight(1f).fillMaxWidth().padding(vertical = 8.dp)
                    .background(Color(0xFF171A21))
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(geometry, session.saving) {
                        val g = geometry ?: return@pointerInput
                        if (session.saving) return@pointerInput
                        detectTransformGestures { centroid, pan, zoom, _ ->
                            placement = g.transform(placement ?: g.initial(), centroid.x, centroid.y, pan.x, pan.y, zoom)
                        }
                    }) {
                    val g = geometry
                    val p = placement
                    val image = preview
                    if (g != null && p != null && image != null) {
                        val width = g.imageWidth * p.scale
                        val height = g.imageHeight * p.scale
                        // 直接使用整张正向原图；框外仍能看见待选择的其他位置。
                        drawImage(image,
                            dstOffset = IntOffset(((size.width - width) / 2f + p.x).roundToInt(),
                                ((size.height - height) / 2f + p.y).roundToInt()),
                            dstSize = IntSize(width.roundToInt().coerceAtLeast(1), height.roundToInt().coerceAtLeast(1)))
                        val l = g.frameLeft; val t = g.frameTop
                        val r = l + g.frameWidth; val b = t + g.frameHeight
                        val shade = Color.Black.copy(alpha = 0.64f)
                        drawRect(shade, Offset.Zero, Size(size.width, t))
                        drawRect(shade, Offset(0f,b), Size(size.width, (size.height-b).coerceAtLeast(0f)))
                        drawRect(shade, Offset(0f,t), Size(l,g.frameHeight))
                        drawRect(shade, Offset(r,t), Size((size.width-r).coerceAtLeast(0f),g.frameHeight))
                        drawRect(Color.White, Offset(l,t), Size(g.frameWidth,g.frameHeight), style = Stroke(1.5.dp.toPx()))
                        // 三等分参考线 + 直角选框，和圆角背景预览有明确区别。
                        for (i in 1..2) {
                            val x = l + g.frameWidth * i / 3f
                            val y = t + g.frameHeight * i / 3f
                            drawLine(Color.White.copy(alpha=0.33f),Offset(x,t),Offset(x,b),1.dp.toPx())
                            drawLine(Color.White.copy(alpha=0.33f),Offset(l,y),Offset(r,y),1.dp.toPx())
                        }
                        val corner = minOf(22.dp.toPx(),g.frameWidth/5f)
                        for ((x,signX) in listOf(l to 1f, r to -1f)) for ((y,signY) in listOf(t to 1f,b to -1f)) {
                            drawLine(Color.White,Offset(x,y),Offset(x+corner*signX,y),3.dp.toPx())
                            drawLine(Color.White,Offset(x,y),Offset(x,y+corner*signY),3.dp.toPx())
                        }
                    }
                }
                if (blocked || (sourcePath != null && preview == null && session.error == null && previewError == null)) {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal=20.dp))
                    Text(if (session.saving) "正在从原图裁剪并保存…" else "正在读取原图…",
                        modifier=Modifier.padding(horizontal=20.dp,vertical=6.dp), color=dimWhite,fontSize=12.sp)
                }
                (session.error ?: previewError)?.let { Text(it, modifier=Modifier.padding(horizontal=20.dp),color=Color(0xFFFFB4AB),fontSize=13.sp) }
                val g = geometry
                val p = placement
                if (g != null && p != null) {
                    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Text("缩放", color = dimWhite, fontSize = 12.sp)
                        Slider(value = p.scale.coerceIn(g.minScale,g.maxScale),
                            onValueChange = { next -> placement = g.transform(p, g.canvasWidth/2f,g.canvasHeight/2f,0f,0f,next/p.scale) },
                            enabled = !blocked,
                            valueRange = g.minScale..g.maxScale,
                            modifier = Modifier.weight(1f).padding(horizontal=8.dp))
                        Text("${"%.1f".format(p.scale / g.baseScale)}×", color=white,fontSize=12.sp)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                    TextButton(onClick={ placement=geometry?.initial() },enabled=!blocked && geometry!=null) {
                        Text("重置原图",color=dimWhite)
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick=onCancel,enabled=!session.saving) { Text("取消",color=white) }
                    Button(onClick={ if (g != null && p != null) onSave(g.region(p)) },
                        enabled=!blocked && g!=null && p!=null,
                        colors=ButtonDefaults.buttonColors(containerColor=Color(0xFFCAD2FF),contentColor=Color(0xFF202545))) {
                        Text(if(session.saving) "保存中" else "使用框内区域")
                    }
                }
            }
        }
    }
}
