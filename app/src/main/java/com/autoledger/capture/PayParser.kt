package com.autoledger.capture

import com.autoledger.data.Money
import com.autoledger.data.ParsedPayment
import com.autoledger.data.Source
import kotlin.math.abs

/**
 * 把「通知文本 / 屏幕文本 / 银行短信」解析成统一的一笔交易。
 * 全部正则都在这里，方便按各家 App 的改版单独调整。
 */
object PayParser {

    const val PKG_WECHAT = "com.tencent.mm"
    const val PKG_ALIPAY = "com.eg.android.AlipayGphone"
    const val PKG_DOUYIN = "com.ss.android.ugc.aweme"
    const val PKG_DOUYIN_LITE = "com.ss.android.ugc.aweme.lite"
    const val PKG_UNIONPAY = "com.unionpay"

    val SUPPORTED_PACKAGES: Set<String> = setOf(
        PKG_WECHAT, PKG_ALIPAY, PKG_DOUYIN, PKG_DOUYIN_LITE, PKG_UNIONPAY
    )

    fun platformName(pkg: String): String = when (pkg) {
        PKG_WECHAT -> "微信支付"
        PKG_ALIPAY -> "支付宝"
        PKG_DOUYIN, PKG_DOUYIN_LITE -> "抖音支付"
        PKG_UNIONPAY -> "云闪付"
        else -> "平台支付"
    }

    // ---------- 通用词表 ----------

    private val SKIP_WORDS = listOf(
        "验证码", "登录", "中奖", "贷款", "额度提升", "免费领取", "抢红包",
        "支付密码", "修改密码", "绑定", "解绑"
    )

    private val MARKETING_WORDS = listOf(
        "满", "返现", "立减", "优惠", "活动", "积分", "抽奖", "推荐",
        "办理", "申请", "额度", "免息", "分期手续费"
    )

    // ---------- 金额 ----------

