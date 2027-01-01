package com.vuhpquang.appdepot.core

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallQueueTest {
    private fun app(slug: String) = CatalogApp(
        slug = slug, name = slug, tagline = "", platform = "android", appId = "x.$slug", repo = "r/$slug",
    )

    @Test fun selfGoesLast() = assertEquals(
        listOf("zentask-android", "personal-wiki-android", "app-depot-android"),
        orderForUpdateAll(listOf("app-depot-android", "zentask-android", "personal-wiki-android")),
    )

    @Test fun failedAppDoesNotStopTheQueue() = runTest {
        val ran = mutableListOf<String>()
        val installer = Installer { a ->
            ran += a.slug
            if (a.slug == "b") InstallOutcome.Failed("boom") else InstallOutcome.Success("1.0")
        }
        val events = mutableListOf<Pair<String, InstallProgress?>>()
        val results = runInstallQueue(listOf(app("a"), app("b"), app("c")), installer, interactive = true) { s, p -> events += s to p }
        assertEquals(listOf("a", "b", "c"), ran)
        assertEquals(InstallOutcome.Failed("boom"), results["b"])
        assertEquals(InstallProgress.Done("1.0"), events.last { it.first == "c" }.second)
        assertEquals(InstallProgress.Failed("boom"), events.last { it.first == "b" }.second)
    }

    @Test fun selfRunsLastEvenWhenListedFirst() = runTest {
        val ran = mutableListOf<String>()
        runInstallQueue(listOf(app("app-depot-android"), app("z")), { a -> ran += a.slug; InstallOutcome.Success("1") }, interactive = true) { _, _ -> }
        assertEquals(listOf("z", "app-depot-android"), ran)
    }

    @Test fun missingPermissionStopsTheQueue() = runTest {
        val ran = mutableListOf<String>()
        val events = mutableListOf<Pair<String, InstallProgress?>>()
        runInstallQueue(listOf(app("a"), app("b")), { a -> ran += a.slug; InstallOutcome.NeedsPermission }, interactive = true) { s, p -> events += s to p }
        assertEquals(listOf("a"), ran)
        assertEquals(InstallProgress.NeedsPermission, events.last { it.first == "b" }.second)
    }

    @Test fun unconfirmedInstallFailsAndQueueKeepsMoving() = runTest {
        val ran = mutableListOf<String>()
        val installer = Installer { a ->
            ran += a.slug
            if (a.slug == "a") InstallOutcome.Failed("The install wasn't confirmed. Try again.") else InstallOutcome.Success("2")
        }
        val results = runInstallQueue(listOf(app("a"), app("b")), installer, interactive = true) { _, _ -> }
        assertEquals(listOf("a", "b"), ran)
        assertEquals(InstallOutcome.Failed("The install wasn't confirmed. Try again."), results["a"])
        assertEquals(InstallOutcome.Success("2"), results["b"])
    }

    /** A background run can't show Android's confirmation: it gives up, and the app must be free to update by hand. */
    @Test fun aBackgroundInstallThatNeedsTheUserLeavesNothingInFlight() = runTest {
        val progress = mutableMapOf<String, InstallProgress>()
        val results = runInstallQueue(listOf(app("a"), app("b")), { a -> if (a.slug == "a") InstallOutcome.NeedsUserAction else InstallOutcome.Success("2") }, interactive = false) { s, p ->
            if (p == null) progress -= s else progress[s] = p
        }
        assertEquals(InstallOutcome.NeedsUserAction, results["a"])
        assertEquals(mapOf<String, InstallProgress>("b" to InstallProgress.Done("2")), progress)
        assertTrue(selfMayStart(progress))
    }

    /** The user started it and left: the app waits for them, the rest goes on, App Depot itself still goes last. */
    @Test fun anInstallThatWaitsForTheUserToComeBackDoesNotStopTheRest() = runTest {
        val progress = mutableMapOf<String, InstallProgress>()
        runInstallQueue(listOf(app("a"), app("b")), { a -> if (a.slug == "a") InstallOutcome.NeedsUserAction else InstallOutcome.Success("2") }, interactive = true) { s, p ->
            if (p == null) progress -= s else progress[s] = p
        }
        assertEquals(mapOf("a" to InstallProgress.NeedsUserAction, "b" to InstallProgress.Done("2")), progress)
        assertFalse(selfMayStart(progress + (SELF_SLUG to InstallProgress.Queued)))
        assertEquals("free to go on when they are back", listOf("a"), claimable(progress, listOf("a"), null))
    }

    @Test fun aCancelledAppLeavesNothingAndTheQueueGoesOn() = runTest {
        val progress = mutableMapOf<String, InstallProgress>()
        val results = runInstallQueue(listOf(app("a"), app("b")), { a -> if (a.slug == "a") InstallOutcome.Cancelled else InstallOutcome.Success("2") }, interactive = true) { s, p ->
            if (p == null) progress -= s else progress[s] = p
        }
        assertEquals(InstallOutcome.Cancelled, results["a"])
        assertEquals(mapOf<String, InstallProgress>("b" to InstallProgress.Done("2")), progress)
    }

    @Test fun secondRequestForBusySlugIsIgnored() {
        val current = mapOf("a" to InstallProgress.Downloading(10), "b" to InstallProgress.Queued, "c" to InstallProgress.Failed("x"))
        assertEquals(listOf("c", "d"), claimable(current, listOf("a", "b", "c", "d", "d"), null))
        assertTrue(isBusy(InstallProgress.WaitingForNetwork(10), inFlight = true))
    }

    @Test fun needsUserActionBlocksOnlyWhileInFlight() {
        val current = mapOf("a" to InstallProgress.NeedsUserAction)
        assertEquals(emptyList<String>(), claimable(current, listOf("a"), "a"))
        assertEquals(listOf("a"), claimable(current, listOf("a"), null))
    }

    @Test fun claimedSlugsRunOnceThroughTheQueue() = runTest {
        val ran = mutableListOf<String>()
        val current = mutableMapOf<String, InstallProgress>()
        val apps = listOf(app("a"), app("b"))
        // Two overlapping requests: the second finds both slugs queued and claims nothing.
        val first = claimable(current, apps.map { it.slug }, null)
        first.forEach { current[it] = InstallProgress.Queued }
        val second = claimable(current, apps.map { it.slug }, null)
        val results = runInstallQueue(apps.filter { it.slug in first }, { a -> ran += a.slug; InstallOutcome.Success("1") }, interactive = true) { _, _ -> }
        assertEquals(emptyList<String>(), second)
        assertEquals(listOf("a", "b"), ran)
        assertEquals(setOf("a", "b"), results.keys)
    }

    @Test fun versionIsMadeFileNameSafe() {
        assertEquals("1.2.3-beta_1", safeFileSegment("1.2.3-beta+1"))
        assertEquals(".._.._etc_passwd", safeFileSegment("../../etc/passwd"))
    }

    @Test fun planSelfUpdatePutsOthersFirstInOrderAndSelfLast() = assertEquals(
        listOf("a", "b", "app-depot-android"),
        planSelfUpdate(listOf("a", "app-depot-android", "b")),
    )

    @Test fun planSelfUpdateAddsSelfWhenAbsentAndKeepsItAlone() {
        assertEquals(listOf("app-depot-android"), planSelfUpdate(emptyList()))
        assertEquals(listOf("a", "app-depot-android"), planSelfUpdate(listOf("a")))
    }

    @Test fun selfMayStartWhenNothingElseIsActive() {
        assertTrue(selfMayStart(emptyMap()))
        assertTrue(selfMayStart(mapOf(SELF_SLUG to InstallProgress.Queued)))
        assertTrue(selfMayStart(mapOf("a" to InstallProgress.Done("1"), "b" to InstallProgress.Failed("x"), "c" to InstallProgress.NeedsPermission)))
    }

    @Test fun selfMayNotStartWhileAnotherInstallIsActive() {
        listOf(
            InstallProgress.Queued, InstallProgress.Downloading(3), InstallProgress.WaitingForNetwork(3), InstallProgress.Verifying,
            InstallProgress.Installing, InstallProgress.NeedsUserAction,
        ).forEach { p ->
            assertFalse("$p", selfMayStart(mapOf("a" to p, SELF_SLUG to InstallProgress.Queued)))
        }
    }

    @Test fun othersInFlightCountsActiveNonSelf() = assertEquals(
        2,
        othersInFlight(mapOf("a" to InstallProgress.Queued, "b" to InstallProgress.Installing, "c" to InstallProgress.Done("1"), SELF_SLUG to InstallProgress.Queued)),
    )

    @Test fun onlyWhatIsNotHandedToAndroidYetCanBeCancelled() {
        listOf(InstallProgress.Queued, InstallProgress.Downloading(3), InstallProgress.WaitingForNetwork(3), InstallProgress.Verifying, InstallProgress.NeedsUserAction)
            .forEach { assertTrue("$it", canCancel(it)) }
        listOf(null, InstallProgress.Installing, InstallProgress.Done("1"), InstallProgress.Failed("x"), InstallProgress.NeedsPermission)
            .forEach { assertFalse("$it", canCancel(it)) }
    }

    /** What keeps App Depot alive and online off screen: there is work that doesn't wait for the user. */
    @Test fun worksAloneWhileSomethingCanGoOnWithoutTheUser() {
        listOf(InstallProgress.Queued, InstallProgress.Downloading(3), InstallProgress.WaitingForNetwork(3), InstallProgress.Verifying, InstallProgress.Installing)
            .forEach { assertTrue("$it", worksAlone(mapOf("a" to it, "b" to InstallProgress.NeedsUserAction))) }
        listOf(InstallProgress.NeedsUserAction, InstallProgress.NeedsPermission, InstallProgress.Done("1"), InstallProgress.Failed("x"))
            .forEach { assertFalse("$it", worksAlone(mapOf("a" to it))) }
        assertFalse(worksAlone(emptyMap()))
    }

    @Test fun appDepotQueuedBehindAnAppThatWaitsForTheUserDoesNotWorkAlone() {
        assertFalse(worksAlone(mapOf("a" to InstallProgress.NeedsUserAction, SELF_SLUG to InstallProgress.Queued)))
        assertTrue(worksAlone(mapOf("a" to InstallProgress.Done("1"), SELF_SLUG to InstallProgress.Queued)))
    }
}
