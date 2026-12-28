package com.autoledger.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase

object TxStore {

    sealed interface Ins {
        data object Added : Ins
        data class Merged(val id: Long) : Ins
        data object Skipped : Ins
    }

    /** 同一笔支付会被「通知」「读屏」「短信」重复捕获，用时间+金额+方向去重 */
    private const val WINDOW = 3 * 60 * 1000L
    private const val MAX_CENTS = 100_000_000_00L // 1 亿元，防御异常值

    private val lock = Any()
    private val FALLBACK = setOf("微信支付", "支付宝", "抖音支付", "云闪付", "银行卡")

    private fun db(ctx: Context): SQLiteDatabase = LedgerDb.get(ctx).writableDatabase

    private fun isFallback(m: String): Boolean =
        m.isBlank() || FALLBACK.contains(m) || m.endsWith("支付")

    fun insert(ctx: Context, p: ParsedPayment): Ins = synchronized(lock) {
        if (p.amountCents <= 0 || p.amountCents > MAX_CENTS) return Ins.Skipped
        val d = db(ctx)

        if (p.orderNo.isNotBlank()) {
            d.rawQuery("SELECT id FROM tx WHERE order_no = ? LIMIT 1", arrayOf(p.orderNo)).use { c ->
                if (c.moveToFirst()) return Ins.Skipped
            }
        }

        var existId = -1L
        var existMerchant = ""
        d.rawQuery(
            "SELECT id, merchant FROM tx WHERE amount_cents = ? AND direction = ? AND ignored = 0 AND ts BETWEEN ? AND ? LIMIT 1",
            arrayOf(
                p.amountCents.toString(), p.direction.toString(),
                (p.ts - WINDOW).toString(), (p.ts + WINDOW).toString()
            )
        ).use { c ->
            if (c.moveToFirst()) {
                existId = c.getLong(0)
                existMerchant = c.getString(1)
            }
        }

        if (existId >= 0) {
            if (isFallback(existMerchant) && !isFallback(p.merchant)) {
                val v = ContentValues()
                v.put("merchant", p.merchant)
                v.put("category", p.category ?: RuleStore.match(ctx, p.merchant) ?: "其他")
                if (p.orderNo.isNotBlank()) v.put("order_no", p.orderNo)
                if (p.note.isNotBlank()) v.put("note", p.note)
                d.update("tx", v, "id = ?", arrayOf(existId.toString()))
                return Ins.Merged(existId)
            }
            return Ins.Skipped
        }

        val cat = p.category ?: RuleStore.match(ctx, p.merchant) ?: "其他"
        val v = ContentValues()
        v.put("amount_cents", p.amountCents)
        v.put("direction", p.direction)
        v.put("merchant", p.merchant)
        v.put("note", p.note)
        v.put("category", cat)
        v.put("account", p.account)
        v.put("source", p.source)
        v.put("ts", p.ts)
        v.put("order_no", p.orderNo)
        v.put("created_at", System.currentTimeMillis())
        return try {
            d.insertOrThrow("tx", null, v)
            Ins.Added
        } catch (e: Exception) {
            Ins.Skipped
        }
    }

    fun update(ctx: Context, t: Txn) {
        val v = ContentValues()
        v.put("amount_cents", t.amountCents)
        v.put("direction", t.direction)
        v.put("merchant", t.merchant)
        v.put("note", t.note)
        v.put("category", t.category)
        v.put("account", t.account)
        v.put("ts", t.ts)
        db(ctx).update("tx", v, "id = ?", arrayOf(t.id.toString()))
    }

    fun delete(ctx: Context, id: Long) {
        db(ctx).delete("tx", "id = ?", arrayOf(id.toString()))
    }

    fun byId(ctx: Context, id: Long): Txn? {
        db(ctx).rawQuery("SELECT * FROM tx WHERE id = ?", arrayOf(id.toString())).use { c ->
            return if (c.moveToFirst()) read(c) else null
        }
    }

