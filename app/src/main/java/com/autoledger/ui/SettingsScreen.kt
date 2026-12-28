package com.autoledger.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.autoledger.data.Diag
import com.autoledger.data.Money

@Composable
fun SettingsScreen(
    vm: AppViewModel,
    state: UiState,
    perms: PermState,
    bg: BgConfig,
    cardColor: Color
) {
    val ctx = LocalContext.current
    var showBudget by remember { mutableStateOf(false) }
    var showCats by remember { mutableStateOf(false) }
    var showAccounts by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }
    var showBg by remember { mutableStateOf(false) }
    val cropSession by vm.cropEditor.collectAsStateWithLifecycle()
    val activityView = androidx.compose.ui.platform.LocalView.current
    val targetAspect = activityView.rootView.width.toFloat() / activityView.rootView.height.coerceAtLeast(1)
    var confirmClear by remember { mutableStateOf(false) }

    val pickBgPhoto = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            vm.beginBgCrop(uri)
            showBg = false
        }
    }

    val importCsv = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importCsv(uri)
    }
    val exportCsv = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) vm.exportCsv(uri)
    }
    val backupJson = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) vm.backupJson(uri)
    }
    val restoreJson = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.restoreJson(uri)
    }
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        vm.refreshPerms()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 外观
        item {
            SectionCard("主页外观", "🎨", cardColor) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                    ) {
                        AppBackground(config = bg.copy(enabled = true, dim = 0), dark = false)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (bg.active) "已开启自定义背景" else "使用默认配色",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            when {
                                bg.hasPhoto -> "照片背景"
                                bg.active -> "渐变背景 · ${BG_PRESETS.getOrNull(bg.preset)?.name ?: BG_PRESETS[0].name}"
                                else -> "可以选相册照片，也能用内置渐变"
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = bg.active, onCheckedChange = { vm.setBgEnabled(it) })
                }
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            pickBgPhoto.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("相册选照片", fontSize = 13.sp) }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { showBg = true },
                        modifier = Modifier.weight(1f)
                    ) { Text("背景设置", fontSize = 13.sp) }
                }
            }
        }

        // 预算
        item {
            SectionCard("本月预算", "🎯", cardColor) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (state.budget > 0) "¥${Money.fmt(state.budget)}" else "还没设置",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    LinkButton("设置") { showBudget = true }
                }
                if (state.budget > 0) {
                    Text(
                        "已用 ¥${Money.fmt(state.expense)}，剩余 ¥${Money.fmt(state.budget - state.expense)}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(2.dp))
                LinkButton("复制上月预算") { vm.copyBudgetFromLastMonth() }
            }
        }

        // 分类 / 账户
        item {
            SectionCard("分类与账户", "🗂️", cardColor) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "支出 ${state.expenseCats.size} 个 · 收入 ${state.incomeCats.size} 个分类",
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    LinkButton("管理") { showCats = true }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${state.accounts.size} 个账户",
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    LinkButton("管理") { showAccounts = true }
                }
            }
        }

        // 数据
        item {
            SectionCard("数据备份", "💾", cardColor) {
                Row(Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { exportCsv.launch("记账导出.csv") },
                        modifier = Modifier.weight(1f)
                    ) { Text("导出 CSV", fontSize = 13.sp) }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { backupJson.launch("记账备份.json") },
                        modifier = Modifier.weight(1f)
                    ) { Text("备份 JSON", fontSize = 13.sp) }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { importCsv.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f)
                    ) { Text("导入 CSV", fontSize = 13.sp) }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = { restoreJson.launch(arrayOf("*/*")) },
                        modifier = Modifier.weight(1f)
                    ) { Text("恢复 JSON", fontSize = 13.sp) }
                }
                Spacer(Modifier.height(8.dp))
                Tip("CSV：支付宝/微信账单，或本 App 导出的文件")
                Tip("JSON：完整备份（含分类、账户），换机时用")
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = { confirmClear = true }) {
                    Text("清空全部记录", color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                }
            }
        }

        // 自动采集（可选）
        item {
            SectionCard("自动记账（可选）", "🔔", cardColor) {
                PermRow("通知监听", "微信 / 支付宝 / 抖音支付通知", perms.notif, "去开启") {
                    Perms.openNotifSettings(ctx)
                }
                PermRow("支付页面识别", "无障碍服务，部分系统会限制", perms.a11y, "去开启") {
                    Perms.openA11ySettings(ctx)
                }
                PermRow("银行短信", "银行卡扣款短信", perms.sms, "授权") {
                    smsLauncher.launch(Manifest.permission.RECEIVE_SMS)
                }
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { showLog = true },
                        modifier = Modifier.weight(1f)
                    ) { Text("运行日志", fontSize = 13.sp) }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            Diag.clear(ctx)
                            vm.showMessage("日志已清空")
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("清空日志", fontSize = 13.sp) }
                }
            }
        }

        item {
            SectionCard("关于", "ℹ️", cardColor) {
                Text("记账 v0.6.1", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                Tip("数据只存本机 SQLite，不上传任何服务器")
                Tip("本机共 ${state.totalCount} 笔记录")
            }
        }
    }

    if (showBudget) {
        BudgetDialog(vm, state) { showBudget = false }
    }
    if (showCats) {
        CategoriesDialog(vm, state) { showCats = false }
    }
    if (showAccounts) {
        AccountsDialog(vm, state) { showAccounts = false }
    }
    if (showLog) {
        LogDialog(ctx) { showLog = false }
    }
    if (showBg) {
        BackgroundDialog(
            vm = vm,
            bg = bg,
            onPickPhoto = {
                pickBgPhoto.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onAdjustPhoto = {
                showBg = false
                vm.editBgCrop()
            },
            onDismiss = { showBg = false }
        )
    }
    cropSession?.let { edit ->
        BackgroundCropDialog(
            session = edit,
            targetAspect = targetAspect.takeIf { it.isFinite() && it > 0f } ?: 0.45f,
            onCancel = { vm.dismissBgCrop() },
            onSave = vm::saveBgCrop
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("清空全部记录？") },
            text = { Text("会删除本机所有流水，无法恢复。建议先备份 JSON。") },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearAll()
                    confirmClear = false
                }) { Text("确定删除") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("取消") }
            }
        )
    }
}

