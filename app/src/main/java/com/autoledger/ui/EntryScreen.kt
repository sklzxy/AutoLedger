package com.autoledger.ui

import android.app.DatePickerDialog
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.autoledger.data.Category
import com.autoledger.data.Dates
import com.autoledger.data.Money
import com.autoledger.data.Prefs
import com.autoledger.data.Source
import com.autoledger.data.Txn
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * 全屏记账页：数字键盘 + 分类九宫格 + 账户 + 备注。
 * initial 为 null 表示新增，否则是编辑。
 */
@Composable
fun EntryScreen(vm: AppViewModel, initial: Txn?, onClose: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val ctx = LocalContext.current

    var direction by remember { mutableIntStateOf(initial?.direction ?: Prefs.lastDirection(ctx)) }
    var category by remember { mutableStateOf(initial?.category ?: "") }
    var account by remember { mutableStateOf(initial?.account ?: Prefs.lastAccount(ctx)) }
    var merchant by remember { mutableStateOf(initial?.merchant ?: "") }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var ts by remember { mutableLongStateOf(initial?.ts ?: System.currentTimeMillis()) }
    var expr by remember { mutableStateOf(initial?.let { Money.fmtPlain(it.amountCents) } ?: "") }
    // 编辑已有记录时，第一次敲数字直接覆盖原金额
    var pristine by remember { mutableStateOf(initial != null) }

    val cats: List<Category> = if (direction < 0) state.expenseCats else state.incomeCats

    LaunchedEffect(direction, cats.size) {
        if (cats.none { it.name == category }) {
            category = cats.firstOrNull()?.name ?: ""
        }
    }
    LaunchedEffect(state.accounts.size) {
        if (state.accounts.none { it.name == account }) {
            account = state.accounts.firstOrNull()?.name ?: ""
        }
    }

    val cents = evalExpr(expr) ?: 0L

    fun doSave() {
        if (cents <= 0L) return
        val t = Txn(
            id = initial?.id ?: 0L,
            amountCents = cents,
            direction = direction,
            merchant = merchant,
            note = note.trim(),
            category = category.ifBlank { "其他" },
            source = initial?.source ?: Source.MANUAL,
            ts = ts,
            account = account
        )
        vm.saveTxn(t)
        Prefs.setLastCategory(ctx, category)
        Prefs.setLastAccount(ctx, account)
        Prefs.setLastDirection(ctx, direction)
        onClose()
    }

    BackHandler { onClose() }

    Column(Modifier.fillMaxSize().background(pageBackgroundColor())) {

        // 顶栏：取消 / 收支 / 保存
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onClose) { Text("取消") }
            Spacer(Modifier.weight(1f))
            FilterChip(
                selected = direction < 0,
                onClick = { direction = -1 },
                label = { Text("支出") }
            )
            Spacer(Modifier.width(6.dp))
            FilterChip(
                selected = direction > 0,
                onClick = { direction = 1 },
                label = { Text("收入") }
            )
            Spacer(Modifier.weight(1f))
            if (initial != null) {
                TextButton(onClick = {
                    vm.deleteTxn(initial.id)
                    onClose()
                }) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            }
        }

        // 金额
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.End
        ) {
            if (expr.contains('+') || expr.contains('-')) {
                Text(
                    expr,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                if (expr.isEmpty()) "0.00" else (evalExpr(expr)?.let { Money.fmtYuan(it) } ?: expr),
                fontSize = 40.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (cents > 0) MaterialTheme.colorScheme.onBackground
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // 分类九宫格
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            items(cats, key = { "c-${it.id}" }) { c ->
                CategoryTile(
                    category = c,
                    selected = category == c.name,
                    onClick = { category = c.name }
                )
            }
        }

        // 账户
        Row(
            Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            state.accounts.forEach { a ->
                FilterChip(
                    selected = account == a.name,
                    onClick = { account = a.name },
                    label = { Text("${a.emoji} ${a.name}") },
                    modifier = Modifier.padding(end = 6.dp)
                )
            }
        }

        // 商户 + 备注
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (merchant.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        merchant,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Spacer(Modifier.width(8.dp))
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = { Text("备注（可不填）", fontSize = 13.sp) },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            DateButton(ts) { ts = it }
        }

        // 键盘
        Keypad(
            doneEnabled = cents > 0,
            onDigit = { d ->
                when {
                    pristine -> {
                        expr = d
                        pristine = false
                    }

                    expr.length < 16 -> expr = normalizeInput(expr + d)
                }
            },
            onOp = { op ->
                pristine = false
                expr = when {
                    expr.isEmpty() -> ""
                    expr.last() == '+' || expr.last() == '-' -> expr.dropLast(1) + op
                    else -> expr + op
                }
            },
            onBack = {
                pristine = false
                if (expr.isNotEmpty()) expr = expr.dropLast(1)
            },
            onClear = {
                pristine = false
                expr = ""
            },
            onDone = { doSave() }
        )
    }
}