    /** [from, to) 区间内，按时间倒序 */
    fun range(ctx: Context, from: Long, to: Long): List<Txn> {
        val out = ArrayList<Txn>()
        db(ctx).rawQuery(
            "SELECT * FROM tx WHERE ts >= ? AND ts < ? ORDER BY ts DESC, id DESC",
            arrayOf(from.toString(), to.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(read(c))
        }
        return out
    }

    /** 搜索：关键词模糊匹配商户/备注/分类，其余条件可选 */
    fun search(
        ctx: Context,
        keyword: String,
        category: String,
        account: String,
        from: Long,
        to: Long,
        direction: Int
    ): List<Txn> {
        val where = StringBuilder("ts >= ? AND ts < ?")
        val args = arrayListOf(from.toString(), to.toString())

        if (keyword.isNotBlank()) {
            where.append(" AND (merchant LIKE ? OR note LIKE ? OR category LIKE ?)")
            val k = "%$keyword%"
            args.add(k)
            args.add(k)
            args.add(k)
        }
        if (category.isNotBlank()) {
            where.append(" AND category = ?")
            args.add(category)
        }
        if (account.isNotBlank()) {
            where.append(" AND account = ?")
            args.add(account)
        }
        if (direction != 0) {
            where.append(" AND direction = ?")
            args.add(direction.toString())
        }

        val out = ArrayList<Txn>()
        db(ctx).rawQuery(
            "SELECT * FROM tx WHERE $where ORDER BY ts DESC, id DESC",
            args.toTypedArray()
        ).use { c ->
            while (c.moveToNext()) out.add(read(c))
        }
        return out
    }

    fun totals(ctx: Context, from: Long, to: Long): Pair<Long, Long> {
        var expense = 0L
        var income = 0L
        db(ctx).rawQuery(
            "SELECT SUM(CASE WHEN direction < 0 THEN amount_cents ELSE 0 END), " +
                "SUM(CASE WHEN direction > 0 THEN amount_cents ELSE 0 END) " +
                "FROM tx WHERE ts >= ? AND ts < ? AND ignored = 0",
            arrayOf(from.toString(), to.toString())
        ).use { c ->
            if (c.moveToFirst()) {
                expense = c.getLong(0)
                income = c.getLong(1)
            }
        }
        return expense to income
    }

    /** 分类 -> 支出合计，降序 */
    fun categoryTotals(ctx: Context, from: Long, to: Long): List<Pair<String, Long>> {
        val out = ArrayList<Pair<String, Long>>()
        db(ctx).rawQuery(
            "SELECT category, SUM(amount_cents) AS s FROM tx " +
                "WHERE ts >= ? AND ts < ? AND direction < 0 AND ignored = 0 " +
                "GROUP BY category ORDER BY s DESC",
            arrayOf(from.toString(), to.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(c.getString(0) to c.getLong(1))
        }
        return out
    }

    /** 账户 -> 支出合计 */
    fun accountTotals(ctx: Context, from: Long, to: Long): List<Pair<String, Long>> {
        val out = ArrayList<Pair<String, Long>>()
        db(ctx).rawQuery(
            "SELECT account, SUM(amount_cents) AS s FROM tx " +
                "WHERE ts >= ? AND ts < ? AND direction < 0 AND ignored = 0 " +
                "GROUP BY account ORDER BY s DESC",
            arrayOf(from.toString(), to.toString())
        ).use { c ->
            while (c.moveToNext()) out.add(c.getString(0) to c.getLong(1))
        }
        return out
    }

    fun count(ctx: Context): Int {
        db(ctx).rawQuery("SELECT COUNT(*) FROM tx", null).use { c ->
            return if (c.moveToFirst()) c.getInt(0) else 0
        }
    }

    fun allOrdered(ctx: Context): List<Txn> {
        val out = ArrayList<Txn>()
        db(ctx).rawQuery("SELECT * FROM tx ORDER BY ts ASC", null).use { c ->
            while (c.moveToNext()) out.add(read(c))
        }
        return out
    }

    fun clear(ctx: Context) {
        db(ctx).delete("tx", null, null)
    }

    fun importRaw(ctx: Context, t: Txn): Boolean {
        val v = ContentValues()
        v.put("amount_cents", t.amountCents)
        v.put("direction", t.direction)
        v.put("merchant", t.merchant)
        v.put("note", t.note)
        v.put("category", t.category)
        v.put("account", t.account)
        v.put("source", t.source)
        v.put("ts", t.ts)
        v.put("created_at", System.currentTimeMillis())
        return db(ctx).insert("tx", null, v) > 0
    }

    private fun read(c: Cursor): Txn = Txn(
        id = c.getLong(c.getColumnIndexOrThrow("id")),
        amountCents = c.getLong(c.getColumnIndexOrThrow("amount_cents")),
        direction = c.getInt(c.getColumnIndexOrThrow("direction")),
        merchant = c.getString(c.getColumnIndexOrThrow("merchant")),
        note = c.getString(c.getColumnIndexOrThrow("note")),
        category = c.getString(c.getColumnIndexOrThrow("category")),
        source = c.getString(c.getColumnIndexOrThrow("source")),
        ts = c.getLong(c.getColumnIndexOrThrow("ts")),
        orderNo = c.getString(c.getColumnIndexOrThrow("order_no")),
        account = c.getString(c.getColumnIndexOrThrow("account"))
    )
}
