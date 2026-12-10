package com.example.floatingclock

import android.content.Context
import android.util.Log
import java.io.IOException
import java.math.BigDecimal
import java.math.MathContext
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

internal const val MAX_EXCHANGE_FAVORITES = 5

internal data class ExchangePair(val base: String, val quote: String) {
    val key get() = "$base/$quote"

    fun reversed() = ExchangePair(quote, base)

    fun matches(other: ExchangePair) = this == other || reversed() == other

    companion object {
        val default = ExchangePair("USD", "CNY")

        fun parse(key: String): ExchangePair? {
            val parts = key.split('/')
            if (parts.size != 2 || parts[0] == parts[1]) return null
            if (parts.any { it !in exchangeCurrencies }) return null
            return ExchangePair(parts[0], parts[1])
        }
    }
}

internal data class ExchangeRate(val value: BigDecimal, val date: LocalDate) {
    fun reversed() = copy(value = BigDecimal.ONE.divide(value, MathContext.DECIMAL128))
}

internal class ExchangeRepository(context: Context) {
    private val preferences = context.getSharedPreferences("exchange_rates", Context.MODE_PRIVATE)

    suspend fun loadFavorites(): List<ExchangePair> = withContext(Dispatchers.IO) {
        val pairs = preferences.getString("favorites", "").orEmpty().split(',')
            .mapNotNull(ExchangePair::parse)
        val favorites = mutableListOf<ExchangePair>()
        for (pair in pairs) {
            if (favorites.size == MAX_EXCHANGE_FAVORITES) break
            if (favorites.none { it.matches(pair) }) favorites.add(pair)
        }
        favorites
    }

    fun saveFavorites(favorites: List<ExchangePair>) {
        preferences.edit().putString("favorites", favorites.joinToString(",") { it.key }).apply()
    }

    suspend fun cachedRate(pair: ExchangePair): ExchangeRate? = withContext(Dispatchers.IO) {
        readCachedRate(pair) ?: readCachedRate(pair.reversed())?.reversed()
    }

    suspend fun fetchRate(pair: ExchangePair): ExchangeRate? {
        val rate = withContext(Dispatchers.IO) {
            try {
                requestRate(pair)
            } catch (exception: IOException) {
                Log.w(TAG, "Exchange rate request failed", exception)
                null
            } catch (exception: JSONException) {
                Log.w(TAG, "Invalid exchange rate response", exception)
                null
            }
        }
        if (rate != null) {
            preferences.edit()
                .putString(cacheKey(pair), "${rate.date}|${rate.value.toPlainString()}")
                .remove(cacheKey(pair.reversed()))
                .apply()
        }
        return rate
    }

    private fun requestRate(pair: ExchangePair): ExchangeRate {
        val url = URL("$API_URL/${pair.key.lowercase(Locale.ROOT)}")
        val connection = url.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            connection.setRequestProperty("Accept", "application/json")
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IOException("HTTP ${connection.responseCode}")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val response = JSONObject(body)
            if (!response.getString("base").equals(pair.base, ignoreCase = true) ||
                !response.getString("quote").equals(pair.quote, ignoreCase = true)
            ) {
                throw IOException("Unexpected exchange rate currency pair")
            }
            return parseRate(response.getString("date"), response.getString("rate"))
                ?: throw IOException("Invalid exchange rate or date")
        } finally {
            connection.disconnect()
        }
    }

    private fun readCachedRate(pair: ExchangePair): ExchangeRate? {
        val stored = preferences.getString(cacheKey(pair), null) ?: return null
        val parts = stored.split('|', limit = 2)
        return if (parts.size == 2) parseRate(parts[0], parts[1]) else null
    }

    private fun cacheKey(pair: ExchangePair) = "rate_${pair.key}"

    private fun parseRate(date: String, value: String): ExchangeRate? {
        val rate = value.toBigDecimalOrNull()?.takeIf { it.signum() > 0 && it.scale() in -20..30 }
            ?: return null
        return try {
            ExchangeRate(rate, LocalDate.parse(date))
        } catch (_: DateTimeParseException) {
            null
        }
    }

    private companion object {
        const val TAG = "ExchangeRepository"
        const val API_URL = "https://api.frankfurter.dev/v2/rate"
    }
}
