/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.connect

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import kotlin.math.abs

/**
 * Keeps likes and listening history the same on the phone and the PC.
 *
 * Each app tells this what its own library looks like now ([localLikes], [localPlays]); it works out
 * what changed since last time, timestamps it, and hands back the changes to send. What arrives from
 * the other side goes through [merge], which says what to change locally. The rule is simple and the
 * same on both sides: for each song, the newest like-or-unlike wins. Likes made before pairing carry
 * time 0 and are only ever added together, so pairing never deletes anything from either library.
 *
 * Nothing here touches an app's own storage: it keeps its own small ledger in [directory], which is
 * how a change made while the two were apart is still told to the other side when they meet again.
 */
class LibrarySync(directory: File) {
    @Serializable
    private data class Ledger(
        val seeded: Boolean = false,
        val likes: Map<String, LikeEntry> = emptyMap(),
        val plays: List<PlayEntry> = emptyList(),
        /** True once this side's history from before pairing has been added to [plays]. */
        val playsSeeded: Boolean = false,
    )

    /** What to do locally after hearing from the other side. */
    data class Merge(val like: List<ConnectTrack>, val unlike: List<String>, val plays: List<PlayEntry>) {
        val isEmpty: Boolean get() = like.isEmpty() && unlike.isEmpty() && plays.isEmpty()
    }

