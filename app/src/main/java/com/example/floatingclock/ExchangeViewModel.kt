package com.example.floatingclock

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.math.MathContext
import java.math.RoundingMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal enum class AmountSide {
    BASE, QUOTE;

    fun opposite() = if (this == BASE) QUOTE else BASE
}

internal data class ExchangeState(
    val pair: ExchangePair = ExchangePair.default,
    val input: String = "1",
    val inputSide: AmountSide = AmountSide.BASE,
    val rate: ExchangeRate? = null,
    val loading: Boolean = true,
    val cached: Boolean = false,
    val favorites: List<ExchangePair> = emptyList(),
    val favoritesLoaded: Boolean = false,
) {
    val isFavorite get() = favorites.any { it.matches(pair) }

    fun toggleFavorite(replace: ExchangePair?): List<ExchangePair>? {
        if (!favoritesLoaded) return null
        return when {
            isFavorite -> favorites.filterNot { it.matches(pair) }
            favorites.size < MAX_EXCHANGE_FAVORITES -> favorites + pair
            replace != null && replace in favorites -> favorites.map { if (it == replace) pair else it }
            else -> null
        }
    }

    fun amount(side: AmountSide): String {
        if (side == inputSide) return input
        val value = input.replace(',', '.').toBigDecimalOrNull() ?: return ""
        val multiplier = rate?.value ?: return ""
        val result = if (side == AmountSide.QUOTE) {
            value.multiply(multiplier)
        } else {
            value.divide(multiplier, MathContext.DECIMAL128)
        }
        return result.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }
}

internal class ExchangeViewModel(
    private val repository: ExchangeRepository,
    private val savedState: SavedStateHandle,
) : ViewModel() {
    var state by mutableStateOf(
        ExchangeState(
            pair = savedState.get<String>("pair")?.let(ExchangePair::parse) ?: ExchangePair.default,
            input = savedState.get<String>("amount") ?: "1",
            inputSide = if (savedState.get<Boolean>("quote_input") == true) AmountSide.QUOTE else AmountSide.BASE,
        )
    )
        private set

    private var query: Job? = null

    init {
        viewModelScope.launch {
            val favorites = repository.loadFavorites()
            state = state.copy(favorites = favorites, favoritesLoaded = true)
        }
        refresh()
    }

    fun selectCurrency(side: AmountSide, code: String) {
        val pair = state.pair
        if ((side == AmountSide.BASE && code == pair.quote) ||
            (side == AmountSide.QUOTE && code == pair.base)
        ) {
            swap()
            return
        }
        selectPair(if (side == AmountSide.BASE) pair.copy(base = code) else pair.copy(quote = code))
    }

    fun selectPair(pair: ExchangePair) {
        if (pair == state.pair) return
        setPair(pair, state.inputSide)
    }

    fun swap() {
        setPair(state.pair.reversed(), state.inputSide.opposite())
    }

    fun changeAmount(side: AmountSide, text: String) {
        if (text.length > 40 || !AMOUNT_PATTERN.matches(text)) return
        state = state.copy(inputSide = side, input = text)
        savedState["amount"] = text
        savedState["quote_input"] = side == AmountSide.QUOTE
    }

    fun changeFavorite(replace: ExchangePair? = null) {
        val updated = state.toggleFavorite(replace) ?: return
        repository.saveFavorites(updated)
        state = state.copy(favorites = updated)
    }

    fun refresh() {
        query?.cancel()
        val pair = state.pair
        state = state.copy(loading = true)
        query = viewModelScope.launch {
            if (state.rate == null) {
                val cachedRate = repository.cachedRate(pair)
                state = state.copy(rate = cachedRate, cached = cachedRate != null)
            }
            val latest = repository.fetchRate(pair)
            state = state.copy(
                rate = latest ?: state.rate,
                loading = false,
                cached = latest == null && state.rate != null,
            )
        }
    }

    private fun setPair(pair: ExchangePair, inputSide: AmountSide) {
        val reverseRate = state.rate?.takeIf { pair == state.pair.reversed() }?.reversed()
        state = state.copy(pair = pair, inputSide = inputSide, rate = reverseRate, cached = reverseRate != null)
        savedState["pair"] = pair.key
        savedState["quote_input"] = inputSide == AmountSide.QUOTE
        refresh()
    }

    private companion object {
        val AMOUNT_PATTERN = Regex("[0-9]*(?:[.,][0-9]*)?")
    }
}
