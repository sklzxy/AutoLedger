package com.autoledger

import com.autoledger.ui.evalExpr
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 记账键盘的算式求值：输入 12+8 应该算成 20 元 */
class CalculatorTest {

    @Test
    fun simpleAdd() {
        assertEquals(2000L, evalExpr("12+8"))
    }

    @Test
    fun decimalNoFloatError() {
        // 0.1 + 0.2 用浮点会得到 0.30000000000000004
        assertEquals(30L, evalExpr("0.1+0.2"))
    }

    @Test
    fun subtraction() {
        assertEquals(450L, evalExpr("10-5.5"))
    }

    @Test
    fun chained() {
        assertEquals(2050L, evalExpr("12+8.5"))
    }

    @Test
    fun plainAmount() {
        assertEquals(129900L, evalExpr("1299"))
        assertEquals(129900L, evalExpr("1299.00"))
    }

    @Test
    fun invalid() {
        assertNull(evalExpr(""))
        assertNull(evalExpr("-5"))
        assertNull(evalExpr("0"))
        assertNull(evalExpr("+"))
    }

    @Test
    fun trailingOperatorUsesLeftPart() {
        // 用户输到一半（12+）时显示 12，保存时也按 12 算
        assertEquals(1200L, evalExpr("12+"))
    }
}
