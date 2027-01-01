package com.vuhpquang.appdepot.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import com.vuhpquang.appdepot.core.CatalogApp
import com.vuhpquang.appdepot.core.DepotEvent
import com.vuhpquang.appdepot.core.EventSink
import com.vuhpquang.appdepot.core.InstallAttempt
import com.vuhpquang.appdepot.core.InstallOutcome
import com.vuhpquang.appdepot.core.InstallProgress
import com.vuhpquang.appdepot.core.PendingInstalls
import com.vuhpquang.appdepot.core.SELF_SLUG
import com.vuhpquang.appdepot.core.VerifyResult
import com.vuhpquang.appdepot.core.canCancel
import com.vuhpquang.appdepot.core.claimable
import com.vuhpquang.appdepot.core.downloadName
import com.vuhpquang.appdepot.core.endedAttempts
import com.vuhpquang.appdepot.core.installFailedProps
import com.vuhpquang.appdepot.core.installProps
import com.vuhpquang.appdepot.core.leftoverDownloads
import com.vuhpquang.appdepot.core.orderForUpdateAll
import com.vuhpquang.appdepot.core.outcomeProgress
import com.vuhpquang.appdepot.core.runInstallQueue
import com.vuhpquang.appdepot.core.selfMayStart
import com.vuhpquang.appdepot.core.signerMatches
import com.vuhpquang.appdepot.core.verifyDownload
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What the coordinator asks of the app around it. */
interface InstallHost {
    /** Shows one of Android's own screens over App Depot; called on the main thread. */
    fun openScreen(intent: Intent)

    /** Installs the user started are queued, [bytes] to download: keep App Depot going when it leaves the screen. */
    fun onWork(bytes: Long)

    /** [app] is downloaded, but only the user can confirm it, and App Depot isn't on screen. */
    fun onWaitingForUser(app: CatalogApp)

    /** That app can go on ([InstallCoordinator.resume]) as soon as the user is back. */
    fun onResumable()

    /** An install the user started failed. */
    fun onFailed(app: CatalogApp, message: String)

    /** Analytics hook (Pulse): `app_install` / `app_install_failed` with the catalog slug, never content. */
    fun onResult(name: String, props: Map<String, Any?>)
}

/**
 * The one place that installs: download, verify, hand to PackageInstaller, record the outcome.
 * Process-wide (created once by the Application); installs never overlap.
 */
