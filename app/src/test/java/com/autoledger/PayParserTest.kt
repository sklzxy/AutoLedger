package com.autoledger

import com.autoledger.capture.PayParser
import com.autoledger.data.Money
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 纯 JVM 单测：PayParser 不依赖 Android，可以直接跑。
 * 这些样例字符串尽量贴近真实通知/短信的写法。
 */
class PayParserTest {

    private fun parseNotif(pkg: String, title: String, text: String) =
        PayParser.parseNotification(pkg, title, text, 1_700_000_000_000L)

    private fun parseSms(body: String, from: String = "95588") =
        PayParser.parseSms(from, body, 1_700_000_000_000L)

    // ---------- 金额 ----------

    @Test
    fun moneyFormats() {
        assertEquals(1234L, Money.toCents("¥12.34"))
        assertEquals(1234L, Money.toCents("12.34元"))
        assertEquals(123400L, Money.toCents("1,234.00"))
        assertEquals(2500L, Money.toCents("25"))
        assertEquals(-2500L, Money.toCents("-25.00"))
        assertEquals("1,234.56", Money.fmt(123456L))
        assertEquals("¥0.05", Money.fmtYuan(5L))
        assertNull(Money.toCents("abc"))
    }

    // ---------- 微信通知 ----------

    @Test
    fun wechatPay() {
        val p = parseNotif("com.tencent.mm", "微信支付", "已支付¥25.00")
        assertNotNull(p)
        assertEquals(2500L, p!!.amountCents)
        assertEquals(-1, p.direction)
    }

    @Test
    fun wechatPayWithMerchant() {
        val p = parseNotif("com.tencent.mm", "微信支付", "向美团付款¥18.50")
        assertNotNull(p)
        assertEquals(1850L, p!!.amountCents)
        assertEquals("美团", p.merchant)
    }

    @Test
    fun wechatReceiveMoney() {
        val p = parseNotif("com.tencent.mm", "微信支付", "收款到账¥100.00")
        assertNotNull(p)
        assertEquals(1, p!!.direction)
        assertEquals(10000L, p.amountCents)
    }

    @Test
    fun wechatRefundIsIncome() {
        val p = parseNotif("com.tencent.mm", "微信支付", "退款¥25.00 已到账")
        assertNotNull(p)
        assertEquals(1, p!!.direction)
    }

    // ---------- 支付宝通知 ----------

    @Test
    fun alipayPay() {
        val p = parseNotif("com.eg.android.AlipayGphone", "支付宝", "支付成功 -25.00元")
        assertNotNull(p)
        assertEquals(2500L, p!!.amountCents)
        assertEquals(-1, p.direction)
    }

    // ---------- 抖音通知 ----------

    @Test
    fun douyinPay() {
        val p = parseNotif("com.ss.android.ugc.aweme", "抖音支付", "付款成功 39.90元")
        assertNotNull(p)
        assertEquals(3990L, p!!.amountCents)
        assertEquals(-1, p.direction)
    }

    // ---------- 忽略项 ----------

    @Test
    fun ignoreVerificationCode() {
        assertNull(parseNotif("com.tencent.mm", "微信支付", "验证码 1234，请勿泄露 ¥0.00"))
    }

    @Test
    fun ignoreUnrelatedPackage() {
        assertNull(parseNotif("com.example.shop", "某商城", "支付成功¥25.00"))
    }

    @Test
    fun ignoreNoAmount() {
        assertNull(parseNotif("com.tencent.mm", "微信支付", "支付成功"))
    }

    // ---------- 读屏 ----------

    @Test
    fun screenAlipaySuccess() {
        val texts = listOf("支付成功", "¥18.50", "付款给", "美团")
        val p = PayParser.parseScreen("com.eg.android.AlipayGphone", texts, 1_700_000_000_000L)
        assertNotNull(p)
        assertEquals(1850L, p!!.amountCents)
    }

    @Test
    fun screenPrefersAmountNearKeyword() {
        // 页面上有余额和实付，应该抓实付
        val texts = listOf("余额 ¥1,234.00", "支付成功", "¥25.00")
        val p = PayParser.parseScreen("com.tencent.mm", texts, 1_700_000_000_000L)
        assertNotNull(p)
        assertEquals(2500L, p!!.amountCents)
    }

    @Test
    fun screenWithoutSuccessWordIgnored() {
        val texts = listOf("余额 ¥1,234.00", "转账", "¥25.00")
        assertNull(PayParser.parseScreen("com.tencent.mm", texts, 1_700_000_000_000L))
    }

    @Test
    fun screenWechatTransfer() {
        // 微信转账给个人不会生成支付通知，只能读这页
        val texts = listOf("转账成功", "¥100.00", "转账给 张三")
        val p = PayParser.parseScreen("com.tencent.mm", texts, 1_700_000_000_000L)
        assertNotNull(p)
        assertEquals(10000L, p!!.amountCents)
        assertEquals(-1, p.direction)
        assertEquals("张三", p.merchant)
    }

    // ---------- 银行短信 ----------

    @Test
    fun smsExpense() {
        val p = parseSms("【工商银行】您尾号1234的储蓄卡11月01日20:54消费人民币25.00元，余额1234.00元。")
        assertNotNull(p)
        assertEquals(2500L, p!!.amountCents)
        assertEquals(-1, p.direction)
        assertTrue(p.merchant.contains("工商银行"))
    }

    @Test
    fun smsIncome() {
        val p = parseSms("【建设银行】您尾号5678的储蓄卡11月01日收入（转账）100.00元。")
        assertNotNull(p)
        assertEquals(10000L, p!!.amountCents)
        assertEquals(1, p.direction)
    }

    @Test
    fun smsSkipsMarketing() {
        assertNull(parseSms("【招商银行】消费满100元返50元，活动截至月底。"))
    }

    @Test
    fun smsIgnoresBalanceOnly() {
        assertNull(parseSms("【工商银行】您尾号1234的账户余额为1234.00元。"))
    }
}
