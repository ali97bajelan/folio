package com.example.folio.util

import java.util.Locale

/** Returns this locale with Latin (0-9) digits while preserving its language and separators. */
fun Locale.withEnglishDigits(): Locale =
    Locale.Builder()
        .setLocale(this)
        .setUnicodeLocaleKeyword("nu", "latn")
        .build()

/** Replaces Unicode decimal digits with their ASCII equivalents. */
fun String.toEnglishDigits(): String = buildString(length) {
    this@toEnglishDigits.forEach { character ->
        if (Character.getType(character) == Character.DECIMAL_DIGIT_NUMBER.toInt()) {
            val digit = Character.digit(character, 10)
            append(('0'.code + digit).toChar())
        } else {
            append(character)
        }
    }
}
