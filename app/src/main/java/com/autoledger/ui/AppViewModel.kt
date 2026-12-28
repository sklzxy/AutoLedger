package com.autoledger.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.autoledger.capture.Capture
import com.autoledger.data.Account
import com.autoledger.data.Budget
import com.autoledger.data.BudgetStore
import com.autoledger.data.CatalogStore
import com.autoledger.data.Category
import com.autoledger.data.CsvIo
import com.autoledger.data.Dates
import com.autoledger.data.JsonIo
import com.autoledger.data.Prefs
import com.autoledger.data.Source
import com.autoledger.data.Txn
import com.autoledger.data.TxStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class PermState(
    val notif: Boolean = false,
    val a11y: Boolean = false,
    val sms: Boolean = false
)

data class UiState(
    val year: Int,
    val month: Int,
    val txns: List<Txn> = emptyList(),
    val expense: Long = 0L,
    val income: Long = 0L,
    val cats: List<Pair<String, Long>> = emptyList(),
    val accounts: List<Account> = emptyList(),
    val accountTotals: List<Pair<String, Long>> = emptyList(),
    val expenseCats: List<Category> = emptyList(),
    val incomeCats: List<Category> = emptyList(),
    val budget: Long = 0L,
    val budgetCats: List<Budget> = emptyList(),
    val trend: List<Pair<String, Long>> = emptyList(),
    val totalCount: Int = 0,
    val message: String? = null,
    val busy: Boolean = false
) {
    val monthKey: String get() = Dates.monthKey(year, month)
}

data class SearchState(
    val keyword: String = "",
    val category: String = "",
    val account: String = "",
    val range: Int = 0,            // 0 本月 1 近三月 2 今年 3 全部
    val direction: Int = 0,        // 0 全部 -1 支出 1 收入
    val results: List<Txn> = emptyList(),
    val expense: Long = 0L,
    val income: Long = 0L
)

private data class Snap(
    val txns: List<Txn>,
    val expense: Long,
    val income: Long,
    val cats: List<Pair<String, Long>>,
    val accounts: List<Account>,
    val accountTotals: List<Pair<String, Long>>,
    val expenseCats: List<Category>,
    val incomeCats: List<Category>,
    val budget: Long,
    val budgetCats: List<Budget>,
    val trend: List<Pair<String, Long>>,
    val count: Int
)

internal data class BackgroundCropSession(
    val source: CropSource? = null,
    val loading: Boolean = true,
    val saving: Boolean = false,
    val isNew: Boolean = true,
    val error: String? = null,
    val previousRegion: CropRegion? = null
)

