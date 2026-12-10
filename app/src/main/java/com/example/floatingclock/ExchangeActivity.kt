package com.example.floatingclock

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import java.math.MathContext
import java.time.LocalDate

class ExchangeActivity : ComponentActivity() {
    private val model: ExchangeViewModel by viewModels {
        viewModelFactory {
            initializer {
                ExchangeViewModel(ExchangeRepository(applicationContext), createSavedStateHandle())
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableToolboxEdgeToEdge()
        val exchangeModel = model
        setContent {
            ToolboxTheme {
                ExchangeScreen(
                    state = exchangeModel.state,
                    onBack = ::finish,
                    onFavorite = exchangeModel::changeFavorite,
                    onSelectPair = exchangeModel::selectPair,
                    onSelectCurrency = exchangeModel::selectCurrency,
                    onChangeAmount = exchangeModel::changeAmount,
                    onSwap = exchangeModel::swap,
                    onRefresh = exchangeModel::refresh,
                )
            }
        }
    }
}

@Composable
private fun ExchangeScreen(
    state: ExchangeState,
    onBack: () -> Unit,
    onFavorite: (ExchangePair?) -> Unit,
    onSelectPair: (ExchangePair) -> Unit,
    onSelectCurrency: (AmountSide, String) -> Unit,
    onChangeAmount: (AmountSide, String) -> Unit,
    onSwap: () -> Unit,
    onRefresh: () -> Unit,
) {
    var choosingSide by rememberSaveable { mutableStateOf<AmountSide?>(null) }
    var replacingFavorite by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(painterResource(R.drawable.ic_tool_back), stringResource(R.string.exchange_back))
                }
                Text(
                    stringResource(R.string.exchange_title),
                    Modifier.weight(1f),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                )
                IconToggleButton(
                    checked = state.isFavorite,
                    enabled = state.favoritesLoaded,
                    onCheckedChange = { checked ->
                        if (checked && state.favorites.size == MAX_EXCHANGE_FAVORITES) {
                            focusManager.clearFocus()
                            replacingFavorite = true
                        } else {
                            onFavorite(null)
                        }
                    },
                ) {
                    val icon = if (state.isFavorite) R.drawable.ic_exchange_star else R.drawable.ic_exchange_star_outline
                    val label = if (state.isFavorite) R.string.exchange_remove_favorite else R.string.exchange_add_favorite
                    Icon(painterResource(icon), stringResource(label))
                }
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (state.favorites.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                        )
                        state.favorites.forEach { pair ->
                            val selected = state.pair.matches(pair)
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    focusManager.clearFocus()
                                    onSelectPair(pair)
                                },
                                label = { Text(pairLabel(pair), maxLines = 1) },
                                leadingIcon = if (selected) {
                                    { Icon(painterResource(R.drawable.ic_shopping_done), null, Modifier.size(16.dp)) }
                                } else {
                                    null
                                },
                                colors = colors,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.heightIn(min = 48.dp),
                            )
                        }
                    }
                }
                ExchangeCard {
                    ExchangeAmountRow(
                        currency = exchangeCurrencies.getValue(state.pair.base),
                        amount = state.amount(AmountSide.BASE),
                        onChange = { onChangeAmount(AmountSide.BASE, it) },
                        onChoose = {
                            focusManager.clearFocus()
                            choosingSide = AmountSide.BASE
                        },
                    )
                    ExchangeAmountLine(
                        currencyControl = {
                            IconButton(onClick = {
                                focusManager.clearFocus()
                                onSwap()
                            }) {
                                Icon(
                                    painterResource(R.drawable.ic_tool_exchange),
                                    stringResource(R.string.exchange_swap),
                                    Modifier.size(20.dp),
                                )
                            }
                        },
                        amountControl = {},
                    )
                    ExchangeAmountRow(
                        currency = exchangeCurrencies.getValue(state.pair.quote),
                        amount = state.amount(AmountSide.QUOTE),
                        onChange = { onChangeAmount(AmountSide.QUOTE, it) },
                        onChoose = {
                            focusManager.clearFocus()
                            choosingSide = AmountSide.QUOTE
                        },
                    )
                }
                ExchangeRateCard(state = state, onRefresh = onRefresh)
            }
        }
    }

    choosingSide?.let { side ->
        val code = if (side == AmountSide.BASE) state.pair.base else state.pair.quote
        CurrencyPicker(
            selectedCode = code,
            onSelect = {
                onSelectCurrency(side, it)
                choosingSide = null
            },
            onDismiss = { choosingSide = null },
        )
    }
    if (replacingFavorite) {
        AlertDialog(
            onDismissRequest = { replacingFavorite = false },
            title = { ExchangeDialogTitle(stringResource(R.string.exchange_replace_favorite)) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        stringResource(
                            R.string.exchange_replace_message,
                            MAX_EXCHANGE_FAVORITES,
                            pairLabel(state.pair),
                        )
                    )
                    state.favorites.forEach { favorite ->
                        OutlinedButton(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            onClick = {
                                onFavorite(favorite)
                                replacingFavorite = false
                            },
                        ) {
                            Text(pairLabel(favorite))
                        }
                    }
                }
            },
            confirmButton = { CancelDialogButton { replacingFavorite = false } },
        )
    }
}

