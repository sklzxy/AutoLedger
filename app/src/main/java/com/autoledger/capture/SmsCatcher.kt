package com.autoledger.capture

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SmsMessage
import com.autoledger.data.Diag

/** 银行卡扣款 / 入账短信 */
class SmsCatcher : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        try {
            handle(context, intent)
        } catch (e: Throwable) {
            Diag.add(context.applicationContext, "短信异常", e.toString())
        }
    }

    private fun handle(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val msgs = try {
            Telephony.Sms.Intents.getMessagesFromIntent(intent)
        } catch (e: Throwable) {
            null
        } ?: return
        if (msgs.isEmpty()) return

        // 长短信会被拆成多条，按发送方合并
        val groups = LinkedHashMap<String, MutableList<SmsMessage>>()
        for (m in msgs) {
            val addr = m.originatingAddress ?: ""
            groups.getOrPut(addr) { ArrayList() }.add(m)
        }

        for ((addr, parts) in groups) {
            val body = parts.joinToString("") { it.messageBody ?: "" }
            val ts = parts.firstOrNull()?.timestampMillis ?: System.currentTimeMillis()
            Diag.add(context.applicationContext, "短信", "$addr | $body")
            val parsed = PayParser.parseSms(addr, body, ts) ?: continue
            Capture.submit(context.applicationContext, parsed)
        }
    }
}
