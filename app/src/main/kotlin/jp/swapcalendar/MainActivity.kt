package jp.swapcalendar

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.net.toUri
import dagger.hilt.android.AndroidEntryPoint
import jp.swapcalendar.data.PositionSide
import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = androidx.compose.foundation.isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                SwapCalendarScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwapCalendarScreen(
    viewModel: CalendarViewModel = hiltViewModel(),
    leverageViewModel: LeverageViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val leverageState by leverageViewModel.state.collectAsStateWithLifecycle()
    val settingsSymbols = state.settingsSymbols(leverageState.rates.map { it.symbol })
    val context = LocalContext.current
    var destination by rememberSaveable { mutableStateOf(AppDestination.CALENDAR) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    state.updateInfo?.let { update ->
        AlertDialog(
            onDismissRequest = viewModel::dismissUpdate,
            title = { Text("新しいバージョンがあります") },
            text = { Text("バージョン ${update.version} が公開されています。更新ページから最新版APKをインストールできます。") },
            dismissButton = { TextButton(onClick = viewModel::dismissUpdate) { Text("あとで") } },
            confirmButton = {
                Button(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, update.releaseUrl.toUri()))
                    viewModel.dismissUpdate()
                }) { Text("更新ページを開く") }
            },
        )
    }
    if (state.settingsOpen) {
        PairSettingsDialog(state, settingsSymbols, viewModel)
    }
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet {
                Text("スワップカレンダー", Modifier.padding(20.dp), style = MaterialTheme.typography.titleLarge)
                NavigationDrawerItem(
                    label = { Text("カレンダー") },
                    selected = destination == AppDestination.CALENDAR,
                    onClick = { destination = AppDestination.CALENDAR; scope.launch { drawerState.close() } },
                )
                NavigationDrawerItem(
                    label = { Text("保有数量計算") },
                    selected = destination == AppDestination.LEVERAGE,
                    onClick = { destination = AppDestination.LEVERAGE; scope.launch { drawerState.close() } },
                )
            }
        },
    ) {
        Scaffold(topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { scope.launch { drawerState.open() } }) { Text("☰") } },
                title = { Text(if (destination == AppDestination.CALENDAR) "スワップカレンダー" else "保有数量計算") },
                actions = {
                    TextButton(onClick = viewModel::openSettings) { Text("設定") }
                },
            )
        }) { padding ->
            if (destination == AppDestination.CALENDAR) {
                CalendarContent(state, viewModel, Modifier.padding(padding))
            } else {
                LeverageCalculatorScreen(
                    state = leverageState,
                    viewModel = leverageViewModel,
                    visibleSymbols = settingsSymbols.filter(state.pairSettings::isVisible),
                    onSaveHolding = viewModel::saveHolding,
                    modifier = Modifier.padding(padding),
                )
            }
        }
    }
}

private enum class AppDestination { CALENDAR, LEVERAGE }

@Composable
private fun CalendarContent(state: CalendarUiState, viewModel: CalendarViewModel, modifier: Modifier = Modifier) {
        Column(
            modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MonthNavigation(state, { viewModel.moveMonth(-1) }, { viewModel.moveMonth(1) }, viewModel::refresh)
            val symbols = state.visibleSymbols
            if (symbols.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    symbols.forEach { symbol ->
                        AssistChip(
                            onClick = { viewModel.togglePair(symbol) },
                            label = { Text(if (symbol in state.selectedPairs) "✓ $symbol" else symbol) },
                        )
                    }
                }
            } else if (state.rows.isNotEmpty()) {
                Text("「設定」でこの月に表示する通貨ペアを選べます。")
            }
            CalendarGrid(state, viewModel::selectDate)
            MonthlySwapTotal(state)
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (state.rows.isEmpty() && !state.refreshing) Text("この月の保存済みデータはありません。更新してください。")
            DayDetails(state)
            SourceInfo(state)
        }
}

@Composable
private fun MonthlySwapTotal(state: CalendarUiState) {
    Card(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("月間スワップ合計", fontWeight = FontWeight.Bold)
            val total = state.estimatedMonthlySwap()
            val shown = when {
                state.pairSettings.quantities.isEmpty() && state.pairSettings.closedHoldings.isEmpty() -> "保有数量未設定"
                total == null -> null
                else -> formatCalendarYen(total)
            }
            shown?.let {
                Text(
                    it,
                    fontWeight = FontWeight.Bold,
                    color = if (total?.signum() == -1) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
            }
        }
    }
}

