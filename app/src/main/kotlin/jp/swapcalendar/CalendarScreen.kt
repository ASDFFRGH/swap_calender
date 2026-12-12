package jp.swapcalendar

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import jp.swapcalendar.data.PositionSide
import jp.swapcalendar.data.SwapPointRow
import java.math.BigInteger
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val calendarZone = ZoneId.of("Asia/Tokyo")
private val dayLabelFormat = DateTimeFormatter.ofPattern("M月d日（E）", Locale.JAPAN)
private val syncTimeFormat = DateTimeFormatter.ofPattern("M/d HH:mm", Locale.JAPAN).withZone(calendarZone)

@Composable
internal fun CalendarScreen(state: CalendarUiState, viewModel: CalendarViewModel, modifier: Modifier = Modifier) {
    val heldByDate = state.heldRows.groupBy(SwapPointRow::tradeDate)
    val visibleByDate = state.visibleRows.groupBy(SwapPointRow::tradeDate)
    val symbols = state.visibleSymbols

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MonthNavigation(state, { viewModel.moveMonth(-1) }, { viewModel.moveMonth(1) }, viewModel::refresh)
        MonthlySwapTotal(state, viewModel::openSettings)
        state.message?.let { message ->
            Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (symbols.isNotEmpty()) {
            PairFilters(symbols, state.selectedPairs, viewModel::clearPairFilter, viewModel::togglePair)
        } else if (state.rows.isNotEmpty()) {
            TextButton(onClick = viewModel::openSettings) { Text("表示する通貨ペアを選ぶ") }
        }
        CalendarGrid(state, heldByDate, visibleByDate, viewModel::selectDate)
        if (state.rows.isEmpty()) {
            if (!state.refreshing) {
                Text(
                    "この月の保存済みデータはありません。右上の更新ボタンから取得できます。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            state.selectedDate?.let { date ->
                val key = date.toString()
                val amount = heldByDate[key]?.let(state::estimatedDailySwap)
                DayDetails(date, amount, visibleByDate[key].orEmpty(), state)
            }
        }
        SourceInfo(state)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PairFilters(symbols: List<String>, selected: Set<String>, clear: () -> Unit, toggle: (String) -> Unit) {
    val chips: @Composable () -> Unit = {
        FilterChip(selected = selected.none(symbols::contains), onClick = clear, label = { Text("すべて") })
        symbols.forEach { symbol ->
            FilterChip(selected = symbol in selected, onClick = { toggle(symbol) }, label = { Text(symbol) })
        }
    }
    if (symbols.size <= 3) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    } else {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
    }
}

@Composable
private fun MonthNavigation(state: CalendarUiState, previous: () -> Unit, next: () -> Unit, refresh: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("${state.month.year}年${state.month.monthValue}月", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
        IconButton(onClick = previous) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "前月") }
        IconButton(onClick = next) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "翌月") }
        IconButton(onClick = refresh, enabled = !state.refreshing) {
            if (state.refreshing) {
                CircularProgressIndicator(Modifier.size(20.dp).semantics { contentDescription = "更新中" }, strokeWidth = 2.dp)
            } else {
                Icon(Icons.Outlined.Refresh, contentDescription = "最新データに更新")
            }
        }
    }
}

