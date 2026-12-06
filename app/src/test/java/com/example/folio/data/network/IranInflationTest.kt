package com.example.folio.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IranInflationTest {
    @Test fun parsesConsumerInflationAndPeriod() {
        val html = """
            <div><p class="card-title">نرخ تورم مصرف‌کننده</p>
            <p class="card-text">%80/1</p><p class="card-desc">آبان 1405</p></div>
        """.trimIndent()
        assertEquals(IranInflation(80.1, "آبان 1405"), parseIranInflation(html))
    }

    @Test fun rejectsMissingOrInvalidValues() {
        assertNull(parseIranInflation("<p>unrelated</p>"))
        assertNull(parseIranInflation("""<p class="card-title">نرخ تورم مصرف‌کننده</p><p class="card-text">unknown</p><p class="card-desc">آبان</p>"""))
    }
}
