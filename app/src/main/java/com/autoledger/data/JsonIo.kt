package com.autoledger.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/**
 * 整库备份 / 恢复（JSON）。换机或误删时用，比 CSV 完整（含账户、分类、预算）。
 */
object JsonIo {

    data class Result(val ok: Boolean, val count: Int = 0, val message: String = "")

    fun export(ctx: Context, uri: Uri): Result {
        try {
            val root = JSONObject()
            root.put("version", 1)
            root.put("exportedAt", System.currentTimeMillis())

            val txs = JSONArray()
            TxStore.allOrdered(ctx).forEach { t ->
                txs.put(
                    JSONObject().apply {
                        put("amount", t.amountCents)
                        put("direction", t.direction)
                        put("merchant", t.merchant)
                        put("note", t.note)
                        put("category", t.category)
                        put("account", t.account)
                        put("source", t.source)
                        put("ts", t.ts)
                    }
                )
            }
            root.put("tx", txs)

            val cats = JSONArray()
            CatalogStore.allCategories(ctx).forEach { c ->
                cats.put(
                    JSONObject().apply {
                        put("name", c.name)
                        put("emoji", c.emoji)
                        put("kind", c.kind)
                    }
                )
            }
            root.put("categories", cats)

            val accts = JSONArray()
            CatalogStore.accounts(ctx).forEach { a ->
                accts.put(
                    JSONObject().apply {
                        put("name", a.name)
                        put("emoji", a.emoji)
                    }
                )
            }
            root.put("accounts", accts)

            ctx.contentResolver.openOutputStream(uri)?.use { os ->
                os.write(root.toString(2).toByteArray(Charsets.UTF_8))
            } ?: return Result(false, message = "无法写入文件")
            return Result(true, TxStore.count(ctx), "已备份 ${TxStore.count(ctx)} 笔记录")
        } catch (e: Exception) {
            return Result(false, message = "备份失败：${e.message}")
        }
    }

    fun import(ctx: Context, uri: Uri): Result {
        try {
            val text = ctx.contentResolver.openInputStream(uri)?.use {
                it.readBytes().toString(Charsets.UTF_8)
            } ?: return Result(false, message = "无法读取文件")

            val root = JSONObject(text)
            var added = 0

            root.optJSONArray("tx")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val t = Txn(
                        amountCents = o.optLong("amount"),
                        direction = o.optInt("direction", -1),
                        merchant = o.optString("merchant"),
                        note = o.optString("note"),
                        category = o.optString("category", "其他"),
                        source = o.optString("source", Source.MANUAL),
                        ts = o.optLong("ts"),
                        account = o.optString("account")
                    )
                    if (t.amountCents > 0 && t.ts > 0 && TxStore.importRaw(ctx, t)) added++
                }
            }
            root.optJSONArray("categories")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    CatalogStore.addCategory(
                        ctx, o.optString("name"), o.optString("emoji", "📝"), o.optInt("kind", -1)
                    )
                }
            }
            root.optJSONArray("accounts")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    CatalogStore.addAccount(ctx, o.optString("name"), o.optString("emoji", "💳"))
                }
            }
            return Result(true, added, "已恢复 $added 笔记录")
        } catch (e: Exception) {
            return Result(false, message = "恢复失败：${e.message}")
        }
    }
}
