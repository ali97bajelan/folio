package com.example.folio.data.network

import com.example.folio.PortfolioCodes
import java.math.BigDecimal
import java.time.Instant
import java.time.OffsetDateTime
import org.json.JSONObject

data class PriceResult(
    val price: BigDecimal,
    val currency: String,
    val provider: String,
    val providerSymbol: String,
    val fetchedAt: Instant = Instant.now(),
    val changePercent: BigDecimal? = null,
)

sealed class PricingException(message: String) : Exception(message) {
    class Unavailable(message: String) : PricingException(message)
    class Invalid(message: String) : PricingException(message)
    class Unsupported(message: String) : PricingException(message)
}

object ProviderParsers {
    fun nobitex(symbol: String, body: String): PriceResult {
        val (base, quote) = marketParts(symbol)
        val market = JSONObject(body).optJSONObject("stats")?.optJSONObject("$base-$quote")
            ?: throw PricingException.Invalid("Nobitex returned an unexpected market response.")
        val rawPrice = market.optString("latest")
            .takeIf(String::isNotBlank)
            ?: throw PricingException.Invalid("Nobitex returned an invalid latest price.")
        val price = validPrice(rawPrice, "Nobitex")
        val isRial = quote == "rls"
        return PriceResult(
            price = if (isRial) price.divide(BigDecimal.TEN) else price,
            currency = if (isRial) PortfolioCodes.IRT else quote.uppercase(),
            provider = PortfolioCodes.NOBITEX,
            providerSymbol = symbol.uppercase(),
            changePercent = market.optString("dayChange").toBigDecimalOrNull(),
        )
    }

    fun tsetmc(symbol: String, body: String): PriceResult {
        requireNumericId(symbol, "TSETMC requires a numeric InsCode, not a ticker symbol.")
        val quote = JSONObject(body).optJSONObject("closingPriceInfo")
            ?: throw PricingException.Invalid("TSETMC returned an unexpected quote response.")
        val rawPrice = quote.opt("pClosing") ?: quote.opt("pDrCotVal")
            ?: throw PricingException.Invalid("TSETMC returned an invalid closing price.")
        return PriceResult(
            price = validPrice(rawPrice.toString(), PortfolioCodes.TSETMC).divide(BigDecimal.TEN),
            currency = PortfolioCodes.IRT,
            provider = PortfolioCodes.TSETMC,
            providerSymbol = symbol,
        )
    }

    fun aban(symbol: String, body: String): PriceResult = aban(symbol, abanCatalogue(body))

    internal fun abanCatalogue(body: String): Map<String, JSONObject> {
        val coins = JSONObject(body).optJSONArray("data")
            ?: throw PricingException.Invalid("Aban Tether returned an unexpected coin response.")
        return buildMap {
            for (index in 0 until coins.length()) {
                val coin = coins.getJSONObject(index)
                if (coin.optBoolean("is_active")) {
                    putIfAbsent(coin.optString("symbol").uppercase(), coin)
                }
            }
        }
    }

    internal fun aban(symbol: String, catalogue: Map<String, JSONObject>): PriceResult {
        val coin = catalogue[symbol.uppercase()]
            ?: throw PricingException.Unsupported("No active Aban Tether asset exists for $symbol.")
        val buy = validPrice(coin.optString("price_buy"), "Aban Tether")
        val sell = validPrice(coin.optString("price_sell"), "Aban Tether")
        return PriceResult(buy.add(sell).divide(BigDecimal("2")), PortfolioCodes.IRT, PortfolioCodes.ABANTETHER, symbol.uppercase())
    }

    internal fun wallexCatalogue(body: String): Map<String, JSONObject> {
        val symbols = JSONObject(body).optJSONObject("result")?.optJSONObject("symbols")
            ?: throw PricingException.Invalid("Wallex returned an unexpected market response.")
        return buildMap {
            for (symbol in symbols.keys()) {
                symbols.optJSONObject(symbol)?.let { putIfAbsent(symbol.uppercase(), it) }
            }
        }
    }