// ---------------- 背景设置 ----------------

@Composable
private fun BackgroundDialog(
    vm: AppViewModel,
    bg: BgConfig,
    onPickPhoto: () -> Unit,
    onAdjustPhoto: () -> Unit,
    onDismiss: () -> Unit
) {
    val previewStyle = rememberGlassStyle(bg.copy(enabled = true), isSystemInDarkTheme())
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("主页背景") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // 预览
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(16.dp))
                ) {
                    // 预览不叠压暗，方便看清原图；压暗效果在主界面实时可见
                    AppBackground(config = bg.copy(enabled = true, dim = 0), dark = false)
                    AdaptiveAppearance(previewStyle) {
                    GlassCard(Modifier.align(Alignment.Center).padding(16.dp).fillMaxWidth(), highlighted = true) {
                        Column(Modifier.padding(16.dp)) {
                            Text("卡片实时预览", fontWeight = FontWeight.Medium)
                            Text("自动取色 · 柔和渐变 · ${bg.cardTransparency}% 透明度", fontSize = 11.sp)
                        }
                    }
                    }
                }

                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("启用背景", fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Switch(checked = bg.active, onCheckedChange = { vm.setBgEnabled(it) })
                }

                Spacer(Modifier.height(10.dp))
                Text("照片", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth()) {
                    OutlinedButton(onClick = onPickPhoto, modifier = Modifier.weight(1f)) {
                        Text(if (bg.hasPhoto) "换一张照片" else "从相册选择", fontSize = 13.sp)
                    }
                    if (bg.hasPhoto) {
                        Spacer(Modifier.width(8.dp))
                        OutlinedButton(onClick = { vm.clearBgPhoto() }, modifier = Modifier.weight(1f)) {
                            Text("移除照片", fontSize = 13.sp)
                        }
                    }
                }
                if (bg.hasPhoto) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onAdjustPhoto, modifier = Modifier.fillMaxWidth()) {
                        Text("重新框选原图", fontSize = 13.sp)
                    }
                    Tip("固定背景比例选框，框外原图保留，双指缩放及移动照片")
                }

                Spacer(Modifier.height(14.dp))
                Text("内置渐变（没照片时使用）", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BG_PRESETS.forEachIndexed { index, preset ->
                        FilterChip(
                            selected = bg.preset == index,
                            onClick = { vm.setBgPreset(index) },
                            label = { Text(preset.name, fontSize = 12.sp) }
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))
                LabeledSlider(
                    label = "压暗程度",
                    value = bg.dim,
                    range = 0f..80f,
                    suffix = "%"
                ) { vm.setBgDim(it) }
                Tip("压暗越多，背景越淡，卡片文字越清楚")

                Spacer(Modifier.height(10.dp))
                LabeledSlider(
                    label = "模糊程度",
                    value = bg.blur,
                    range = 0f..25f,
                    suffix = ""
                ) { vm.setBgBlur(it) }
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                    Tip("模糊需要 Android 12 及以上，本机会自动忽略")
                }

                Spacer(Modifier.height(14.dp))
                Text("显示方式", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = bg.fit == 0,
                        onClick = { vm.setBgFit(0) },
                        label = { Text("铺满裁剪", fontSize = 12.sp) }
                    )
                    FilterChip(
                        selected = bg.fit == 1,
                        onClick = { vm.setBgFit(1) },
                        label = { Text("完整显示", fontSize = 12.sp) }
                    )
                }

                Spacer(Modifier.height(14.dp))
                Text("应用范围", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = bg.scope == 0,
                        onClick = { vm.setBgScope(0) },
                        label = { Text("仅首页", fontSize = 12.sp) }
                    )
                    FilterChip(
                        selected = bg.scope == 1,
                        onClick = { vm.setBgScope(1) },
                        label = { Text("所有页面", fontSize = 12.sp) }
                    )
                }

                Spacer(Modifier.height(10.dp))
                Text("卡片透明度  ${bg.cardTransparency}%", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Slider(
                    value = bg.cardTransparency.toFloat(),
                    onValueChange = { vm.setCardTransparency(it.toInt()) },
                    valueRange = 0f..100f
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { vm.setCardTransparency(0) }) { Text("0% 不透明", fontSize = 11.sp) }
                    TextButton(onClick = { vm.setCardTransparency(28) }) { Text("28% 推荐", fontSize = 11.sp) }
                    TextButton(onClick = { vm.setCardTransparency(100) }) { Text("100% 全透明", fontSize = 11.sp) }
                }
                Tip("只调整卡片底色，轮廓高光保留。照片配色在手机本地提取，无需联网或上传。")
                if (bg.cardTransparency >= 80) Tip("透明度较高：复杂照片可能影响文字可读性，可降低透明度或增加背景压暗。")

                Spacer(Modifier.height(14.dp))
                TextButton(onClick = { vm.resetBg() }) {
                    Text("恢复默认外观", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } }
    )
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Int,
    range: ClosedFloatingPointRange<Float>,
    suffix: String,
    onChange: (Int) -> Unit
) {
    var draft by remember(value) { mutableIntStateOf(value) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(10.dp))
        Slider(
            value = draft.toFloat(),
            onValueChange = { draft = it.toInt() },
            onValueChangeFinished = { onChange(draft) },
            valueRange = range,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Text("$draft$suffix", fontSize = 12.sp, modifier = Modifier.width(38.dp))
    }
}

