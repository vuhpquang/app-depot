package com.vuhpquang.appdepot.core

import com.vuhpquang.appdepot.ui.CardAction
import com.vuhpquang.appdepot.ui.cardModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShelfTest {
    private fun app(slug: String, platform: String = ANDROID) = CatalogApp(
        slug = slug, name = slug, tagline = "", platform = platform, appId = "com.$slug", repo = "v/$slug", projectSlug = slug,
        latest = CatalogRelease(version = "1.0.0", assetName = "a", downloadUrl = "https://x/a", sha256 = "s", size = 1, publishedAt = "2027-01-01T00:00:00Z"),
    )

    /** The button a card shows, as Home plans it. */
    private fun Shelf.actions() = localApps(apps).associate { a ->
        a.slug to cardModel(planFor(a, installed.versions[a.slug]), null, a.slug in installed.launchable, a.latest).action
    }

    @Test fun `a cold start shows nothing until the installed versions are read`() = runTest {
        val onPhone = CompletableDeferred<Installed>()
        val store = ShelfStore { onPhone.await() }
        launch { store.show(listOf(app("calslide"), app("zentask"))) }
        runCurrent()
        assertNull(store.shelf.value)

        onPhone.complete(Installed(mapOf("calslide" to "1.0.0", "zentask" to null), setOf("calslide")))
        runCurrent()
        assertEquals(mapOf("calslide" to CardAction.Open, "zentask" to CardAction.Install), store.shelf.value!!.actions())
    }

    @Test fun `an installed app new in a refreshed catalog never says Install first`() = runTest {
        val seen = mutableListOf<Shelf>()
        val store = ShelfStore { apps -> Installed(apps.associate { it.slug to "1.0.0" }, apps.map { it.slug }.toSet()) }
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { store.shelf.filterNotNull().toList(seen) }
        store.show(listOf(app("calslide")))
        store.show(listOf(app("calslide"), app("nightgrain")))
        assertEquals(2, seen.size)
        assertTrue(seen.all { s -> s.actions().values.all { it == CardAction.Open } })
    }

    @Test fun `a slow read started earlier doesn't bring the old catalog or versions back`() = runTest {
        val slow = CompletableDeferred<Unit>()
        var version = "0.5.1"
        var reads = 0
        val store = ShelfStore { apps ->
            val v = version
            if (++reads == 2) slow.await()
            Installed(apps.associate { it.slug to v })
        }
        store.show(listOf(app("calslide")))
        launch { store.reload() }
        runCurrent()
        version = "1.0.0"
        launch { store.show(listOf(app("calslide"), app("nightgrain"))) }
        runCurrent()
        slow.complete(Unit)
        runCurrent()
        assertEquals(mapOf("calslide" to "1.0.0", "nightgrain" to "1.0.0"), store.shelf.value!!.installed.versions)
    }

    @Test fun `only this phone's entries are looked up, and nothing before there is a catalog`() = runTest {
        val asked = mutableListOf<List<String>>()
        val store = ShelfStore { apps -> asked += apps.map { it.slug }; Installed() }
        store.reload()
        assertNull(store.shelf.value)
        store.reload(orElse = emptyList())
        assertEquals(emptyList<CatalogApp>(), store.shelf.value!!.apps)
        asked.clear()
        store.show(listOf(app("padlet", "macos"), app("calslide")))
        assertEquals(listOf(listOf("calslide")), asked)
        assertEquals(2, store.shelf.value!!.apps.size)
    }
}