class InstallCoordinator(
    private val context: Context,
    private val events: EventSink,
    private val host: InstallHost,
    /** What the user started and didn't get yet; outlives the process. */
    private val pending: PendingInstalls,
    private val installed: InstalledApps = InstalledApps(context),
    private val downloader: ApkDownloader = ApkDownloader("AppDepot-Android"),
) {
    val installer = ApkInstaller(context)
    private val downloads = File(context.cacheDir, "downloads")
    private val lock = Mutex()
    private val claimLock = Any()
    private val _progress = MutableStateFlow<Map<String, InstallProgress>>(emptyMap())
    val progress: StateFlow<Map<String, InstallProgress>> = _progress.asStateFlow()
    // Written only while holding [lock], so there is at most one install in flight and one current slug.
    @Volatile private var currentSlug: String? = null
    /** The install in flight, for [cancel]. Guarded by [claimLock]. */
    private var currentWork: Job? = null
    /** What the last install of each app set out to do; tells when its failure is out of date ([settle]). */
    private val attempts = ConcurrentHashMap<String, InstallAttempt>()

    init {
        // Leftovers of a killed install, unless it goes on. No install can have started a file yet.
        leftoverDownloads(downloads.list()?.toList().orEmpty(), pending.slugs).forEach { File(downloads, it).delete() }
    }

    private fun set(slug: String, p: InstallProgress) = _progress.update { it + (slug to p) }

    /** Forget a finished/failed state once the UI has shown it. */
    fun clear(slug: String) {
        pending.remove(listOf(slug))
        _progress.update { it - slug }
    }

    /** Drops failures and permission prompts that no longer hold for what is installed ([versions]) and offered ([apps]). */
    fun settle(apps: List<CatalogApp>, versions: Map<String, String?>) =
        _progress.update { m -> endedAttempts(m, attempts, apps, versions).let { if (it.isEmpty()) m else m - it } }

    /** Marks the apps that may start as Queued, atomically; returns them (empty when all are already busy). */
    private fun claim(apps: List<CatalogApp>, interactive: Boolean): List<CatalogApp> {
        val mine = synchronized(claimLock) {
            // In the order they will run: the notification counts "App 1 of 3" along it.
            val ok = orderForUpdateAll(claimable(_progress.value, apps.map { it.slug }, currentSlug))
            if (ok.isNotEmpty()) {
                if (interactive) pending.add(ok)
                _progress.update { m -> m + ok.associateWith { InstallProgress.Queued } }
            }
            apps.filter { it.slug in ok }.distinctBy { it.slug }
        }
        if (interactive && mine.isNotEmpty()) {
            mine.forEach { Notifications.clearFailed(context, it.slug) }
            host.onWork(mine.sumOf { it.latest?.size ?: 0L })
        }
        return mine
    }

    private fun unqueue(slugs: List<String>) =
        _progress.update { m -> m.filter { (k, v) -> !(k in slugs && v == InstallProgress.Queued) } }

    /** Stops the install of [slug] unless Android already has it; its card goes back to its button. */
    fun cancel(slug: String) = cancel(setOf(slug))

    /** Cancel in the progress notification: everything it speaks for, so not the apps that wait for the user. */
    fun cancelAll() = cancel(_progress.value.filterValues { it != InstallProgress.NeedsUserAction }.keys)

    private fun cancel(slugs: Set<String>): Unit = synchronized(claimLock) {
        val stop = _progress.value.filter { (slug, p) -> slug in slugs && canCancel(p) }.keys
        pending.remove(stop)
        // The one in flight clears its own card when it has really stopped.
        if (currentSlug in stop) currentWork?.cancel()
        _progress.update { it - (stop - setOfNotNull(currentSlug)) }
    }

    /**
     * Goes on with [apps], which another process, or this one before the user left, didn't finish. Returns the work
     * left to run, or null when it is all under way already; the apps are claimed before this returns.
     */
    fun resume(apps: List<CatalogApp>): (suspend () -> Unit)? {
        val mine = claim(apps, interactive = true)
        return if (mine.isEmpty()) null else ({ run(mine, interactive = true, waitForOthers = true) })
    }

    /** What [resume] could go on with. */
    val pendingSlugs: List<String> get() = pending.slugs

    /**
     * App Depot's own install: its restart kills the process, so it waits until no other install is
     * queued or running ([waitForOthers]; false = give up and return null instead of waiting).
     * The slug must already be claimed.
     */
    private suspend fun runSelfWhenClear(app: CatalogApp, interactive: Boolean, waitForOthers: Boolean): InstallOutcome? {
        try {
            while (true) {
                lock.withLock { if (selfMayStart(_progress.value)) return runOne(app, interactive) }
                if (_progress.value[app.slug] != InstallProgress.Queued) return InstallOutcome.Cancelled
                if (!waitForOthers) {
                    unqueue(listOf(app.slug))
                    return null
                }
                delay(SELF_POLL_MS)
            }
        } catch (e: CancellationException) {
            unqueue(listOf(app.slug))
            throw e
        }
    }

    suspend fun install(app: CatalogApp, interactive: Boolean = true, waitForOthers: Boolean = true): InstallOutcome? =
        updateAll(listOf(app), interactive, waitForOthers)[app.slug]

    /** Installs the apps one at a time (self last). Returns each outcome; apps already busy are left out. */
    suspend fun updateAll(
        apps: List<CatalogApp>, interactive: Boolean = true, waitForOthers: Boolean = true,
    ): Map<String, InstallOutcome> = run(claim(apps, interactive), interactive, waitForOthers)

    private suspend fun run(todo: List<CatalogApp>, interactive: Boolean, waitForOthers: Boolean): Map<String, InstallOutcome> {
        if (todo.isEmpty()) return emptyMap()
        val others = todo.filter { it.slug != SELF_SLUG }
        val self = todo.firstOrNull { it.slug == SELF_SLUG }
        val results = LinkedHashMap<String, InstallOutcome>()
        try {
            if (others.isNotEmpty()) {
                results += lock.withLock {
                    runInstallQueue(others, { a -> runOne(a, interactive) }, interactive) { slug, p ->
                        // Each install has set its own result; this is for the ones behind a missing permission.
                        if (p == InstallProgress.NeedsPermission) blockForPermission(slug)
                    }
                }
            }
        } catch (e: CancellationException) {
            unqueue(todo.map { it.slug })
            throw e
        }
        if (self != null) {
            if (results.values.any { it == InstallOutcome.NeedsPermission }) {
                blockForPermission(self.slug)
                results[self.slug] = InstallOutcome.NeedsPermission
            } else {
                runSelfWhenClear(self, interactive, waitForOthers)?.let { results[self.slug] = it }
            }
        }
        return results
    }

    /** What was asked for starts again by itself once the permission is there, so nothing stays pending. */
    private fun blockForPermission(slug: String) = synchronized(claimLock) {
        pending.remove(listOf(slug))
        _progress.update { m -> if (m[slug] == InstallProgress.Queued) m + (slug to InstallProgress.NeedsPermission) else m }
    }

    /** Runs one claimed app as work of its own, which [cancel] can stop without stopping the queue behind it. */
    private suspend fun runOne(app: CatalogApp, interactive: Boolean): InstallOutcome {
        val outcome = runCancellable(app, interactive)
        if (outcome == InstallOutcome.NeedsUserAction && interactive) host.onResumable()
        return outcome
    }

    private suspend fun runCancellable(app: CatalogApp, interactive: Boolean): InstallOutcome = supervisorScope {
        val work = async(start = CoroutineStart.LAZY) { runOneSafely(app, interactive) }
        val wanted = synchronized(claimLock) {
            (_progress.value[app.slug] == InstallProgress.Queued).also { if (it) { currentSlug = app.slug; currentWork = work } }
        }
        if (!wanted) {
            work.cancel()
            return@supervisorScope InstallOutcome.Cancelled
        }
        try {
            work.await()
        } catch (e: CancellationException) {
            // Stopped halfway, by the user or with the background run around it: nothing is going on any more.
            withContext(NonCancellable) { work.join() }
            _progress.update { it - app.slug }
            currentCoroutineContext().ensureActive()
            InstallOutcome.Cancelled
        } finally {
            synchronized(claimLock) { currentSlug = null; currentWork = null }
        }
    }

    private suspend fun runOneSafely(app: CatalogApp, interactive: Boolean): InstallOutcome {
        try {
            return runOneUnsafe(app, interactive)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("InstallCoordinator", "Install of ${app.slug} crashed", e)
            return finish(app, null, InstallOutcome.Failed("Something went wrong installing ${app.name}. Try again.", "crashed"), interactive)
        }
    }

    private suspend fun runOneUnsafe(app: CatalogApp, interactive: Boolean): InstallOutcome {
        fun finish(from: String?, outcome: InstallOutcome) = finish(app, from, outcome, interactive)
        val release = app.latest
        val fromVersion = installed.versionOf(app.appId)
        attempts[app.slug] = InstallAttempt(fromVersion, release?.version)
        if (release == null) return finish(null, InstallOutcome.Failed("${app.name} has no release to install.", "no_release"))
        // A second request queued behind the first one: the work is already done.
        if (fromVersion == release.version) {
            pending.remove(listOf(app.slug))
            set(app.slug, InstallProgress.Done(release.version))
            return InstallOutcome.Success(release.version)
        }
        if (!context.packageManager.canRequestPackageInstalls()) {
            blockForPermission(app.slug)
            if (interactive) {
                withContext(Dispatchers.Main) {
                    host.openScreen(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                }
            }
            return InstallOutcome.NeedsPermission
        }
        val file = File(downloads, downloadName(app.slug, release))
        // Of another version: it can't be continued.
        downloads.listFiles { f -> f.name.startsWith("${app.slug}-") && f != file }?.forEach { it.delete() }
        var keep = false
        try {
            try {
                var percent = 0
                if (file.length() == 0L) set(app.slug, InstallProgress.Downloading(0))
                downloader.download(release.downloadUrl, file, release.size, awaitNetwork = { waitForNetwork(app.slug, percent, interactive) }) {
                    percent = it
                    set(app.slug, InstallProgress.Downloading(it))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: DamagedDownloadException) {
                return finish(fromVersion, InstallOutcome.Failed("The download was damaged. Try again.", "damaged"))
            } catch (e: Exception) {
                Log.w("InstallCoordinator", "Download of ${app.slug} failed", e)
                keep = true // "Try again" goes on from here
                return finish(fromVersion, InstallOutcome.Failed("The download failed. Check the connection and try again.", "download_failed"))
            }
            set(app.slug, InstallProgress.Verifying)
            if (verifyDownload(file, release.size, release.sha256) != VerifyResult.Ok) {
                return finish(fromVersion, InstallOutcome.Failed("The download was damaged. Try again.", "verify_failed"))
            }
            if (fromVersion == null && !signerMatches(installer.apkSignerSha256(file.path), app.signer)) {
                return finish(fromVersion, InstallOutcome.Failed("This file isn't signed like ${app.name}. It wasn't installed.", "signer_mismatch"))
            }
            // The last moment to cancel: from here on Android has it.
            synchronized(claimLock) {
                currentWork?.ensureActive()
                set(app.slug, InstallProgress.Installing)
            }
            // App Depot's own install ends this process, and the next one must not start over.
            if (app.slug == SELF_SLUG) pending.remove(listOf(app.slug))
            val outcome = when (val o = installer.install(file, app.appId, app.name, interactive)) {
                is InstallOutcome.Success -> InstallOutcome.Success(release.version)
                else -> o
            }
            keep = outcome == InstallOutcome.NeedsUserAction && interactive
            return finish(fromVersion, outcome)
        } finally {
            if (!keep) file.delete()
        }
    }

    /** Before a download tries again. True when there was no network for a while. */
    private suspend fun waitForNetwork(slug: String, percent: Int, interactive: Boolean): Boolean {
        if (withTimeoutOrNull(SHORT_WAIT_MS) { awaitNetwork(context) } != null) return false
        set(slug, InstallProgress.WaitingForNetwork(percent))
        // The user can see that it waits, and cancel. Nobody sees a background run: it tries again next time.
        if (interactive) awaitNetwork(context)
        else withTimeoutOrNull(BACKGROUND_WAIT_MS) { awaitNetwork(context) } ?: throw IOException("no network")
        set(slug, InstallProgress.Downloading(percent))
        return true
    }

    private fun finish(app: CatalogApp, from: String?, outcome: InstallOutcome, interactive: Boolean): InstallOutcome {
        val to = app.latest?.version
        val waits = outcome == InstallOutcome.NeedsUserAction && interactive
        when {
            waits -> pending.add(listOf(app.slug))
            // A background run that got nowhere leaves what the user asked for to them.
            interactive || outcome is InstallOutcome.Success -> pending.remove(listOf(app.slug))
        }
        // The notification first: with the progress gone, so is what keeps this process alive.
        if (waits) host.onWaitingForUser(app)
        if (outcome is InstallOutcome.Failed && interactive) host.onFailed(app, outcome.message)
        outcomeProgress(outcome, interactive).let { p -> if (p == null) _progress.update { it - app.slug } else set(app.slug, p) }
        when (outcome) {
            is InstallOutcome.Success -> {
                val type = when {
                    app.slug == SELF_SLUG -> "self_update"
                    from == null -> "install"
                    else -> "update"
                }
                events.record(DepotEvent(type, app.slug, from, outcome.version))
                host.onResult("app_install", installProps(app.slug, outcome.version, from))
            }
            is InstallOutcome.Failed -> {
                events.record(DepotEvent("install_failed", app.slug, from, to, outcome.message.take(2000)))
                host.onResult("app_install_failed", installFailedProps(app.slug, to, outcome.reason))
            }
            InstallOutcome.NeedsUserAction, InstallOutcome.NeedsPermission, InstallOutcome.Cancelled -> Unit
        }
        return outcome
    }

    private companion object {
        const val SELF_POLL_MS = 400L
        const val SHORT_WAIT_MS = 1_000L
        const val BACKGROUND_WAIT_MS = 30_000L
    }
}
