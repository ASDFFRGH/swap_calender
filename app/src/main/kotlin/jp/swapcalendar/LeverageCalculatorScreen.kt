package jp.swapcalendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedCard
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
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
        modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val needsRates = selectedSymbol != null && (baseJpyRate == null || missingRates.isNotEmpty())
        val instruction = when {
            symbols.isEmpty() -> "「設定」で表示する通貨ペアを選んでください。"
            state.loading && needsRates -> "為替レートを取得中です。"
            missingRates.any { it !in visibleSymbols } -> "保有ポジションの円換算レートを取得してください。"
            missingRates.isNotEmpty() -> "円換算レートを取得してください（${missingRates.joinToString("・")}）。"
            baseJpyRate == null -> "為替相場を更新してください。"
            state.deposit.isBlank() || state.targetLeverage.isBlank() -> "入金額と目標レバレッジを入力すると計算結果が表示されます。"
            else -> "入金額、含み損益、目標レバレッジを確認してください。"
        }
        AccountSummary(
            calculation = calculation,
            selectedSymbol = selectedSymbol,
            instruction = instruction,
            refresh = if (needsRates && !state.loading) viewModel::refresh else null,
        )

        CalculationInputs(state, viewModel)

        OutlinedCard(Modifier.fillMaxWidth(), colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("通貨ペアと保有状況", style = MaterialTheme.typography.titleMedium)
                ExposedDropdownMenuBox(expanded = pairMenuOpen, onExpandedChange = { pairMenuOpen = it && symbols.isNotEmpty() }) {
                    OutlinedTextField(
                        value = selectedSymbol.orEmpty(),
                        onValueChange = {},
                        readOnly = true,
                        enabled = symbols.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
                        label = { Text("追加対象の通貨ペア") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(pairMenuOpen) },
                        singleLine = true,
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
                selectedSymbol?.let { symbol ->
                    HoldingEditRow(symbol, selectedQuantity, selectedSide) { editingSymbol = symbol }
                    OutlinedTextField(
                        value = state.unrealizedPnls[symbol] ?: "",
                        onValueChange = { viewModel.setUnrealizedPnl(symbol, signedDecimalInput(it)) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("含み損益") },
                        suffix = { Text("円") },
                        supportingText = { Text("損失はマイナスで入力") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            }
        }

        if (visibleHoldings.keys.any { it != selectedSymbol }) {
            OutlinedCard(Modifier.fillMaxWidth(), colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("保有ポジション", style = MaterialTheme.typography.titleMedium)
                    visibleHoldings.entries.forEachIndexed { index, (symbol, quantity) ->
                        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        val pnl = state.unrealizedPnls[symbol]?.toBigDecimalOrNull() ?: BigDecimal.ZERO
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(symbol, style = MaterialTheme.typography.titleMedium)
                                Text("${formatHoldingQuantity(symbol, quantity)}・含み損益 ${formatYen(pnl)}", style = MaterialTheme.typography.bodyMedium)
                            }
                            TextButton(onClick = { editingSymbol = symbol }) { Text("編集") }
                        }
                    }
                }
            }
        }

        if (calculation != null && selectedSymbol != null) {
            OutlinedCard(Modifier.fillMaxWidth(), colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("${selectedSymbol} の追加保有", style = MaterialTheme.typography.titleMedium)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        ResultMetric("目標までの余力", formatYen(calculation.remainingExposure), Modifier.weight(1f))
                        val total = selectedQuantity.toBigInteger() + calculation.additionalQuantity.toBigInteger()
                        ResultMetric("追加後の数量", "${"%,d".format(total)} ${selectedSymbol.substringBefore('/')}", Modifier.weight(1f))
                    }
                    lossCut?.let { estimate ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text("推定ロスカットレート", style = MaterialTheme.typography.labelLarge)
                        Text(formatRate(estimate.triggerRate), style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.error)
                        val direction = if (selectedSide == PositionSide.BUY) "下落" else "上昇"
                        Text("現在値から約 ${formatRate(estimate.rateDistance)} $direction", style = MaterialTheme.typography.bodyMedium)
                        Text("追加損失余力 ${formatYen(estimate.lossAllowance)}", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }

        OutlinedCard(Modifier.fillMaxWidth(), colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("為替相場", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    if (state.loading) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    TextButton(onClick = viewModel::refresh, enabled = !state.loading) { Text(if (state.loading) "取得中" else "更新") }
                }
                selectedRate?.let {
                    Text("${it.symbol}　Bid ${it.bid.toPlainString()} / Ask ${it.ask.toPlainString()}", style = MaterialTheme.typography.bodyMedium)
                }
                baseJpyRate?.let {
                    Text("1 $baseCurrency = ${it.stripTrailingZeros().toPlainString()}円（Bid / Ask の中間値）", style = MaterialTheme.typography.bodyMedium)
                }
                state.fetchedAt?.let {
                    Text("取得日時 ${formatRateTimestamp(it)}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                state.message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            }
        }
        Text(
            "有効資産は入金額と全ポジションの損益をもとに算出します。追加可能数量は目標までの余力を円換算レートで割り、1通貨未満を切り捨てます。ロスカットは維持証拠金率4%・維持率50%を前提に、対象ペアだけが変動する場合の概算です。",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun AccountSummary(calculation: PortfolioCalculation?, selectedSymbol: String?, instruction: String, refresh: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = colors.primaryContainer, contentColor = colors.onPrimaryContainer),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (calculation != null && selectedSymbol != null) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ResultMetric(
                        "現在レバレッジ",
                        "${calculation.currentLeverage.stripTrailingZeros().toPlainString()}倍",
                        Modifier.weight(1f),
                        prominent = true,
                    )
                    ResultMetric(
                        "追加可能数量",
                        "%,d".format(calculation.additionalQuantity),
                        Modifier.weight(1.2f),
                        prominent = true,
                        unit = selectedSymbol.substringBefore('/'),
                    )
                }
                HorizontalDivider(color = colors.onPrimaryContainer.copy(alpha = 0.16f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ResultMetric("有効資産", formatYen(calculation.effectiveEquity), Modifier.weight(1f))
                    ResultMetric("総保有額", formatYen(calculation.totalExposure), Modifier.weight(1.2f))
                }
            } else {
                Text("計算結果", style = MaterialTheme.typography.titleMedium)
                Text(instruction, style = MaterialTheme.typography.bodyMedium)
                refresh?.let { TextButton(onClick = it) { Text("為替相場を更新") } }
            }
        }
    }
}

@Composable
private fun ResultMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    prominent: Boolean = false,
    unit: String? = null,
) {
    val typography = MaterialTheme.typography
    val amount = buildAnnotatedString {
        append(value)
        if (unit != null) withStyle(SpanStyle(fontSize = typography.labelLarge.fontSize)) { append(" $unit") }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = typography.labelMedium)
        Text(amount, style = if (prominent) typography.headlineSmall else typography.titleMedium)
    }
}

