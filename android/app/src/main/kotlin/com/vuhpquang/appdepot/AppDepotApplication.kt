package com.vuhpquang.appdepot

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import com.vuhpquang.appdepot.android.BackgroundScheduler
import com.vuhpquang.appdepot.android.CatalogRepository
import com.vuhpquang.appdepot.android.DownloadNotifier
import com.vuhpquang.appdepot.android.DEPOT_BASE_URL
import com.vuhpquang.appdepot.android.DepotApi
import com.vuhpquang.appdepot.android.EventUploader
import com.vuhpquang.appdepot.android.History
import com.vuhpquang.appdepot.android.InstallCoordinator
import com.vuhpquang.appdepot.android.InstallHost
import com.vuhpquang.appdepot.android.InstallJobService
import com.vuhpquang.appdepot.android.InstalledApps
import com.vuhpquang.appdepot.android.Notifications
import com.vuhpquang.appdepot.android.Pairing
import com.vuhpquang.appdepot.android.PulseReporter
import com.vuhpquang.appdepot.android.Settings
import com.vuhpquang.appdepot.core.CatalogApp
import com.vuhpquang.appdepot.core.DepotEvent
import com.vuhpquang.appdepot.core.InstallProgress
import com.vuhpquang.appdepot.core.PendingInstalls
import com.vuhpquang.appdepot.core.SELF_SLUG
import com.vuhpquang.appdepot.core.localApps
import com.vuhpquang.appdepot.core.resumable
import com.vuhpquang.appdepot.core.worksAlone
import com.vuhpquang.appdepot.ui.parsePretendVersions
import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.lang.ref.WeakReference

