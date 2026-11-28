/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.wearlink

/**
 * What the phone and the watch say to each other over the Wear OS Data Layer.
 *
 * The phone keeps two data items current: what is playing ([NOW_PLAYING_PATH]) and that song's
 * lyrics ([LYRICS_PATH]). Data items persist, so a watch that wakes later reads the latest of each
 * without asking. The watch sends [Command]s back as messages on [COMMAND_PATH].
 */
object WearLink {
    const val NOW_PLAYING_PATH = "/exhale/now-playing"
    const val LYRICS_PATH = "/exhale/lyrics"
    const val COMMAND_PATH = "/exhale/command"

    /** Advertised by the phone app so the watch can find the phone that has Exhale on it. */
    const val PHONE_CAPABILITY = "exhale_phone"

    /**
     * The phone's Settings asking a watch which Exhale build it has: a message on this path, and
     * the watch answers by putting [WATCH_INFO_PATH] (its own node's item).
     */
    const val WATCH_INFO_REQUEST_PATH = "/exhale/watch/info-request"
    const val WATCH_INFO_PATH = "/exhale/watch/info"

    /** A newer watch APK, sent from the phone over a Wearable channel on this path. */
    const val APK_PATH = "/exhale/watch/apk"

    /** Opens the watch app on the phone's say-so (`exhale-wear://<package>/update`). */
    const val UPDATE_URI_SCHEME = "exhale-wear"

    object Keys {
        const val SONG_ID = "songId"
        const val TITLE = "title"
        const val ARTIST = "artist"
        const val ARTWORK = "artwork"
        const val PLAYING = "playing"
        const val POSITION_MS = "positionMs"
        const val DURATION_MS = "durationMs"
        /** When [POSITION_MS] was read on the phone, so the watch can carry the position on. */
        const val SENT_AT_MS = "sentAtMs"
        const val HAS_PREVIOUS = "hasPrevious"
        const val HAS_NEXT = "hasNext"
        const val LYRICS = "lyrics"
        const val VERSION_NAME = "versionName"
        const val VERSION_CODE = "versionCode"
        /** SHA-256 of the installed watch APK: tells this phone's bundled build from any other. */
        const val APK_SHA256 = "apkSha256"
        /** When the watch answered, so an answer left from an earlier ask is not taken as fresh. */
        const val ANSWERED_AT_MS = "answeredAtMs"
    }

    /** Longest side of the artwork sent to the watch: sharp on a 480 px screen, small on the wire. */
    const val ARTWORK_SIZE_PX = 320
}

/** What the watch asks the phone to do. */
sealed class Command {
    data object TogglePlay : Command()
    data object Next : Command()
    data object Previous : Command()
    data class SeekTo(val positionMs: Long) : Command()
    /** The watch has just opened: send the current state again even if it has not changed. */
    data object Refresh : Command()

    fun encode(): ByteArray = when (this) {
        TogglePlay -> "toggle"
        Next -> "next"
        Previous -> "previous"
        is SeekTo -> "seek:$positionMs"
        Refresh -> "refresh"
    }.toByteArray(Charsets.UTF_8)

    companion object {
        /** The command in [bytes], or null for anything this version does not know. */
        fun decode(bytes: ByteArray): Command? {
            val text = bytes.toString(Charsets.UTF_8)
            return when {
                text == "toggle" -> TogglePlay
                text == "next" -> Next
                text == "previous" -> Previous
                text == "refresh" -> Refresh
                text.startsWith("seek:") -> text.removePrefix("seek:").toLongOrNull()?.takeIf { it >= 0 }?.let(::SeekTo)
                else -> null
            }
        }
    }
}

/** One timed line of lyrics. */
data class LyricLine(val timeMs: Long, val text: String)

object Lyrics {
    private val stamp = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    /**
     * The timed lines of LRC [text], in order. A line with several stamps appears once at each;
     * word-timing marks and blank lines are dropped. Unsynced text gives an empty list.
     */
    fun parse(text: String?): List<LyricLine> {
        if (text.isNullOrBlank()) return emptyList()
        val lines = mutableListOf<LyricLine>()
        text.lineSequence().forEach { raw ->
            val stamps = stamp.findAll(raw).toList()
            if (stamps.isEmpty()) return@forEach
            // Only the stamps at the start of the line time it; later ones are word timing.
            val leading = mutableListOf<MatchResult>()
            var end = 0
            for (match in stamps) {
                if (raw.substring(end, match.range.first).isNotBlank()) break
                leading += match
                end = match.range.last + 1
            }
            if (leading.isEmpty()) return@forEach
            val words = raw.substring(end)
                .replace(Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>"""), "")
                .replace(stamp, "")
                .trim()
            if (words.isEmpty()) return@forEach
            leading.forEach { lines += LyricLine(it.toMillis(), words) }
        }
        return lines.sortedBy { it.timeMs }
    }

    /** The index of the line being sung at [positionMs], or -1 before the first. */
    fun currentIndex(lines: List<LyricLine>, positionMs: Long): Int {
        var low = 0
        var high = lines.size - 1
        var found = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                found = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return found
    }

    private fun MatchResult.toMillis(): Long {
        val minutes = groupValues[1].toLong()
        val seconds = groupValues[2].toLong()
        val fraction = groupValues[3]
        val millis = when (fraction.length) {
            0 -> 0L
            1 -> fraction.toLong() * 100
            2 -> fraction.toLong() * 10
            else -> fraction.take(3).toLong()
        }
        return (minutes * 60 + seconds) * 1000 + millis
    }
}
