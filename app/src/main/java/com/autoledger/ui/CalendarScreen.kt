package com.autoledger.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.autoledger.data.Dates
import com.autoledger.data.Money
import com.autoledger.data.Source
import com.autoledger.data.Txn
import java.time.LocalDate

private val CalIncomeGreen = Color(0xFF16A34A)
private val CalNetRed = Color(0xFFD32F2F)

private const val METRIC_EXPENSE = 0
private const val METRIC_INCOME = 1
private const val METRIC_NET = 2

private val METRIC_LABELS = arrayOf("支出", "收入", "结余")

/** 星期表头，周一起 */
private val WEEK_HEADER = arrayOf("一", "二", "三", "四", "五", "六", "日")

/**
 * 日历视图：整月格子，每格显示当天的支出/收入/结余金额。
 * 顶部可以切换看哪个指标，还能按分类筛选；点某一天，下方列出当天明细。
 */
@Composable
fun CalendarScreen(
    state: UiState,
    cardColor: Color,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onEdit: (Txn) -> Unit,
    onClose: () -> Unit
) {
    val thisMonth = LocalDate.now().let { it.year == state.year && it.monthValue == state.month }

    BackHandler { onClose() }

    var metric by rememberSaveable(state.year, state.month) { mutableIntStateOf(METRIC_EXPENSE) }
    var category by rememberSaveable(state.year, state.month) { mutableStateOf("") }
    var selectedDay by rememberSaveable(state.year, state.month) {
        mutableIntStateOf(if (thisMonth) LocalDate.now().dayOfMonth else 1)
    }

    // 该月每天的目标金额
    val dailyAmount = remember(state.txns, metric, category) {
        val map = HashMap<Int, Long>()
        state.txns.forEach { t ->
            if (category.isNotEmpty() && t.category != category) return@forEach
            val delta = when (metric) {
                METRIC_EXPENSE -> if (t.isExpense) t.amountCents else 0L
                METRIC_INCOME -> if (t.isExpense) 0L else t.amountCents
                else -> if (t.isExpense) -t.amountCents else t.amountCents
            }
            if (delta != 0L) {
                val day = Dates.toLocal(t.ts).dayOfMonth
                map[day] = (map[day] ?: 0L) + delta
            }
        }
        map
    }

    // 该月合计（跟随筛选）
    val monthTotal = remember(dailyAmount) { dailyAmount.values.sum() }

    // 选中那天的明细
    val dayTxns = remember(state.txns, metric, category, selectedDay) {
        state.txns.filter { t ->
            Dates.toLocal(t.ts).dayOfMonth == selectedDay &&
                (category.isEmpty() || t.category == category) &&
                when (metric) {
                    METRIC_EXPENSE -> t.isExpense
                    METRIC_INCOME -> !t.isExpense
                    else -> true
                }
        }
    }

    val emojiOf = remember(state.expenseCats, state.incomeCats) {
        val m = HashMap<String, String>()
        (state.expenseCats + state.incomeCats).forEach { m[it.name] = it.emoji }
        m
    }

    val catOptions = remember(state.expenseCats, state.incomeCats, metric) {
        when (metric) {
            METRIC_EXPENSE -> state.expenseCats.map { it.name }
            METRIC_INCOME -> state.incomeCats.map { it.name }
            else -> (state.expenseCats + state.incomeCats).map { it.name }.distinct()
        }
    }

    val first = LocalDate.of(state.year, state.month, 1)
    val lead = first.dayOfWeek.value - 1          // 周一起，0 = 周一
    val daysInMonth = first.lengthOfMonth()
    val weekCount = (lead + daysInMonth + 6) / 7

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 150.dp)
    ) {
        item {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) {
                        Icon(
                            Icons.Default.ArrowBack,
                            contentDescription = "返回首页",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    MonthSwitcher(state.year, state.month, onPrev, onNext, Modifier.weight(1f))
                    Spacer(Modifier.width(48.dp))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    METRIC_LABELS.forEachIndexed { index, label ->
                        FilterChip(
                            selected = metric == index,
                            onClick = {
                                metric = index
                                category = ""
                            },
                            label = { Text(label, fontSize = 13.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = category.isEmpty(),
                            onClick = { category = "" },
                            label = { Text("全部", fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                    items(catOptions) { name ->
                        FilterChip(
                            selected = category == name,
                            onClick = { category = if (category == name) "" else name },
                            label = { Text(name, fontSize = 12.sp) },
                            leadingIcon = {
                                Text(emojiOf[name] ?: "📝", fontSize = 12.sp)
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                MonthTotalStrip(
                    metric = metric,
                    category = category,
                    total = monthTotal,
                    expense = state.expense,
                    income = state.income,
                    cardColor = cardColor
                )
                Spacer(Modifier.height(10.dp))
            }
        }

        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                WEEK_HEADER.forEach { label ->
                    Text(
                        label,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        items(weekCount) { week ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp)) {
                for (col in 0 until 7) {
                    val cellIndex = week * 7 + col
                    val day = cellIndex - lead + 1
                    if (day in 1..daysInMonth) {
                        val amount = dailyAmount[day] ?: 0L
                        DayCell(
                            day = day,
                            amount = amount,
                            metric = metric,
                            selected = day == selectedDay,
                            isToday = thisMonth && LocalDate.now().dayOfMonth == day,
                            modifier = Modifier.weight(1f),
                            onClick = { selectedDay = day }
                        )
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        item {
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${state.month}月${selectedDay}日  ${weekdayOf(state.year, state.month, selectedDay)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    dayTotalText(dailyAmount[selectedDay] ?: 0L, metric),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = amountColor(dailyAmount[selectedDay] ?: 0L, metric)
                )
            }
            Spacer(Modifier.height(4.dp))
        }

        if (dayTxns.isEmpty()) {
            item {
                Text(
                    "这一天没有${METRIC_LABELS[metric]}记录" + if (category.isNotEmpty()) "（$category）" else "",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 18.dp),
                    textAlign = TextAlign.Center
                )
            }
        } else {
            items(dayTxns, key = { "cal-tx-${it.id}" }) { t ->
                CalendarTxRow(t, emojiOf[t.category] ?: "📝") { onEdit(t) }
            }
        }
    }
}

@Composable
private fun DayCell(
    day: Int,
    amount: Long,
    metric: Int,
    selected: Boolean,
    isToday: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val targetAlpha = if (selected) 1f else 0f
    val alpha by animateFloatAsState(targetValue = targetAlpha, animationSpec = tween(180), label = "daySel")

    Box(
        modifier
            .padding(2.dp)
            .height(58.dp)
            .clip(RoundedCornerShape(10.dp))
            .glassTile(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface,
                selected = selected, shape = RoundedCornerShape(10.dp)
            )
            .then(
                if (selected) Modifier.border(
                    1.5.dp,
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.55f * alpha),
                    RoundedCornerShape(10.dp)
                ) else Modifier
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                day.toString(),
                fontSize = 13.sp,
                fontWeight = if (isToday || selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isToday) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                cellAmount(amount, metric),
                fontSize = 9.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = amountColor(amount, metric)
            )
        }
        if (isToday) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(4.dp).size(4.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
            )
        }
    }
}

@Composable
private fun MonthTotalStrip(
    metric: Int,
    category: String,
    total: Long,
    expense: Long,
    income: Long,
    cardColor: Color
) {
    GlassCard(
        Modifier.fillMaxWidth(),
        fallbackColor = cardColor,
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    "本月${METRIC_LABELS[metric]}" + if (category.isNotEmpty()) " · $category" else "",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(dayTotalText(total, metric), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = amountColor(total, metric))
            }
            if (metric != METRIC_NET || category.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "全月合计  支出 ¥${Money.fmt(expense)}   收入 ¥${Money.fmt(income)}",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CalendarTxRow(txn: Txn, emoji: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(34.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
            contentAlignment = Alignment.Center
        ) { Text(emoji, fontSize = 16.sp) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(txn.title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                buildString {
                    append(txn.category)
                    if (txn.account.isNotBlank()) append(" · ").append(txn.account)
                    append(" · ").append(Dates.time(txn.ts))
                    if (txn.source != Source.MANUAL) append(" · ").append(Source.label(txn.source))
                },
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            (if (txn.isExpense) "-" else "+") + Money.fmtYuan(txn.amountCents),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = if (txn.isExpense) MaterialTheme.colorScheme.onSurface else CalIncomeGreen
        )
    }
}

private fun weekdayOf(year: Int, month: Int, day: Int): String {
    val w = LocalDate.of(year, month, day).dayOfWeek.value
    return arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")[w - 1]
}

/** 格子里的小字金额：够紧凑但不失真 */
private fun cellAmount(cents: Long, metric: Int): String {
    if (cents == 0L) return ""
    val v = if (metric == METRIC_NET) cents else kotlin.math.abs(cents)
    val sign = if (v < 0) "-" else ""
    val abs = kotlin.math.abs(v)
    val text = when {
        abs >= 100_000_000L -> sign + (abs / 100_000_000.0).let { String.format("%.1f", it) } + "万"   // ≥100万元
        abs >= 10_000_00L -> sign + (abs / 1_000_000.0).let { String.format("%.1f", it) } + "万"          // ≥1万元
        abs % 100L == 0L -> sign + (abs / 100L).toString()
        else -> sign + String.format("%.2f", abs / 100.0)
    }
    return text
}

private fun dayTotalText(cents: Long, metric: Int): String {
    val v = if (metric == METRIC_NET) cents else kotlin.math.abs(cents)
    return "¥" + Money.fmt(v)
}

@Composable
private fun amountColor(cents: Long, metric: Int): Color = when (metric) {
    METRIC_EXPENSE -> if (cents > 0) MaterialTheme.colorScheme.onSurface else Color.Transparent
    METRIC_INCOME -> if (cents > 0) CalIncomeGreen else Color.Transparent
    else -> when {
        cents > 0 -> CalIncomeGreen
        cents < 0 -> CalNetRed
        else -> Color.Transparent
    }
}