class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val ctx: Context get() = getApplication()

    private val today = LocalDate.now()
    private val _state = MutableStateFlow(UiState(today.year, today.monthValue))
    val state: StateFlow<UiState> = _state

    private val _perms = MutableStateFlow(PermState())
    val perms: StateFlow<PermState> = _perms

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search

    // 每个刷新/搜索只保留最新请求；generation 额外防止不可及时取消的旧 IO 回写。
    private var refreshJob: Job? = null
    private var refreshGeneration = 0L
    private var searchJob: Job? = null
    private var searchGeneration = 0L
    private var keywordDebounceJob: Job? = null

    /** 主页背景（照片 / 渐变 + 压暗模糊等） */
    private val _bg = MutableStateFlow(BgConfig())
    val bg: StateFlow<BgConfig> = _bg

    init {
        Capture.onChange = { refresh() }
        refreshBg()
        refresh()
        refreshPerms()
        runSearch()
    }

    override fun onCleared() {
        val edit = _cropEditor.value
        if (edit?.isNew == true) edit.source?.let { source ->
            CoroutineScope(Dispatchers.IO).launch {
                // 临时会话若已成功提交，在清理前再次核对持久引用。
                if (Prefs.bgSourcePath(ctx) != source.sourcePath) {
                    BackgroundCropStore.discard(ctx, source.sourcePath)
                    BackgroundCropStore.discard(ctx, source.previewPath)
                }
            }
        }
        if (Capture.onChange != null) Capture.onChange = null
        super.onCleared()
    }

    fun refreshPerms() {
        val c = ctx
        _perms.value = PermState(
            notif = Perms.notifEnabled(c),
            a11y = Perms.a11yEnabled(c),
            sms = Perms.smsGranted(c)
        )
    }

    fun refresh() {
        val y = _state.value.year
        val m = _state.value.month
        val monthKey = Dates.monthKey(y, m)
        val generation = ++refreshGeneration
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            val snap = withContext(Dispatchers.IO) {
                val from = Dates.monthStart(y, m)
                val to = Dates.monthEnd(y, m)
                val totals = TxStore.totals(ctx, from, to)

                val trend = ArrayList<Pair<String, Long>>(6)
                val base = LocalDate.of(y, m, 1)
                for (i in 5 downTo 0) {
                    val ld = base.minusMonths(i.toLong())
                    val f = Dates.monthStart(ld.year, ld.monthValue)
                    val t = Dates.monthEnd(ld.year, ld.monthValue)
                    trend.add(Dates.monthKey(ld.year, ld.monthValue) to TxStore.totals(ctx, f, t).first)
                }

                Snap(
                    txns = TxStore.range(ctx, from, to),
                    expense = totals.first,
                    income = totals.second,
                    cats = TxStore.categoryTotals(ctx, from, to),
                    accounts = CatalogStore.accounts(ctx),
                    accountTotals = TxStore.accountTotals(ctx, from, to),
                    expenseCats = CatalogStore.categories(ctx, -1),
                    incomeCats = CatalogStore.categories(ctx, 1),
                    budget = BudgetStore.get(ctx, monthKey),
                    budgetCats = BudgetStore.all(ctx, monthKey).filter { it.category.isNotEmpty() },
                    trend = trend,
                    count = TxStore.count(ctx)
                )
            }
            if (generation != refreshGeneration || _state.value.monthKey != monthKey) return@launch
            _state.update {
                it.copy(
                    txns = snap.txns,
                    expense = snap.expense,
                    income = snap.income,
                    cats = snap.cats,
                    accounts = snap.accounts,
                    accountTotals = snap.accountTotals,
                    expenseCats = snap.expenseCats,
                    incomeCats = snap.incomeCats,
                    budget = snap.budget,
                    budgetCats = snap.budgetCats,
                    trend = snap.trend,
                    totalCount = snap.count
                )
            }
        }
    }

    fun shiftMonth(delta: Int) {
        _state.update {
            var y = it.year
            var m = it.month + delta
            while (m > 12) {
                m -= 12
                y++
            }
            while (m < 1) {
                m += 12
                y--
            }
            it.copy(year = y, month = m)
        }
        refresh()
    }

    // ---------- 记账 ----------

    fun saveTxn(t: Txn) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                if (t.id == 0L) {
                    // 手动记账不走自动去重，允许同金额连续两笔
                    TxStore.importRaw(ctx, t)
                } else {
                    TxStore.update(ctx, t)
                }
            }
            refresh()
            _state.update { it.copy(message = "已保存") }
        }
    }

    fun addManual(
        amountCents: Long,
        direction: Int,
        merchant: String,
        category: String,
        note: String,
        ts: Long
    ) {
        saveTxn(
            Txn(
                amountCents = amountCents,
                direction = direction,
                merchant = merchant.ifBlank { "未命名" },
                note = note,
                category = category,
                source = Source.MANUAL,
                ts = ts
            )
        )
    }

    fun deleteTxn(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { TxStore.delete(ctx, id) }
            refresh()
            _state.update { it.copy(message = "已删除") }
        }
    }

    // ---------- 分类 / 账户 ----------

    fun addCategory(name: String, emoji: String, kind: Int) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { CatalogStore.addCategory(ctx, name, emoji, kind) }
            _state.update { it.copy(message = if (ok) "分类已添加" else "同名分类已存在") }
            refresh()
        }
    }

    fun updateCategory(id: Long, name: String, emoji: String) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { CatalogStore.updateCategory(ctx, id, name, emoji) }
            refresh()
            _state.update { it.copy(message = "分类已修改") }
        }
    }

    fun deleteCategory(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { CatalogStore.deleteCategory(ctx, id) }
            refresh()
            _state.update { it.copy(message = "分类已删除（历史记录保留）") }
        }
    }

    fun addAccount(name: String, emoji: String) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) { CatalogStore.addAccount(ctx, name, emoji) }
            _state.update { it.copy(message = if (ok) "账户已添加" else "同名账户已存在") }
            refresh()
        }
    }

    fun deleteAccount(id: Long) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { CatalogStore.deleteAccount(ctx, id) }
            refresh()
            _state.update { it.copy(message = "账户已删除") }
        }
    }

    // ---------- 预算 ----------

    fun setBudget(category: String, cents: Long) {
        val month = _state.value.monthKey
        viewModelScope.launch {
            withContext(Dispatchers.IO) { BudgetStore.set(ctx, month, category, cents) }
            refresh()
            _state.update { it.copy(message = if (cents <= 0) "预算已清除" else "预算已设置") }
        }
    }

    fun copyBudgetFromLastMonth() {
        val s = _state.value
        val last = LocalDate.of(s.year, s.month, 1).minusMonths(1)
        val from = Dates.monthKey(last.year, last.monthValue)
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { BudgetStore.copyFrom(ctx, from, s.monthKey) }
            refresh()
            _state.update {
                it.copy(message = if (n > 0) "已从 $from 复制 $n 条预算" else "$from 没有设过预算")
            }
        }
    }

    // ---------- 搜索 ----------

    fun setSearchKeyword(v: String) {
        _search.update { it.copy(keyword = v) }
        // 立即让正在执行的旧关键词查询失效，再等短暂输入停顿后查询。
        val generation = ++searchGeneration
        searchJob?.cancel()
        keywordDebounceJob?.cancel()
        keywordDebounceJob = viewModelScope.launch {
            delay(150)
            if (generation == searchGeneration) startSearch()
        }
    }

    fun setSearchCategory(v: String) {
        _search.update { it.copy(category = v) }
        runSearch()
    }

    fun setSearchAccount(v: String) {
        _search.update { it.copy(account = v) }
        runSearch()
    }

    fun setSearchRange(v: Int) {
        _search.update { it.copy(range = v) }
        runSearch()
    }

    fun setSearchDirection(v: Int) {
        _search.update { it.copy(direction = v) }
        runSearch()
    }

    fun runSearch() {
        keywordDebounceJob?.cancel()
        keywordDebounceJob = null
        startSearch()
    }

    private fun startSearch() {
        val q = _search.value
        val s = _state.value
        val generation = ++searchGeneration
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                val rangePair = searchRange(q.range, s)
                val list = TxStore.search(ctx, q.keyword, q.category, q.account, rangePair.first, rangePair.second, q.direction)
                val expense = list.sumOf { if (it.isExpense) it.amountCents else 0L }
                val income = list.sumOf { if (it.isExpense) 0L else it.amountCents }
                Triple(list, expense, income)
            }
            if (generation != searchGeneration) return@launch
            _search.update {
                it.copy(results = result.first, expense = result.second, income = result.third)
            }
        }
    }

    private fun searchRange(range: Int, s: UiState): Pair<Long, Long> {
        val thisEnd = Dates.monthEnd(s.year, s.month)
        return when (range) {
            0 -> Dates.monthStart(s.year, s.month) to thisEnd
            1 -> {
                val ld = LocalDate.of(s.year, s.month, 1).minusMonths(2)
                Dates.monthStart(ld.year, ld.monthValue) to thisEnd
            }

            2 -> Dates.monthStart(s.year, 1) to thisEnd
            else -> 0L to Long.MAX_VALUE
        }
    }

    // ---------- 数据 ----------

    fun importCsv(uri: Uri) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { CsvIo.importCsv(ctx, uri) }
            val msg = r.error
                ?: "导入完成：新增 ${r.added} 笔，合并 ${r.merged} 笔，跳过 ${r.skipped} 笔"
            _state.update { it.copy(busy = false, message = msg) }
            refresh()
            runSearch()
        }
    }

    fun exportCsv(uri: Uri) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val n = withContext(Dispatchers.IO) { CsvIo.exportCsv(ctx, uri) }
            val msg = if (n < 0) "导出失败" else "已导出 $n 笔记录"
            _state.update { it.copy(busy = false, message = msg) }
        }
    }

    fun backupJson(uri: Uri) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { JsonIo.export(ctx, uri) }
            _state.update { it.copy(busy = false, message = r.message) }
        }
    }

    fun restoreJson(uri: Uri) {
        _state.update { it.copy(busy = true) }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { JsonIo.import(ctx, uri) }
            _state.update { it.copy(busy = false, message = r.message) }
            refresh()
            runSearch()
        }
    }

    fun clearAll() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { TxStore.clear(ctx) }
            _state.update { it.copy(message = "已清空全部记录") }
            refresh()
            runSearch()
        }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null) }
    }

    fun showMessage(msg: String) {
        _state.update { it.copy(message = msg) }
    }

    // ---------- 外观：背景 ----------

    private var appearanceSaveJob: Job? = null

    fun refreshBg() { _bg.value = readBgConfig(ctx) }

    fun setBgEnabled(v: Boolean) {
        Prefs.setBgEnabled(ctx, v)
        _bg.update { it.copy(enabled = v) }
    }

    private val _cropEditor = MutableStateFlow<BackgroundCropSession?>(null)
    internal val cropEditor: StateFlow<BackgroundCropSession?> = _cropEditor
    private var cropGeneration = 0L

    /** 先导入原文件为候选，用户确认裁剪以前不改变当前壁纸。 */
    internal fun beginBgCrop(uri: Uri) {
        if (_cropEditor.value != null) return
        val generation = ++cropGeneration
        _cropEditor.value = BackgroundCropSession()
        viewModelScope.launch {
            var candidate: CropSource? = null
            var published = false
            try {
                val source = withContext(Dispatchers.IO) {
                    BackgroundCropStore.importSource(ctx, uri).also { candidate = it }
                }
                if (generation == cropGeneration) {
                    _cropEditor.value = BackgroundCropSession(source = source, loading = false)
                    published = true
                }
            } catch (e: Exception) {
                if (generation == cropGeneration) _cropEditor.value = BackgroundCropSession(loading = false,
                    error = "照片读取失败：${e.message ?: "请选择其他图片"}")
            } finally {
                if (!published) candidate?.let { source ->
                    withContext(NonCancellable + Dispatchers.IO) {
                        BackgroundCropStore.discard(ctx, source.sourcePath)
                        BackgroundCropStore.discard(ctx, source.previewPath)
                    }
                }
            }
        }
    }

    internal fun editBgCrop() {
        if (_cropEditor.value != null || !_bg.value.hasPhoto) return
        val original = Prefs.bgSourcePath(ctx).ifEmpty { _bg.value.path }
        val preview = Prefs.bgSourcePreview(ctx).ifEmpty { _bg.value.path }
        val previous = if (Prefs.bgCropLeft(ctx) >= 0f) CropRegion(Prefs.bgCropLeft(ctx), Prefs.bgCropTop(ctx),
            Prefs.bgCropWidth(ctx), Prefs.bgCropHeight(ctx)) else null
        ++cropGeneration
        _cropEditor.value = BackgroundCropSession(CropSource(original, preview), loading = false,
            isNew = false, previousRegion = previous)
    }

    internal fun dismissBgCrop() {
        val state = _cropEditor.value ?: return
        if (state.saving) return
        ++cropGeneration
        _cropEditor.value = null
        if (state.isNew) state.source?.let { source ->
            viewModelScope.launch(Dispatchers.IO) {
                BackgroundCropStore.discard(ctx, source.sourcePath)
                BackgroundCropStore.discard(ctx, source.previewPath)
            }
        }
    }

    internal fun saveBgCrop(region: CropRegion) {
        val edit = _cropEditor.value ?: return
        val source = edit.source ?: return
        if (edit.saving || edit.loading) return
        _cropEditor.value = edit.copy(saving = true, error = null)
        val previousPaths = listOf(_bg.value.path, Prefs.bgSourcePath(ctx), Prefs.bgSourcePreview(ctx))
        viewModelScope.launch {
            var cropped: String? = null
            var committed = false
            try {
                val path = withContext(Dispatchers.IO) {
                    BackgroundCropStore.crop(ctx, source.sourcePath, region.left, region.top, region.width, region.height)
                        .also { cropped = it }
                }
                val revision = System.currentTimeMillis()
                PhotoPaletteStore.load(path, revision)
                withContext(NonCancellable + Dispatchers.IO) {
                    Prefs.saveCroppedBackground(ctx, path, source.sourcePath, source.previewPath, revision,
                        region.left, region.top, region.width, region.height)
                    committed = true
                }
                _bg.update { it.copy(path = path, photoRevision = revision, enabled = true,
                    fit = 0, offsetX = 0f, offsetY = 0f, photoScale = 1f) }
                _cropEditor.value = null
                _state.update { it.copy(message = "已按选框截取背景，原图已保留") }
                withContext(Dispatchers.IO) {
                    previousPaths.distinct().filter { it != path && it != source.sourcePath && it != source.previewPath }
                        .forEach { runCatching { BackgroundCropStore.discard(ctx, it) } }
                }
            } catch (e: Exception) {
                if (!committed) _cropEditor.value = edit.copy(saving = false, error = "裁剪保存失败：${e.message ?: "请重试"}")
            } finally {
                if (!committed) cropped?.let { path ->
                    withContext(NonCancellable + Dispatchers.IO) { BackgroundCropStore.discard(ctx, path) }
                }
            }
        }
    }

    fun clearBgPhoto() {
        dismissBgCrop()
        val paths = listOf(_bg.value.path, Prefs.bgSourcePath(ctx), Prefs.bgSourcePreview(ctx))
        Prefs.setBgPath(ctx, "")
        Prefs.clearCropSource(ctx)
        _bg.update { it.copy(path = "", photoRevision = 0L) }
        viewModelScope.launch(Dispatchers.IO) { paths.distinct().forEach { BackgroundCropStore.discard(ctx, it) } }
    }

    fun setBgPreset(index: Int) {
        // 点选渐变就切到该渐变，不再让旧照片一直覆盖预设。
        clearBgPhoto()
        val v = index.coerceIn(0, BG_PRESETS.lastIndex)
        Prefs.setBgPreset(ctx, v)
        Prefs.setBgEnabled(ctx, true)
        _bg.update { it.copy(preset = v, enabled = true) }
    }

    fun setBgDim(v: Int) {
        val n = v.coerceIn(0, 80)
        Prefs.setBgDim(ctx, n)
        _bg.update { it.copy(dim = n) }
    }

    fun setBgBlur(v: Int) {
        val n = v.coerceIn(0, 25)
        Prefs.setBgBlur(ctx, n)
        _bg.update { it.copy(blur = n) }
    }

    fun setBgFit(v: Int) {
        val n = v.coerceIn(0, 1)
        Prefs.setBgFit(ctx, n)
        _bg.update { it.copy(fit = n) }
    }

    /** 保存用户框选的取景：平移按屏幕比例，缩放 1~4 倍 */
    fun setBgTransform(offsetX: Float, offsetY: Float, scale: Float) {
        val ox = offsetX.coerceIn(-2f, 2f)
        val oy = offsetY.coerceIn(-2f, 2f)
        val s = scale.coerceIn(MIN_PHOTO_SCALE, MAX_PHOTO_SCALE)
        Prefs.setBgOffsetX(ctx, ox)
        Prefs.setBgOffsetY(ctx, oy)
        Prefs.setBgPhotoScale(ctx, s)
        _bg.update { it.copy(offsetX = ox, offsetY = oy, photoScale = s) }
    }

    fun setBgScope(v: Int) {
        val n = v.coerceIn(0, 1)
        Prefs.setBgScope(ctx, n)
        _bg.update { it.copy(scope = n) }
    }

    fun setCardTransparency(v: Int) {
        _bg.update { it.copy(cardTransparency = v.coerceIn(0, 100)) }
        appearanceSaveJob?.cancel()
        appearanceSaveJob = viewModelScope.launch {
            delay(200L)
            Prefs.setBgCardTransparency(ctx, _bg.value.cardTransparency)
        }
    }

    fun flushAppearance() {
        appearanceSaveJob?.cancel()
        Prefs.setBgCardTransparency(ctx, _bg.value.cardTransparency)
    }

    fun resetBg() {
        appearanceSaveJob?.cancel()
        clearBgPhoto()
        resetBgConfig(ctx)
        refreshBg()
        _state.update { it.copy(message = "已恢复默认外观") }
    }
}
