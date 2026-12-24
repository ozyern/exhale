/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.innertube.models.Album
import com.ozyern.exhale.innertube.models.Artist
import com.ozyern.exhale.innertube.models.SongItem
import java.text.Normalizer
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * JioSaavn as a place songs play from. Two kinds of song come here: one found on JioSaavn itself,
 * whose id is `saavn:<JioSaavn id>` (the way a FLAC-page song is `flac:<address>`), and a YouTube Music
 * song that JioSaavn also has, matched by title, artist and runtime the way the Android app does it.
 */
object SaavnStreams {
    const val ClientName = "JioSaavn"
    private const val Prefix = "saavn:"

    /** Runtimes further apart than this are a different recording (live, extended, a radio edit). */
    private const val DurationSlackSeconds = 8

    private val matched = ConcurrentHashMap<String, JioSaavn.Song>()
    private val misses: MutableSet<String> = Collections.newSetFromMap(ConcurrentHashMap())

    fun isSaavnId(id: String): Boolean = id.startsWith(Prefix)

    fun isSaavnStream(stream: ResolvedStream): Boolean = stream.clientName == ClientName

    fun songFor(song: JioSaavn.Song) = SongItem(
        id = Prefix + song.id,
        title = song.title,
        artists = song.artists.map { Artist(name = it.name, id = null) },
        album = song.album?.let { Album(name = it, id = Prefix + (song.albumId ?: "")) },
        thumbnail = song.image.orEmpty(),
        duration = song.durationSeconds,
        explicit = song.explicit,
    )

    /** The stream of a `saavn:` song. A failure here is the song's own, so there is nothing to fall back to. */
    suspend fun streamFor(id: String): Result<ResolvedStream> = runCatching {
        require(isSaavnId(id)) { "$id is not a JioSaavn song" }
        val song = JioSaavn.song(id.removePrefix(Prefix)) ?: error("JioSaavn no longer has this song")
        resolved(song) ?: error("JioSaavn has no stream for this song in your region")
    }

    /**
     * JioSaavn's copy of a YouTube Music [song], or null when it has none that is clearly the same
     * recording. Asked once per song; a miss is remembered until [forget].
     */
    suspend fun match(song: SongItem): ResolvedStream? {
        if (isSaavnId(song.id) || OpenFlacSongs.isFlacId(song.id) || song.id in misses) return null
        val found = matched[song.id] ?: find(song)?.also { matched[song.id] = it }
        val stream = found?.let(::resolved)
        if (stream == null) misses += song.id
        return stream
    }

    /** The copy played badly: the next try of [songId] goes to the next source. */
    fun reject(songId: String) {
        matched.remove(songId)
        misses += songId
    }

    fun forget(songId: String) {
        matched.remove(songId)
        misses -= songId
    }

    private fun resolved(song: JioSaavn.Song): ResolvedStream? {
        val stream = JioSaavn.stream(song, AppSettings.current.saavnMaxKbps) ?: return null
        val kbps = stream.kbps ?: AppSettings.current.saavnMaxKbps
        return ResolvedStream(
            url = stream.url,
            headers = StreamHeaders(userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64)", origin = null, referer = null),
            // AAC-LC in an MP4, on JioSaavn's CDN.
            mimeType = "audio/mp4; codecs=\"mp4a.40.2\"",
            bitrate = kbps * 1000,
            clientName = ClientName,
            loudnessDb = null,
            sourceLabel = ClientName,
        )
    }

    private suspend fun find(song: SongItem): JioSaavn.Song? {
        val title = song.title.takeIf { it.isNotBlank() } ?: return null
        val artists = song.artists.map { it.name }.filter { it.isNotBlank() }
        val queries = listOfNotNull(
            song.album?.name?.takeIf { it.isNotBlank() }?.let { "$title ${artists.joinToString(" ")} $it" },
            "$title ${artists.joinToString(" ")}",
        ).map { it.trim() }.distinct()
        for (query in queries) {
            val candidates = runCatching { JioSaavn.searchSongs(query) }
                .onFailure { println("Exhale saavn: search failed (${it.message})") }
                .getOrNull() ?: return null
            candidates.firstOrNull { sameRecording(song, it) }?.let {
                println("Exhale saavn: ${song.id} is \"${it.title}\" (${it.id})")
                return it
            }
        }
        return null
    }

    private fun sameRecording(song: SongItem, candidate: JioSaavn.Song): Boolean {
        val wanted = normalize(song.title)
        val found = normalize(candidate.title)
        if (wanted.isEmpty() || found.isEmpty()) return false
        if (wanted != found && !found.startsWith(wanted) && !wanted.startsWith(found)) return false
        // The bracketed extras normalize() drops are where "(Instrumental)" and "(Live)" live: those mark
        // another recording, so both titles have to carry the same ones.
        if (versionWords(song.title) != versionWords(candidate.title)) return false
        val wantedSeconds = song.duration
        val foundSeconds = candidate.durationSeconds
        if (wantedSeconds != null && foundSeconds != null && abs(wantedSeconds - foundSeconds) > DurationSlackSeconds) return false
        val theirs = candidate.artists.map { normalize(it.name) }
        val ours = song.artists.map { normalize(it.name) }.filter { it.isNotEmpty() }
        if (ours.isEmpty() || theirs.isEmpty()) return wantedSeconds != null && foundSeconds != null
        return ours.any { artist -> theirs.any { it == artist || it.contains(artist) || artist.contains(it) } }
    }

    private val VersionWords = setOf(
        "live", "remix", "acoustic", "instrumental", "karaoke", "slowed", "sped", "reverb",
        "nightcore", "cover", "demo", "edit", "unplugged", "orchestral", "piano", "lofi", "8d", "reprise",
    )

    /** The words in a title that make it a different recording from the plain one. */
    private fun versionWords(title: String): Set<String> =
        title.lowercase(Locale.ROOT).split(Regex("""[^\p{L}\p{N}]+""")).filterTo(HashSet()) { it in VersionWords }

    /** Lower case, accents and bracketed extras ("(From …)", "[Remastered]") gone, punctuation as spaces. */
    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("""[(\[].*?[)\]]"""), " ")
            .replace(Regex("""\s+-\s+.*$"""), " ")
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
}