    internal fun wallex(symbol: String, catalogue: Map<String, JSONObject>): PriceResult {
        val normalizedSymbol = wallexMarketSymbol(symbol)
        val market = catalogue[normalizedSymbol]
            ?: throw PricingException.Unsupported("No Wallex market exists for $normalizedSymbol.")
        val stats = market.optJSONObject("stats")
            ?: throw PricingException.Invalid("Wallex returned an unexpected market response.")
        val price = validPrice(stats.optString("lastPrice"), "Wallex")
        val quote = market.optString("quoteAsset")
            .takeIf { it.isNotBlank() && !it.equals("null", ignoreCase = true) }
            ?.uppercase()
            ?: throw PricingException.Invalid("Wallex returned an invalid quote currency.")
        return PriceResult(
            price = price,
            currency = if (quote == "TMN" || quote == "IRT") PortfolioCodes.IRT else quote,
            provider = PortfolioCodes.WALLEX,
            providerSymbol = normalizedSymbol,
            changePercent = stats.optString("24h_ch").toBigDecimalOrNull(),
        )
    }

    fun wallexMarketSymbol(symbol: String): String {
        val normalized = symbol.trim().uppercase()
            .replace("-", "")
            .replace("_", "")
            .replace("/", "")
        if (normalized.isBlank() || !normalized.all(Char::isLetterOrDigit)) {
            throw PricingException.Unsupported("Use a Wallex market symbol such as BTCUSDT or BTCTMN.")
        }
        val quote = listOf("USDT", "TMN", "IRT").firstOrNull(normalized::endsWith)
            ?: throw PricingException.Unsupported("Use a Wallex market symbol such as BTCUSDT or BTCTMN.")
        val base = normalized.removeSuffix(quote)
        if (base.isBlank()) {
            throw PricingException.Unsupported("Use a Wallex market symbol such as BTCUSDT or BTCTMN.")
        }
        return base + if (quote == "IRT") "TMN" else quote
    }

    fun rahavard(symbol: String, body: String): PriceResult {
        requireNumericId(symbol, "Rahavard requires a numeric entity ID.")
        val data = JSONObject(body).optJSONObject("data")
            ?: throw PricingException.Invalid("Rahavard returned an unexpected quote response.")
        val header = data.optJSONObject("header_last_trade") ?: JSONObject()
        val trade = data.optJSONObject("last_trade") ?: JSONObject()
        val rawPrice = header.optString("real_close_price").ifBlank { trade.optString("close_price") }
        val timestamp = header.optString("end_date_time").ifBlank { trade.optString("end_date_time") }
        val rawChangePercent = header.optString("real_close_price_change_percent").toBigDecimalOrNull()
            ?: trade.optString("close_price_change_percent").toBigDecimalOrNull()
        return PriceResult(
            price = validPrice(rawPrice, "Rahavard").divide(BigDecimal.TEN),
            currency = PortfolioCodes.IRT,
            provider = PortfolioCodes.RAHAVARD,
            providerSymbol = symbol,
            fetchedAt = runCatching { OffsetDateTime.parse(timestamp).toInstant() }.getOrElse { Instant.now() },
            changePercent = rawChangePercent?.multiply(BigDecimal("100")),
        )
    }

    fun marketParts(symbol: String): Pair<String, String> {
        val normalized = symbol.trim().lowercase().replace('_', '-').replace('/', '-')
        val (base, quote) = if ('-' in normalized) {
            val parts = normalized.split('-', limit = 2)
            if (parts.any(String::isBlank)) invalidPair()
            parts[0] to parts[1]
        } else {
            splitCompactMarketPair(normalized)
        }
        return base to if (quote == "irt") "rls" else quote
    }

    private fun splitCompactMarketPair(symbol: String): Pair<String, String> {
        for (quote in listOf("usdt", "irt", "rls")) {
            if (symbol.endsWith(quote)) {
                val base = symbol.removeSuffix(quote)
                if (base.isNotBlank()) return base to quote
            }
        }
        invalidPair()
    }

    private fun validPrice(raw: String, provider: String): BigDecimal {
        val price = raw.toBigDecimalOrNull() ?: throw PricingException.Invalid("$provider returned an invalid price.")
        if (price <= BigDecimal.ZERO) throw PricingException.Invalid("$provider returned an invalid price.")
        return price
    }

    private fun requireNumericId(symbol: String, message: String) {
        if (symbol.isBlank() || !symbol.all(Char::isDigit)) throw PricingException.Unsupported(message)
    }

    private fun invalidPair(): Nothing = throw PricingException.Unsupported("Use a Nobitex pair such as BTCUSDT or USDTIRT.")
}