@Composable
private fun CategoryTile(category: Category, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier
            .padding(4.dp)
            .clip(RoundedCornerShape(12.dp))
            .glassTile(
                if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                selected = selected
            )
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(category.emoji, fontSize = 19.sp)
        Text(
            category.name,
            fontSize = 11.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun DateButton(ts: Long, onPick: (Long) -> Unit) {
    val ctx = LocalContext.current
    TextButton(onClick = { pickDate(ctx, ts, onPick) }) {
        Text(Dates.dateOnly(ts).substring(5), fontSize = 13.sp)
    }
}

@Composable
private fun Keypad(
    doneEnabled: Boolean,
    onDigit: (String) -> Unit,
    onOp: (String) -> Unit,
    onBack: () -> Unit,
    onClear: () -> Unit,
    onDone: () -> Unit
) {
    val rows = listOf(
        listOf("7", "8", "9", "⌫"),
        listOf("4", "5", "6", "C"),
        listOf("1", "2", "3", "+"),
        listOf(".", "0", "-", "完成")
    )
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { key ->
                    KeyButton(
                        text = key,
                        doneEnabled = doneEnabled,
                        modifier = Modifier.weight(1f).padding(3.dp)
                    ) {
                        when (key) {
                            "⌫" -> onBack()
                            "C" -> onClear()
                            "+" -> onOp("+")
                            "-" -> onOp("-")
                            "完成" -> if (doneEnabled) onDone()
                            else -> onDigit(key)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeyButton(
    text: String,
    doneEnabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    val isDone = text == "完成"
    val bg = when {
        isDone && doneEnabled -> MaterialTheme.colorScheme.primary
        isDone -> MaterialTheme.colorScheme.surfaceVariant
        text == "⌫" || text == "C" || text == "+" || text == "-" ->
            MaterialTheme.colorScheme.surfaceVariant
        else -> MaterialTheme.colorScheme.surface
    }
    val fg = when {
        isDone && doneEnabled -> MaterialTheme.colorScheme.onPrimary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        modifier = modifier.height(56.dp).clip(RoundedCornerShape(12.dp))
            .then(if (isDone && doneEnabled) Modifier else Modifier.glassTile(bg))
            .clickable(onClick = onClick),
        color = if (isDone && doneEnabled) bg else Color.Transparent
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Text(
                text,
                fontSize = if (isDone) 16.sp else 21.sp,
                fontWeight = if (isDone) FontWeight.Medium else FontWeight.Normal,
                color = fg
            )
        }
    }
}

/** 只允许一个数字里出现一个小数点，且小数最多两位 */
private fun normalizeInput(s: String): String {
    val lastOp = lastOperatorIndex(s)
    val current = if (lastOp >= 0) s.substring(lastOp + 1) else s
    val dots = current.count { it == '.' }
    var out = s
    if (dots > 1) out = s.dropLast(1)
    val dotIdx = out.lastIndexOf('.')
    val opIdx = lastOperatorIndex(out)
    if (dotIdx > opIdx && out.length - dotIdx - 1 > 2) {
        out = out.dropLast(1)
    }
    return out
}

private fun lastOperatorIndex(s: String): Int {
    for (i in s.length - 1 downTo 0) {
        if (s[i] == '+' || s[i] == '-') return i
    }
    return -1
}

/** "12+8-3" -> 分；不合法返回 null */
fun evalExpr(expr: String): Long? {
    val e = expr.trim()
    if (e.isEmpty()) return null
    val parts = Regex("([+-]?)([0-9]*\\.?[0-9]+)").findAll(e).toList()
    if (parts.isEmpty()) return null
    var total = BigDecimal.ZERO
    for (m in parts) {
        val neg = m.groupValues[1] == "-"
        val v = m.groupValues[2].toBigDecimalOrNull() ?: continue
        total = if (neg) total.subtract(v) else total.add(v)
    }
    if (total.signum() <= 0) return null
    return try {
        total.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
    } catch (ex: Exception) {
        null
    }
}

fun pickDate(ctx: Context, ts: Long, onPick: (Long) -> Unit) {
    val ldt = Dates.toLocal(ts)
    DatePickerDialog(
        ctx,
        { _, y, m, d ->
            val picked = LocalDateTime.of(y, m + 1, d, ldt.hour, ldt.minute, ldt.second)
                .atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
            onPick(picked)
        },
        ldt.year,
        ldt.monthValue - 1,
        ldt.dayOfMonth
    ).show()
}
