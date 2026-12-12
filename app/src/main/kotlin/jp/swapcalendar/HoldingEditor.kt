package jp.swapcalendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import jp.swapcalendar.data.PositionSide
import kotlinx.coroutines.launch
import java.io.IOException
import java.util.Locale

private val quantityFormat = Regex("[0-9]+|[0-9]{1,3}(?:,[0-9]{3})+")

internal fun parseHoldingQuantity(input: String): Long? {
    val normalized = input.trim().map { char ->
        when (char) {
            in '０'..'９' -> '0' + (char - '０')
            '，' -> ','
            else -> char
        }
    }.joinToString("")
    if (!quantityFormat.matches(normalized)) return null
    return normalized.replace(",", "").toLongOrNull()
}

internal fun formatHoldingQuantity(symbol: String, quantity: Long): String =
    String.format(Locale.JAPAN, "%,d %s", quantity, symbol.substringBefore('/'))

@Composable
internal fun HoldingEditRow(symbol: String, quantity: Long, side: PositionSide, onEdit: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        val summary = if (quantity > 0) "${formatHoldingQuantity(symbol, quantity)}・${side.holdingLabel}"
        else "保有数量未登録"
        Text(summary, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = onEdit) { Text(if (quantity > 0) "保有を編集" else "保有を登録") }
    }
}

@Composable
internal fun HoldingEditorDialog(
    symbol: String,
    savedQuantity: Long,
    savedSide: PositionSide,
    onDismiss: () -> Unit,
    onSave: suspend (Long, PositionSide) -> Unit,
) {
    var input by rememberSaveable(symbol) { mutableStateOf(savedQuantity.takeIf { it > 0 }?.toString().orEmpty()) }
    var side by rememberSaveable(symbol) { mutableStateOf(savedSide) }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val quantity = parseHoldingQuantity(input)
    val removing = quantity == 0L && savedQuantity > 0
    val invalid = input.isNotBlank() && (quantity == null || quantity == 0L && !removing)
    val changed = quantity != savedQuantity || side != savedSide

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = !saving, dismissOnClickOutside = !saving),
        title = { Text("$symbol の保有設定") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = {
                        input = it
                        saveFailed = false
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("保有数量") },
                    suffix = { Text(symbol.substringBefore('/')) },
                    supportingText = {
                        Text(when {
                            quantity == 0L && !removing -> "1以上の数量を入力してください。"
                            invalid -> "整数を入力してください。桁数とカンマの位置を確認してください。"
                            removing -> "現在の保有数量と保有日の設定を削除します。"
                            savedQuantity > 0 -> "保有設定を削除するには 0 を入力してください。"
                            else -> "例 10,000"
                        })
                    },
                    enabled = !saving,
                    isError = invalid,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PositionSide.entries.forEach { option ->
                        FilterChip(
                            selected = side == option,
                            onClick = { side = option },
                            enabled = !saving && !removing,
                            label = { Text(option.holdingLabel) },
                        )
                    }
                }
                if (saveFailed) Text("保存できませんでした。もう一度お試しください。", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amount = quantity ?: return@Button
                    saving = true
                    saveFailed = false
                    scope.launch {
                        try {
                            onSave(amount, side)
                            onDismiss()
                        } catch (_: IOException) {
                            saveFailed = true
                        } finally {
                            saving = false
                        }
                    }
                },
                enabled = !saving && quantity != null && !invalid && changed,
            ) { Text(if (saving) "保存中" else if (removing) "保有設定を削除" else "保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("キャンセル") } },
    )
}

internal val PositionSide.holdingLabel: String get() = when (this) {
    PositionSide.BUY -> "買い"
    PositionSide.SELL -> "売り"
}
