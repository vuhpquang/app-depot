package com.vuhpquang.appdepot.core

import java.io.File

/**
 * The apps the user asked for that aren't installed yet, in order, one slug per line in [file]: what goes on when
 * Android ends the process in the middle of a download, or before the user came back to confirm an install.
 */
class PendingInstalls(private val file: File) {
    @get:Synchronized
    var slugs: List<String> = runCatching { file.readLines().filter { it.isNotBlank() } }.getOrDefault(emptyList())
        private set

    @Synchronized fun add(more: Collection<String>) = save((slugs + more).distinct())

    @Synchronized fun remove(done: Collection<String>) = save(slugs - done.toSet())

    private fun save(next: List<String>) {
        if (next == slugs) return
        slugs = next
        runCatching {
            if (next.isEmpty()) file.delete() else {
                val tmp = File(file.path + ".tmp")
                tmp.writeText(next.joinToString("\n"))
                tmp.renameTo(file)
            }
        }
    }
}

/** The [pending] apps that still have something to install: gone from the catalog or up to date means done. */
fun resumable(pending: List<String>, apps: List<CatalogApp>, installedVersion: (CatalogApp) -> String?): List<CatalogApp> {
    val bySlug = apps.associateBy { it.slug }
    return pending.mapNotNull { bySlug[it] }.filter { a ->
        val latest = a.latest ?: return@filter false
        installedVersion(a)?.let { compareVersions(it, latest.version) < 0 } ?: true
    }
}
