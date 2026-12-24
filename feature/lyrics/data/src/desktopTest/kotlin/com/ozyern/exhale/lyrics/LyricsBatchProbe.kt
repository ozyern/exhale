package com.ozyern.exhale.lyrics

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.time.TimeSource

/** Asks every source for a mixed batch of songs. EXHALE_SMOKE=1 to run; it goes to the network. */
class LyricsBatchProbe {
    private val songs = listOf(
        LyricsRequest("kIft-LUHHVA", "Espresso", "Sabrina Carpenter", 176, "Short n' Sweet"),
        LyricsRequest("", "Don’t Stop Me Now", "Queen", 209, "Jazz"),
        LyricsRequest("", "Levitating (The Blessed Madonna Remix) [feat. Madonna and Missy Elliott]", "Dua Lipa", 251),
        LyricsRequest("NJAv_7lHUIU", "Kesariya (From \"Brahmastra\")", "Arijit Singh", 269),
        LyricsRequest("", "Tum Hi Ho", "Mithoon, Arijit Singh", 262, "Aashiqui 2"),
        LyricsRequest("", "Naatu Naatu", "Rahul Sipligunj, Kaala Bhairava", 215, "RRR"),
        LyricsRequest("", "Excuses", "AP Dhillon, Gurinder Gill, Intense", 176),
        LyricsRequest("", "Creep (Acoustic)", "Radiohead", 258),
    )

    @Test
    fun batch() = runBlocking {
        if (System.getenv("EXHALE_SMOKE") != "1") return@runBlocking
        LyricsMatch.onMatch = { source, hit, score ->
            println("MATCH $source $score ${hit.title} | ${hit.artist} | ${hit.durationSec}")
        }
        val lanes = Semaphore(12)
        val asked = songs.map { song ->
            song to SyncedLyricsProviders.all.filterNot { it.requiresVideoId && song.id.isEmpty() }
                .map { source -> async { lanes.withPermit { ask(source, song) } } }
        }
        for ((song, answers) in asked) {
            println("SONG ${song.title} | ${song.artist} | ${song.durationSec}")
            answers.awaitAll().forEach(::println)
        }
    }

    private suspend fun ask(source: LyricsProvider, song: LyricsRequest): String {
        val start = TimeSource.Monotonic.markNow()
        val found = withTimeoutOrNull(4_000) { source.getLyrics(song.id, song.title, song.artist, song.durationSec, song.album) }
        val took = start.elapsedNow().inWholeMilliseconds
        val words = found?.getOrNull()
        val first = words?.lineSequence()?.map { it.replace(TAGS, "").trim() }?.firstOrNull { it.isNotBlank() }
        return "ASK ${source.id.padEnd(20)} ${took.toString().padStart(5)} ms  " + when {
            found == null -> "timeout"
            words == null -> "none"
            else -> "${LyricsSyncLevel.detect(words)}  ${first?.take(50)}"
        }
    }

    private companion object {
        val TAGS = Regex("[\\[<{][^\\]>}]*[\\]>}]")
    }
}
