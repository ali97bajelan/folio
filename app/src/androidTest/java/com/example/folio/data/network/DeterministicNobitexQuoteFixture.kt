package com.example.folio.data.network

import com.example.folio.PortfolioCodes
import com.example.folio.data.widget.MarketKey
import java.io.IOException
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Test-only quote provider for repeatable market-refresh sequences in Android QA. */
internal class DeterministicNobitexQuoteFixture(
    private val sequences: Map<MarketKey, List<QuoteStep>>,
) {
    private val cursors = ConcurrentHashMap<MarketKey, AtomicInteger>()

    init {
        require(sequences.values.all { it.isNotEmpty() })
    }

    fun marketQuoteClient(): MarketQuoteClient = MarketQuoteClient { provider, url ->
        require(provider == PortfolioCodes.NOBITEX) {
            "The deterministic fixture only serves Nobitex, received $provider."
        }
        val parameters = URI(url).rawQuery.orEmpty()
            .split("&")
            .associate { queryPart -> queryPart.substringBefore("=") to queryPart.substringAfter("=") }
        val source = parameters.getValue("srcCurrency").uppercase(Locale.ROOT)
        val destination = parameters.getValue("dstCurrency").uppercase(Locale.ROOT)
        val key = MarketKey(provider, "$source-$destination")
        val sequence = sequences[key] ?: error("No deterministic quote sequence exists for $key.")
        val index = cursors.computeIfAbsent(key) { AtomicInteger() }.getAndIncrement()
        when (val quote = sequence.getOrElse(index) { sequence.last() }) {
            is QuoteStep.Price -> """{"stats":{"${key.providerSymbol.lowercase(Locale.ROOT)}":{"latest":"${quote.value}","dayChange":"0"}}}"""
            QuoteStep.Unavailable -> throw IOException("Deterministic quote unavailable for $key.")
        }
    }

    sealed interface QuoteStep {
        data class Price(val value: String) : QuoteStep
        data object Unavailable : QuoteStep
    }
}