class AppDepotApplication : Application() {
    /** Outlives every screen: installs and refreshes started from the UI run here. */
    val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO +
            CoroutineExceptionHandler { _, e -> Log.w("AppDepot", "uncaught error in app scope", e) },
    )

    /** MainActivity while it is visible. */
    @Volatile private var screen: WeakReference<Activity>? = null

    /** True while MainActivity is visible; background work avoids restarting the app then. */
    val foreground: Boolean get() = screen?.get() != null

    /** What waits for App Depot to be on screen, in order. Main thread only. */
    private val onVisible = ArrayDeque<() -> Unit>()

    fun show(activity: Activity) {
        screen = WeakReference(activity)
        while (onVisible.isNotEmpty()) onVisible.removeFirst()()
    }

    /** Runs [action] now while App Depot is visible, else the next time it is. Main thread only. */
    fun whenVisible(action: () -> Unit) {
        if (foreground) action() else onVisible += action
    }

    fun hide(activity: Activity) {
        if (screen?.get() === activity) screen = null
    }

    /**
     * Opens one of Android's own screens (confirm an install, allow installs) on top of App Depot, so
     * finishing it comes back here. In a task of its own it lands on whatever that task last showed: after
     * the first install from a browser, that is the browser's "Install unknown apps" page. Main thread only.
     */
    fun openSystemScreen(intent: Intent) {
        val activity = screen?.get()
        if (activity != null) activity.startActivity(intent) else startActivity(Intent(intent).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /**
     * Takes an install confirmation off App Depot that nobody answered in time: it could still be answered, but that
     * did nothing, and the next app's confirmation opened on top of it. Main thread only.
     */
    fun closeExpiredConfirmation() = whenVisible {
        screen?.get()?.let { it.startActivity(Intent(it, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
    }

    private val versionNameOrNull: String? by lazy {
        runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()
    }
    val versionName: String get() = versionNameOrNull ?: "0"
    val versionCode: Long by lazy {
        runCatching { packageManager.getPackageInfo(packageName, 0).longVersionCode }.getOrDefault(0L)
    }

    val isDebuggable: Boolean by lazy { (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 }

    /** vuhpquang.com, or the debug-only Server setting in debuggable builds. */
    val baseUrl: String get() = if (isDebuggable) settings.serverUrl ?: DEPOT_BASE_URL else DEPOT_BASE_URL

    val api: DepotApi by lazy { DepotApi({ baseUrl }, versionName) }
    val pairing: Pairing by lazy { Pairing(this, api, versionName) }
    val history: History by lazy { History(this) { scope.launch { uploader.flush() } } }
    val uploader: EventUploader by lazy { EventUploader(history.db, pairing, api) }

    val settings: Settings by lazy { Settings(this) }
    val catalog: CatalogRepository by lazy { CatalogRepository(this) { baseUrl } }
    val installedApps: InstalledApps by lazy { InstalledApps(this) }

    /** Anonymous usage analytics (Pulse); separate from the catalog's device events above. */
    val pulse: PulseReporter by lazy { PulseReporter(this, scope, settings, api, versionName, versionCode, isDebuggable) }

    /** Process-wide: installs outlive any screen. */
    val coordinator: InstallCoordinator by lazy {
        InstallCoordinator(this, history, installHost, PendingInstalls(File(noBackupFilesDir, "pending-installs.txt")), installedApps)
            .also { it.installer.onConfirmExpired = ::closeExpiredConfirmation }
    }

    val notifier: DownloadNotifier by lazy { DownloadNotifier(this) { catalog.cached() } }

    private val installHost = object : InstallHost {
        override fun openScreen(intent: Intent) = openSystemScreen(intent)
        override fun onWork(bytes: Long) = InstallJobService.schedule(this@AppDepotApplication, bytes)
        override fun onResult(name: String, props: Map<String, Any?>) = pulse.track(name, props)

        override fun onWaitingForUser(app: CatalogApp) {
            val waiting = coordinator.progress.value.filterValues { it == InstallProgress.NeedsUserAction }.keys
            val names = catalog.cached().filter { it.slug in waiting && it.slug != app.slug }.map { it.name }
            Notifications.confirmInstall(this@AppDepotApplication, names + app.name)
        }

        override fun onResumable() {
            scope.launch(Dispatchers.Main) { whenVisible { scope.launch { resumeInstalls() } } }
        }

        override fun onFailed(app: CatalogApp, message: String) {
            if (foreground) return
            Notifications.installFailed(this@AppDepotApplication, app.slug, app.name, message)
            // Its card says the same.
            scope.launch(Dispatchers.Main) { whenVisible { Notifications.clearFailed(this@AppDepotApplication, app.slug) } }
        }
    }

    /**
     * Goes on with the installs the user asked for that aren't finished: the process was ended, or an app waits for its
     * confirmation (only when App Depot is on screen: nothing else can show it). Returns once they are under way.
     */
    suspend fun resumeInstalls() {
        val started = coordinator.progress.value
        val slugs = coordinator.pendingSlugs.filter { foreground || it !in started }
        if (foreground) Notifications.clearConfirm(this)
        if (slugs.isEmpty()) return
        val apps = resumable(slugs, localApps(withContext(Dispatchers.IO) { catalog.cached() })) { installedApps.versionOf(it.appId) }
        // What is installed by now, or gone from the catalog.
        (slugs - apps.map { it.slug }.toSet()).filter { started[it] == null || started[it] == InstallProgress.NeedsUserAction }.forEach(coordinator::clear)
        coordinator.resume(apps)?.let { work -> scope.launch { work() } }
    }

    /** Debug builds only: files/pretend.txt lines `slug=version` override an installed version. */
    fun readPretend(): Map<String, String> {
        if (!isDebuggable) return emptyMap()
        val f = File(filesDir, "pretend.txt")
        return if (f.exists()) runCatching { parsePretendVersions(f.readText()) }.getOrDefault(emptyMap()) else emptyMap()
    }

    override fun onCreate() {
        super.onCreate()
        pulse.start()
        if (settings.autoCheck) BackgroundScheduler.schedule(this)
        notifier.start(scope, coordinator.progress)
        // The job must not start for nothing later: after App Depot's own update ended the process it ran in, or when
        // nothing is left to do before it could run (no connection).
        if (coordinator.pendingSlugs.isEmpty()) InstallJobService.cancel(this)
        scope.launch {
            coordinator.progress.map { worksAlone(it) }.distinctUntilChanged().drop(1).filter { !it }
                .collect { if (!InstallJobService.running && !worksAlone(coordinator.progress.value)) InstallJobService.cancel(this@AppDepotApplication) }
        }
        whenVisible { scope.launch { resumeInstalls() } }
        scope.launch {
            // The process dies during a self-update, so the coordinator can't record it: detect it here.
            val state = getSharedPreferences("appdepot.state", MODE_PRIVATE)
            val current = versionNameOrNull
            if (current != null) {
                val last = state.getString("lastVersionName", null)
                if (last != null && last != current) {
                    history.record(DepotEvent("self_update", appSlug = SELF_SLUG, fromVersion = last, toVersion = current))
                }
                state.edit().putString("lastVersionName", current).apply()
            }
            history.record(DepotEvent("depot_started"))
        }
    }
}
