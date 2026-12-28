package com.autoledger.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.autoledger.data.Diag

/** 监听微信 / 支付宝 / 抖音 的支付通知 */
class NotificationCatcher : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        Diag.add(applicationContext, "通知", "监听已连接")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        try {
            handle(sbn)
        } catch (e: Throwable) {
            Diag.add(applicationContext, "通知异常", e.toString())
        }
    }

    private fun handle(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val pkg = sbn.packageName ?: return
        if (pkg !in PayParser.SUPPORTED_PACKAGES) return
        val n = sbn.notification ?: return
        val e = n.extras ?: return

        val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val sb = StringBuilder()
        sb.append(e.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty())
        e.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.let {
            if (it.isNotBlank()) sb.append(' ').append(it)
        }
        e.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { line ->
            if (line.isNotBlank()) sb.append(' ').append(line)
        }

        Diag.add(applicationContext, "通知", "$pkg | $title | $sb")

        val parsed = PayParser.parseNotification(pkg, title, sb.toString(), sbn.postTime) ?: return
        Capture.submit(applicationContext, parsed)
    }
}
