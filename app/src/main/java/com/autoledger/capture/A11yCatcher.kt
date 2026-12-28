package com.autoledger.capture

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.autoledger.data.Diag

/** 通知里拿不到金额时，读「支付成功 / 转账成功」页面兜底 */
class A11yCatcher : AccessibilityService() {

    private var lastPkg = ""
    private var lastAt = 0L
    private var lastLogAt = 0L
    private val texts = ArrayList<String>(64)

    override fun onServiceConnected() {
        super.onServiceConnected()
        Diag.add(applicationContext, "读屏", "无障碍服务已连接")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        Diag.add(applicationContext, "读屏", "无障碍服务被解绑（系统停用或被关闭）")
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // 任何异常都只记日志，绝不让整个进程崩掉——进程崩掉会被系统判定为「服务异常」而停用
        try {
            handle(event)
        } catch (e: Throwable) {
            Diag.add(applicationContext, "读屏异常", e.toString())
        }
    }

    private fun handle(event: AccessibilityEvent?) {
        val e = event ?: return
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            e.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return

        val pkg = e.packageName?.toString() ?: return
        if (pkg !in PayParser.SUPPORTED_PACKAGES) return

        val now = System.currentTimeMillis()
        // 同一个页面内容变化很频繁，节流一下
        if (pkg == lastPkg && now - lastAt < 1200L) return

        val root = rootInActiveWindow ?: return
        texts.clear()
        collect(root, 0)
        if (texts.isEmpty()) return

        // 每 3 秒记一条屏幕文字，能看出到底有没有读到页面
        if (now - lastLogAt > 3000L) {
            lastLogAt = now
            Diag.add(applicationContext, "读屏", "$pkg: " + texts.joinToString(" | "))
        }

        val parsed = PayParser.parseScreen(pkg, texts, now) ?: return
        lastPkg = pkg
        lastAt = now
        Capture.submit(applicationContext, parsed)
    }

    private fun collect(node: AccessibilityNodeInfo?, depth: Int) {
        if (node == null || depth > 30 || texts.size >= 120) return
        val t = node.text?.toString()
        if (!t.isNullOrBlank()) texts.add(t)
        val d = node.contentDescription?.toString()
        if (!d.isNullOrBlank() && d != t) texts.add(d)
        for (i in 0 until node.childCount) {
            collect(node.getChild(i), depth + 1)
        }
    }

    override fun onInterrupt() {}
}