@Composable
private fun ExchangeAmountRow(
    currency: ExchangeCurrency,
    amount: String,
    onChange: (String) -> Unit,
    onChoose: () -> Unit,
) {
    val selectorDescription = stringResource(
        R.string.exchange_select_named_currency, currency.chineseName, currency.code,
    )
    val amountDescription = stringResource(R.string.exchange_amount, currency.code)
    ExchangeAmountLine(
        currencyControl = {
            OutlinedButton(
                onClick = onChoose,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .semantics { contentDescription = selectorDescription },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
            ) {
                Text(
                    currency.label,
                    modifier = Modifier.weight(1f, fill = false),
                    textAlign = TextAlign.Center,
                )
                Icon(painterResource(R.drawable.ic_tool_expand), null, Modifier.size(16.dp))
            }
        },
        amountControl = {
            OutlinedTextField(
                value = amount,
                onValueChange = onChange,
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = amountDescription },
                suffix = { Text(currency.symbol, modifier = Modifier.padding(start = 6.dp)) },

                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge.copy(textAlign = TextAlign.End),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
    )
}

@Composable
private fun ExchangeAmountLine(
    currencyControl: @Composable () -> Unit,
    amountControl: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { currencyControl() }
        Box(Modifier.weight(1.35f)) { amountControl() }
    }
}

@Composable
private fun CurrencyPicker(selectedCode: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val search = query.trim()
    val matches = exchangeCurrencies.values.filter { it.matches(search) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { ExchangeDialogTitle(stringResource(R.string.exchange_choose_currency)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.exchange_search_currency)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (matches.isEmpty()) {
                    Text(stringResource(R.string.exchange_search_empty))
                } else {
                    LazyColumn(Modifier.heightIn(max = 280.dp)) {
                        items(matches, key = ExchangeCurrency::code) { currency ->
                            ListItem(
                                headlineContent = {
                                    Text(
                                        stringResource(
                                            R.string.exchange_currency_label,
                                            currency.label,
                                            currency.chineseName,
                                        )
                                    )
                                },
                                trailingContent = if (currency.code == selectedCode) {
                                    { Text(stringResource(R.string.exchange_selected)) }
                                } else {
                                    null
                                },
                                modifier = Modifier.clickable { onSelect(currency.code) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { CancelDialogButton(onDismiss) },
    )
}

@Composable
private fun ExchangeRateCard(state: ExchangeState, onRefresh: () -> Unit) {
    ExchangeCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }) {
                val rate = state.rate
                if (rate != null) {
                    val value = rate.value.round(MathContext(8)).stripTrailingZeros().toPlainString()
                    Text(
                        stringResource(R.string.exchange_rate, state.pair.base, value, state.pair.quote),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        stringResource(
                            if (state.cached) R.string.exchange_cached_date else R.string.exchange_reference_date,
                            rate.date.toString(),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Text(stringResource(if (state.loading) R.string.exchange_loading else R.string.exchange_failed))
                }
            }
            TextButton(onClick = onRefresh, enabled = !state.loading) {
                val label = if (!state.loading && (state.rate == null || state.cached)) {
                    R.string.exchange_retry
                } else {
                    R.string.exchange_refresh
                }
                Text(stringResource(label))
            }
        }
        if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun ExchangeCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(16.dp), content = content)
    }
}

@Composable
private fun pairLabel(pair: ExchangePair) = stringResource(
    R.string.exchange_pair,
    exchangeCurrencies.getValue(pair.base).label,
    exchangeCurrencies.getValue(pair.quote).label,
)

@Composable
private fun ExchangeDialogTitle(text: String) {
    Text(text, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
}

@Composable
private fun CancelDialogButton(onDismiss: () -> Unit) {
    OutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.exchange_cancel)) }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun ExchangePreview() {
    PreviewExchange(
        ExchangeState(
            input = "100",
            rate = ExchangeRate("7.05".toBigDecimal(), LocalDate.of(2026, 12, 10)),
            loading = false,
            favorites = listOf(
                ExchangePair.default, ExchangePair("JPY", "CNY"), ExchangePair("HKD", "CNY"),
                ExchangePair("EUR", "CNY"), ExchangePair("GBP", "CNY"),
            ),
            favoritesLoaded = true,
        )
    )
}

@Preview(showBackground = true, widthDp = 320, fontScale = 1.3f)
@Composable
private fun ExchangeUnavailablePreview() {
    PreviewExchange(ExchangeState(loading = false, favoritesLoaded = true))
}

@Composable
private fun PreviewExchange(state: ExchangeState) {
    ToolboxTheme {
        ExchangeScreen(state, {}, {}, {}, { _, _ -> }, { _, _ -> }, {}, {})
    }
}
