package com.vuhpquang.appdepot.ui

import com.vuhpquang.appdepot.core.AppState
import com.vuhpquang.appdepot.core.CatalogApp
import com.vuhpquang.appdepot.core.CatalogRelease
import com.vuhpquang.appdepot.core.Product
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PanesTest {
    @Test fun layoutFollowsTheWindowWidth() {
        assertEquals(WindowLayout.Compact, windowLayout(411f))
        assertEquals(WindowLayout.Compact, windowLayout(599.9f))
        assertEquals(WindowLayout.Medium, windowLayout(600f))
        assertEquals(WindowLayout.Medium, windowLayout(839.9f))
        assertEquals(WindowLayout.Panes, windowLayout(840f))
        assertEquals(WindowLayout.Panes, windowLayout(1536f))
    }

    @Test fun listPaneStaysPhoneSized() {
        assertEquals(400f, listPaneWidth(840f), 0.01f)
        assertEquals(400f, listPaneWidth(1024f), 0.01f)
        assertEquals(437.76f, listPaneWidth(1152f), 0.01f)
        assertEquals(440f, listPaneWidth(1280f), 0.01f)
        assertEquals(440f, listPaneWidth(1536f), 0.01f)
        // The detail never gets narrower than a phone.
        assertTrue(840f - listPaneWidth(840f) >= 411f)
    }

    @Test fun contentIsCentredOnlyWhenThereIsRoom() {
        assertEquals(0f, sideMargin(411f, 640f), 0f)
        assertEquals(0f, sideMargin(640f, 640f), 0f)
        assertEquals(40f, sideMargin(720f, 640f), 0f)
        assertEquals(228f, sideMargin(1096f, 640f), 0f)
    }

    @Test fun tabletIsAboutTheDisplayNotTheWindow() {
        assertFalse(isTablet(411f, 914f))
        assertFalse(isTablet(914f, 411f))
        assertTrue(isTablet(1152f, 720f))
        assertTrue(isTablet(640f, 1024f))
    }

    @Test fun theDetailPaneStartsWithTheFirstAppOfTheList() {
        val old = product("zentask", AppState.UpdateAvailable("0.24.0", release("0.25.0")))
        val here = product("calslide", AppState.NotInstalled)
        val mac = ProductRow(Product("padlet", app("padlet", "macos"), mapOf("macos" to app("padlet", "macos"))), null)
        assertEquals("zentask", firstShown(StagedSections(listOf(old), HomeSections(listOf(here), listOf(mac)))))
        assertEquals("calslide", firstShown(StagedSections(emptyList(), HomeSections(listOf(here), listOf(mac)))))
        assertEquals("padlet", firstShown(StagedSections(emptyList(), HomeSections(emptyList(), listOf(mac)))))
        assertNull(firstShown(StagedSections(emptyList(), HomeSections(emptyList(), emptyList()))))
    }

    private fun release(version: String) = CatalogRelease(
        version = version, assetName = "a.apk", downloadUrl = "https://example.com/a.apk", sha256 = "0", size = 1, publishedAt = "2026-12-29T00:00:00Z",
    )

    private fun app(slug: String, platform: String) =
        CatalogApp(slug = slug, name = slug, tagline = "", platform = platform, appId = "com.$slug", repo = "vuhpquang/$slug", latest = release("1.0.0"))

    private fun product(slug: String, state: AppState): ProductRow {
        val a = app(slug, "android")
        return ProductRow(Product(slug, a, mapOf("android" to a)), AppRow(a, state, cardModel(state, null), false))
    }
}
