package jp.swapcalendar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun PairSettingsScreen(
    state: CalendarUiState,
    symbols: List<String>,
    viewModel: CalendarViewModel,
    modifier: Modifier = Modifier,
) {
    var editingSymbol by rememberSaveable { mutableStateOf<String?>(null) }
    var datesSymbol by rememberSaveable { mutableStateOf<String?>(null) }
    var showHidden by rememberSaveable { mutableStateOf(false) }
    val (visible, hidden) = symbols.partition(state.pairSettings::isVisible)
    val colors = MaterialTheme.colorScheme

    editingSymbol?.let { symbol ->
        HoldingEditorDialog(
            symbol = symbol,
            savedQuantity = state.quantity(symbol),
            savedSide = state.side(symbol),
            onDismiss = { editingSymbol = null },
            onSave = { quantity, side -> viewModel.saveHolding(symbol, quantity, side) },
        )
    }

    Column(
        modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("表示中の通貨ペア", style = MaterialTheme.typography.titleMedium)
        if (visible.isEmpty()) {
            Text("下の一覧から表示する通貨ペアを選んでください。", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        }
        val shown = if (showHidden) visible + hidden else visible
        shown.forEachIndexed { index, symbol ->
            if (index == visible.size) HiddenPairsToggle(hidden.size, showHidden) { showHidden = !showHidden }
            key(symbol) {
                fun moveTo(neighbor: String) = viewModel.movePair(symbol, symbols.indexOf(neighbor) - symbols.indexOf(symbol), symbols)
                PairSettingsCard(
                    state = state,
                    symbol = symbol,
                    viewModel = viewModel,
                    datesExpanded = datesSymbol == symbol,
                    onToggleDates = { datesSymbol = if (datesSymbol == symbol) null else symbol },
                    onEdit = { editingSymbol = symbol },
                    onMoveUp = visible.getOrNull(index - 1)?.takeIf { index < visible.size }?.let { neighbor -> { moveTo(neighbor) } },
                    onMoveDown = visible.getOrNull(index + 1)?.let { neighbor -> { moveTo(neighbor) } },
                )
            }
        }
        if (!showHidden && hidden.isNotEmpty()) HiddenPairsToggle(hidden.size, showHidden) { showHidden = !showHidden }
    }
}

@Composable
private fun HiddenPairsToggle(count: Int, expanded: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().semantics { stateDescription = if (expanded) "展開済み" else "折りたたみ" },
        color = colors.surface,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("非表示の通貨ペア（${count}件）", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Icon(if (expanded) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, contentDescription = null)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PairSettingsCard(
    state: CalendarUiState,
    symbol: String,
    viewModel: CalendarViewModel,
    datesExpanded: Boolean,
    onToggleDates: () -> Unit,
    onEdit: () -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
) {
    val quantity = state.quantity(symbol)
    val history = state.pairSettings.closedHoldings.withIndex().filter { it.value.symbol == symbol }
    val colors = MaterialTheme.colorScheme
    var orderMenuOpen by remember { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth(), colors = CardDefaults.outlinedCardColors(containerColor = colors.surface)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(symbol, style = MaterialTheme.typography.titleMedium)
                val holding = if (quantity > 0) "${formatHoldingQuantity(symbol, quantity)}・${state.side(symbol).holdingLabel}"
                else "保有数量未登録"
                Text(holding, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
            Switch(
                checked = state.pairSettings.isVisible(symbol),
                onCheckedChange = { viewModel.setPairVisible(symbol, it) },
                modifier = Modifier.semantics { contentDescription = "$symbol の表示" },
            )
            if (onMoveUp != null || onMoveDown != null) {
                Box {
                    IconButton(onClick = { orderMenuOpen = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "$symbol の表示順")
                    }
                    DropdownMenu(expanded = orderMenuOpen, onDismissRequest = { orderMenuOpen = false }) {
                        onMoveUp?.let { move ->
                            DropdownMenuItem(text = { Text("上へ移動") }, onClick = {
                                orderMenuOpen = false
                                move()
                            })
                        }
                        onMoveDown?.let { move ->
                            DropdownMenuItem(text = { Text("下へ移動") }, onClick = {
                                orderMenuOpen = false
                                move()
                            })
                        }
                    }
                }
            }
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            TextButton(onClick = onEdit) { Text(if (quantity > 0) "保有を編集" else "保有を登録") }
            if (quantity > 0 || history.isNotEmpty()) {
                TextButton(onClick = onToggleDates) {
                    Text(if (datesExpanded) "履歴を閉じる" else "保有期間・履歴")
                }
            }
        }
        if (datesExpanded && (quantity > 0 || history.isNotEmpty())) {
            HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant)
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (quantity > 0) {
                    val today = LocalDate.now(ZoneId.of("Asia/Tokyo"))
                    val heldOn = state.pairSettings.heldOn[symbol]
                    DateEditor("保有日", heldOn, max = today, onSave = { viewModel.setHeldOn(symbol, it) })
                    DateEditor(
                        label = "手放した日",
                        saved = null,
                        min = heldOn?.let(LocalDate::parse),
                        max = today,
                        enabled = heldOn != null,
                        onSave = { viewModel.release(symbol, it) },
                    )
                    Text("手放した日もスワップ集計に含まれます。", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                history.forEach { (recordIndex, record) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${record.heldOn} ～ ${record.releasedOn}\n${formatHoldingQuantity(symbol, record.quantity)}・${record.side.holdingLabel}",
                            Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = { viewModel.removeClosedHolding(recordIndex) }) { Text("削除") }
                    }
                }
            }
        }
    }
}

@Composable
private fun DateEditor(
    label: String,
    saved: String?,
    min: LocalDate? = null,
    max: LocalDate,
    enabled: Boolean = true,
    onSave: (LocalDate) -> Unit,
) {
    var text by rememberSaveable(saved) { mutableStateOf(saved.orEmpty()) }
    val date = runCatching { LocalDate.parse(text) }.getOrNull()
    val valid = date != null && (min == null || !date.isBefore(min)) && !date.isAfter(max)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.filter { char -> char.isDigit() || char == '-' }.take(10) },
            modifier = Modifier.weight(1f),
            label = { Text(label) },
            placeholder = { Text("YYYY-MM-DD") },
            singleLine = true,
            enabled = enabled,
            isError = text.length == 10 && !valid,
        )
        TextButton(onClick = { date?.let(onSave) }, enabled = enabled && valid && text != saved) { Text("保存") }
    }
}
