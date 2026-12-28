package com.autoledger.data

/** 交易来源 */
object Source {
    const val NOTIF = "notif"
    const val A11Y = "a11y"
    const val SMS = "sms"
    const val CSV = "csv"
    const val MANUAL = "manual"

    fun label(s: String): String = when (s) {
        NOTIF -> "通知"
        A11Y -> "读屏"
        SMS -> "短信"
        CSV -> "导入"
        else -> "手动"
    }
}

/** 默认支出分类：名称 -> 图标 */
val DEFAULT_EXPENSE_CATEGORIES: List<Pair<String, String>> = listOf(
    "餐饮" to "🍜",
    "交通" to "🚌",
    "购物" to "🛒",
    "娱乐" to "🎮",
    "生活缴费" to "💡",
    "医疗" to "💊",
    "学习" to "📚",
    "住房" to "🏠",
    "人情" to "🎁",
    "转账" to "💸",
    "信用卡还款" to "💳",
    "其他" to "📝"
)

/** 默认收入分类 */
val DEFAULT_INCOME_CATEGORIES: List<Pair<String, String>> = listOf(
    "工资" to "💰",
    "奖金" to "🎉",
    "理财" to "📈",
    "兼职" to "🧾",
    "红包" to "🧧",
    "退款" to "↩️",
    "其他收入" to "➕"
)

val DEFAULT_ACCOUNTS: List<Pair<String, String>> = listOf(
    "现金" to "💵",
    "微信" to "💚",
    "支付宝" to "🔷",
    "银行卡" to "🏦",
    "信用卡" to "💳"
)

/** CSV 导入时用来把「餐饮美食」这类外部分类映射过来 */
val CATEGORIES: List<String> =
    (DEFAULT_EXPENSE_CATEGORIES + DEFAULT_INCOME_CATEGORIES).map { it.first }.distinct()

data class Txn(
    val id: Long = 0L,
    val amountCents: Long,
    val direction: Int,
    val merchant: String,
    val note: String,
    val category: String,
    val source: String,
    val ts: Long,
    val orderNo: String = "",
    val account: String = ""
) {
    val isExpense: Boolean get() = direction < 0
    val signedCents: Long get() = if (isExpense) -amountCents else amountCents

    /** 列表里显示的第一行文字 */
    val title: String get() = merchant.ifBlank { note }.ifBlank { category }
}

data class Category(
    val id: Long,
    val name: String,
    val emoji: String,
    val kind: Int,        // -1 支出, 1 收入
    val sort: Int = 0,
    val builtin: Boolean = false,
    val lastUsed: Long = 0L
)

data class Account(
    val id: Long,
    val name: String,
    val emoji: String,
    val sort: Int = 0
)

data class Budget(
    val id: Long,
    val month: String,       // yyyy-MM
    val category: String,    // "" 表示总预算
    val amountCents: Long
)

/** 采集层的统一产物，未入库前 */
data class ParsedPayment(
    val amountCents: Long,
    val direction: Int,
    val merchant: String,
    val note: String = "",
    val category: String? = null,
    val source: String,
    val ts: Long,
    val orderNo: String = "",
    val account: String = ""
)

data class Rule(
    val id: Long,
    val keyword: String,
    val category: String
)
