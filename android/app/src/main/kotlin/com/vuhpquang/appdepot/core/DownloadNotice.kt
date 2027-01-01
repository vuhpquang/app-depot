package com.vuhpquang.appdepot.core

/** What the install notification says right now. */
data class DownloadNotice(
    /** The app being worked on (or the next one waiting). */
    val slug: String,
    val phase: Phase,
    /** 1-based position of [slug] in the batch, and the batch size: "2 of 3". */
    val index: Int,
    val total: Int,
    /** Finished apps in this batch (done, failed, or handed back to the user). */
    val finished: Int,
    /** Whole-batch progress in segment units: each app is a 100-unit segment, so 0..100 × [total]. */
    val units: Int,
    /** How many apps Cancel would stop: the ones Android doesn't have yet. */
    val cancels: Int = 0,
) {
    /** Whole-batch progress, 0..100. */
    val overallPercent: Int get() = units / total

    sealed interface Phase {
        data object Queued : Phase
        data class Downloading(val percent: Int) : Phase
        data class WaitingForNetwork(val percent: Int) : Phase
        data object Verifying : Phase
        data object Installing : Phase
    }

    /** Verifying / installing / waiting: no meaningful percentage inside the segment. */
    val indeterminate: Boolean get() = when (phase) {
        is Phase.Downloading -> phase.percent <= 0
        is Phase.WaitingForNetwork -> phase.percent <= 0
        else -> true
    }
}

/**
 * Follows the install coordinator's progress map and remembers the batch, so finished apps keep their
 * segment even after the UI clears them from the map. An app that waits for the user to confirm it counts as
 * finished: it has a notification of its own. The batch ends (null notice) as soon as nothing can go on without
 * the user; the next install starts a new one.
 */
class DownloadBatch {
    private val order = mutableListOf<String>()

    fun update(progress: Map<String, InstallProgress>): DownloadNotice? {
        val active = progress.filterValues { isActive(it) && it != InstallProgress.NeedsUserAction }
        if (!worksAlone(progress)) {
            order.clear()
            return null
        }
        active.keys.forEach { if (it !in order) order += it }
        val running = active.entries.firstOrNull { it.value != InstallProgress.Queued }
            ?: active.entries.first { it.key in order }
        val slug = running.key
        val phase = running.value.toPhase()
        val total = order.size
        val finished = order.count { it !in active }
        val inSegment = when (phase) {
            DownloadNotice.Phase.Queued -> 0
            is DownloadNotice.Phase.Downloading -> phase.percent.coerceIn(0, 100) * 90 / 100
            is DownloadNotice.Phase.WaitingForNetwork -> phase.percent.coerceIn(0, 100) * 90 / 100
            DownloadNotice.Phase.Verifying -> 92
            DownloadNotice.Phase.Installing -> 96
        }
        return DownloadNotice(
            slug = slug,
            phase = phase,
            index = order.indexOf(slug) + 1,
            total = total,
            finished = finished,
            units = finished * 100 + inSegment,
            cancels = active.values.count { canCancel(it) },
        )
    }

    private fun InstallProgress.toPhase(): DownloadNotice.Phase = when (this) {
        is InstallProgress.Downloading -> DownloadNotice.Phase.Downloading(percent)
        is InstallProgress.WaitingForNetwork -> DownloadNotice.Phase.WaitingForNetwork(percent)
        InstallProgress.Verifying -> DownloadNotice.Phase.Verifying
        InstallProgress.Installing -> DownloadNotice.Phase.Installing
        else -> DownloadNotice.Phase.Queued
    }
}
