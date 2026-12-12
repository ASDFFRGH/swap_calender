package jp.swapcalendar

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import jp.swapcalendar.data.SwapPointRow
import jp.swapcalendar.data.SwapRepository
import jp.swapcalendar.data.PairSettings
import jp.swapcalendar.data.PairSettingsStore
import jp.swapcalendar.data.PositionSide
import jp.swapcalendar.data.ReleaseUpdateChecker
import jp.swapcalendar.data.UpdateInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import javax.inject.Inject

data class CalendarUiState(
    val month: YearMonth,
    val rows: List<SwapPointRow> = emptyList(),
    val selectedDate: LocalDate? = null,
    val selectedPairs: Set<String> = emptySet(),
    val sourceFetchedAt: String? = null,
    val lastSyncedAt: String? = null,
    val refreshing: Boolean = false,
    val message: String? = null,
    val pairSettings: PairSettings = PairSettings(),
    val settingsOpen: Boolean = false,
    val updateInfo: UpdateInfo? = null,
    val catalogSymbols: List<String> = emptyList(),
) {
    val symbols: List<String> get() = pairSettings
        .orderedSymbols(rows.map { it.symbol }.distinct())
        .sortedByDescending { quantity(it) > 0 }
    val visibleSymbols: List<String> get() = symbols.filter(pairSettings::isVisible)
    val visibleRows: List<SwapPointRow> get() {
        val order = visibleSymbols.withIndex().associate { it.value to it.index }
        val selection = selectedPairs.intersect(order.keys)
        return rows.asSequence()
            .filter { it.symbol in order && (selection.isEmpty() || it.symbol in selection) }
            .sortedWith(compareBy<SwapPointRow> { it.tradeDate }.thenBy { order.getValue(it.symbol) })
            .toList()
    }
    val heldRows: List<SwapPointRow> get() = rows.filter { holdingsOn(it).isNotEmpty() }
    val selectedRows: List<SwapPointRow> get() = visibleRows.filter { it.tradeDate == selectedDate?.toString() }

    fun settingsSymbols(rateSymbols: List<String> = emptyList()): List<String> {
        val available = PairSettings.defaultVisibleSymbols + symbols + catalogSymbols + rateSymbols
        val saved = pairSettings.quantities.keys + pairSettings.closedHoldings.map { it.symbol } + pairSettings.visibilityOverrides.keys
        return pairSettings.orderedSymbols((available + saved).toList())
    }

    fun quantity(symbol: String): Long = pairSettings.quantities[symbol] ?: 0L
    fun side(symbol: String): PositionSide = pairSettings.sides[symbol] ?: PositionSide.BUY
    fun holdingsOn(row: SwapPointRow) = pairSettings.holdingsOn(row.symbol, LocalDate.parse(row.tradeDate))
    fun estimatedSwap(row: SwapPointRow): BigInteger? {
        val holdings = holdingsOn(row)
        if (holdings.isEmpty()) return null
        return holdings.sumOf { holding ->
            val value = when (holding.side) {
                PositionSide.BUY -> row.buySwap
                PositionSide.SELL -> row.sellSwap
            }?.toBigDecimalOrNull() ?: return null
            value.multiply(BigDecimal.valueOf(holding.quantity))
                .divide(BigDecimal("10000"))
                .setScale(0, RoundingMode.FLOOR)
                .toBigIntegerExact()
        }
    }

    fun estimatedDailySwap(rows: List<SwapPointRow>): BigInteger? {
        val heldRows = rows.filter { holdingsOn(it).isNotEmpty() }
        if (heldRows.isEmpty()) return null
        val estimates = heldRows.map { estimatedSwap(it) }
        if (estimates.any { it == null }) return null
        return estimates.filterNotNull().sumOf { it }
    }

    fun estimatedMonthlySwap(): BigInteger? {
        if (heldRows.isEmpty()) return null
        val publishedDays = heldRows.groupBy { it.tradeDate }
            .values
            .mapNotNull(::estimatedDailySwap)
        return publishedDays.takeIf { it.isNotEmpty() }?.sumOf { it }
    }
}