@Composable
private fun CalculationInputs(state: LeverageUiState, viewModel: LeverageViewModel) {
    OutlinedCard(Modifier.fillMaxWidth(), colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("計算条件", style = MaterialTheme.typography.titleMedium)
            val deposit: @Composable (Modifier) -> Unit = { modifier -> MoneyInput(state.deposit, viewModel::setDeposit, "入金額", modifier = modifier) }
            val target: @Composable (Modifier) -> Unit = { modifier ->
                MoneyInput(state.targetLeverage, viewModel::setTargetLeverage, "目標レバレッジ", unit = "倍", modifier = modifier)
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth >= 310.dp && LocalDensity.current.fontScale <= 1.2f) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        deposit(Modifier.weight(1f))
                        target(Modifier.weight(1f))
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        deposit(Modifier.fillMaxWidth())
                        target(Modifier.fillMaxWidth())
                    }
                }
            }
            if (state.unrealizedLoss.isNotBlank()) {
                MoneyInput(state.unrealizedLoss, viewModel::setUnrealizedLoss, "旧入力の含み損（口座全体）", Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun MoneyInput(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    unit: String = "円",
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(decimalInput(it)) },
        modifier = modifier,
        label = { Text(label) },
        suffix = { Text(unit) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

private fun formatYen(value: BigDecimal) = "${"%,.0f".format(value)}円"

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
