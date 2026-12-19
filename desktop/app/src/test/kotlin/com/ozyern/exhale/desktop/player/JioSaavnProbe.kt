/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/** JioSaavn live: every kind of search, details, and a 320 kbps stream the CDN really serves. EXHALE_SMOKE=1 to run. */
class JioSaavnProbe {
    @Test
    fun searchDetailsAndStream() = runBlocking {
        assumeTrue("set EXHALE_SMOKE=1 to run", System.getenv("EXHALE_SMOKE") == "1")
        val results = JioSaavn.search("Kesariya Arijit Singh")
        println("SAAVN: ${results.songs.size} songs, ${results.albums.size} albums, ${results.playlists.size} playlists, ${results.artists.size} artists")
        val song = results.songs.first()
        println("SAAVN: top song ${song.title} by ${song.artists.joinToString { it.name }} (${song.durationSeconds} s, 320=${song.has320}) art=${song.image}")
        assertTrue(results.songs.isNotEmpty() && results.albums.isNotEmpty() && results.playlists.isNotEmpty() && results.artists.isNotEmpty())
        assertTrue("artwork wasn't upscaled", song.image!!.contains("500x500"))

        val stream = JioSaavn.stream(song)
        assertNotNull(stream)
        println("SAAVN: stream ${stream!!.kbps} kbps ${stream.url.substringBefore('?').takeLast(40)}")
        val head = OkHttpClient().newCall(Request.Builder().url(stream.url).header("Range", "bytes=0-1023").build()).execute()
        head.use {
            println("SAAVN: CDN answered ${it.code} ${it.header("Content-Type")} ${it.header("Content-Range")}")
            assertTrue(it.code == 206 || it.code == 200)
        }
        if (song.has320) assertEquals(320, stream.kbps)

        val album = JioSaavn.album(song.albumId!!)
        println("SAAVN: album ${album?.title} with ${album?.songs?.size} songs")
        assertTrue(album!!.songs.isNotEmpty())
        val playlist = JioSaavn.playlist(results.playlists.first().id)
        println("SAAVN: playlist ${playlist?.title} with ${playlist?.songs?.size} songs")
        assertTrue(playlist!!.songs.isNotEmpty())
        val top = JioSaavn.artistTopSongs(results.artists.first().id)
        println("SAAVN: ${results.artists.first().name} top songs ${top.size}")
        assertNotNull(JioSaavn.song(song.id))
    }
}
