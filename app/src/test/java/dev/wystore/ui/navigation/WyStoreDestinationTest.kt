package dev.wystore.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class WyStoreDestinationTest {

    @Test
    fun destinationRoutesMatchSpec() {
        assertEquals("home", WyStoreDestination.Home.route)
        assertEquals("search", WyStoreDestination.Search.route)
        assertEquals("updates", WyStoreDestination.Updates.route)
        assertEquals("library", WyStoreDestination.Library.route)
        assertEquals("settings", WyStoreDestination.Settings.route)
        assertEquals("github", WyStoreDestination.GitHub.route)
        assertEquals("categories", WyStoreDestination.Categories.route)
        assertEquals("onboarding", WyStoreDestination.Onboarding.route)
        assertEquals("app/ru.vk.store", WyStoreDestination.AppDetails("ru.vk.store").route)
        assertEquals("app/{packageName}", WyStoreDestination.AppDetails.ROUTE_PATTERN)
    }

    @Test
    fun fromRouteRestoresKnownDestinationsAndFallsBackToHome() {
        assertEquals(WyStoreDestination.Home, WyStoreDestination.fromRoute("home"))
        assertEquals(WyStoreDestination.Search, WyStoreDestination.fromRoute("search"))
        assertEquals(WyStoreDestination.Updates, WyStoreDestination.fromRoute("updates"))
        assertEquals(WyStoreDestination.Library, WyStoreDestination.fromRoute("library"))
        assertEquals(WyStoreDestination.Settings, WyStoreDestination.fromRoute("settings"))
        assertEquals(WyStoreDestination.GitHub, WyStoreDestination.fromRoute("github"))
        assertEquals(WyStoreDestination.Categories, WyStoreDestination.fromRoute("categories"))
        assertEquals(WyStoreDestination.Onboarding, WyStoreDestination.fromRoute("onboarding"))
        assertEquals(WyStoreDestination.Category("games"), WyStoreDestination.fromRoute("catalog/games"))
        assertEquals(WyStoreDestination.AppDetails("app.wystore"), WyStoreDestination.fromRoute("app/app.wystore"))
        assertEquals(WyStoreDestination.Home, WyStoreDestination.fromRoute(null))
        assertEquals(WyStoreDestination.Home, WyStoreDestination.fromRoute("unknown/route"))
    }
}
