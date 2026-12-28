package com.autoledger.data

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** 金额一律以「分」为单位的 Long 存储，避免浮点误差 */
object Money {

    private val PLAIN = Regex("""[0-9]+(\.[0-9]{1,2})?""")

    /** "¥1,234.5" / "1234.56元" / "-12" -> 分 */
    fun toCents(raw: String): Long? {
        var s = raw.trim()
            .replace("¥", "").replace("￥", "").replace("元", "")
            .replace(",", "").replace(",", "")
            .replace("\u00A0", "").replace(" ", "")
        if (s.isEmpty()) return null
        var neg = false
        if (s.startsWith("-") || s.startsWith("－")) {
            neg = true
            s = s.substring(1)
        } else if (s.startsWith("+")) {
            s = s.substring(1)
        }
        if (!PLAIN.matches(s)) return null
        return try {
            val c = BigDecimal(s).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
            if (neg) -c else c
        } catch (e: Exception) {
            null
        }
    }

    /** 分 -> "1,234.56" */
    fun fmt(cents: Long): String {
        val neg = cents < 0
        val v = if (cents == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(cents)
        val yuan = v / 100
        val fen = (v % 100).toString().padStart(2, '0')
        val s = yuan.toString().reversed().chunked(3).joinToString(",").reversed()
        return (if (neg) "-" else "") + s + "." + fen
    }

    fun fmtYuan(cents: Long): String = "¥" + fmt(cents)

    /** 不带千分位，给输入框回填用 */
    fun fmtPlain(cents: Long): String {
        val v = if (cents == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(cents)
        return "${v / 100}.${(v % 100).toString().padStart(2, '0')}"
    }
}

object Dates {

    private val zone: ZoneId get() = ZoneId.systemDefault()
    private val WEEK = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    fun toLocal(ts: Long): LocalDateTime =
        Instant.ofEpochMilli(ts).atZone(zone).toLocalDateTime()

    fun dayKey(ts: Long): String = toLocal(ts).toLocalDate().toString()

    fun dayTitle(ts: Long): String {
        val d = toLocal(ts).toLocalDate()
        val w = WEEK[d.dayOfWeek.value - 1]
        return "${d.monthValue}月${d.dayOfMonth}日 $w"
    }

    fun time(ts: Long): String =
        toLocal(ts).format(DateTimeFormatter.ofPattern("HH:mm"))

    fun dateTime(ts: Long): String =
        toLocal(ts).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))

    fun dateOnly(ts: Long): String =
        toLocal(ts).toLocalDate().toString()

    /** "2026-11"，预算和趋势图按月聚合用 */
    fun monthKey(ts: Long): String = toLocal(ts).toString().substring(0, 7)

    fun monthKey(year: Int, month: Int): String =
        "%04d-%02d".format(year, month)

    fun monthKeyPrefix(ts: Long): String = monthKey(ts)

    fun monthStart(year: Int, month: Int): Long =
        LocalDate.of(year, month, 1).atStartOfDay(zone).toInstant().toEpochMilli()

    fun monthEnd(year: Int, month: Int): Long =
        LocalDate.of(year, month, 1).plusMonths(1).atStartOfDay(zone).toInstant().toEpochMilli()

    fun todayStart(): Long =
        LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()

    /** 用于 CSV 的 "yyyy-MM-dd HH:mm:ss" 等格式 */
    fun parseDateTime(s: String): Long? {
        val t = s.trim()
        if (t.isEmpty()) return null
        val patterns = listOf(
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm",
            "yyyy/MM/dd HH:mm:ss",
            "yyyy/MM/dd HH:mm",
            "yyyy-MM-dd",
            "yyyy/MM/dd"
        )
        for (p in patterns) {
            try {
                val f = DateTimeFormatter.ofPattern(p)
                val dt = if (p.contains("H")) LocalDateTime.parse(t, f)
                else LocalDate.parse(t, f).atStartOfDay()
                return dt.atZone(zone).toInstant().toEpochMilli()
            } catch (_: Exception) {
            }
        }
        return null
    }
}
