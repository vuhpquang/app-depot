package com.vuhpquang.appdepot.android

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.Log
import com.vuhpquang.appdepot.AppDepotApplication
import com.vuhpquang.appdepot.core.worksAlone
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Keeps App Depot alive and online while the installs the user started go on without it on screen: a user-initiated
 * data transfer job. Without one, Android 15 and later cut the network a few seconds after the user has left.
 *
 * The work itself stays in [InstallCoordinator]; this only lasts as long as there is some ([worksAlone]). When Android
 * ends the process, it starts the job again in a new one, and the installs go on from what was saved.
 */
class InstallJobService : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as AppDepotApplication
        running = true
        work = app.scope.launch {
            app.resumeInstalls()
            // Android wants the notification within 10 seconds, also when the user has turned notifications off.
            app.notifier.current()?.let { setNotification(params, DownloadNotifier.ID, it, JOB_END_NOTIFICATION_POLICY_REMOVE) }
            app.coordinator.progress.first { !worksAlone(it) }
            running = false
            jobFinished(params, false)
            // An install started while this one was ending found a job that was still there.
            delay(RECHECK_MS)
            if (worksAlone(app.coordinator.progress.value)) schedule(app, 0)
        }
        return true
    }

    /** Mostly the network that went away: true, so Android starts the job again when it can go on. */
    override fun onStopJob(params: JobParameters): Boolean {
        Log.i("AppDepot", "install job stopped, reason ${params.stopReason}")
        running = false
        work?.cancel()
        val app = application as AppDepotApplication
        app.notifier.repostAfterJob()
        return worksAlone(app.coordinator.progress.value)
    }

    companion object {
        private const val JOB_ID = 3001
        private const val RECHECK_MS = 1_000L
        private const val RESTART_MS = 10_000L

        @Volatile var running = false
            private set

        /** Only works while App Depot is on screen, and does nothing while the job is there already. */
        fun schedule(context: Context, bytes: Long) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            if (scheduler.getPendingJob(JOB_ID) != null) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, InstallJobService::class.java))
                .setUserInitiated(true)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                // After a killed process: soon again, the user is waiting. 10 seconds is the least Android takes.
                .setBackoffCriteria(RESTART_MS, JobInfo.BACKOFF_POLICY_LINEAR)
                .apply { if (bytes > 0) setEstimatedNetworkBytes(bytes, JobInfo.NETWORK_BYTES_UNKNOWN.toLong()) }
                .build()
            val ok = runCatching { scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS }.getOrElse { Log.w("AppDepot", "install job", it); false }
            // The download still works while App Depot stays on screen, and goes on when the user is back.
            if (!ok) Log.w("AppDepot", "Android didn't take the install job")
        }

        /** Nothing left to do and the job never got to run (no connection). */
        fun cancel(context: Context) = context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
    }
}

/** Cancel in the progress notification. */
class CancelInstallsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = (context.applicationContext as AppDepotApplication).coordinator.cancelAll()
}