    private val file = File(directory, "library-sync.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()
    private var ledger: Ledger = runCatching { json.decodeFromString(Ledger.serializer(), file.readText()) }.getOrNull() ?: Ledger()

    /**
     * The app's liked songs right now. Returns what changed since the last call, to send across.
     * The first call ever records them all as liked-before-pairing.
     */
    fun localLikes(current: List<ConnectTrack>, nowMs: Long = System.currentTimeMillis()): List<LikeEntry> = synchronized(lock) {
        repairFrom(current)
        val byId = current.map(::filled).associateBy { it.id }
        val changes = mutableListOf<LikeEntry>()
        val likes = ledger.likes.toMutableMap()
        if (!ledger.seeded) {
            current.forEach { track -> LikeEntry(track, liked = true, atMs = 0).also { likes[track.id] = it; changes += it } }
        } else {
            for ((id, track) in byId) {
                if (likes[id]?.liked != true) LikeEntry(track, liked = true, atMs = nowMs).also { likes[id] = it; changes += it }
            }
            for ((id, entry) in ledger.likes) {
                if (entry.liked && id !in byId) LikeEntry(entry.track, liked = false, atMs = nowMs).also { likes[id] = it; changes += it }
            }
        }
        if (changes.isNotEmpty() || !ledger.seeded) {
            ledger = ledger.copy(seeded = true, likes = likes)
            save()
        }
        changes
    }

    /**
     * Once: this side's listening history from before pairing (or before plays were shared in
     * full), so both sides' listening time adds up to the same. Returns what to send; nothing after
     * the first call. [history] is read only on that first call.
     */
    /** True until [seedPlays] has run: an app reads its history only while this holds. */
    val needsPlaySeed: Boolean get() = synchronized(lock) { !ledger.playsSeeded }

    fun seedPlays(history: () -> List<PlayEntry>): List<PlayEntry> = synchronized(lock) {
        if (ledger.playsSeeded) return@synchronized emptyList()
        val known = knownPlays()
        val fresh = history().filterNot { known.has(it) }.map { it.copy(track = filled(it.track)) }
        ledger = ledger.copy(
            playsSeeded = true,
            plays = (ledger.plays + fresh).sortedByDescending { it.atMs }.take(MAX_PLAYS),
        )
        save()
        fresh
    }

    /** Songs played here, newest first or not. Returns the ones not yet told to the other side. */
    fun localPlays(recent: List<PlayEntry>): List<PlayEntry> = synchronized(lock) {
        repairFrom(recent.map { it.track })
        val known = knownPlays()
        val fresh = recent.filterNot { known.has(it) }.map { it.copy(track = filled(it.track)) }
        if (fresh.isNotEmpty()) {
            ledger = ledger.copy(plays = (ledger.plays + fresh).sortedByDescending { it.atMs }.take(MAX_PLAYS))
            save()
        }
        fresh
    }

    /** Every play known on either side since pairing, newest first: for an app to order its history by. */
    fun recentPlays(): List<PlayEntry> = synchronized(lock) { ledger.plays }

    /**
     * The whole picture, sent every time a link opens: every like and unlike, and every play the
     * ledger holds, so whatever either side played while they were apart reaches the other (the
     * other side drops what it already has).
     */
    fun snapshot(): ConnectMessage.Library = synchronized(lock) {
        ConnectMessage.Library(likes = ledger.likes.values.toList(), plays = ledger.plays, full = true)
    }

    /** What the other side sent; returns what to change here so both libraries agree. */
    fun merge(incoming: ConnectMessage.Library): Merge = synchronized(lock) {
        repairFrom(incoming.likes.map { it.track } + incoming.plays.map { it.track })
        val remote = incoming.copy(
            likes = incoming.likes.map { it.copy(track = filled(it.track)) },
            plays = incoming.plays.map { it.copy(track = filled(it.track)) },
        )
        val likes = ledger.likes.toMutableMap()
        val like = mutableListOf<ConnectTrack>()
        val unlike = mutableListOf<String>()
        for (entry in remote.likes) {
            val mine = likes[entry.track.id]
            val adopt = mine == null || entry.atMs > mine.atMs || (entry.atMs == mine.atMs && entry.liked && !mine.liked)
            if (!adopt) continue
            likes[entry.track.id] = entry
            if (entry.liked && mine?.liked != true) like += entry.track
            if (!entry.liked && mine?.liked == true) unlike += entry.track.id
        }
        val known = knownPlays()
        val plays = remote.plays.filterNot { known.has(it) }.distinctBy { it.track.id to it.atMs / SAME_PLAY_MS }
        ledger = ledger.copy(
            seeded = true,
            likes = likes,
            plays = (ledger.plays + plays).sortedByDescending { it.atMs }.take(MAX_PLAYS),
        )
        save()
        Merge(like, unlike, plays)
    }

    /**
     * The fullest record of song [id] either side has told this ledger: its artists, album and
     * artwork. For an app to mend its own copy of a song that lost them.
     */
    fun bestTrack(id: String): ConnectTrack? = synchronized(lock) {
        (ledger.likes[id]?.track?.let(::listOf).orEmpty() + ledger.plays.filter { it.track.id == id }.map { it.track })
            .maxByOrNull(::richness)
    }

    /** How much a record says: a record with its artists always beats one without. */
    private fun richness(track: ConnectTrack): Int =
        (if (track.artists.isNotBlank()) 4 else 0) + (if (!track.artworkUrl.isNullOrBlank()) 2 else 0) + (if (!track.album.isNullOrBlank()) 1 else 0)

    /**
     * [track] with whatever it is missing (artists above all) taken from the ledger's record of the
     * same song. One side sending a song with no artists named used to blank them on both.
     */
    private fun filled(track: ConnectTrack): ConnectTrack {
        if (track.artists.isNotBlank() && !track.artworkUrl.isNullOrBlank() && !track.album.isNullOrBlank()) return track
        val known = (ledger.likes[track.id]?.track?.let(::listOf).orEmpty() + ledger.plays.filter { it.track.id == track.id }.map { it.track })
            .maxByOrNull(::richness) ?: return track
        return track.copy(
            artists = track.artists.ifBlank { known.artists },
            artworkUrl = track.artworkUrl?.takeIf { it.isNotBlank() } ?: known.artworkUrl,
            album = track.album?.takeIf { it.isNotBlank() } ?: known.album,
        )
    }

    /** Mends the ledger's records that lost their artists, from [tracks] that still have them. */
    private fun repairFrom(tracks: List<ConnectTrack>) {
        val named = tracks.filter { it.artists.isNotBlank() }.associateBy { it.id }
        if (named.isEmpty()) return
        var changed = false
        val likes = ledger.likes.mapValues { (id, entry) ->
            val fix = named[id]
            if (fix != null && entry.track.artists.isBlank()) { changed = true; entry.copy(track = entry.track.copy(artists = fix.artists)) } else entry
        }
        val plays = ledger.plays.map { play ->
            val fix = named[play.track.id]
            if (fix != null && play.track.artists.isBlank()) { changed = true; play.copy(track = play.track.copy(artists = fix.artists)) } else play
        }
        if (changed) {
            ledger = ledger.copy(likes = likes, plays = plays)
            save()
        }
    }

    /**
     * The ledger's plays by song, to tell a play told twice: the same song within a minute of a play
     * already here is that play. Indexed so a whole history merges in one pass.
     */
    private class KnownPlays(plays: List<PlayEntry>) {
        private val bySong: Map<String, List<Long>> = plays.groupBy({ it.track.id }, { it.atMs })
        fun has(play: PlayEntry): Boolean =
            bySong[play.track.id]?.any { abs(it - play.atMs) < SAME_PLAY_MS } == true
    }

    private fun knownPlays() = KnownPlays(ledger.plays)

    private fun save() {
        runCatching {
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "${file.name}.tmp")
            temp.writeText(json.encodeToString(Ledger.serializer(), ledger))
            if (!temp.renameTo(file)) {
                file.delete()
                temp.renameTo(file)
            }
        }
    }

    private companion object {
        /** About a year and a half of heavy listening. */
        const val MAX_PLAYS = 20_000
        const val SAME_PLAY_MS = 60_000L
    }
}