@Composable
private fun MonthlySwapTotal(state: CalendarUiState, openSettings: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val total = state.estimatedMonthlySwap()
    val hasHoldings = state.pairSettings.quantities.isNotEmpty() || state.pairSettings.closedHoldings.isNotEmpty()
    val synced = state.lastSyncedAt?.let { "${formatSyncTime(it)} 更新" }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer),
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
            val stackTimestamp = maxWidth < 300.dp || LocalDensity.current.fontScale > 1.2f
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("月間スワップ合計", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    if (!stackTimestamp && synced != null) Text(synced, style = MaterialTheme.typography.labelSmall)
                }
                when {
                    total != null -> Text(
                        formatCalendarYen(total),
                        color = if (total.signum() < 0) colors.error else colors.onPrimaryContainer,
                        style = MaterialTheme.typography.headlineLarge,
                    )
                    !hasHoldings -> TextButton(onClick = openSettings) { Text("保有数量を登録") }
                    state.refreshing -> Text("データを取得中", style = MaterialTheme.typography.bodyMedium)
                    else -> Text("集計できる掲載値はありません", style = MaterialTheme.typography.bodyMedium)
                }
                if (stackTimestamp && synced != null) Text(synced, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
private fun CalendarGrid(
    state: CalendarUiState,
    heldByDate: Map<String, List<SwapPointRow>>,
    visibleByDate: Map<String, List<SwapPointRow>>,
    selectDate: (LocalDate) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val today = LocalDate.now(calendarZone)
    val cells = List(sundayFirstLeadingDays(state.month)) { null } + (1..state.month.lengthOfMonth()).map(state.month::atDay)
    val textMeasurer = rememberTextMeasurer(cacheSize = 32)
    OutlinedCard(Modifier.fillMaxWidth(), colors = CardDefaults.outlinedCardColors(containerColor = colors.surface)) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(6.dp)) {
            val cellWidth = (constraints.maxWidth / 7 - with(LocalDensity.current) { 2.dp.roundToPx() }).coerceAtLeast(1)
            Column {
                if (heldByDate.isNotEmpty()) {
                    Text(
                        "日別スワップ（円）",
                        Modifier.align(Alignment.End).padding(end = 8.dp, top = 2.dp, bottom = 3.dp),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                Row(Modifier.fillMaxWidth()) {
                    listOf("日", "月", "火", "水", "木", "金", "土").forEach { day ->
                        Text(
                            day, Modifier.weight(1f).padding(vertical = 5.dp), color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center,
                        )
                    }
                }
                cells.chunked(7).forEach { week ->
                    HorizontalDivider(Modifier.padding(horizontal = 4.dp), color = colors.outlineVariant)
                    Row(Modifier.fillMaxWidth()) {
                        (week + List(7 - week.size) { null }).forEach { date ->
                            if (date == null) {
                                Spacer(Modifier.weight(1f))
                            } else {
                                val key = date.toString()
                                val positions = heldByDate[key]
                                val swapDays = if (positions == null) {
                                    visibleByDate[key].orEmpty().map { it.spDays }.distinct().sorted()
                                } else emptyList()
                                CalendarDay(
                                    date = date,
                                    today = date == today,
                                    selected = date == state.selectedDate,
                                    amount = positions?.let(state::estimatedDailySwap),
                                    swapDays = swapDays,
                                    cellWidth = cellWidth,
                                    textMeasurer = textMeasurer,
                                    selectDate = selectDate,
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
private fun RowScope.CalendarDay(
    date: LocalDate,
    today: Boolean,
    selected: Boolean,
    amount: BigInteger?,
    swapDays: List<Int>,
    cellWidth: Int,
    textMeasurer: TextMeasurer,
    selectDate: (LocalDate) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val dateLabel = date.format(dayLabelFormat)
    val detail = when {
        amount != null -> formatCalendarYen(amount)
        swapDays.isNotEmpty() -> "SP ${swapDays.joinToString("・")}日"
        else -> null
    }
    val description = listOfNotNull(dateLabel, if (today) "今日" else null, detail).joinToString("、")
    Column(
        Modifier.weight(1f).padding(1.dp).heightIn(min = 50.dp).clip(MaterialTheme.shapes.small)
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .selectable(selected, role = Role.Button, onClick = { selectDate(date) })
            .semantics { contentDescription = description }
            .padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top,
    ) {
        Text(
            date.dayOfMonth.toString(),
            Modifier.clip(CircleShape).background(if (today) colors.primary else Color.Transparent)
                .padding(horizontal = 6.dp, vertical = 2.dp).clearAndSetSemantics {},
            color = when {
                today -> colors.onPrimary
                selected -> colors.onPrimaryContainer
                else -> colors.onSurface
            },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (today || selected) FontWeight.Bold else FontWeight.Medium,
        )
        detail?.let {
            val style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "'tnum'")
            val (label, fittedStyle) = if (amount == null) it to style
            else fitCalendarAmount(it.removeSuffix("円"), style, cellWidth, textMeasurer)
            Text(
                text = label,
                modifier = Modifier.clearAndSetSemantics {},
                color = when (amount?.signum()) {
                    -1 -> colors.error
                    1 -> colors.primary
                    else -> colors.onSurfaceVariant
                },
                style = fittedStyle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun fitCalendarAmount(text: String, style: TextStyle, maxWidth: Int, measurer: TextMeasurer): Pair<String, TextStyle> {
    fun width(label: String, labelStyle: TextStyle) =
        measurer.measure(AnnotatedString(label), style = labelStyle, softWrap = false, maxLines = 1).size.width

    if (width(text, style) <= maxWidth) return text to style
    val compact = text.replace(",", "")
    val compactStyle = style.copy(letterSpacing = 0.sp)
    val scale = (maxWidth.toFloat() / width(compact, compactStyle)).coerceIn(0.8f, 1f)
    return compact to compactStyle.copy(fontSize = style.fontSize * scale)
}

internal fun sundayFirstLeadingDays(month: YearMonth): Int = month.atDay(1).dayOfWeek.value % 7

private fun formatCalendarYen(amount: BigInteger): String =
    (if (amount.signum() > 0) "+" else "") + String.format(Locale.JAPAN, "%,d円", amount)

private fun formatSyncTime(raw: String): String = runCatching { syncTimeFormat.format(Instant.parse(raw)) }.getOrDefault(raw)

@Composable
private fun DayDetails(date: LocalDate, amount: BigInteger?, rows: List<SwapPointRow>, state: CalendarUiState) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(date.format(dayLabelFormat), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        amount?.let { Text(formatCalendarYen(it), color = if (it.signum() < 0) colors.error else colors.primary, style = MaterialTheme.typography.titleMedium) }
    }
    if (rows.isEmpty()) {
        Text("この日に表示するスワップ情報はありません。", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
    rows.forEach { row ->
        OutlinedCard(Modifier.fillMaxWidth(), colors = CardDefaults.outlinedCardColors(containerColor = colors.surface)) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(row.symbol, style = MaterialTheme.typography.titleMedium)
                    Text("SP ${row.spDays}日", color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    SwapValue("買い／1万通貨", row.buySwap, Modifier.weight(1f))
                    SwapValue("売り／1万通貨", row.sellSwap, Modifier.weight(1f))
                }
                val holdings = state.holdingsOn(row)
                if (holdings.isNotEmpty()) {
                    HorizontalDivider(color = colors.outlineVariant)
                    holdings.forEach { holding ->
                        val side = if (holding.side == PositionSide.BUY) "買い" else "売り"
                        Text("${formatHoldingQuantity(row.symbol, holding.quantity)}・$side", style = MaterialTheme.typography.bodyMedium)
                    }
                    state.estimatedSwap(row)?.let { estimate ->
                        Text("受払額 ${formatCalendarYen(estimate)}", color = if (estimate.signum() < 0) colors.error else colors.primary,
                            style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun SwapValue(label: String, value: String?, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        Text(value?.let { "${it}円" } ?: "未発表", color = if (value?.startsWith('-') == true) colors.error else colors.onSurface,
            style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun SourceInfo(state: CalendarUiState) {
    val context = LocalContext.current
    Column {
        state.sourceFetchedAt?.let {
            Text("公式データ確認 ${formatSyncTime(it)}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = {
            context.startActivity(Intent(Intent.ACTION_VIEW, "https://www.gaikaex.com/gaikaex/mark/swap/calendar.php".toUri()))
        }) { Text("出典 GMO外貨") }
    }
}
