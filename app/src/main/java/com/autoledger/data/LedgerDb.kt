package com.autoledger.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class LedgerDb private constructor(ctx: Context) :
    SQLiteOpenHelper(ctx, "ledger.db", null, DB_VERSION) {

    override fun onCreate(db: SQLiteDatabase) {
        createTx(db)
        createCatalog(db)
        createBudget(db)
        seedCatalog(db)
        seedRules(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            // v1 -> v2：交易表补「账户」字段，新增分类 / 账户 / 预算表
            try {
                db.execSQL("ALTER TABLE tx ADD COLUMN account TEXT NOT NULL DEFAULT ''")
            } catch (e: Exception) {
                // 列已存在就跳过
            }
            createCatalog(db)
            createBudget(db)
            seedCatalog(db)
        }
    }

    private fun createTx(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS tx (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                amount_cents INTEGER NOT NULL,
                direction INTEGER NOT NULL,
                merchant TEXT NOT NULL DEFAULT '',
                note TEXT NOT NULL DEFAULT '',
                category TEXT NOT NULL DEFAULT '其他',
                account TEXT NOT NULL DEFAULT '',
                source TEXT NOT NULL DEFAULT 'manual',
                ts INTEGER NOT NULL,
                order_no TEXT NOT NULL DEFAULT '',
                ignored INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_tx_ts ON tx(ts)")
        db.execSQL(
            "CREATE UNIQUE INDEX IF NOT EXISTS idx_tx_order ON tx(order_no) WHERE order_no <> ''"
        )
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS rules (id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "keyword TEXT NOT NULL, category TEXT NOT NULL, priority INTEGER NOT NULL DEFAULT 0)"
        )
    }

    private fun createCatalog(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS categories (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                emoji TEXT NOT NULL DEFAULT '📝',
                kind INTEGER NOT NULL DEFAULT -1,
                sort INTEGER NOT NULL DEFAULT 0,
                builtin INTEGER NOT NULL DEFAULT 0,
                last_used INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS accounts (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                emoji TEXT NOT NULL DEFAULT '💳',
                sort INTEGER NOT NULL DEFAULT 0,
                builtin INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
    }

    private fun createBudget(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS budgets (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                month TEXT NOT NULL,
                category TEXT NOT NULL DEFAULT '',
                amount_cents INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS idx_budget ON budgets(month, category)")
    }

    private fun seedCatalog(db: SQLiteDatabase) {
        val count = db.rawQuery("SELECT COUNT(*) FROM categories", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
        if (count > 0) return

        val st = db.compileStatement(
            "INSERT INTO categories(name, emoji, kind, sort, builtin, last_used) VALUES(?, ?, ?, ?, 1, 0)"
        )
        DEFAULT_EXPENSE_CATEGORIES.forEachIndexed { i, pair ->
            st.clearBindings()
            st.bindString(1, pair.first)
            st.bindString(2, pair.second)
            st.bindLong(3, -1)
            st.bindLong(4, i.toLong())
            st.executeInsert()
        }
        DEFAULT_INCOME_CATEGORIES.forEachIndexed { i, pair ->
            st.clearBindings()
            st.bindString(1, pair.first)
            st.bindString(2, pair.second)
            st.bindLong(3, 1)
            st.bindLong(4, i.toLong())
            st.executeInsert()
        }

        val sa = db.compileStatement(
            "INSERT INTO accounts(name, emoji, sort, builtin) VALUES(?, ?, ?, 1)"
        )
        DEFAULT_ACCOUNTS.forEachIndexed { i, pair ->
            sa.clearBindings()
            sa.bindString(1, pair.first)
            sa.bindString(2, pair.second)
            sa.bindLong(3, i.toLong())
            sa.executeInsert()
        }
    }

    private fun seedRules(db: SQLiteDatabase) {
        val count = db.rawQuery("SELECT COUNT(*) FROM rules", null).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }
        if (count > 0) return
        val st = db.compileStatement("INSERT INTO rules(keyword, category, priority) VALUES(?, ?, ?)")
        DefaultRules.LIST.forEach { pair ->
            st.clearBindings()
            st.bindString(1, pair.first)
            st.bindString(2, pair.second)
            st.bindLong(3, 0)
            st.executeInsert()
        }
    }

    companion object {
        private const val DB_VERSION = 2

        @Volatile
        private var instance: LedgerDb? = null

        fun get(ctx: Context): LedgerDb {
            return instance ?: synchronized(this) {
                instance ?: LedgerDb(ctx.applicationContext).also { instance = it }
            }
        }
    }
}
