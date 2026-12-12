package jp.swapcalendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import jp.swapcalendar.data.PositionSide
import java.time.LocalDate
import java.time.ZoneId

@Composable
internal fun PairSettingsDialog(state: CalendarUiState, symbols: List<String>, viewModel: CalendarViewModel) {
    var editingSymbol by rememberSaveable { mutableStateOf<String?>(null) }
    var datesSymbol by rememberSaveable { mutableStateOf<String?>(null) }
    val scrollState = rememberScrollState()

    val editing = editingSymbol
    if (editing != null) {
        HoldingEditorDialog(
            symbol = editing,
            savedQuantity = state.quantity(editing),
            savedSide = state.side(editing),
            onDismiss = { editingSymbol = null },
            onSave = { quantity, side -> viewModel.saveHolding(editing, quantity, side) },
        )
    } else {
        val historyBySymbol = state.pairSettings.closedHoldings.withIndex().groupBy { it.value.symbol }
        val today = LocalDate.now(ZoneId.of("Asia/Tokyo"))
        AlertDialog(
            onDismissRequest = viewModel::closeSettings,
            title = { Text("通貨ペア設定") },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("表示する通貨ペアにチェックを入れてください。矢印で表示順を変更できます。", style = MaterialTheme.typography.bodySmall)
                    symbols.forEachIndexed { index, symbol ->
                        key(symbol) {
                            val quantity = state.quantity(symbol)
                            val history = historyBySymbol[symbol].orEmpty()
                            val datesExpanded = datesSymbol == symbol
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Checkbox(
                                            checked = state.pairSettings.isVisible(symbol),
                                            onCheckedChange = { viewModel.setPairVisible(symbol, it) },
                                            modifier = Modifier.semantics { contentDescription = "$symbol の表示" },
                                        )
                                        Text(symbol, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                                        IconButton(
                                            onClick = { viewModel.movePair(symbol, -1, symbols) },
                                            enabled = index > 0,
                                            modifier = Modifier.semantics { contentDescription = "$symbol を上へ" },
                                        ) { Text("↑") }
                                        IconButton(
                                            onClick = { viewModel.movePair(symbol, 1, symbols) },
                                            enabled = index < symbols.lastIndex,
                                            modifier = Modifier.semantics { contentDescription = "$symbol を下へ" },
                                        ) { Text("↓") }
                                    }
                                    HoldingEditRow(symbol, quantity, state.side(symbol)) { editingSymbol = symbol }
                                    if (quantity > 0 || history.isNotEmpty()) {
                                        TextButton(onClick = { datesSymbol = if (datesExpanded) null else symbol }) {
                                            Text(if (datesExpanded) "保有期間・履歴を閉じる" else "保有期間・履歴")
                                        }
                                    }
                                    if (datesExpanded) {
                                        if (quantity > 0) {
                                            val heldOn = state.pairSettings.heldOn[symbol]
                                            DateEditor(
                                                label = "保有日",
                                                saved = heldOn,
                                                max = today,
                                                onSave = { viewModel.setHeldOn(symbol, it) },
                                            )
                                            DateEditor(
                                                label = "手放した日",
                                                saved = null,
                                                min = heldOn?.let(LocalDate::parse),
                                                max = today,
                                                enabled = heldOn != null,
                                                onSave = { viewModel.release(symbol, it) },
                                            )
                                        }
                                        history.forEach { (recordIndex, record) ->
                                            val side = if (record.side == PositionSide.BUY) "買" else "売"
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    "${record.heldOn} ～ ${record.releasedOn}\n${formatHoldingQuantity(symbol, record.quantity)}・$side",
                                                    Modifier.weight(1f),
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                                TextButton(onClick = { viewModel.removeClosedHolding(recordIndex) }) { Text("削除") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Text("手放した日もスワップ集計に含みます。", style = MaterialTheme.typography.bodySmall)
                    Text("実額 =（保有数量 ÷ 10,000）× 掲載スワップ。受取・支払ともGMO外貨の端数処理に合わせて円単位へ丸めます。", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { Button(onClick = viewModel::closeSettings) { Text("完了") } },
        )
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
