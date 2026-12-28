package com.autoledger.data

import android.content.ContentValues
import android.content.Context

/** 分类 / 账户的增删改查 */
object CatalogStore {

    private fun db(ctx: Context) = LedgerDb.get(ctx).writableDatabase

    fun categories(ctx: Context, kind: Int): List<Category> {
        val out = ArrayList<Category>()
        db(ctx).rawQuery(
            "SELECT id, name, emoji, kind, sort, builtin, last_used FROM categories " +
                "WHERE kind = ? ORDER BY sort ASC, id ASC",
            arrayOf(kind.toString())
        ).use { c ->
            while (c.moveToNext()) {
                out.add(
                    Category(
                        id = c.getLong(0),
                        name = c.getString(1),
                        emoji = c.getString(2),
                        kind = c.getInt(3),
                        sort = c.getInt(4),
                        builtin = c.getInt(5) != 0,
                        lastUsed = c.getLong(6)
                    )
                )
            }
        }
        return out
    }

    fun allCategories(ctx: Context): List<Category> =
        categories(ctx, -1) + categories(ctx, 1)

    fun addCategory(ctx: Context, name: String, emoji: String, kind: Int): Boolean {
        val n = name.trim()
        if (n.isEmpty()) return false
        val exists = db(ctx).rawQuery(
            "SELECT id FROM categories WHERE name = ? AND kind = ?", arrayOf(n, kind.toString())
        ).use { it.moveToFirst() }
        if (exists) return false
        val v = ContentValues()
        v.put("name", n)
        v.put("emoji", emoji.ifBlank { "📝" })
        v.put("kind", kind)
        v.put("sort", 100)
        v.put("builtin", 0)
        return db(ctx).insert("categories", null, v) > 0
    }

    fun updateCategory(ctx: Context, id: Long, name: String, emoji: String) {
        val n = name.trim()
        if (n.isEmpty()) return
        val old = db(ctx).rawQuery("SELECT name FROM categories WHERE id = ?", arrayOf(id.toString()))
            .use { if (it.moveToFirst()) it.getString(0) else null } ?: return
        val v = ContentValues()
        v.put("name", n)
        v.put("emoji", emoji.ifBlank { "📝" })
        db(ctx).update("categories", v, "id = ?", arrayOf(id.toString()))
        if (old != n) {
            // 历史记录跟着改名
            val t = ContentValues()
            t.put("category", n)
            db(ctx).update("tx", t, "category = ?", arrayOf(old))
        }
    }

    fun deleteCategory(ctx: Context, id: Long) {
        db(ctx).delete("categories", "id = ?", arrayOf(id.toString()))
    }

    fun categoryByName(ctx: Context, name: String): Category? {
        db(ctx).rawQuery(
            "SELECT id, name, emoji, kind, sort, builtin, last_used FROM categories WHERE name = ? LIMIT 1",
            arrayOf(name)
        ).use { c ->
            if (c.moveToFirst()) {
                return Category(
                    id = c.getLong(0), name = c.getString(1), emoji = c.getString(2),
                    kind = c.getInt(3), sort = c.getInt(4), builtin = c.getInt(5) != 0,
                    lastUsed = c.getLong(6)
                )
            }
        }
        return null
    }

    fun accounts(ctx: Context): List<Account> {
        val out = ArrayList<Account>()
        db(ctx).rawQuery(
            "SELECT id, name, emoji, sort FROM accounts ORDER BY sort ASC, id ASC", null
        ).use { c ->
            while (c.moveToNext()) {
                out.add(Account(c.getLong(0), c.getString(1), c.getString(2), c.getInt(3)))
            }
        }
        return out
    }

    fun addAccount(ctx: Context, name: String, emoji: String): Boolean {
        val n = name.trim()
        if (n.isEmpty()) return false
        val exists = db(ctx).rawQuery(
            "SELECT id FROM accounts WHERE name = ?", arrayOf(n)
        ).use { it.moveToFirst() }
        if (exists) return false
        val v = ContentValues()
        v.put("name", n)
        v.put("emoji", emoji.ifBlank { "💳" })
        v.put("sort", 100)
        v.put("builtin", 0)
        return db(ctx).insert("accounts", null, v) > 0
    }

    fun deleteAccount(ctx: Context, id: Long) {
        db(ctx).delete("accounts", "id = ?", arrayOf(id.toString()))
    }
}
