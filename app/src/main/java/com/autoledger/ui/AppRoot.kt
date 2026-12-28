package com.autoledger.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.autoledger.data.Dates
import com.autoledger.data.Money
import com.autoledger.data.Source
import com.autoledger.data.Txn

/* ---------------- 转场 ---------------- */

/** 缓出曲线：起步快、收尾慢，滑动看起来更顺 */
private val SlideEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private const val SLIDE_IN_MS = 340

private fun slideUpIn(): EnterTransition =
    slideInVertically(animationSpec = tween(durationMillis = SLIDE_IN_MS, easing = SlideEasing)) { full -> full } +
        fadeIn(animationSpec = tween(durationMillis = 170))

private fun coveredPageOut(): ExitTransition =
    fadeOut(animationSpec = tween(durationMillis = 160)) +
        slideOutVertically(
            animationSpec = tween(durationMillis = SLIDE_IN_MS, easing = SlideEasing),
            targetOffsetY = { full -> -full / 22 }
        )

private fun slideDownOut(): ExitTransition =
    slideOutVertically(animationSpec = tween(durationMillis = 300, easing = SlideEasing)) { full -> full } +
        fadeOut(animationSpec = tween(durationMillis = 190))

private fun AnimatedContentTransitionScope<Int>.tabTransform(): ContentTransform =
    slideUpIn() togetherWith coveredPageOut()

private fun AnimatedContentTransitionScope<Overlay?>.overlayTransform(): ContentTransform =
    if (targetState != null) {
        slideUpIn() togetherWith coveredPageOut()
    } else {
        (fadeIn(animationSpec = tween(durationMillis = 170)) +
            slideInVertically(animationSpec = tween(durationMillis = 300, easing = SlideEasing)) { full -> -full / 26 })
            .togetherWith(slideDownOut())
    }

/** 叠在主页之上的全屏页 */
private sealed interface Overlay {
    data class Entry(val txn: Txn?) : Overlay
    class Search : Overlay
    class Calendar : Overlay
}

private val PillShape = RoundedCornerShape(50)

/* ---------------- 根界面 ---------------- */

