package com.autoledger.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.autoledger.data.Dates
import com.autoledger.data.Money
import com.autoledger.data.Txn

private val SearchIncomeGreen = Color(0xFF16A34A)

@Composable
fun SearchScreen(vm: AppViewModel, onClose: () -> Unit) {
    val state by vm.state.collectAsStateWithLifecycle()
    val q by vm.search.collectAsStateWithLifecycle()

    BackHandler { onClose() }

    val categories = (state.expenseCats.map { it.name } + state.incomeCats.map { it.name }).distinct()
    val ranges = listOf("本月", "近三月", "今年", "全部")

    LazyColumn(
        Modifier.fillMaxSize().background(pageBackgroundColor()),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Text("‹", fontSize = 26.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(
                    value = q.keyword,
                    onValueChange = { vm.setSearchKeyword(it) },
                    placeholder = { Text("搜备注 / 分类 / 商户", fontSize = 13.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = q.direction == 0,
                    onClick = { vm.setSearchDirection(0) },
                    label = { Text("全部") },
                    modifier = Modifier.padding(end = 6.dp)
                )
                FilterChip(
                    selected = q.direction == -1,
                    onClick = { vm.setSearchDirection(-1) },
                    label = { Text("支出") },
                    modifier = Modifier.padding(end = 6.dp)
                )
                FilterChip(
                    selected = q.direction == 1,
                    onClick = { vm.setSearchDirection(1) },
                    label = { Text("收入") },
                    modifier = Modifier.padding(end = 6.dp)
                )
                Spacer(Modifier.width(8.dp))
                ranges.forEachIndexed { i, name ->
                    FilterChip(
                        selected = q.range == i,
                        onClick = { vm.setSearchRange(i) },
                        label = { Text(name) },
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
            }
        }

        item {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = q.category.isEmpty(),
                    onClick = { vm.setSearchCategory("") },
                    label = { Text("全部分类") },
                    modifier = Modifier.padding(end = 6.dp)
                )
                categories.forEach { c ->
                    FilterChip(
                        selected = q.category == c,
                        onClick = { vm.setSearchCategory(if (q.category == c) "" else c) },
                        label = { Text(c) },
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
            }
        }

        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("共 ${q.results.size} 笔", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "支出 ¥${Money.fmt(q.expense)}   收入 ¥${Money.fmt(q.income)}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (q.results.isEmpty()) {
            item {
                Text(
                    "没有匹配的记录",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        } else {
            items(q.results, key = { "r-${it.id}" }) { t ->
                SearchRow(t)
            }
        }
    }
}

@Composable
private fun SearchRow(t: Txn) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(t.title, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(
                buildString {
                    append(Dates.dateTime(t.ts))
                    append(" · ")
                    append(t.category)
                    if (t.account.isNotBlank()) {
                        append(" · ")
                        append(t.account)
                    }
                },
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            (if (t.isExpense) "-" else "+") + Money.fmtYuan(t.amountCents),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = if (t.isExpense) MaterialTheme.colorScheme.onSurface else SearchIncomeGreen
        )
    }
}
