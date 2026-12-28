package com.autoledger.data

import android.content.Context

/**
 * 轻量诊断日志：把「收到了什么 → 解析出什么 → 入没入库」记下来，
 * 方便定位「为什么这一笔没记上」。只存本机，开关在设置页。
 */
object Diag {

    private const val PREFS = "diag"
    private const val KEY = "log"
    private const val MAX_LINES = 120
    private val lock = Any()

    fun add(ctx: Context, tag: String, msg: String) {
        val time = Dates.time(System.currentTimeMillis())
        val line = "$time [$tag] " + msg.replace("\n", " ").take(280)
        synchronized(lock) {
            val sp = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val old = sp.getString(KEY, "").orEmpty()
            val lines = ArrayList<String>(old.length / 40 + 2)
            if (old.isNotEmpty()) old.split("\n").forEach { lines.add(it) }
            lines.add(line)
            while (lines.size > MAX_LINES) lines.removeAt(0)
            sp.edit().putString(KEY, lines.joinToString("\n")).apply()
        }
    }

    fun dump(ctx: Context): String = synchronized(lock) {
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "").orEmpty()
    }

    fun clear(ctx: Context) {
        synchronized(lock) {
            ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(KEY).apply()
        }
    }
}
