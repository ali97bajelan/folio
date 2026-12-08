package com.example.folio.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolioNavigationTest {
    @Test
    fun onlyTopLevelDestinationsShowPrimaryNavigation() {
        val topLevelRoutes = listOf("dashboard", "assets", "transactions", "settings")
        topLevelRoutes.forEach { route ->
            assertTrue(isFolioTopLevelRoute(route))
            assertEquals(route, selectedFolioNavigationRoute(route))
        }

        val childRoutes = listOf(
            "tags",
            "locations",
            "appearance-language",
            "widgets",
            "loan-calculator",
            "price-alerts",
            "price-alert/new?target={target}",
            "price-alert/edit/{id}",
            "price-alert/set-again/{id}",
            "price-alert/detail/{id}",
            "asset/new",
            "asset/{id}",
            "asset/edit/{id}",
            "price/{id}",
            "transaction/new?asset={asset}",
            "transaction/edit/{id}",
        )
        childRoutes.forEach { route ->
            assertFalse(isFolioTopLevelRoute(route))
            assertNull(selectedFolioNavigationRoute(route))
        }
    }
}
