package com.autoledger.capture

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.autoledger.data.Diag
import com.autoledger.data.Money
import com.autoledger.data.ParsedPayment
import com.autoledger.data.Source
import com.autoledger.data.TxStore

/**
 * 所有采集通道（通知 / 读屏 / 短信 / 导入）的统一入口。
 * 线程安全：系统服务可能在任意线程回调。
 */
object Capture {

    /** ViewModel 注册，用于数据变化后刷新界面 */
    @Volatile
    var onChange: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())

    fun submit(ctx: Context, p: ParsedPayment) {
        val r = try {
            TxStore.insert(ctx, p)
        } catch (e: Throwable) {
            null
        }
        val res = when (r) {
            is TxStore.Ins.Added -> "新增"
            is TxStore.Ins.Merged -> "合并"
            is TxStore.Ins.Skipped -> "跳过"
            null -> "异常:被丢弃"
            else -> "?"
        }
        Diag.add(
            ctx, "入库",
            "$res ${Money.fmtYuan(p.amountCents)} ${p.merchant} (${Source.label(p.source)})"
        )
        if (r is TxStore.Ins.Added || r is TxStore.Ins.Merged) {
            main.post { onChange?.invoke() }
        }
    }
}