@Composable
fun AppRoot(vm: AppViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val perms by vm.perms.collectAsStateWithLifecycle()
    val bg by vm.bg.collectAsStateWithLifecycle()
    val dark = isSystemInDarkTheme()
    val baseColors = MaterialTheme.colorScheme
    val glass = rememberGlassStyle(bg, dark)
    val pageStates = rememberSaveableStateHolder()

    var tab by rememberSaveable { mutableIntStateOf(0) }
    var overlay by remember { mutableStateOf<Overlay?>(null) }
    val overlayTransition = updateTransition(targetState = overlay, label = "overlay")
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.message) {
        val m = state.message
        if (m != null) {
            snackbar.showSnackbar(m)
            vm.clearMessage()
        }
    }

    val bgOnHome = bg.active
    val bgEverywhere = bg.active && bg.scope == 1

    val cardColor = baseColors.surface

    val solidBackground = MaterialTheme.colorScheme.background

    fun pageColor(index: Int): Color {
        val transparent = when {
            !bgOnHome -> false
            bgEverywhere -> true
            else -> index == 0
        }
        return if (transparent) Color.Transparent else solidBackground
    }

    // 背景绘制到状态栏下；页面控件统一避开系统栏、刘海和软键盘。
    val showCustomBackground = bg.active && (bgEverywhere || (overlay == null && tab == 0))
    val navigationStyle = if (bg.active && (bgEverywhere || tab == 0)) glass else null
    val backgroundBitmap = if (bg.active && bg.hasPhoto) rememberBgBitmap(bg.path, bg.photoRevision) else null
    var backgroundSize by remember { mutableStateOf(IntSize.Zero) }
    AppSystemBars(
        background = solidBackground,
        config = if (showCustomBackground) bg else null,
        dark = dark,
        bitmap = backgroundBitmap,
        backgroundSize = backgroundSize
    )

    Box(Modifier.fillMaxSize().onSizeChanged { backgroundSize = it }.background(solidBackground)) {
        if (showCustomBackground) {
            AppBackground(bg, dark, bitmap = backgroundBitmap)
        }

        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            AdaptiveAppearance(navigationStyle, baseColors) {
            Scaffold(
                modifier = Modifier.graphicsLayer {
                    // 独立页可透出壁纸，但不能透出下层首页卡片和导航控件。
                    alpha = if (overlayTransition.currentState == null && overlayTransition.targetState == null) 1f else 0f
                },
                containerColor = if (bg.active) Color.Transparent else solidBackground,
                snackbarHost = { SnackbarHost(snackbar) },
                bottomBar = {
                    NavigationBar(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).glassNavigation(),
                        containerColor = Color.Transparent,
                        tonalElevation = 0.dp
                    ) {
                        NavigationBarItem(
                            selected = tab == 0,
                            onClick = { tab = 0 },
                            icon = { Icon(Icons.Default.Home, contentDescription = null) },
                            label = { Text("首页") },
                            colors = navColors()
                        )
                        NavigationBarItem(
                            selected = tab == 1,
                            onClick = { tab = 1 },
                            icon = { Icon(Icons.Default.List, contentDescription = null) },
                            label = { Text("统计") },
                            colors = navColors()
                        )
                        NavigationBarItem(
                            selected = tab == 2,
                            onClick = { tab = 2 },
                            icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                            label = { Text("设置") },
                            colors = navColors()
                        )
                    }
                },
                floatingActionButton = {
                    if (tab == 0) {
                        ExtendedFloatingActionButton(
                            onClick = { overlay = Overlay.Entry(null) },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            icon = { Icon(Icons.Default.Add, contentDescription = null) },
                            text = { Text("记一笔", fontWeight = FontWeight.Medium) }
                        )
                    }
                }
            ) { pad ->
                Box(Modifier.fillMaxSize().padding(pad)) {
                    AnimatedContent(
                        targetState = tab,
                        transitionSpec = { tabTransform() },
                        label = "tab",
                        modifier = Modifier.fillMaxSize()
                    ) { current ->
                        pageStates.SaveableStateProvider(current) {
                        AdaptiveAppearance(if (bg.active && (bgEverywhere || current == 0)) glass else null, baseColors) {
                        Box(Modifier.fillMaxSize().background(pageColor(current))) {
                            when (current) {
                                0 -> HomeScreen(
                                    state = state,
                                    perms = perms,
                                    cardColor = cardColor,
                                    onPrev = { vm.shiftMonth(-1) },
                                    onNext = { vm.shiftMonth(1) },
                                    onSearch = { overlay = Overlay.Search() },
                                    onCalendar = { overlay = Overlay.Calendar() },
                                    onEdit = { overlay = Overlay.Entry(it) }
                                )

                                1 -> StatsScreen(
                                    state = state,
                                    cardColor = cardColor,
                                    onPrev = { vm.shiftMonth(-1) },
                                    onNext = { vm.shiftMonth(1) }
                                )

                                else -> SettingsScreen(
                                    vm = vm,
                                    state = state,
                                    perms = perms,
                                    bg = bg,
                                    cardColor = cardColor
                                )
                            }
                        }
                        }
                        }
                    }
                }
            }
            }

            overlayTransition.AnimatedContent(
                transitionSpec = { overlayTransform() },
                modifier = Modifier.fillMaxSize()
            ) { current ->
                if (current == null) {
                    Spacer(Modifier.fillMaxSize())
                } else {
                    AdaptiveAppearance(if (bgEverywhere) glass else null, baseColors) {
                    Box(Modifier.fillMaxSize()) {
                        // 吃掉点击，避免点穿到底层界面
                        Box(
                            Modifier.fillMaxSize()
                                .background(if (bgEverywhere) Color.Transparent else solidBackground)
                                .pointerInput(Unit) { detectTapGestures { } }
                        )
                        when (current) {
                            is Overlay.Entry -> EntryScreen(vm, current.txn) { overlay = null }
                            is Overlay.Search -> SearchScreen(vm) { overlay = null }
                            is Overlay.Calendar -> CalendarScreen(
                                state = state,
                                cardColor = cardColor,
                                onPrev = { vm.shiftMonth(-1) },
                                onNext = { vm.shiftMonth(1) },
                                onEdit = { overlay = Overlay.Entry(it) },
                                onClose = { overlay = null }
                            )
                        }
                    }
                    }
                }
            }
        }
    }
}

@Composable
private fun navColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
    selectedTextColor = MaterialTheme.colorScheme.primary,
    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
)

/* ---------------- 首页 ---------------- */

@Composable
private fun HomeScreen(
    state: UiState,
    perms: PermState,
    cardColor: Color,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSearch: () -> Unit,
    onCalendar: () -> Unit,
    onEdit: (Txn) -> Unit
) {
    val emoji = remember(state.expenseCats, state.incomeCats) {
        val m = HashMap<String, String>()
        (state.expenseCats + state.incomeCats).forEach { m[it.name] = it.emoji }
        m
    }

    val grouped = remember(state.txns) { state.txns.groupBy { Dates.dayKey(it.ts) } }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 110.dp)
    ) {
        item {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MonthSwitcher(
                        year = state.year,
                        month = state.month,
                        onPrev = onPrev,
                        onNext = onNext,
                        modifier = Modifier.weight(1f),
                        onTitleClick = onCalendar
                    )
                    IconButton(onClick = onSearch) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = "搜索账单",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SummaryCard(state.expense, state.income)
                if (state.budget > 0L) {
                    Spacer(Modifier.height(10.dp))
                    BudgetCard(state.budget, state.expense, cardColor)
                }
                if (!perms.notif && state.totalCount == 0) {
                    Spacer(Modifier.height(10.dp))
                    HintCard("自动采集没开也没关系。点右下角「记一笔」，键盘输金额、选分类就能记。", cardColor)
                }
                Spacer(Modifier.height(4.dp))
            }
        }

        if (state.txns.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("🧾", fontSize = 34.sp)
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (state.totalCount == 0)
                            "还没有记录\n点右下角「记一笔」，直接敲数字就行"
                        else "这个月还没有记录",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        lineHeight = 20.sp
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        "小技巧：金额框支持算式，输入 12+8 会自动算成 20",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            grouped.forEach { (day, list) ->
                item(key = "day-$day") {
                    DayCard(
                        list = list,
                        emoji = emoji,
                        cardColor = cardColor,
                        onEdit = onEdit
                    )
                }
            }
        }
    }
}

