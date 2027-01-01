package com.vuhpquang.appdepot.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the result of an install stops being news. */
class InstallAttemptTest {
    private val update = InstallAttempt(from = "0.5.0", to = "1.0.0")
    private val firstInstall = InstallAttempt(from = null, to = "1.0.0")

    private fun app(slug: String, latest: String?) = CatalogApp(
        slug = slug, name = slug, tagline = "", platform = ANDROID, appId = "x.$slug", repo = "r/$slug",
        latest = latest?.let {
            CatalogRelease(version = it, assetName = "a.apk", downloadUrl = "https://x/a.apk", sha256 = "00", size = 1, publishedAt = "2027-01-01T00:00:00Z")
        },
    )

    @Test fun `a failure stays while nothing has changed`() {
        assertFalse(attemptIsOver(update, installed = "0.5.0", latest = "1.0.0"))
        assertFalse(attemptIsOver(firstInstall, installed = null, latest = "1.0.0"))
    }

    @Test fun `it is over once the phone has that version or a newer one, however it got there`() {
        assertTrue(attemptIsOver(update, installed = "1.0.0", latest = "1.0.0"))
        assertTrue(attemptIsOver(update, installed = "1.0.1", latest = "1.0.0"))
        assertTrue(attemptIsOver(firstInstall, installed = "1.0.0", latest = "1.0.0"))
    }

    @Test fun `another version that is still too old doesn't end it`() {
        assertFalse(attemptIsOver(update, installed = "0.6.0", latest = "1.0.0"))
        assertFalse(attemptIsOver(firstInstall, installed = "0.5.0", latest = "1.0.0"))
    }

    @Test fun `it is over once the app is uninstalled`() = assertTrue(attemptIsOver(update, installed = null, latest = "1.0.0"))

    @Test fun `it is over once the catalog has another version, or none`() {
        assertTrue(attemptIsOver(update, installed = "0.5.0", latest = "1.0.1"))
        assertTrue(attemptIsOver(update, installed = "0.5.0", latest = null))
    }

    @Test fun `no release to install is over once there is one`() {
        val none = InstallAttempt(from = null, to = null)
        assertFalse(attemptIsOver(none, installed = null, latest = null))
        assertTrue(attemptIsOver(none, installed = null, latest = "1.0.0"))
    }

    @Test fun `only finished attempts are dropped, each by its own app`() {
        val progress = mapOf(
            "updated" to InstallProgress.Failed("The install wasn't confirmed. Try again."),
            "old" to InstallProgress.Failed("The install wasn't confirmed. Try again."),
            "allowed" to InstallProgress.NeedsPermission,
            "running" to InstallProgress.Installing,
            "done" to InstallProgress.Done("1.0.0"),
            "never-tried" to InstallProgress.Failed("?"),
        )
        val attempts = (progress.keys - "never-tried").associateWith { update }
        val apps = progress.keys.map { app(it, "1.0.0") }
        val versions = progress.keys.associateWith { if (it == "old") "0.5.0" else "1.0.0" }
        assertEquals(setOf("updated", "allowed"), endedAttempts(progress, attempts, apps, versions))
    }

    @Test fun `an app that left the catalog takes its failure along`() = assertEquals(
        setOf("a"),
        endedAttempts(mapOf("a" to InstallProgress.Failed("x")), mapOf("a" to update), emptyList(), emptyMap()),
    )
}
