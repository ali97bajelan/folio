package com.example.folio.data.network

import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

internal data class IranInflation(val percent: Double, val period: String)

private val inflationClient = OkHttpClient.Builder()
    .connectTimeout(5, TimeUnit.SECONDS)
    .readTimeout(10, TimeUnit.SECONDS)
    .build()

internal suspend fun fetchIranInflation(): IranInflation {
    val request = Request.Builder()
        .url("https://amar.org.ir/")
        .header("User-Agent", "Mozilla/5.0 (Android; Folio)")
        .build()
    return parseIranInflation(inflationClient.newCall(request).awaitBody())
        ?: error("Consumer inflation was not found")
}

internal fun parseIranInflation(html: String): IranInflation? {
    val card = Regex(
        """<p\s+class=["']card-title["']\s*>\s*نرخ تورم مصرف‌کننده\s*</p>\s*<p\s+class=["']card-text["']\s*>([^<]+)</p>\s*<p\s+class=["']card-desc["']\s*>([^<]+)</p>""",
        RegexOption.IGNORE_CASE,
    ).find(html) ?: return null
    val number = card.groupValues[1].trim()
        .replace("%", "").replace("٪", "").trim()
        .map { char ->
            when (char) {
                in '۰'..'۹' -> '0' + (char - '۰')
                in '٠'..'٩' -> '0' + (char - '٠')
                '/', '٫' -> '.'
                else -> char
            }
        }.joinToString("").toDoubleOrNull() ?: return null
    val period = card.groupValues[2].trim()
    if (!number.isFinite() || number < 0 || period.isEmpty()) return null
    return IranInflation(number, period)
}
