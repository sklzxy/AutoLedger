package com.autoledger.data

import android.content.Context
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * 支付宝 / 微信 导出的账单 CSV 导入导出。
 * - 支付宝导出是 GBK 编码
 * - 微信导出是 UTF-8（在加密 zip 里，需要先用密码解压取出 csv）
 */
object CsvIo {

    data class ImportResult(
        val added: Int = 0,
        val merged: Int = 0,
        val skipped: Int = 0,
        val error: String? = null
    )

    private const val MAX_BYTES = 20 * 1024 * 1024

    fun importCsv(ctx: Context, uri: Uri): ImportResult {
        val bytes = try {
            ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        } catch (e: Exception) {
            null
        } ?: return ImportResult(error = "无法读取文件")

        if (bytes.size > MAX_BYTES) return ImportResult(error = "文件太大")
        val text = decode(bytes)
        val lines = text.split("\n").map { it.trimEnd('\r') }
        if (lines.isEmpty()) return ImportResult(error = "空文件")

        var header: List<String>? = null
        var headerIndex = -1
        for ((i, line) in lines.withIndex()) {
            if (line.isBlank()) continue
            val cells = parseRow(line)
            if (cells.any { it.contains("交易时间") }) {
                header = cells
                headerIndex = i
                break
            }
        }
        val h = header ?: return ImportResult(error = "没找到表头（需要支付宝或微信导出的账单 csv）")

        var iTime = -1
        var iAmount = -1
        var iDir = -1
        var iMerchant = -1
        var iStatus = -1
        var iOrder = -1
        var iCat = -1
        var iDesc = -1
        for ((i, raw) in h.withIndex()) {
            val c = raw.replace(" ", "")
            if (iTime < 0 && (c.contains("交易时间") || c == "时间")) iTime = i
            if (iAmount < 0 && c.contains("金额")) iAmount = i
            if (iDir < 0 && (c.contains("收/支") || c.contains("收支"))) iDir = i
            if (iMerchant < 0 && c.contains("对方")) iMerchant = i
            if (iStatus < 0 && c.contains("状态")) iStatus = i
            if (iOrder < 0 && c.contains("单号")) iOrder = i
            if (iCat < 0 && (c.contains("分类") || c.contains("类型"))) iCat = i
            if (iDesc < 0 && (c.contains("商品") || c.contains("说明"))) iDesc = i
        }
        if (iTime < 0 || iAmount < 0 || iDir < 0) {
            return ImportResult(error = "表头格式不认识（缺交易时间/金额/收/支）")
        }

        var added = 0
        var merged = 0
        var skipped = 0

        for (idx in (headerIndex + 1) until lines.size) {
            val line = lines[idx]
            if (line.isBlank()) continue
            val cells = parseRow(line)
            if (cells.size <= maxOf(iTime, iAmount, iDir)) continue

            val dirText = cells[iDir]
            val direction = when {
                dirText.contains("支出") -> -1
                dirText.contains("收入") -> 1
                else -> continue
            }

            if (iStatus >= 0 && iStatus < cells.size) {
                val st = cells[iStatus]
                if (st.contains("失败") || st.contains("关闭") || st.contains("撤销")) continue
            }

            val cents = Money.toCents(cells[iAmount]) ?: continue
            val absCents = if (cents < 0) -cents else cents
            if (absCents <= 0) continue

            val ts = Dates.parseDateTime(cells[iTime]) ?: continue
            val merchant = (
                if (iMerchant >= 0 && iMerchant < cells.size) cells[iMerchant] else ""
                ).ifBlank {
                if (iDesc >= 0 && iDesc < cells.size) cells[iDesc] else ""
            }.trim()
            val orderNo = if (iOrder >= 0 && iOrder < cells.size) {
                cells[iOrder].filter { it.isLetterOrDigit() }
            } else ""

            var cat: String? = null
            if (iCat >= 0 && iCat < cells.size) {
                val raw = cells[iCat]
                cat = CATEGORIES.firstOrNull { raw.contains(it) }
            }

            val p = ParsedPayment(
                amountCents = absCents,
                direction = direction,
                merchant = merchant,
                note = "",
                category = cat,
                source = Source.CSV,
                ts = ts,
                orderNo = orderNo
            )
            when (val r = TxStore.insert(ctx, p)) {
                is TxStore.Ins.Added -> added++
                is TxStore.Ins.Merged -> merged++
                else -> skipped++
            }
        }
        return ImportResult(added, merged, skipped)
    }

    /** 导出全部流水，UTF-8 带 BOM，Excel 直接能打开 */
    fun exportCsv(ctx: Context, uri: Uri): Int {
        val rows = TxStore.allOrdered(ctx)
        val sb = StringBuilder()
        sb.append("时间,收支,金额,商户,分类,账户,备注,来源\n")
        for (t in rows) {
            sb.append(esc(Dates.dateTime(t.ts))).append(',')
                .append(if (t.isExpense) "支出" else "收入").append(',')
                .append(Money.fmt(t.amountCents)).append(',')
                .append(esc(t.merchant)).append(',')
                .append(esc(t.category)).append(',')
                .append(esc(t.account)).append(',')
                .append(esc(t.note)).append(',')
                .append(esc(Source.label(t.source))).append('\n')
        }
        try {
            ctx.contentResolver.openOutputStream(uri)?.use { os ->
                os.write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
                os.write(sb.toString().toByteArray(Charsets.UTF_8))
            }
        } catch (e: Exception) {
            return -1
        }
        return rows.size
    }

    private fun esc(s: String): String {
        if (s.isEmpty()) return ""
        return if (s.contains(',') || s.contains('"') || s.contains('\n')) {
            "\"" + s.replace("\"", "\"\"") + "\""
        } else s
    }

    private fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        return try {
            val dec = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            dec.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: Exception) {
            String(bytes, Charset.forName("GBK"))
        }
    }

    private fun parseRow(line: String): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        var inQuote = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' -> {
                    if (inQuote && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuote = !inQuote
                    }
                }
                c == ',' && !inQuote -> {
                    out.add(sb.toString().trim())
                    sb.setLength(0)
                }
                else -> sb.append(c)
            }
            i++
        }
        out.add(sb.toString().trim())
        return out
    }
}