@Composable
fun MonthSwitcher(
    year: Int,
    month: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    onTitleClick: (() -> Unit)? = null
) {
    Row(
        modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        IconButton(onClick = onPrev) {
            Text("‹", fontSize = 26.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val title: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "$year 年 $month 月",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                if (onTitleClick != null) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Default.DateRange,
                        contentDescription = "打开日历",
                        modifier = Modifier.size(17.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
        if (onTitleClick != null) {
            Box(
                Modifier
                    .clip(PillShape)
                    .clickable(onClick = onTitleClick)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) { title() }
        } else {
            Box(Modifier.padding(horizontal = 8.dp)) { title() }
        }
        IconButton(onClick = onNext) {
            Text("›", fontSize = 26.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SummaryCard(expense: Long, income: Long) {
    val style = LocalGlassStyle.current
    if (style != null) {
        GlassCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), highlighted = true) {
            SummaryContent(expense, income, style.text, style.muted)
        }
    } else {
        GlassCard(
            Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(Color(0xFF5B6DE8), Color(0xFF3B44B0))), RoundedCornerShape(22.dp)),
            shape = RoundedCornerShape(22.dp), fallbackColor = Color.Transparent
        ) {
            SummaryContent(expense, income, Color.White, Color.White.copy(alpha = 0.85f))
        }
    }
}

@Composable
private fun SummaryContent(expense: Long, income: Long, text: Color, muted: Color) {
    Column(Modifier.padding(20.dp)) {
        Text("本月支出", fontSize = 12.5.sp, color = muted)
        Spacer(Modifier.height(6.dp))
        Text(Money.fmtYuan(expense), fontSize = 34.sp, fontWeight = FontWeight.Bold, color = text, letterSpacing = 0.5.sp)
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PillStat("收入", income, text, muted)
            PillStat("结余", income - expense, text, muted)
        }
    }
}

@Composable
private fun PillStat(label: String, cents: Long, text: Color, muted: Color) {
    Row(
        Modifier.background(text.copy(alpha = 0.09f), PillShape).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontSize = 11.5.sp, color = muted)
        Spacer(Modifier.width(6.dp))
        Text(Money.fmtYuan(cents), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = text)
    }
}

@Composable
private fun BudgetCard(budget: Long, expense: Long, cardColor: Color) {
    val frac = (expense.toFloat() / budget.toFloat()).coerceIn(0f, 1f)
    val over = expense > budget
    GlassCard(
        Modifier.fillMaxWidth(),
        fallbackColor = cardColor,
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("本月预算", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(
                    "¥${Money.fmt(expense)} / ¥${Money.fmt(budget)}",
                    fontSize = 12.sp,
                    color = if (over) ExpenseRed else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { frac },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = if (over) ExpenseRed else MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (over) "已超支 ¥${Money.fmt(expense - budget)}"
                else "还剩 ¥${Money.fmt(budget - expense)}",
                fontSize = 12.sp,
                color = if (over) ExpenseRed else IncomeGreen
            )
        }
    }
}

@Composable
private fun HintCard(text: String, cardColor: Color) {
    GlassCard(
        Modifier.fillMaxWidth(),
        fallbackColor = cardColor,
        shape = RoundedCornerShape(16.dp)
    ) {
        Text(
            text,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(14.dp),
            lineHeight = 18.sp
        )
    }
}

@Composable
private fun DayCard(
    list: List<Txn>,
    emoji: Map<String, String>,
    cardColor: Color,
    onEdit: (Txn) -> Unit
) {
    val dayExpense = remember(list) { list.sumOf { if (it.isExpense) it.amountCents else 0L } }
    val dayIncome = remember(list) { list.sumOf { if (it.isExpense) 0L else it.amountCents } }

    GlassCard(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 5.dp),
        fallbackColor = cardColor,
        shape = RoundedCornerShape(18.dp)
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    Dates.dayTitle(list.first().ts),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    buildString {
                        append("支出 ¥${Money.fmt(dayExpense)}")
                        if (dayIncome > 0) append("   收入 ¥${Money.fmt(dayIncome)}")
                    },
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            list.forEachIndexed { index, t ->
                if (index > 0) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 68.dp, end = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                    )
                }
                TxRow(
                    txn = t,
                    emoji = emoji[t.category] ?: "📝",
                    onClick = { onEdit(t) }
                )
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun TxRow(txn: Txn, emoji: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(emoji, fontSize = 18.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                txn.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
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
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (txn.isExpense) MaterialTheme.colorScheme.onSurface else IncomeGreen
        )
    }
}
