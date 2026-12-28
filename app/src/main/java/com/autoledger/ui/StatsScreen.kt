package com.autoledger.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autoledger.data.Money
import java.time.LocalDate

@Composable
fun StatsScreen(
    state: UiState,
    cardColor: Color,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    val daysInMonth = LocalDate.of(state.year, state.month, 1).lengthOfMonth()
    val isCurrentMonth = LocalDate.now().let { it.year == state.year && it.monthValue == state.month }
    val days = if (isCurrentMonth) LocalDate.now().dayOfMonth else daysInMonth
    val avg = if (days > 0) state.expense / days else 0L

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp)
    ) {
        item {
            MonthSwitcher(state.year, state.month, onPrev, onNext, Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatCard("支出", Money.fmtYuan(state.expense), cardColor, IncomeGreen.copy(alpha = 0f), Modifier.weight(1f))
                StatCard("收入", Money.fmtYuan(state.income), cardColor, IncomeGreen, Modifier.weight(1f))
                StatCard("日均", Money.fmtYuan(avg), cardColor, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.weight(1f))
            }
            Spacer(Modifier.height(18.dp))
        }

        item {
            Text("近 6 个月支出", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            GlassCard(
                fallbackColor = cardColor,
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(Modifier.padding(14.dp)) {
                    TrendChart(state.trend)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        state.trend.forEach { pair ->
                            Text(
                                pair.first.substring(5) + "月",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Text("分类排行（支出）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
        }

        if (state.cats.isEmpty()) {
            item {
                Text(
                    "这个月还没有支出记录",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            val total = if (state.expense > 0) state.expense else 1L
            items(count = state.cats.size) { index ->
                val pair = state.cats[index]
                CategoryBar(pair.first, pair.second, total, cardColor)
            }
        }

        if (state.accountTotals.isNotEmpty()) {
            item {
                Spacer(Modifier.height(20.dp))
                Text("账户开销", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                GlassCard(
                    fallbackColor = cardColor,
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                        state.accountTotals.forEachIndexed { index, pair ->
                            if (index > 0) {
                                androidx.compose.material3.HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant
                                )
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 11.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(pair.first.ifBlank { "未指定账户" }, fontSize = 13.sp)
                                Text(
                                    "¥${Money.fmt(pair.second)}",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(16.dp))
            GlassCard(
                fallbackColor = cardColor,
                shape = RoundedCornerShape(18.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("本月结余", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        Money.fmtYuan(state.income - state.expense),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (state.income - state.expense >= 0) IncomeGreen else ExpenseRed
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    cardColor: Color,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier,
        fallbackColor = cardColor,
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Text(
                value,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (valueColor.alpha == 0f) MaterialTheme.colorScheme.onSurface else valueColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun TrendChart(data: List<Pair<String, Long>>) {
    val max = data.maxOfOrNull { it.second } ?: 0L
    val top = MaterialTheme.colorScheme.primary
    val bottom = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
    val empty = MaterialTheme.colorScheme.surfaceVariant

    Canvas(Modifier.fillMaxWidth().height(140.dp)) {
        if (data.isEmpty()) return@Canvas
        val n = data.size
        val gap = size.width * 0.045f
        val barW = (size.width - gap * (n + 1)) / n
        val maxH = size.height * 0.92f
        data.forEachIndexed { i, pair ->
            val v = pair.second
            val h = if (max <= 0L) 4f else (v.toFloat() / max.toFloat()) * maxH
            val left = gap + i * (barW + gap)
            val height = h.coerceAtLeast(4f)
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = if (v > 0L) listOf(top, bottom) else listOf(empty, empty)
                ),
                topLeft = Offset(left, size.height - height),
                size = Size(barW, height),
                cornerRadius = CornerRadius(6f, 6f)
            )
        }
    }
}

@Composable
private fun CategoryBar(category: String, cents: Long, total: Long, cardColor: Color) {
    val frac = (cents.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    GlassCard(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        fallbackColor = cardColor,
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(category, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    "¥${Money.fmt(cents)}   ${(frac * 100).toInt()}%",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(7.dp))
            LinearProgressIndicator(
                progress = { frac },
                modifier = Modifier.fillMaxWidth().height(7.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }
    }
}