    private val AMOUNT_REGEXES = listOf(
        Regex("""[¥￥]\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""),
        Regex("""([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*元"""),
        Regex("""人民币\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""")
    )

    /** 界面上的裸数字金额（支付宝结果页有时不带 ¥） */
    private val BARE_AMOUNT = Regex("""(?<![\d.])([0-9]{1,7}\.[0-9]{2})(?![\d.])""")

    private data class Hit(val cents: Long, val index: Int)

    private fun hits(text: String, withBare: Boolean): List<Hit> {
        val out = ArrayList<Hit>()
        for (re in AMOUNT_REGEXES) {
            for (m in re.findAll(text)) {
                val c = Money.toCents(m.groupValues[1]) ?: continue
                if (c > 0) out.add(Hit(c, m.range.first))
            }
        }
        if (withBare) {
            for (m in BARE_AMOUNT.findAll(text)) {
                val v = m.groupValues[1].toDoubleOrNull() ?: continue
                if (v < 0.01 || v > 999999.0) continue
                val c = (v * 100).toLong()
                val idx = m.range.first
                if (out.none { abs(it.index - idx) <= 6 }) out.add(Hit(c, idx))
            }
        }
        return out.sortedBy { it.index }
    }

    // ---------- 方向 ----------

    /**
     * 收/支判断按「信号强度」排序，先命中先赢：
     * 退款 > 别人给你的转账 > 收款类 > 支出类 > 付款类。
     * 简单的「同时出现收入词和支出词就算支出」会把「收入（转账）」这类短信判反。
     */
    private fun direction(text: String): Int = when {
        // 「支付成功 / 付款成功」是硬信号：页面或通知里再出现「到账」也不能判成收入
        (text.contains("支付成功") || text.contains("付款成功") || text.contains("消费成功")) &&
            !text.contains("收款") && !text.contains("退款") -> -1
        text.contains("退款") -> 1
        text.contains("发红包") -> -1
        text.contains("给你转账") || text.contains("向你转账") || text.contains("转账给你") -> 1
        text.contains("收款") || text.contains("收入") || text.contains("转入") ||
            text.contains("入账") || text.contains("收到") || text.contains("返现") ||
            text.contains("存入") || text.contains("到账") -> 1
        text.contains("支出") || text.contains("消费") || text.contains("扣款") ||
            text.contains("扣费") || text.contains("取现") -> -1
        text.contains("付款") || text.contains("支付") || text.contains("转出") ||
            text.contains("缴费") || text.contains("续费") || text.contains("还款") ||
            text.contains("转账") || text.contains("分期") -> -1
        else -> 0
    }

    // ---------- 商户 ----------

    private val MERCHANT_REGEXES = listOf(
        Regex("""向\s*(.{1,24}?)\s*(?:付款|支付|转账)"""),
        Regex("""转账给\s*(.{1,24})"""),
        Regex("""转账到\s*(.{1,24})"""),
        Regex("""付款给\s*(.{1,24})"""),
        Regex("""在\s*(.{1,24}?)\s*(?:消费|付款|支付)"""),
        Regex("""收款方[：:]\s*(.{1,24})"""),
        Regex("""商户[：:]\s*(.{1,24})"""),
        Regex("""收款人[：:]\s*(.{1,24})"""),
        Regex("""来自\s*(.{1,24})""")
    )

    private val ORDER_REGEX =
        Regex("""(?:订单号|交易单号|流水号|商户单号)[：:]\s*([A-Za-z0-9\-]{6,40})""")

    private fun cleanMerchant(raw: String): String {
        var s = raw.trim()
            .replace("\n", " ")
            .trim(' ', '，', ',', '。', '.', '、', ':', '：', '(', ')', '（', '）')
        if (s.length > 20) s = s.substring(0, 20)
        // 商户名里不该出现金额，出现说明抓错了
        if (s.any { it.isDigit() } && s.contains("元")) s = ""
        return s
    }

    private fun merchantOf(text: String): String? {
        for (re in MERCHANT_REGEXES) {
            val m = re.find(text) ?: continue
            val s = cleanMerchant(m.groupValues[1])
            if (s.length >= 1 && !s.contains("¥") && !s.contains("￥")) return s
        }
        return null
    }

    private fun orderNoOf(text: String): String =
        ORDER_REGEX.find(text)?.groupValues?.get(1) ?: ""

    // ---------- 通知 ----------

    fun parseNotification(pkg: String, title: String, text: String, ts: Long): ParsedPayment? {
        if (pkg !in SUPPORTED_PACKAGES) return null
        val content = (title + " " + text).replace(Regex("\\s+"), " ").trim()
        if (content.length < 2) return null
        if (SKIP_WORDS.any { content.contains(it) }) return null

        val hit = hits(content, withBare = false).firstOrNull() ?: return null
        val dir = direction(content)
        if (dir == 0) return null

        val merchant = merchantOf(content) ?: platformName(pkg)
        return ParsedPayment(
            amountCents = hit.cents,
            direction = dir,
            merchant = merchant,
            note = "",
            category = null,
            source = Source.NOTIF,
            ts = ts,
            orderNo = orderNoOf(content)
        )
    }

    // ---------- 读屏 ----------

    private val SUCCESS_WORDS = listOf(
        "支付成功", "付款成功", "交易成功", "已支付", "支付完成", "付款完成",
        "收款成功", "已收款", "到账", "支付金额", "付款金额", "实付", "消费成功",
        // 微信/支付宝转账给个人不会生成支付通知，只能靠读这页
        "转账成功", "转账完成", "已转账"
    )

    fun parseScreen(pkg: String, texts: List<String>, ts: Long): ParsedPayment? {
        if (pkg !in SUPPORTED_PACKAGES) return null
        val content = texts.joinToString(" ").replace(Regex("\\s+"), " ").trim()
        if (content.length < 4) return null
        if (SKIP_WORDS.any { content.contains(it) }) return null
        if (SUCCESS_WORDS.none { content.contains(it) }) return null

        val kwIdx = SUCCESS_WORDS.map { content.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: 0
        val all = hits(content, withBare = true)
        if (all.isEmpty()) return null

        // 取离「支付成功」等关键词最近的那个金额，避免抓到页面上的余额
        val best = all.minByOrNull { abs(it.index - kwIdx) } ?: return null
        if (abs(best.index - kwIdx) > 150) return null

        val dir = direction(content).let { if (it == 0) -1 else it }
        val merchant = merchantOf(content) ?: platformName(pkg)
        return ParsedPayment(
            amountCents = best.cents,
            direction = dir,
            merchant = merchant,
            note = "",
            category = null,
            source = Source.A11Y,
            ts = ts,
            orderNo = orderNoOf(content)
        )
    }

    // ---------- 银行短信 ----------

    private val SMS_AMOUNT = Regex(
        """(?:消费|支出|扣款|支付|转出|取现|还款|付款)\s*(?:人民币)?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*元"""
    )
    private val SMS_AMOUNT_IN = Regex(
        """(?:收入|转入|存入|入账|退款|返还|到账)\s*(?:人民币)?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*元"""
    )
    private val SMS_AMOUNT_ANY = Regex("""([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*元""")

    private val BANK_BY_CODE = mapOf(
        "95588" to "工商银行", "95533" to "建设银行", "95555" to "招商银行",
        "95566" to "中国银行", "95599" to "农业银行", "95559" to "交通银行",
        "95561" to "兴业银行", "95568" to "民生银行", "95595" to "光大银行",
        "95528" to "浦发银行", "95511" to "平安银行", "95577" to "华夏银行",
        "95558" to "中信银行", "95508" to "广发银行", "95526" to "北京银行"
    )

    private fun bankName(address: String): String? {
        val digits = address.filter { it.isDigit() }
        if (digits.isEmpty()) return null
        BANK_BY_CODE[digits]?.let { return it }
        for ((code, name) in BANK_BY_CODE) {
            if (digits.endsWith(code)) return name
        }
        return null
    }

    fun parseSms(address: String, body: String, ts: Long): ParsedPayment? {
        val text = body.replace(Regex("\\s+"), " ").trim()
        if (text.length < 6 || text.length > 600) return null
        if (SKIP_WORDS.any { text.contains(it) }) return null
        if (MARKETING_WORDS.any { text.contains(it) }) return null

        val hasBankMarker = text.contains("尾号") || text.contains("账户") ||
            text.contains("人民币") || text.contains("储蓄卡") || text.contains("借记卡")
        if (!hasBankMarker) return null

        val dir = direction(text)
        if (dir == 0) return null

        var cents = 0L
        val contextual = if (dir > 0) SMS_AMOUNT_IN else SMS_AMOUNT
        for (m in contextual.findAll(text)) {
            val c = Money.toCents(m.groupValues[1]) ?: continue
            if (c > 0) {
                cents = c
                break
            }
        }
        if (cents <= 0) {
            // 兜底：任何 "xx元"，但排除余额、可用额度这类
            for (m in SMS_AMOUNT_ANY.findAll(text)) {
                val before = text.substring(0, m.range.first)
                val tail = if (before.length > 10) before.substring(before.length - 10) else before
                if (tail.contains("余额") || tail.contains("可用") || tail.contains("欠款") || tail.contains("额度")) continue
                val c = Money.toCents(m.groupValues[1]) ?: continue
                if (c > 0) {
                    cents = c
                    break
                }
            }
        }
        if (cents <= 0) return null

        val tail = Regex("""尾号\s*([0-9]{4})""").find(text)?.groupValues?.get(1)
        val bank = bankName(address) ?: "银行卡"
        val merchant = if (tail != null) "$bank $tail" else bank

        val category = when {
            text.contains("还款") -> "信用卡还款"
            text.contains("转账") || text.contains("转入") || text.contains("转出") -> "转账"
            else -> null
        }

        return ParsedPayment(
            amountCents = cents,
            direction = dir,
            merchant = merchant,
            note = "",
            category = category,
            source = Source.SMS,
            ts = ts
        )
    }
}