// ---------------- 预算 ----------------

@Composable
private fun BudgetDialog(vm: AppViewModel, state: UiState, onDismiss: () -> Unit) {
    var total by remember {
        mutableStateOf(if (state.budget > 0) Money.fmtPlain(state.budget) else "")
    }
    var catAmount by remember { mutableStateOf("") }
    var catName by remember { mutableStateOf(state.expenseCats.firstOrNull()?.name ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("本月预算") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = total,
                        onValueChange = { total = it },
                        label = { Text("总预算") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        val c = Money.toCents(total) ?: 0L
                        vm.setBudget("", kotlin.math.abs(c))
                        onDismiss()
                    }) { Text("保存") }
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider()
                Spacer(Modifier.height(10.dp))
                Text("分类预算", fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))

                if (state.budgetCats.isEmpty()) {
                    Text(
                        "还没有分类预算",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    state.budgetCats.forEach { b ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(b.category, fontSize = 13.sp, modifier = Modifier.weight(1f))
                            Text("¥${Money.fmt(b.amountCents)}", fontSize = 12.sp)
                            IconButton(onClick = { vm.setBudget(b.category, 0) }) {
                                Icon(Icons.Default.Close, contentDescription = "删除")
                            }
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    state.expenseCats.forEach { c ->
                        FilterChip(
                            selected = catName == c.name,
                            onClick = { catName = c.name },
                            label = { Text(c.name) },
                            modifier = Modifier.padding(end = 6.dp)
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = catAmount,
                        onValueChange = { catAmount = it },
                        label = { Text("该分类预算") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = {
                        val c = Money.toCents(catAmount) ?: 0L
                        if (c > 0 && catName.isNotBlank()) {
                            vm.setBudget(catName, kotlin.math.abs(c))
                            catAmount = ""
                        }
                    }) { Text("添加") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } }
    )
}

// ---------------- 分类 ----------------

@Composable
private fun CategoriesDialog(vm: AppViewModel, state: UiState, onDismiss: () -> Unit) {
    var kind by remember { mutableIntStateOf(-1) }
    var name by remember { mutableStateOf("") }
    var emoji by remember { mutableStateOf("") }
    val list = if (kind < 0) state.expenseCats else state.incomeCats

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("分类管理") },
        text = {
            Column(Modifier.heightIn(max = 460.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FilterChip(
                        selected = kind < 0,
                        onClick = { kind = -1 },
                        label = { Text("支出") }
                    )
                    Spacer(Modifier.width(8.dp))
                    FilterChip(
                        selected = kind > 0,
                        onClick = { kind = 1 },
                        label = { Text("收入") }
                    )
                }
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.heightIn(max = 230.dp)) {
                    items(list, key = { "c-${it.id}" }) { c ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(c.emoji, fontSize = 16.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(c.name, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = { vm.deleteCategory(c.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "删除")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                HorizontalDivider()
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = emoji,
                        onValueChange = { emoji = it.take(2) },
                        label = { Text("图标") },
                        singleLine = true,
                        modifier = Modifier.width(76.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("新分类") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = {
                        if (name.isNotBlank()) {
                            vm.addCategory(name, emoji, kind)
                            name = ""
                            emoji = ""
                        }
                    }) { Text("添加") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } }
    )
}

// ---------------- 账户 ----------------

@Composable
private fun AccountsDialog(vm: AppViewModel, state: UiState, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var emoji by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("账户管理") },
        text = {
            Column(Modifier.heightIn(max = 420.dp)) {
                LazyColumn(Modifier.heightIn(max = 220.dp)) {
                    items(state.accounts, key = { "a-${it.id}" }) { a ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(a.emoji, fontSize = 16.sp)
                            Spacer(Modifier.width(8.dp))
                            Text(a.name, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            IconButton(onClick = { vm.deleteAccount(a.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "删除")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                HorizontalDivider()
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = emoji,
                        onValueChange = { emoji = it.take(2) },
                        label = { Text("图标") },
                        singleLine = true,
                        modifier = Modifier.width(76.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("新账户") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = {
                        if (name.isNotBlank()) {
                            vm.addAccount(name, emoji)
                            name = ""
                            emoji = ""
                        }
                    }) { Text("添加") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("完成") } }
    )
}

// ---------------- 通用 ----------------

@Composable
private fun LinkButton(
    text: String,
    color: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit
) {
    Text(
        text,
        color = color,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

@Composable
private fun SectionCard(
    title: String,
    icon: String,
    cardColor: Color,
    content: @Composable ColumnScope.() -> Unit
) {
    GlassCard(
        Modifier.fillMaxWidth(),
        fallbackColor = cardColor,
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(icon, fontSize = 15.sp)
                Spacer(Modifier.width(8.dp))
                Text(
                    title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun PermRow(
    title: String,
    desc: String,
    on: Boolean,
    action: String,
    onClick: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, fontSize = 14.sp)
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier.size(7.dp).background(
                        if (on) Color(0xFF16A34A) else Color(0xFFB0B4BD),
                        CircleShape
                    )
                )
            }
            Text(desc, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (on) {
            Text("已开启", fontSize = 12.sp, color = Color(0xFF16A34A))
        } else {
            TextButton(onClick = onClick) { Text(action, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun Tip(text: String) {
    Text(
        "· $text",
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 2.dp)
    )
}

@Composable
private fun LogDialog(ctx: android.content.Context, onDismiss: () -> Unit) {
    val log = remember { Diag.dump(ctx) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("运行日志") },
        text = {
            if (log.isBlank()) {
                Text("还没有日志。自动采集通道收到内容时才会记录。", fontSize = 13.sp)
            } else {
                SelectionContainer {
                    Column(
                        Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())
                    ) {
                        Text(log, fontSize = 11.sp)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}
