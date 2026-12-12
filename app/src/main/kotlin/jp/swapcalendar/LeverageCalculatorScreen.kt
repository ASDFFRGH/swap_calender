package jp.swapcalendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import jp.swapcalendar.data.PositionSide
import java.math.BigDecimal
import java.math.RoundingMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LeverageCalculatorScreen(
    state: LeverageUiState,
    viewModel: LeverageViewModel,
    visibleSymbols: List<String>,
    onSaveHolding: suspend (String, Long, PositionSide) -> Unit,
    modifier: Modifier = Modifier,
) {
    var pairMenuOpen by remember { mutableStateOf(false) }
    var editingSymbol by rememberSaveable { mutableStateOf<String?>(null) }
    val heldQuantities = state.pairSettings.quantities.filterValues { it > 0 }
    val visibleHoldings = heldQuantities.filterKeys(visibleSymbols::contains)
    val symbols = (visibleHoldings.keys + visibleSymbols).toList()
    val selectedSymbol = state.selectedSymbol?.takeIf(symbols::contains) ?: symbols.firstOrNull()
    val ratesBySymbol = state.rates.associateBy { it.symbol }
    val selectedRate = ratesBySymbol[selectedSymbol]
    val baseCurrency = selectedSymbol?.substringBefore('/')
    val quoteCurrency = selectedSymbol?.substringAfter('/')
    fun yenRate(currency: String?) = when (currency) {
        "JPY" -> BigDecimal.ONE
        null -> null
        else -> ratesBySymbol["$currency/JPY"]?.midpoint
    }
    val baseJpyRate = yenRate(baseCurrency)
    val quoteJpyRate = yenRate(quoteCurrency)
    val positions = heldQuantities.mapNotNull { (symbol, quantity) ->
        val rate = yenRate(symbol.substringBefore('/')) ?: return@mapNotNull null
        PositionValuation(
            symbol = symbol,
            quantity = quantity,
            exposure = rate.multiply(BigDecimal.valueOf(quantity)),
            unrealizedPnl = state.unrealizedPnls[symbol]?.toBigDecimalOrNull() ?: BigDecimal.ZERO,
        )
    }
    val missingRates = heldQuantities.keys - positions.map { it.symbol }.toSet()
    val calculation = if (baseJpyRate != null && missingRates.isEmpty()) {
        calculatePortfolio(
            deposit = state.deposit.toBigDecimalOrNull() ?: BigDecimal.ZERO,
            positions = positions,
            legacyUnrealizedLoss = state.unrealizedLoss.toBigDecimalOrNull() ?: BigDecimal.ZERO,
            targetLeverage = state.targetLeverage.toBigDecimalOrNull() ?: BigDecimal.ZERO,
            additionalBaseJpyRate = baseJpyRate,
        )
    } else null
    val selectedQuantity = heldQuantities[selectedSymbol] ?: 0L
    val selectedSide = state.pairSettings.sides[selectedSymbol] ?: state.side
    val lossCut = if (calculation != null && selectedRate != null && quoteJpyRate != null) {
        estimatePortfolioLossCut(calculation, selectedQuantity, selectedRate.midpoint, quoteJpyRate, selectedSide)
    } else null

    editingSymbol?.takeIf(symbols::contains)?.let { symbol ->
        HoldingEditorDialog(
            symbol = symbol,
            savedQuantity = heldQuantities[symbol] ?: 0L,
            savedSide = state.pairSettings.sides[symbol] ?: state.side,
            onDismiss = { editingSymbol = null },
            onSave = { quantity, side -> onSaveHolding(symbol, quantity, side) },
        )
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("複数通貨ペアの保有数量と含み損益から、口座全体のレバレッジと追加保有可能数量を計算します。")
        ExposedDropdownMenuBox(expanded = pairMenuOpen, onExpandedChange = { pairMenuOpen = it && symbols.isNotEmpty() }) {
            OutlinedTextField(
                value = selectedSymbol.orEmpty(),
                onValueChange = {},
                readOnly = true,
                enabled = symbols.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
                label = { Text("通貨ペア") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(pairMenuOpen) },
            )
            ExposedDropdownMenu(expanded = pairMenuOpen, onDismissRequest = { pairMenuOpen = false }) {
                symbols.forEach { symbol ->
                    DropdownMenuItem(
                        text = { Text(symbol) },
                        onClick = {
                            viewModel.select(symbol)
                            pairMenuOpen = false
                        },
                    )
                }
            }
        }
        MoneyInput(state.deposit, { viewModel.setDeposit(it) }, "現在の入金額")
        if (state.unrealizedLoss.isNotBlank()) {
            MoneyInput(state.unrealizedLoss, { viewModel.setUnrealizedLoss(it) }, "旧入力の含み損（口座全体）")
        }
        selectedSymbol?.let { symbol ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("$symbol の保有状況", fontWeight = FontWeight.Bold)
                    HoldingEditRow(symbol, selectedQuantity, selectedSide) { editingSymbol = symbol }
                    OutlinedTextField(
                        value = state.unrealizedPnls[symbol] ?: "",
                        onValueChange = { viewModel.setUnrealizedPnl(symbol, signedDecimalInput(it)) },
                        modifier = Modifier.fillMaxWidth(), label = { Text("含み損益（損失はマイナス）") }, suffix = { Text("円") },
                        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            }
        }
        if (visibleHoldings.isNotEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("保有ポジション（${visibleHoldings.size}通貨ペア）", fontWeight = FontWeight.Bold)
                    visibleHoldings.forEach { (symbol, quantity) ->
                        val pnl = state.unrealizedPnls[symbol]?.toBigDecimalOrNull() ?: BigDecimal.ZERO
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(symbol, fontWeight = FontWeight.Bold)
                                Text("${formatHoldingQuantity(symbol, quantity)} / 含み損益 ${"%,.0f".format(pnl)}円")
                            }
                            TextButton(onClick = { editingSymbol = symbol }) { Text("編集") }
                        }
                    }
                }
            }
        }
        OutlinedTextField(
            value = state.targetLeverage,
            onValueChange = { viewModel.setTargetLeverage(decimalInput(it)) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("目標レバレッジ") },
            suffix = { Text("倍") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("計算結果", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (calculation != null) {
                    Text("現在レバレッジ: ${calculation.currentLeverage.stripTrailingZeros().toPlainString()}倍", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("有効資産: ${"%,.0f".format(calculation.effectiveEquity)}円")
                    Text("現在の総保有額: ${"%,.0f".format(calculation.totalExposure)}円")
                    Text("目標までの追加保有余力: ${"%,.0f".format(calculation.remainingExposure)}円")
                    Text("$selectedSymbol の追加可能数量: ${"%,d".format(calculation.additionalQuantity)}通貨", fontWeight = FontWeight.Bold)
                    val totalQuantity = selectedQuantity.toBigInteger() + calculation.additionalQuantity.toBigInteger()
                    Text("追加後合計: ${"%,d".format(totalQuantity)}通貨")
                    lossCut?.let { estimate ->
                        Text(
                            "${selectedSymbol}のみが変動した場合の推定ロスカットレート: ${formatRate(estimate.triggerRate)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.error,
                        )
                        Text(
                            if (selectedSide == PositionSide.BUY) {
                                "現在値から約 ${formatRate(estimate.rateDistance)} 下落"
                            } else {
                                "現在値から約 ${formatRate(estimate.rateDistance)} 上昇"
                            },
                        )
                        Text("ロスカットまでの追加損失余力: ${"%,.0f".format(estimate.lossAllowance)}円")
                    }
                } else {
                    Text(when {
                        symbols.isEmpty() -> "「設定」で表示する通貨ペアを選んでください。"
                        missingRates.any { it !in visibleSymbols } -> "保有ポジションの円換算レートを取得してください。"
                        missingRates.isNotEmpty() -> "円換算レートを取得してください（${missingRates.joinToString("・")}）。"
                        baseJpyRate == null -> "為替相場を更新してください。"
                        state.deposit.isBlank() || state.targetLeverage.isBlank() -> "入金額と目標レバレッジを入力してください。"
                        else -> "入金額、含み損益、目標レバレッジを確認してください。"
                    })
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("取得時点の為替相場", fontWeight = FontWeight.Bold)
                selectedRate?.let { Text("${it.symbol}: Bid ${it.bid.toPlainString()} / Ask ${it.ask.toPlainString()}") }
                baseJpyRate?.let { Text("円換算レート: 1 $baseCurrency = ${it.stripTrailingZeros().toPlainString()}円（Bid/Ask中間値）") }
                state.fetchedAt?.let { Text("取得日時: ${formatRateTimestamp(it)}", style = MaterialTheme.typography.bodySmall) }
                state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                Button(onClick = viewModel::refresh, enabled = !state.loading, modifier = Modifier.fillMaxWidth()) {
                    if (state.loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(if (state.loading) " 取得中" else "為替相場を更新")
                }
            }
        }
        Text("有効資産は入金額と全ポジションの含み損益から、総保有額は各基準通貨の円換算額から算出します。追加可能数量は目標レバレッジまでの余力を選択通貨の円換算レートで割り、1通貨未満を切り捨てます。ロスカットは個人口座の維持証拠金率4%・維持率50%を前提に、選択した通貨ペアだけが変動する場合の概算です。", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun MoneyInput(value: String, onChange: (String) -> Unit, label: String) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(decimalInput(it)) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        suffix = { Text("円") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

private fun decimalInput(value: String): String = value.filter { it.isDigit() || it == '.' }
private fun signedDecimalInput(value: String): String = value.filterIndexed { index, char -> char.isDigit() || char == '.' || (char == '-' && index == 0) }
    .let { filtered -> if (filtered.count { it == '.' } <= 1) filtered else filtered.substringBeforeLast('.') }
    .take(16)

private fun formatRateTimestamp(raw: String): String = if (raw.length >= 14) {
    "${raw.substring(0, 4)}/${raw.substring(4, 6)}/${raw.substring(6, 8)} ${raw.substring(8, 10)}:${raw.substring(10, 12)}:${raw.substring(12, 14)}"
} else raw

private fun formatRate(value: BigDecimal): String = value.setScale(5, RoundingMode.HALF_UP)
    .stripTrailingZeros()
    .toPlainString()
