package com.vuhpquang.appdepot.core

/** What a server's answer means for a download that already has the first bytes of the file. */
enum class Answer {
    /** The rest of the file: add it to what is there. */
    Append,
    /** The whole file: write it from the start. */
    FromStart,
    /** The part we have is of no use to this server: drop it and ask for the whole file. */
    Restart,
    /** In trouble, or a signed address that expired: ask again in a moment. */
    TryAgain,
    /** Asking again won't help. */
    Refused,
    /** Another file than the catalog describes. */
    Damaged,
}

/**
 * Reads the answer to a request for the file from byte [have] on. [range] is its Content-Range, [length] its
 * Content-Length (negative = not given), [expected] the size in the catalog (0 = unknown).
 */
fun readAnswer(status: Int, have: Long, range: String?, length: Long, expected: Long): Answer = when {
    status == 200 -> if (expected > 0 && length >= 0 && length != expected) Answer.Damaged else Answer.FromStart
    status == 206 -> {
        val m = CONTENT_RANGE.matchEntire(range.orEmpty().trim())
        val total = m?.groupValues?.get(2)?.toLongOrNull()
        when {
            m == null || m.groupValues[1].toLongOrNull() != have -> if (have > 0) Answer.Restart else Answer.Refused
            expected > 0 && total != null && total != expected -> Answer.Damaged
            else -> Answer.Append
        }
    }
    status == 416 && have > 0 -> Answer.Restart
    // 403: GitHub's download host refuses a signed address that is out of date; the next try gets a fresh one.
    status == 403 || status == 408 || status == 429 || status >= 500 -> Answer.TryAgain
    else -> Answer.Refused
}

private val CONTENT_RANGE = Regex("""bytes (\d+)-\d+/(\d+|\*)""")

/** The file name of a download: another version, or another build of the same one, never continues this file. */
fun downloadName(slug: String, release: CatalogRelease): String =
    "$slug-${safeFileSegment(release.version)}-${safeFileSegment(release.sha256.take(12))}.apk"

/** The downloads a new process can throw away: everything but the files of apps that are still [pending]. */
fun leftoverDownloads(files: List<String>, pending: List<String>): List<String> =
    files.filter { f -> pending.none { f.startsWith("$it-") } }
