/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.desktop.player

import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.openflac.OpenFlac
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap

/**
 * A song's FLAC copy on the Internet Archive (and the other free catalogues [OpenFlac] reads), as the
 * Android app's ArchiveFlac finds and keeps it.
 *
 * The search is made from the song's own details (title, artist, length); a copy found is remembered
 * on this PC, so the next play needs no search; a search that runs out of time is left to finish in
 * the background, so the play after that has its answer; and a copy that will not play is retried
 * once through archive.org before the song falls back, for as long as it stays on, to its other
 * sources.
 */
object ArchiveCopies {
    private const val LOOKUP_TIMEOUT_MS = 10_000L

    // Short: a search that hit a slow or dropped connection comes back empty just like one that
    // found nothing.
    private const val MISS_RETRY_MS = 5 * 60 * 1000L

    data class Copy(val url: String, val sampleRate: Int?, val bitDepth: Int?)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val found = ConcurrentHashMap<String, Copy>()
    private val missAt = ConcurrentHashMap<String, Long>()
    private val rejected = ConcurrentHashMap.newKeySet<String>()
    private val retried = ConcurrentHashMap.newKeySet<String>()
    private val lookups = ConcurrentHashMap<String, Deferred<Copy?>>()

    private val copies by lazy { PropertiesStore(File(DesktopPrefs.dataDir, "flac_copies.properties")) }

    /** Told the song's id when a search finds its copy after the song may already have started lossy. */
    @Volatile var onCopyFound: ((songId: String) -> Unit)? = null

    /** Once at start-up: the uploads each artist was found in are kept across launches, as on Android. */
    fun init() {
        OpenFlac.itemMemory = ItemMemory(PropertiesStore(File(DesktopPrefs.dataDir, "flac_items.properties")))
        OpenFlac.log = { message, error -> println("Exhale archive: $message — ${error.message}") }
    }

    /** The copy already known for [songId], without searching. */
    fun known(songId: String): Copy? {
        if (songId in rejected) return null
        found[songId]?.let { return it }
        val stored = copies.get(songId)?.takeIf { it.isNotBlank() } ?: return null
        val parts = stored.split('\t')
        return Copy(OpenFlac.canonicalUrl(parts[0]), parts.getOrNull(1)?.toIntOrNull(), parts.getOrNull(2)?.toIntOrNull())
            .also { found[songId] = it }
    }

    /**
     * The copy for [song], searching for it if it has not been looked for lately. Waits up to
     * [LOOKUP_TIMEOUT_MS]; past that the search carries on, so its answer is there the next time.
     */
    suspend fun find(song: SongItem, artist: String = song.artists.firstOrNull { it.name.isNotBlank() }?.name.orEmpty()): Copy? {
        val id = song.id
        if (id in rejected) return null
        known(id)?.let { return it }
        missAt[id]?.let { at -> if (System.currentTimeMillis() - at < MISS_RETRY_MS) return null }
        if (artist.isBlank() || song.title.isBlank()) return null
        val search = lookups.getOrPut(id) {
            scope.async {
                try {
                    // Songs from search and feeds carry no length, and the match needs one: YouTube's
                    // queue is asked for it, three seconds at most, rather than the song being skipped.
                    val seconds = song.duration?.takeIf { it > 0 }
                        ?: withTimeoutOrNull(3_000) {
                            com.ozyern.exhale.innertube.YouTube.queue(listOf(id)).getOrNull()?.firstOrNull()?.duration
                        }?.takeIf { it > 0 }
                    if (seconds == null) {
                        println("Exhale archive: not searched for $id, no length for \"${song.title}\"")
                        missAt[id] = System.currentTimeMillis()
                        return@async null
                    }
                    val track = runCatching { OpenFlac.findCopy(song.title, artist, seconds, song.album?.name) }
                        .onFailure { println("Exhale archive: search failed for ${song.title} — ${it.message}") }
                        .getOrNull()
                    if (track == null) {
                        missAt[id] = System.currentTimeMillis()
                        println("Exhale archive: no FLAC copy of \"${song.title}\" by $artist")
                        null
                    } else {
                        println("Exhale archive: FLAC copy of \"${song.title}\": ${track.url}")
                        Copy(track.url, track.sampleRate, track.bitDepth).also { copy ->
                            found[id] = copy
                            missAt.remove(id)
                            copies.put(id, listOf(copy.url, copy.sampleRate ?: "", copy.bitDepth ?: "").joinToString("\t"))
                            runCatching { onCopyFound?.invoke(id) }
                        }
                    }
                } finally {
                    lookups.remove(id)
                }
            }
        }
        return withTimeoutOrNull(LOOKUP_TIMEOUT_MS) { search.await() }
    }

    fun isCopyUrl(songId: String, url: String?): Boolean =
        url != null && found[songId]?.url?.let { OpenFlac.canonicalUrl(it) == OpenFlac.canonicalUrl(url) } == true

    /**
     * The copy failed for the first time while this song is on: the item server it was read from is
     * forgotten, so the next try goes through archive.org, which redirects to wherever the file is
     * now. True when that retry is worth making; false once it has been made.
     */
    fun retryThroughArchive(songId: String): Boolean {
        val copy = known(songId) ?: return false
        if (!retried.add(songId)) return false
        OpenFlac.forgetServerFor(copy.url)
        return true
    }

    /**
     * The copy would not play: the song goes to its other sources while it stays on. The copy stays
     * remembered; a failure is far more often a bad moment on the network than a missing file.
     */
    fun reject(songId: String) {
        found[songId]?.let { OpenFlac.forgetServerFor(it.url) }
        rejected.add(songId)
    }

    /** The song has moved on: its next play tries the copy again. */
    fun forgive(songId: String) {
        rejected.remove(songId)
        retried.remove(songId)
    }

    /** The uploads an artist's songs were found in, kept across launches (see [OpenFlac.ItemMemory]). */
    private class ItemMemory(private val store: PropertiesStore) : OpenFlac.ItemMemory {
        private fun read(artist: String): List<String> =
            store.get(artist)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()

        override fun itemsFor(artist: String): List<String> = read(artist)

        @Synchronized
        override fun remember(artist: String, identifier: String) {
            val known = read(artist)
            if (known.firstOrNull() == identifier) return
            store.put(artist, (listOf(identifier) + (known - identifier)).take(MAX_ITEMS_PER_ARTIST).joinToString("\n"))
        }

        @Synchronized
        override fun forget(artist: String, identifier: String) {
            val left = read(artist) - identifier
            store.put(artist, left.takeIf { it.isNotEmpty() }?.joinToString("\n"))
        }

        private companion object {
            const val MAX_ITEMS_PER_ARTIST = 12
        }
    }

    /** A small key-value file beside the settings, written whole and swapped in. */
    private class PropertiesStore(private val file: File) {
        private val props = Properties().apply {
            runCatching { if (file.exists()) file.inputStream().use(::load) }
        }

        fun get(key: String): String? = props.getProperty(key)

        @Synchronized
        fun put(key: String, value: String?) {
            if (value == null) props.remove(key) else {
                if (props.size > MAX_ENTRIES && !props.containsKey(key)) props.clear()
                props.setProperty(key, value)
            }
            runCatching {
                file.parentFile.mkdirs()
                val next = File(file.parentFile, file.name + ".tmp")
                next.outputStream().use { props.store(it, "Exhale") }
                java.nio.file.Files.move(next.toPath(), file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            }
        }

        private companion object {
            const val MAX_ENTRIES = 5_000
        }
    }
}
