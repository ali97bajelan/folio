package com.example.folio.data.widget

class WidgetRepository(
    private val dao: WidgetDao,
) {
    suspend fun configuration(appWidgetId: Int): WidgetConfiguration? =
        dao.configuration(appWidgetId)?.toModel()

    suspend fun configurations(): List<WidgetConfiguration> =
        dao.installedConfigurations().map(WidgetConfigurationWithItems::toModel)

    suspend fun retainedConfigurations(): List<WidgetConfiguration> =
        dao.retainedConfigurations().map(WidgetConfigurationWithItems::toModel)

    suspend fun latestReusableAssetPriceConfiguration(): WidgetConfiguration? =
        dao.latestRetainedAssetPriceConfiguration()?.toModel()

    suspend fun marketWatchSnapshot(appWidgetId: Int): MarketWatchSnapshot? =
        dao.marketWatchSnapshot(appWidgetId)

    suspend fun save(configuration: WidgetConfiguration): WidgetConfiguration {
        configuration.validate()
        return dao.saveConfiguration(configuration).toModel()
    }

    suspend fun setTotalHidden(appWidgetId: Int, hidden: Boolean): WidgetConfiguration =
        dao.setTotalHidden(appWidgetId, hidden).toModel()

    suspend fun remove(appWidgetIds: Set<Int>) {
        require(appWidgetIds.all { it > 0 }) { "Widget ids must be positive." }
        dao.removeConfigurationsAndPrune(appWidgetIds)
    }

    suspend fun retainDeletedWidgets(appWidgetIds: Set<Int>) {
        require(appWidgetIds.all { it > 0 }) { "Widget ids must be positive." }
        dao.retainDeletedWidgets(appWidgetIds, System.currentTimeMillis())
    }

    suspend fun restoreRetainedWidgets(appWidgetIds: Set<Int>) {
        require(appWidgetIds.all { it > 0 }) { "Widget ids must be positive." }
        dao.restoreRetainedWidgets(appWidgetIds)
    }

    suspend fun remapIds(oldToNew: Map<Int, Int>) {
        dao.remapConfigurationIds(oldToNew)
    }

    suspend fun quote(key: MarketKey): WidgetQuote? {
        key.validate()
        return dao.quote(key.provider, key.providerSymbol)?.toModel()
    }

    suspend fun storeQuote(quote: WidgetQuote) {
        quote.validate()
        dao.storeQuote(quote.toEntity())
    }

    suspend fun storeQuoteIfConfigurationCurrent(
        appWidgetId: Int,
        revision: Long,
        savedKey: MarketKey,
        quote: WidgetQuote,
    ): Boolean {
        require(appWidgetId > 0) { "Widget id must be positive." }
        savedKey.validate()
        quote.validate()
        return dao.storeQuoteIfConfigurationCurrent(
            appWidgetId = appWidgetId,
            expectedRevision = revision,
            savedKey = savedKey,
            incoming = quote.toEntity(),
        )
    }

    suspend fun pruneQuotes() {
        dao.deleteUnreferencedQuotes()
    }
}