@HiltViewModel
class CalendarViewModel @Inject constructor(
    private val repository: SwapRepository,
    private val settingsStore: PairSettingsStore,
    private val updateChecker: ReleaseUpdateChecker,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val initialMonth = savedStateHandle.get<String>("month")?.let(YearMonth::parse)
        ?: YearMonth.now(ZoneId.of("Asia/Tokyo"))
    private val month = MutableStateFlow(initialMonth)
    private val selectedDate = MutableStateFlow<LocalDate?>(initialMonth.atDay(1))
    private val selectedPairs = MutableStateFlow<Set<String>>(emptySet())
    private val refreshing = MutableStateFlow(false)
    private val message = MutableStateFlow<String?>(null)
    private val settingsOpen = MutableStateFlow(false)
    private val updateInfo = MutableStateFlow<UpdateInfo?>(null)

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val cached = month.flatMapLatest { repository.observeMonth(it.toString()) }
    private val selection = combine(month, cached, selectedDate, selectedPairs, ::Selection)
    private val preferences = combine(settingsStore.settings, settingsOpen, updateInfo, ::Preferences)
    private val configuration = combine(selection, preferences, repository.observeSymbols(), ::Configuration)
    val uiState: StateFlow<CalendarUiState> = combine(configuration, refreshing, message) { configuration, isRefreshing, currentMessage ->
        val selection = configuration.selection
        CalendarUiState(
            month = selection.month,
            rows = selection.cached.rows,
            selectedDate = selection.date,
            selectedPairs = selection.pairs,
            sourceFetchedAt = selection.cached.metadata?.sourceFetchedAt,
            lastSyncedAt = selection.cached.metadata?.lastSyncedAt,
            refreshing = isRefreshing,
            message = currentMessage,
            pairSettings = configuration.preferences.settings,
            settingsOpen = configuration.preferences.settingsOpen,
            updateInfo = configuration.preferences.updateInfo,
            catalogSymbols = configuration.catalogSymbols,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState(initialMonth))

    init {
        refresh()
        viewModelScope.launch {
            updateInfo.value = runCatching { updateChecker.findUpdate() }.getOrNull()
        }
    }

    fun moveMonth(offset: Long) {
        month.value = month.value.plusMonths(offset)
        selectedDate.value = month.value.atDay(1)
        savedStateHandle["month"] = month.value.toString()
        refresh()
    }

    fun selectDate(date: LocalDate) { selectedDate.value = date }

    fun togglePair(symbol: String) {
        selectedPairs.value = selectedPairs.value.toMutableSet().apply {
            if (!add(symbol)) remove(symbol)
        }
    }

    fun clearPairFilter() { selectedPairs.value = emptySet() }

    fun openSettings() { settingsOpen.value = true }
    fun closeSettings() { settingsOpen.value = false }
    fun dismissUpdate() { updateInfo.value = null }
    fun setPairVisible(symbol: String, visible: Boolean) {
        viewModelScope.launch {
            settingsStore.setVisible(symbol, visible)
            if (!visible) selectedPairs.update { it - symbol }
        }
    }
    fun movePair(symbol: String, offset: Int, available: List<String>) {
        viewModelScope.launch { settingsStore.move(symbol, offset, available) }
    }
    suspend fun saveHolding(symbol: String, quantity: Long, side: PositionSide) {
        settingsStore.saveHolding(symbol, quantity, side)
    }
    fun setHeldOn(symbol: String, date: LocalDate) {
        viewModelScope.launch { settingsStore.setHeldOn(symbol, date) }
    }
    fun release(symbol: String, date: LocalDate) {
        viewModelScope.launch { settingsStore.release(symbol, date) }
    }
    fun removeClosedHolding(index: Int) {
        viewModelScope.launch { settingsStore.removeClosedHolding(index) }
    }

    fun refresh() {
        if (refreshing.value) return
        viewModelScope.launch {
            refreshing.value = true
            message.value = null
            runCatching { repository.refresh(month.value.toString()) }
                .onFailure { message.value = it.message ?: "更新に失敗しました" }
            refreshing.value = false
        }
    }
}

private data class Selection(
    val month: YearMonth,
    val cached: jp.swapcalendar.data.CachedMonth,
    val date: LocalDate?,
    val pairs: Set<String>,
)

private data class Configuration(
    val selection: Selection,
    val preferences: Preferences,
    val catalogSymbols: List<String>,
)

private data class Preferences(
    val settings: PairSettings,
    val settingsOpen: Boolean,
    val updateInfo: UpdateInfo?,
)
