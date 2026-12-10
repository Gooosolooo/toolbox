package com.example.floatingclock

import java.util.Currency
import java.util.Locale

internal class ExchangeCurrency(
    val code: String,
    flag: String,
    val symbol: String,
) {
    private val currency = Currency.getInstance(code)
    val label = "$flag $code"
    val chineseName: String get() = currency.getDisplayName(Locale.SIMPLIFIED_CHINESE)

    fun matches(query: String): Boolean =
        code.contains(query, ignoreCase = true) ||
            chineseName.contains(query) ||
            currency.getDisplayName(Locale.ENGLISH).contains(query, ignoreCase = true)
}

internal val exchangeCurrencies = listOf(
    ExchangeCurrency("USD", "🇺🇸", "$"),
    ExchangeCurrency("CNY", "🇨🇳", "￥"),
    ExchangeCurrency("HKD", "🇭🇰", "HK$"),
    ExchangeCurrency("JPY", "🇯🇵", "¥"),
    ExchangeCurrency("EUR", "🇪🇺", "€"),
    ExchangeCurrency("GBP", "🇬🇧", "£"),
    ExchangeCurrency("AUD", "🇦🇺", "A$"),
    ExchangeCurrency("CAD", "🇨🇦", "C$"),
    ExchangeCurrency("CHF", "🇨🇭", "Fr."),
    ExchangeCurrency("SGD", "🇸🇬", "S$"),
    ExchangeCurrency("KRW", "🇰🇷", "₩"),
    ExchangeCurrency("TWD", "🇹🇼", "NT$"),
    ExchangeCurrency("MOP", "🇲🇴", "MOP$"),
    ExchangeCurrency("THB", "🇹🇭", "฿"),
    ExchangeCurrency("MYR", "🇲🇾", "RM"),
    ExchangeCurrency("VND", "🇻🇳", "₫"),
    ExchangeCurrency("NZD", "🇳🇿", "NZ$"),
    ExchangeCurrency("AED", "🇦🇪", "د.إ"),
).associateBy(ExchangeCurrency::code)
