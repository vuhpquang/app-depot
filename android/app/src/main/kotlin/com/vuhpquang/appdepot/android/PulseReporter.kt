package com.vuhpquang.appdepot.android

import android.content.Context
import android.os.Build
import android.util.Log
import com.vuhpquang.appdepot.core.PULSE_URL
import com.vuhpquang.appdepot.core.PulseClient
import com.vuhpquang.appdepot.core.PulseClientInfo
import com.vuhpquang.appdepot.core.PulseDayCount
import com.vuhpquang.appdepot.core.PulseStore
import com.vuhpquang.appdepot.core.pulseVersionChange
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/** Queue in `files/pulse/queue.jsonl` (one event per line), bookkeeping in the `appdepot.pulse` prefs. */
class FilePulseStore(context: Context) : PulseStore {
    private val dir = File(context.filesDir, "pulse")
    private val file = File(dir, "queue.jsonl")
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun readQueue(): List<String> =
        runCatching { if (file.exists()) file.readLines().filter { it.isNotBlank() } else emptyList() }.getOrDefault(emptyList())

    override fun writeQueue(lines: List<String>) {
        runCatching {
            if (lines.isEmpty()) {
                file.delete()
                return
            }
            dir.mkdirs()
            val tmp = File(dir, "queue.jsonl.tmp")
            tmp.writeText(lines.joinToString("\n", postfix = "\n"))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }.onFailure { Log.w("AppDepot", "pulse: could not write the queue", it) }
    }

    override var dayCount: PulseDayCount?
        get() = prefs.getString(KEY_DAY, null)?.let { PulseDayCount(it, prefs.getInt(KEY_COUNT, 0)) }
        set(v) = prefs.edit().apply {
            if (v == null) remove(KEY_DAY).remove(KEY_COUNT) else putString(KEY_DAY, v.day).putInt(KEY_COUNT, v.count)
        }.apply()

    override var backoffMs: Long
        get() = prefs.getLong(KEY_BACKOFF, 0L)
        set(v) = prefs.edit().putLong(KEY_BACKOFF, v).apply()

    override var retryAt: Long
        get() = prefs.getLong(KEY_RETRY_AT, 0L)
        set(v) = prefs.edit().putLong(KEY_RETRY_AT, v).apply()

    companion object {
        const val PREFS = "appdepot.pulse"
        const val KEY_INSTALL_ID = "installId"
        const val KEY_LAST_VERSION = "lastVersion"
        private const val KEY_DAY = "capDay"
        private const val KEY_COUNT = "capCount"
        private const val KEY_BACKOFF = "backoffMs"
        private const val KEY_RETRY_AT = "retryAt"
    }
}

/**
 * Anonymous usage analytics to Pulse (Settings → "Share anonymous usage data", on by default).
 * Separate from the catalog's device events. Never blocks the caller: disk and network work runs on [scope].
 * Debug builds queue but only send when `files/pulse-send` exists
 * (`adb shell "run-as com.vuhpquang.appdepot.dev touch files/pulse-send"`).
 */
class PulseReporter(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settings: Settings,
    private val api: DepotApi,
    private val versionName: String,
    private val versionCode: Long,
    private val isDebuggable: Boolean,
) {
    private val prefs = context.getSharedPreferences(FilePulseStore.PREFS, Context.MODE_PRIVATE)
    private val launched = AtomicBoolean(false)

    private val installId: String by lazy {
        prefs.getString(FilePulseStore.KEY_INSTALL_ID, null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString(FilePulseStore.KEY_INSTALL_ID, it).apply()
        }
    }

    private val client = PulseClient(
        store = FilePulseStore(context),
        client = ::clientInfo,
        send = { body -> api.postPulse(PULSE_URL, body) },
        enabled = { settings.shareUsage },
        canSend = { !isDebuggable || File(context.filesDir, "pulse-send").exists() },
    )

    private fun clientInfo(): PulseClientInfo {
        val dm = context.resources.displayMetrics
        val w = (dm.widthPixels / dm.density).roundToInt()
        val h = (dm.heightPixels / dm.density).roundToInt()
        return PulseClientInfo(
            id = installId,
            version = versionName,
            build = versionCode.toString(),
            osVersion = Build.VERSION.RELEASE.orEmpty(),
            model = Build.MODEL.orEmpty(),
            arch = Build.SUPPORTED_ABIS.firstOrNull(),
            locale = Locale.getDefault().toString(),
            tz = TimeZone.getDefault().id,
            screen = "${w}x$h",
        )
    }

    /** Queues an event; returns at once. */
    fun track(name: String, props: Map<String, Any?> = emptyMap()) {
        if (!settings.shareUsage) return
        val at = System.currentTimeMillis()
        scope.launch { client.track(name, props, at) }
    }

    fun feature(id: String) = track("feature_opened", mapOf("feature" to id))

    /** Process start: `app_updated` on a version change (first run records silently), then the send loop. */
    fun start() {
        scope.launch {
            val last = prefs.getString(FilePulseStore.KEY_LAST_VERSION, null)
            pulseVersionChange(last, versionName)?.let { (from, to) -> track("app_updated", mapOf("from" to from, "to" to to)) }
            if (last != versionName) prefs.edit().putString(FilePulseStore.KEY_LAST_VERSION, versionName).apply()
        }
        scope.launch {
            delay(FIRST_FLUSH_MS)
            while (true) {
                client.flush()
                delay(FLUSH_EVERY_MS)
            }
        }
    }

    /** The user opened the app: once per process (background work starting the process doesn't count). */
    fun launched() {
        if (launched.compareAndSet(false, true)) track("app_launched")
    }

    /** The app went to the background: send what's waiting (the client keeps it to once a minute). */
    fun onBackground() {
        scope.launch { client.flush() }
    }

    fun setEnabled(on: Boolean) {
        settings.shareUsage = on
        if (!on) scope.launch { client.clear() }
    }

    private companion object {
        const val FIRST_FLUSH_MS = 10_000L
        const val FLUSH_EVERY_MS = 60 * 60_000L
    }
}
