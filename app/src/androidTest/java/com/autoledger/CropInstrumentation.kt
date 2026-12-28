package com.autoledger

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.autoledger.data.Prefs
import com.autoledger.ui.BackgroundCropStore
import java.io.File
import kotlin.math.abs

/** 无额外测试依赖：在真实 Android 解码器上验证 EXIF、区域导出和原文件不变。 */
class CropInstrumentation : Instrumentation() {
    private var gesture = false
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        gesture = arguments?.getString("gesture") == "pinch"
        start()
    }
    override fun onStart() {
        val results = Bundle()
        try {
            if (gesture) {
                pinch()
                results.putString("stream", "Injected genuine two-pointer pinch and pan\n")
            } else {
                verifyStore()
                results.putString("stream", "PASS: 8 EXIF orientations, ROI colors/ratio, original bytes, invalid ROI, cleanup\n")
            }
            finish(-1, results)
        } catch (error: Throwable) {
            results.putString("stream", "FAIL: ${error.stackTraceToString()}\n")
            finish(0, results)
        }
    }
    private fun prepareAndOpenCrop() {
        val ctx = targetContext
        val chart = File(ctx.filesDir, "crop-demo-input.jpg")
        val bitmap = Bitmap.createBitmap(2400, 1200, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            val colors = intArrayOf(Color.rgb(166,68,76), Color.rgb(183,143,67), Color.rgb(68,144,103),
                Color.rgb(69,133,177), Color.rgb(108,110,177), Color.rgb(165,102,150))
            val paint = Paint()
            for (i in colors.indices) {
                paint.color = colors[i]; canvas.drawRect(i * 400f, 0f, (i + 1) * 400f, 1200f, paint)
                paint.color = Color.WHITE; paint.textSize = 120f
                canvas.drawText("${'A' + i}", i * 400f + 110f, 260f, paint)
                canvas.drawText("${i * 400}", i * 400f + 60f, 950f, paint)
            }
            paint.color = Color.rgb(249,229,160); canvas.drawCircle(1000f,580f,140f,paint)
            chart.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 96, it)) }
        } finally { bitmap.recycle() }
        val intent = Intent(Intent.ACTION_MAIN)
            .setClassName(ctx.packageName, "com.autoledger.ui.MainActivity")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra("cropDemoPath", chart.absolutePath)
        startActivitySync(intent)
        check(waitText("框选背景", 10_000)) { "原图选框未打开" }
    }

    private fun waitText(label: String, timeoutMs: Long): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            if (uiAutomation.rootInActiveWindow?.findAccessibilityNodeInfosByText(label)?.isNotEmpty() == true) return true
            SystemClock.sleep(120)
        }
        return false
    }

    private fun tapText(label: String, timeoutMs: Long): Boolean {
        val end = SystemClock.uptimeMillis() + timeoutMs
        while (SystemClock.uptimeMillis() < end) {
            val root = uiAutomation.rootInActiveWindow
            val node = root?.findAccessibilityNodeInfosByText(label)?.firstOrNull()
            if (node != null) {
                var target: AccessibilityNodeInfo? = node
                while (target != null && !target.isClickable) target = target.parent
                if (target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
                    SystemClock.sleep(600); return true
                }
            }
            SystemClock.sleep(120)
        }
        return false
    }

    private fun verifyStore() {
        val ctx = targetContext
        val input = File(ctx.cacheDir,"crop-verification-input.jpg")
        val original = Bitmap.createBitmap(1200,800,Bitmap.Config.ARGB_8888)
        val canvas = Canvas(original)
        val paint = Paint()
        val colors = intArrayOf(Color.RED,Color.GREEN,Color.BLUE,Color.YELLOW)
        for(i in 0..3) {
            paint.color=colors[i]
            canvas.drawRect((i%2)*600f,(i/2)*400f,(i%2+1)*600f,(i/2+1)*400f,paint)
        }
        val expected = listOf(
            intArrayOf(0,1,2,3), intArrayOf(1,0,3,2), intArrayOf(3,2,1,0), intArrayOf(2,3,0,1),
            intArrayOf(0,2,1,3), intArrayOf(2,0,3,1), intArrayOf(3,1,2,0), intArrayOf(1,3,0,2))
        try {
            for(orientation in 1..8) {
                input.outputStream().use { original.compress(Bitmap.CompressFormat.JPEG,100,it) }
                ExifInterface(input.absolutePath).apply {
                    setAttribute(ExifInterface.TAG_ORIENTATION,orientation.toString()); saveAttributes()
                }
                val bytes = input.readBytes()
                val source = BackgroundCropStore.importSource(ctx,Uri.fromFile(input))
                val outputs = mutableListOf<String>()
                try {
                    check(File(source.sourcePath).readBytes().contentEquals(bytes)) { "Original changed EXIF $orientation" }
                    val preview = BitmapFactory.decodeFile(source.previewPath)
                    val portrait = orientation>=5
                    check(preview.width == (if(portrait)800 else 1200))
                    check(preview.height == (if(portrait)1200 else 800))
                    preview.recycle()
                    for(q in 0..3) {
                        val output=BackgroundCropStore.crop(ctx,source.sourcePath,
                            if(q%2==0)0f else 0.5f, if(q/2==0)0f else 0.5f,0.5f,0.5f)
                        outputs.add(output)
                        val cropped=BitmapFactory.decodeFile(output)
                        val actual=cropped.getPixel(cropped.width/2,cropped.height/2)
                        val color=colors[expected[orientation-1][q]]
                        check(abs(Color.red(actual)-Color.red(color))<20 && abs(Color.green(actual)-Color.green(color))<20 &&
                            abs(Color.blue(actual)-Color.blue(color))<20) { "Wrong ROI EXIF=$orientation quadrant=$q" }
                        check(cropped.width == (if(portrait)400 else 600))
                        check(cropped.height == (if(portrait)600 else 400))
                        cropped.recycle()
                    }
                    var rejected=false
                    try { BackgroundCropStore.crop(ctx,source.sourcePath,-0.1f,0f,0.5f,0.5f) } catch(_:IllegalArgumentException){rejected=true}
                    check(rejected)
                    check(input.readBytes().contentEquals(bytes)) { "External source changed" }
                } finally {
                    outputs.forEach { BackgroundCropStore.discard(ctx,it) }
                    BackgroundCropStore.discard(ctx,source.sourcePath)
                    BackgroundCropStore.discard(ctx,source.previewPath)
                }
            }
        } finally { original.recycle();input.delete() }
    }
    private fun pinch() {
        prepareAndOpenCrop()
        SystemClock.sleep(800)
        val downTime=SystemClock.uptimeMillis()
        val properties=Array(2){ id -> MotionEvent.PointerProperties().apply{id.let { this.id=it };toolType=MotionEvent.TOOL_TYPE_FINGER} }
        fun event(action:Int, count:Int, spread:Float,dy:Float=0f) {
            val coords=Array(count){ i -> MotionEvent.PointerCoords().apply{
                x=540f+(if(i==0)-spread else spread);y=1000f+dy;pressure=1f;size=0.1f
            } }
            val e=MotionEvent.obtain(downTime,SystemClock.uptimeMillis(),action,count,properties,coords,0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0)
            check(uiAutomation.injectInputEvent(e,true));e.recycle()
        }
        event(MotionEvent.ACTION_DOWN,1,55f)
        event(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),2,55f)
        for(i in 1..15){event(MotionEvent.ACTION_MOVE,2,55f+i*7, -i*3f);SystemClock.sleep(16)}
        event(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),2,160f,-45f)
        event(MotionEvent.ACTION_UP,1,160f,-45f)
    }
}
