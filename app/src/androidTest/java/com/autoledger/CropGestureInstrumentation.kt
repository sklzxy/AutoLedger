package com.autoledger

import android.app.Instrumentation
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent

class CropGestureInstrumentation : Instrumentation() {
    override fun onCreate(arguments: Bundle?) { super.onCreate(arguments); start() }
    override fun onStart() {
        val result = Bundle()
        try {
            val downTime = SystemClock.uptimeMillis()
            val properties = Array(2) { id -> MotionEvent.PointerProperties().apply {
                this.id=id;toolType=MotionEvent.TOOL_TYPE_FINGER
            } }
            fun event(action: Int, count: Int, spread: Float, px: Float, py: Float) {
                val coords=Array(count) { i -> MotionEvent.PointerCoords().apply {
                    x=540f+px+(if(i==0)-spread else spread);y=1120f+py;pressure=1f;size=0.1f
                } }
                val e=MotionEvent.obtain(downTime,SystemClock.uptimeMillis(),action,count,properties,coords,
                    0,0,1f,1f,0,0,InputDevice.SOURCE_TOUCHSCREEN,0)
                check(uiAutomation.injectInputEvent(e,true));e.recycle()
            }
            event(MotionEvent.ACTION_DOWN,1,50f,0f,0f)
            event(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),2,50f,0f,0f)
            for(i in 1..20) {
                event(MotionEvent.ACTION_MOVE,2,50f+i*4f,i*1f,-i*2f)
                SystemClock.sleep(18)
            }
            event(MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),2,130f,20f,-40f)
            event(MotionEvent.ACTION_UP,1,130f,20f,-40f)
            result.putString("stream","PASS: injected two simultaneous fingers, pinch 2.6x and centroid pan\n")
            finish(-1,result)
        } catch(error:Throwable) {
            result.putString("stream","FAIL: ${error.stackTraceToString()}\n");finish(0,result)
        }
    }
}
