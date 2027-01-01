package com.vuhpquang.appdepot.core

/** What an install set out to do: from the installed version (null = a first install) to the catalog's (null = it had none). */
data class InstallAttempt(val from: String?, val to: String?)

/**
 * True once a failed [attempt] says nothing about the app any more: the phone has that version or a newer one
 * (however it got there), the app was uninstalled, or the catalog offers another version. Until then the user may
 * not have seen the failure, so it stays.
 */
fun attemptIsOver(attempt: InstallAttempt, installed: String?, latest: String?): Boolean = when {
    attempt.to != latest -> true
    installed == null -> attempt.from != null
    else -> attempt.to != null && compareVersions(installed, attempt.to) >= 0
}

/** The slugs in [progress] whose failure or permission prompt is out of date ([versions]: installed version per slug). */
fun endedAttempts(
    progress: Map<String, InstallProgress>, attempts: Map<String, InstallAttempt>, apps: List<CatalogApp>, versions: Map<String, String?>,
): Set<String> {
    val latest = apps.associate { it.slug to it.latest?.version }
    return progress.filter { (slug, p) ->
        when (p) {
            is InstallProgress.Failed -> attempts[slug]?.let { attemptIsOver(it, versions[slug], latest[slug]) } ?: false
            // The apps queued behind the one that met the missing permission have no attempt of their own.
            InstallProgress.NeedsPermission -> versions[slug]?.let { v -> latest[slug]?.let { compareVersions(v, it) >= 0 } } ?: false
            else -> false
        }
    }.keys
}
