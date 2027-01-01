package com.vuhpquang.appdepot.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** What the user asked for and didn't get yet, over the life of the process. */
class PendingInstallsTest {
    private val file = File.createTempFile("pending", ".txt").apply { delete() }

    @After fun tearDown() { file.delete() }

    private fun app(slug: String, latest: String? = "1.0.0") = CatalogApp(
        slug = slug, name = slug, tagline = "", platform = ANDROID, appId = "x.$slug", repo = "r/$slug",
        latest = latest?.let { CatalogRelease(version = it, assetName = "a.apk", downloadUrl = "https://x/a.apk", sha256 = "0123456789abcdef", size = 1, publishedAt = "2027-01-01T00:00:00Z") },
    )

    @Test fun anotherProcessReadsThemInOrder() {
        PendingInstalls(file).apply { add(listOf("b", "a")); add(listOf("c", "a")); remove(listOf("b")) }
        assertEquals(listOf("a", "c"), PendingInstalls(file).slugs)
    }

    @Test fun nothingPendingIsEmpty() {
        assertEquals(emptyList<String>(), PendingInstalls(file).slugs)
        PendingInstalls(file).apply { add(listOf("a")); remove(listOf("a", "x")) }
        assertEquals(emptyList<String>(), PendingInstalls(file).slugs)
    }

    @Test fun onlyWhatIsStillWantedGoesOn() {
        val apps = listOf(app("done"), app("newer"), app("old"), app("new"), app("unreleased", null))
        val versions = mapOf("done" to "1.0.0", "newer" to "1.1.0", "old" to "0.9.0")
        assertEquals(
            listOf("new", "old"),
            resumable(listOf("new", "gone", "done", "old", "newer", "unreleased"), apps) { versions[it.slug] }.map { it.slug },
        )
    }

    @Test fun aDownloadIsNamedAfterTheExactFile() {
        assertEquals("zentask-android-1.0.0-0123456789ab.apk", downloadName("zentask-android", app("x").latest!!))
    }

    @Test fun filesOfPendingAppsSurviveARestart() {
        val files = listOf("zentask-android-1.0.0-0123456789ab.apk", "calslide-android-1.0.0-0123456789ab.apk", "zentask-android-0.9.0.apk")
        assertEquals(files.drop(1).take(1), leftoverDownloads(files, pending = listOf("zentask-android")))
        assertEquals(files, leftoverDownloads(files, pending = emptyList()))
    }
}
