package com.autoledger.data

import android.content.ContentValues
import android.content.Context

/** 预算按「月份 + 分类」存，category 为空串表示当月总预算 */
object BudgetStore {

    private fun db(ctx: Context) = LedgerDb.get(ctx).writableDatabase

    fun get(ctx: Context, month: String, category: String = ""): Long {
        db(ctx).rawQuery(
            "SELECT amount_cents FROM budgets WHERE month = ? AND category = ? LIMIT 1",
            arrayOf(month, category)
        ).use { c ->
            return if (c.moveToFirst()) c.getLong(0) else 0L
        }
    }

    fun all(ctx: Context, month: String): List<Budget> {
        val out = ArrayList<Budget>()
        db(ctx).rawQuery(
            "SELECT id, month, category, amount_cents FROM budgets WHERE month = ? ORDER BY category ASC",
            arrayOf(month)
        ).use { c ->
            while (c.moveToNext()) {
                out.add(Budget(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3)))
            }
        }
        return out
    }

    fun set(ctx: Context, month: String, category: String, cents: Long) {
        if (cents <= 0) {
            db(ctx).delete("budgets", "month = ? AND category = ?", arrayOf(month, category))
            return
        }
        val v = ContentValues()
        v.put("month", month)
        v.put("category", category)
        v.put("amount_cents", cents)
        db(ctx).insertWithOnConflict("budgets", null, v, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** 把上个月的预算整份复制到本月 */
    fun copyFrom(ctx: Context, fromMonth: String, toMonth: String): Int {
        val list = all(ctx, fromMonth)
        list.forEach { set(ctx, toMonth, it.category, it.amountCents) }
        return list.size
    }
}
