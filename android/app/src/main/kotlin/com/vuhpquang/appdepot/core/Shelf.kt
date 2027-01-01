package com.vuhpquang.appdepot.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** What this phone has of the catalog: the installed version per slug (null = not installed) and what can be opened. */
data class Installed(val versions: Map<String, String?> = emptyMap(), val launchable: Set<String> = emptySet())

/** The catalog and what is installed of it, always from the same moment: [installed] has a version entry for every local app. */
data class Shelf(val apps: List<CatalogApp>, val installed: Installed)

/**
 * Holds the [Shelf]. A catalog is published only together with the installed versions: published on its own, every
 * app in it looks not installed, and each card said "Install" for a moment after a cold start.
 *
 * [read] looks the local apps up on the phone. Reads run one after the other, so an older one never overwrites a newer one.
 */
class ShelfStore(private val read: suspend (List<CatalogApp>) -> Installed) {
    private val lock = Mutex()
    private val _shelf = MutableStateFlow<Shelf?>(null)

    /** Null until the first catalog (cached or fresh) and its installed versions are known. */
    val shelf: StateFlow<Shelf?> = _shelf.asStateFlow()

    /** Shows [apps], once their installed versions are read. */
    suspend fun show(apps: List<CatalogApp>) = lock.withLock { publish(apps) }

    /** Reads the installed versions of the shown catalog again. Before there is one: shows [orElse], or does nothing. */
    suspend fun reload(orElse: List<CatalogApp>? = null) = lock.withLock { (_shelf.value?.apps ?: orElse)?.let { publish(it) } ?: Unit }

    private suspend fun publish(apps: List<CatalogApp>) {
        _shelf.value = Shelf(apps, read(localApps(apps)))
    }
}
