package com.vuhpquang.appdepot.core

const val SELF_SLUG = "app-depot-android"

sealed interface InstallProgress {
    data object Queued : InstallProgress
    data class Downloading(val percent: Int) : InstallProgress
    /** The connection is gone; the download goes on from [percent] when it is back. */
    data class WaitingForNetwork(val percent: Int) : InstallProgress
    data object Verifying : InstallProgress
    data object Installing : InstallProgress
    /** Downloaded, but Android's confirmation only opens over App Depot: waits for the user to come back to it. */
    data object NeedsUserAction : InstallProgress
    data object NeedsPermission : InstallProgress
    data class Done(val version: String) : InstallProgress
    data class Failed(val message: String) : InstallProgress
}

sealed interface InstallOutcome {
    data class Success(val version: String) : InstallOutcome
    /** [reason]: a short stable code for analytics (Pulse `app_install_failed`), never user content. */
    data class Failed(val message: String, val reason: String = "failed") : InstallOutcome
    data object NeedsUserAction : InstallOutcome
    data object NeedsPermission : InstallOutcome
    /** The user stopped it before Android had it. */
    data object Cancelled : InstallOutcome
}

fun interface Installer {
    suspend fun install(app: CatalogApp): InstallOutcome
}

/**
 * True while [p] means an install is queued or running for the slug, so a second request is a no-op.
 * NeedsUserAction only counts while that install is still in flight ([inFlight]); once the coordinator
 * has given up on it, the user may try again.
 */
fun isBusy(p: InstallProgress?, inFlight: Boolean): Boolean = when (p) {
    InstallProgress.Queued, is InstallProgress.Downloading, is InstallProgress.WaitingForNetwork,
    InstallProgress.Verifying, InstallProgress.Installing -> true
    InstallProgress.NeedsUserAction -> inFlight
    else -> false
}

/** The slugs from [slugs] that may start now: not already busy, no duplicates. */
fun claimable(current: Map<String, InstallProgress>, slugs: List<String>, inFlightSlug: String?): List<String> =
    slugs.distinct().filter { !isBusy(current[it], it == inFlightSlug) }

/** A version string made safe for a file name. */
fun safeFileSegment(s: String): String = s.replace(Regex("[^0-9A-Za-z._-]"), "_")

/** Self last, everything else in the given (catalog) order. */
fun orderForUpdateAll(slugs: List<String>, selfSlug: String = SELF_SLUG): List<String> =
    slugs.filter { it != selfSlug } + slugs.filter { it == selfSlug }

/** True while [p] is an install of some app that has not finished: queued, running or waiting on the user. */
fun isActive(p: InstallProgress?): Boolean = when (p) {
    InstallProgress.Queued, is InstallProgress.Downloading, is InstallProgress.WaitingForNetwork,
    InstallProgress.Verifying, InstallProgress.Installing, InstallProgress.NeedsUserAction -> true
    else -> false
}

/** True until the file is handed to Android; from then on its own dialog is the way to say no. */
fun canCancel(p: InstallProgress?): Boolean = isActive(p) && p != InstallProgress.Installing

/** How many apps other than App Depot still have an install ahead of it. */
fun othersInFlight(progress: Map<String, InstallProgress>, selfSlug: String = SELF_SLUG): Int =
    progress.count { (slug, p) -> slug != selfSlug && isActive(p) }

/** App Depot installs itself only when no other app is mid-install: its install restarts the process. */
fun selfMayStart(progress: Map<String, InstallProgress>, selfSlug: String = SELF_SLUG): Boolean =
    othersInFlight(progress, selfSlug) == 0

/**
 * True while an install can get on without the user: what App Depot must stay alive and online for when it isn't on
 * screen. App Depot's own update behind an app that waits for the user can't.
 */
fun worksAlone(progress: Map<String, InstallProgress>, selfSlug: String = SELF_SLUG): Boolean = progress.any { (slug, p) ->
    isActive(p) && p != InstallProgress.NeedsUserAction &&
        (slug != selfSlug || p != InstallProgress.Queued || selfMayStart(progress, selfSlug))
}

/** What to run when App Depot is asked to update: the other [updatable] apps in order, App Depot last. */
fun planSelfUpdate(updatable: List<String>, selfSlug: String = SELF_SLUG): List<String> =
    updatable.filter { it != selfSlug }.distinct() + selfSlug

/**
 * What a finished install leaves on the card. Null: nothing. An install the user started ([interactive]) that needs
 * Android's confirmation waits for them. A background run gave it up, so the app goes back to its Update button;
 * "Confirm the install" would never end.
 */
fun outcomeProgress(o: InstallOutcome, interactive: Boolean): InstallProgress? = when (o) {
    is InstallOutcome.Success -> InstallProgress.Done(o.version)
    is InstallOutcome.Failed -> InstallProgress.Failed(o.message)
    InstallOutcome.NeedsUserAction -> if (interactive) InstallProgress.NeedsUserAction else null
    InstallOutcome.NeedsPermission -> InstallProgress.NeedsPermission
    InstallOutcome.Cancelled -> null
}

/**
 * Runs the apps one at a time, self last. A failed app does not stop the rest, and neither does one that waits for
 * the user; a missing "Install unknown apps" permission does (every later app would hit the same wall).
 * [onProgress] gets null when an app has nothing left to show.
 */
suspend fun runInstallQueue(
    apps: List<CatalogApp>,
    installer: Installer,
    interactive: Boolean,
    onProgress: (slug: String, InstallProgress?) -> Unit,
): Map<String, InstallOutcome> {
    val bySlug = apps.associateBy { it.slug }
    val order = orderForUpdateAll(apps.map { it.slug })
    val results = LinkedHashMap<String, InstallOutcome>()
    for ((i, slug) in order.withIndex()) {
        val outcome = installer.install(bySlug.getValue(slug))
        results[slug] = outcome
        onProgress(slug, outcomeProgress(outcome, interactive))
        if (outcome == InstallOutcome.NeedsPermission) {
            order.drop(i + 1).forEach { onProgress(it, InstallProgress.NeedsPermission) }
            break
        }
    }
    return results
}