@Composable
private fun MonthNavigation(state: CalendarUiState, previous: () -> Unit, next: () -> Unit, refresh: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = previous) { Text("‹ 前月") }
        Text("${state.month.year}年${state.month.monthValue}月", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        TextButton(onClick = next) { Text("翌月 ›") }
    }
    Button(onClick = refresh, enabled = !state.refreshing, modifier = Modifier.fillMaxWidth()) {
        if (state.refreshing) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            Spacer(Modifier.size(8.dp))
        }
        Text(if (state.refreshing) "更新中" else "最新データに更新")
    }
}

@Composable
private fun CalendarGrid(state: CalendarUiState, selectDate: (LocalDate) -> Unit) {
    val headings = listOf("日", "月", "火", "水", "木", "金", "土")
    Row(Modifier.fillMaxWidth()) { headings.forEach { Text(it, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium) } }
    val leading = sundayFirstLeadingDays(state.month)
    val cells = List(leading) { null } + (1..state.month.lengthOfMonth()).map(state.month::atDay)
    cells.chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth()) {
            (week + List(7 - week.size) { null }).forEach { date ->
                val visibleRows = state.visibleRows.filter { it.tradeDate == date?.toString() }
                val heldRows = state.heldRows.filter { it.tradeDate == date?.toString() }
                val selected = date == state.selectedDate
                Box(
                    Modifier.weight(1f).height(58.dp).padding(2.dp)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            RoundedCornerShape(6.dp),
                        )
                        .then(if (date != null) Modifier.clickable { selectDate(date) } else Modifier)
                        .semantics { if (date != null) contentDescription = "${date.dayOfMonth}日" },
                ) {
                    if (date != null) Column(Modifier.padding(5.dp)) {
                        Text(date.dayOfMonth.toString(), fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                        if (heldRows.isNotEmpty()) {
                            val amount = state.estimatedDailySwap(heldRows)
                            amount?.let {
                                Text(
                                    formatCalendarYen(it),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (it.signum() == -1) MaterialTheme.colorScheme.error else Color.Unspecified,
                                )
                            }
                        } else {
                            val days = visibleRows.map { it.spDays }.distinct()
                            if (days.isNotEmpty()) {
                                Text("SP ${days.sorted().joinToString("・")}日", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun sundayFirstLeadingDays(month: YearMonth): Int = month.atDay(1).dayOfWeek.value % 7

private fun formatCalendarYen(amount: BigInteger): String = when {
    amount.signum() == 1 -> "+${"%,d".format(amount)}円"
    else -> "${"%,d".format(amount)}円"
}

@Composable
private fun DayDetails(state: CalendarUiState) {
    state.selectedDate?.let { Text(it.format(DateTimeFormatter.ofPattern("M月d日")), style = MaterialTheme.typography.titleMedium) }
    state.selectedRows.forEach { row ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(row.symbol, fontWeight = FontWeight.Bold)
                Text("SP日数: ${row.spDays}日")
                row.buySwap?.let { ValueRow("買（1万通貨）", it) }
                row.sellSwap?.let { ValueRow("売（1万通貨）", it) }
                val holdings = state.holdingsOn(row)
                if (holdings.isNotEmpty()) {
                    holdings.forEach { holding ->
                        val side = if (holding.side == PositionSide.BUY) "買" else "売"
                        Text("保有: ${"%,d".format(holding.quantity)}通貨・$side")
                    }
                    val estimate = state.estimatedSwap(row)
                    estimate?.let { Text("実額: ${"%,d".format(it)}円", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
private fun ValueRow(label: String, value: String) {
    Text("$label: $value", color = if (value.startsWith("-")) MaterialTheme.colorScheme.error else Color.Unspecified)
}

@Composable
private fun SourceInfo(state: CalendarUiState) {
    val context = LocalContext.current
    Spacer(Modifier.height(8.dp))
    state.sourceFetchedAt?.let { Text("公式データ確認: $it", style = MaterialTheme.typography.bodySmall) }
    state.lastSyncedAt?.let { Text("端末同期: $it", style = MaterialTheme.typography.bodySmall) }
    Text("掲載値は変更される場合があります。", style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = {
        context.startActivity(Intent(Intent.ACTION_VIEW, "https://www.gaikaex.com/gaikaex/mark/swap/calendar.php".toUri()))
    }) { Text("出典: GMO外貨") }
}
