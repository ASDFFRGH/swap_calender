package jp.swapcalendar

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { SwapCalendarTheme { SwapCalendarScreen() } }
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
    val navigationState = rememberSaveableStateHolder()
    var destination by rememberSaveable { mutableStateOf(AppDestination.CALENDAR) }
    val colors = MaterialTheme.colorScheme

    BackHandler(enabled = state.settingsOpen || destination == AppDestination.LEVERAGE) {
        if (state.settingsOpen) viewModel.closeSettings() else destination = AppDestination.CALENDAR
    }

    state.updateInfo?.let { update ->
        AlertDialog(
            onDismissRequest = viewModel::dismissUpdate,
            title = { Text("新しいバージョンがあります") },
            text = { Text("バージョン ${update.version} が公開されています。更新ページから最新版の APK をインストールできます。") },
            dismissButton = { TextButton(onClick = viewModel::dismissUpdate) { Text("あとで") } },
            confirmButton = {
                Button(onClick = {
                    context.startActivity(Intent(Intent.ACTION_VIEW, update.releaseUrl.toUri()))
                    viewModel.dismissUpdate()
                }) { Text("更新ページを開く") }
            },
        )
    }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (state.settingsOpen) "通貨ペア設定" else destination.title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (state.settingsOpen) {
                        IconButton(onClick = viewModel::closeSettings) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "戻る")
                        }
                    }
                },
                actions = {
                    if (!state.settingsOpen) TextButton(onClick = viewModel::openSettings) { Text("設定") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.background),
            )
        },
        bottomBar = {
            if (!state.settingsOpen) {
                Column {
                    HorizontalDivider(color = colors.outlineVariant)
                    NavigationBar(containerColor = colors.surface, tonalElevation = 0.dp) {
                        AppDestination.entries.forEach { item ->
                            NavigationBarItem(
                                selected = destination == item,
                                onClick = { destination = item },
                                icon = {
                                    if (item == AppDestination.CALENDAR) Icon(Icons.Outlined.DateRange, null)
                                    else Icon(painterResource(R.drawable.ic_calculator), null)
                                },
                                label = { Text(item.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = colors.primaryContainer,
                                    selectedIconColor = colors.onPrimaryContainer,
                                    selectedTextColor = colors.primary,
                                    unselectedIconColor = colors.onSurfaceVariant,
                                    unselectedTextColor = colors.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        Box(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val content = Modifier.widthIn(max = 600.dp)
            if (state.settingsOpen) {
                PairSettingsScreen(state, settingsSymbols, viewModel, modifier = content)
            } else {
                navigationState.SaveableStateProvider(destination.name) {
                    when (destination) {
                        AppDestination.CALENDAR -> CalendarScreen(state, viewModel, modifier = content)
                        AppDestination.LEVERAGE -> LeverageCalculatorScreen(
                            state = leverageState,
                            viewModel = leverageViewModel,
                            visibleSymbols = settingsSymbols.filter(state.pairSettings::isVisible),
                            onSaveHolding = viewModel::saveHolding,
                            modifier = content,
                        )
                    }
                }
            }
        }
    }
}

private enum class AppDestination(val title: String, val label: String) {
    CALENDAR("スワップカレンダー", "カレンダー"),
    LEVERAGE("保有数量計算", "保有数量計算"),
}
