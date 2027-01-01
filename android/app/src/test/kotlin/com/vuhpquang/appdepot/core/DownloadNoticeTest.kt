package com.vuhpquang.appdepot.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadNoticeTest {
    private val q = InstallProgress.Queued

    @Test fun nothingActiveMeansNoNotice() {
        val b = DownloadBatch()
        assertNull(b.update(emptyMap()))
        assertNull(b.update(mapOf("zentask" to InstallProgress.Done("2.0"), "wiki" to InstallProgress.Failed("x"))))
        assertNull(b.update(mapOf("zentask" to InstallProgress.NeedsPermission)))
    }

    @Test fun singleDownload() {
        val n = DownloadBatch().update(mapOf("zentask" to InstallProgress.Downloading(50)))!!
        assertEquals("zentask", n.slug)
        assertEquals(DownloadNotice.Phase.Downloading(50), n.phase)
        assertEquals(1, n.index)
        assertEquals(1, n.total)
        assertEquals(45, n.overallPercent)
        assertFalse(n.indeterminate)
    }

    @Test fun batchKeepsFinishedSegmentsAfterTheMapForgetsThem() {
        val b = DownloadBatch()
        val first = b.update(mapOf("zentask" to InstallProgress.Downloading(10), "wiki" to q, "app-depot-android" to q))!!
        assertEquals(1, first.index)
        assertEquals(3, first.total)

        // ZenTask finished and the UI cleared it: still one of three, and counted as finished.
        val second = b.update(mapOf("wiki" to InstallProgress.Verifying, "app-depot-android" to q))!!
        assertEquals("wiki", second.slug)
        assertEquals(2, second.index)
        assertEquals(3, second.total)
        assertEquals(1, second.finished)
        assertEquals((100 + 92) / 3, second.overallPercent)
        assertTrue(second.indeterminate)

        // App Depot waits last; it is the only one left, still queued.
        val third = b.update(mapOf("wiki" to InstallProgress.Done("2.0"), "app-depot-android" to q))!!
        assertEquals("app-depot-android", third.slug)
        assertEquals(DownloadNotice.Phase.Queued, third.phase)
        assertEquals(3, third.index)
        assertEquals(2, third.finished)
    }

    @Test fun aNewBatchStartsAfterTheLastOneEnded() {
        val b = DownloadBatch()
        b.update(mapOf("zentask" to InstallProgress.Downloading(10), "wiki" to q))
        assertNull(b.update(mapOf("zentask" to InstallProgress.Done("2.0"), "wiki" to InstallProgress.Done("2.0"))))
        val n = b.update(mapOf("wiki" to InstallProgress.Installing))!!
        assertEquals(1, n.total)
        assertEquals(1, n.index)
        assertEquals(DownloadNotice.Phase.Installing, n.phase)
    }

    /** An app that waits for the user has its own notification; this one is about what is going on. */
    @Test fun anAppThatWaitsForTheUserIsFinishedHere() {
        assertNull(DownloadBatch().update(mapOf("zentask" to InstallProgress.NeedsUserAction)))
        val b = DownloadBatch()
        b.update(mapOf("zentask" to InstallProgress.Downloading(90), "wiki" to q))
        val n = b.update(mapOf("zentask" to InstallProgress.NeedsUserAction, "wiki" to InstallProgress.Downloading(50)))!!
        assertEquals("wiki", n.slug)
        assertEquals(1, n.finished)
        assertEquals(2, n.index)
        assertEquals((100 + 45) / 2, n.overallPercent)
    }

    /** App Depot itself behind an app that waits for the user: nothing goes on, so nothing to show. */
    @Test fun appDepotBehindAnAppThatWaitsForTheUserShowsNothing() =
        assertNull(DownloadBatch().update(mapOf("zentask" to InstallProgress.NeedsUserAction, SELF_SLUG to q)))

    @Test fun waitingForTheNetworkKeepsThePercent() {
        val n = DownloadBatch().update(mapOf("zentask" to InstallProgress.WaitingForNetwork(50)))!!
        assertEquals(DownloadNotice.Phase.WaitingForNetwork(50), n.phase)
        assertEquals(45, n.overallPercent)
        assertFalse(n.indeterminate)
    }

    @Test fun cancelCoversWhatIsNotHandedToAndroidYet() {
        fun cancels(vararg p: Pair<String, InstallProgress>) = DownloadBatch().update(mapOf(*p))!!.cancels
        assertEquals(1, cancels("zentask" to InstallProgress.Downloading(5)))
        assertEquals(3, cancels("zentask" to InstallProgress.WaitingForNetwork(5), "wiki" to q, SELF_SLUG to q))
        assertEquals(0, cancels("zentask" to InstallProgress.Installing))
        assertEquals(1, cancels("zentask" to InstallProgress.Installing, "wiki" to q))
    }
}
