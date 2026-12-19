/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * JioSaavn's own web API (www.jiosaavn.com/api.php), the one its site and apps call, as the Android
 * app's SaavnService reads it: every call is `__call=<method>` with JSON back.
 *
 * Two things about it are not obvious. A song's stream address comes DES-encrypted under a fixed key
 * the site's player ships with, and decrypts to an AAC-in-MP4 URL on its CDN whose name carries the
 * bitrate (`…_96.mp4`, `…_160.mp4`, `…_320.mp4`); asking for `_320` returns 320 kbps only when the
 * catalogue says the track has it (`320kbps: "true"`), so that flag decides, never the rename alone.
 * And images come at 150×150 or 50×50, while the CDN holds every size under the same name.
 */
object JioSaavn {
    private const val Api = "https://www.jiosaavn.com/api.php"

    /** The key the site's player decrypts `encrypted_media_url` with; DES/ECB, PKCS#5 padding. */
    private const val MediaKey = "38346591"

    private val Rung = Regex("""_(12|48|96|160|320)\.(mp4|m4a|aac|mp3)$""")
    private val ImageSize = Regex("""(\d{2,3})x\1(?=\.(jpg|jpeg|png|webp)$)""")
    private const val ArtworkSize = "500x500"

    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .callTimeout(8, TimeUnit.SECONDS)
        .build()

    data class Artist(val id: String, val name: String, val image: String?)

    data class Song(
        val id: String,
        val title: String,
        val artists: List<Artist>,
        val album: String?,
        val albumId: String?,
        val durationSeconds: Int?,
        val image: String?,
        val year: String?,
        val explicit: Boolean,
        /** Still encrypted; [stream] decrypts it when the song is played. */
        val encryptedMediaUrl: String,
        val has320: Boolean,
    )

    data class Album(val id: String, val title: String, val artists: String, val image: String?, val year: String?, val songCount: Int?)

    data class Playlist(val id: String, val title: String, val subtitle: String, val image: String?, val songCount: Int?)

    data class Collection(val id: String, val title: String, val subtitle: String, val image: String?, val songs: List<Song>)

    data class SearchResults(
        val songs: List<Song>,
        val albums: List<Album>,
        val playlists: List<Playlist>,
        val artists: List<Artist>,
    )

    /** A CDN address and the bitrate it really delivers; null kbps when the name carries none. */
    data class Stream(val url: String, val kbps: Int?)

    class SaavnException(message: String, cause: Throwable? = null) : IOException(message, cause)

    suspend fun searchSongs(query: String, limit: Int = 20): List<Song> =
        call("search.getResults", "q" to query, "p" to "1", "n" to limit.toString())
            .optJSONArray("results").objects().mapNotNull(::song)

    suspend fun searchAlbums(query: String, limit: Int = 12): List<Album> =
        call("search.getAlbumResults", "q" to query, "p" to "1", "n" to limit.toString())
            .optJSONArray("results").objects().mapNotNull(::album)

    suspend fun searchPlaylists(query: String, limit: Int = 12): List<Playlist> =
        call("search.getPlaylistResults", "q" to query, "p" to "1", "n" to limit.toString())
            .optJSONArray("results").objects().mapNotNull(::playlist)

    suspend fun searchArtists(query: String, limit: Int = 12): List<Artist> =
        call("search.getArtistResults", "q" to query, "p" to "1", "n" to limit.toString())
            .optJSONArray("results").objects().mapNotNull(::artist)

    /** Songs, albums, playlists and artists for [query], each kind asked at once; a kind that fails is just empty. */
    suspend fun search(query: String): SearchResults = coroutineScope {
        val songs = async { runCatching { searchSongs(query) }.getOrDefault(emptyList()) }
        val albums = async { runCatching { searchAlbums(query) }.getOrDefault(emptyList()) }
        val playlists = async { runCatching { searchPlaylists(query) }.getOrDefault(emptyList()) }
        val artists = async { runCatching { searchArtists(query) }.getOrDefault(emptyList()) }
        SearchResults(songs.await(), albums.await(), playlists.await(), artists.await())
    }

    suspend fun song(id: String): Song? {
        val root = call("song.getDetails", "pids" to id)
        // Keyed by id in some replies, a `songs` array in others.
        val item = root.optJSONArray("songs")?.optJSONObject(0) ?: root.optJSONObject(id)
        return item?.let(::song)
    }

    suspend fun album(id: String): Collection? {
        val root = call("content.getAlbumDetails", "albumid" to id)
        if (root.optString("id").isBlank()) return null
        return Collection(
            id = root.optString("id"),
            title = text(root.optString("title")),
            subtitle = text(root.optString("subtitle")),
            image = artwork(root.optString("image")),
            songs = root.optJSONArray("list").objects().mapNotNull(::song),
        )
    }

    suspend fun playlist(id: String): Collection? {
        val root = call("playlist.getDetails", "listid" to id, "n" to "100", "p" to "1")
        if (root.optString("id").isBlank()) return null
        return Collection(
            id = root.optString("id"),
            title = text(root.optString("title")),
            subtitle = text(root.optString("subtitle")),
            image = artwork(root.optString("image")),
            songs = root.optJSONArray("list").objects().mapNotNull(::song),
        )
    }

    suspend fun artistTopSongs(id: String): List<Song> =
        call("artist.getArtistPageDetails", "artistId" to id, "n_song" to "30", "n_album" to "0")
            .optJSONArray("topSongs").objects().mapNotNull(::song)

    /**
     * The stream for [song] at its best rung up to [maxKbps]. Null when the catalogue holds no stream
     * for it (a regional or withdrawn track), which callers treat as "not on JioSaavn".
     */
    fun stream(song: Song, maxKbps: Int = 320): Stream? {
        val url = decrypt(song.encryptedMediaUrl) ?: return null
        val rung = Rung.find(url) ?: return Stream(url, null)
        val offered = rung.groupValues[1].toInt()
        // 320 only where the catalogue says it exists: asked for anyway, the CDN returns nothing.
        val kbps = when {
            song.has320 && maxKbps >= 320 -> 320
            offered <= maxKbps -> offered
            else -> 96
        }
        return Stream(url.replaceRange(rung.range, "_$kbps.${rung.groupValues[2]}"), kbps)
    }

    internal fun decrypt(encrypted: String): String? {
        if (encrypted.isBlank()) return null
        return runCatching {
            val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(MediaKey.toByteArray(Charsets.US_ASCII), "DES"))
            String(cipher.doFinal(Base64.getMimeDecoder().decode(encrypted)), Charsets.UTF_8).trim()
        }.onFailure { println("Exhale saavn: couldn't decrypt a media URL (${it.message})") }
            .getOrNull()
            ?.takeIf { it.startsWith("http") }
            // The CDN answers on https as well; some catalogue entries still name http.
            ?.replaceFirst("http://", "https://")
    }

    private suspend fun call(method: String, vararg params: Pair<String, String>): JSONObject = withContext(Dispatchers.IO) {
        val url = Api.toHttpUrl().newBuilder()
            .addQueryParameter("__call", method)
            .addQueryParameter("_format", "json")
            .addQueryParameter("_marker", "0")
            .addQueryParameter("api_version", "4")
            .addQueryParameter("ctx", "web6dot0")
            .apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/134.0.0.0 Safari/537.36")
            // Explicit tracks are left out of results without it.
            .header("Cookie", "explicit_content=1")
            .build()
        try {
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw SaavnException("$method answered HTTP ${response.code}")
                val body = response.body.string()
                // Errors come back as 200 with an object holding only `error`.
                JSONObject(body).also { json ->
                    json.optJSONObject("error")?.let { throw SaavnException("$method: ${it.optString("msg", it.toString())}") }
                }
            }
        } catch (e: SaavnException) {
            throw e
        } catch (e: Exception) {
            throw SaavnException("$method failed: ${e.message}", e)
        }
    }

    private fun song(json: JSONObject): Song? {
        if (json.optString("type", "song") != "song") return null
        val info = json.optJSONObject("more_info") ?: return null
        val id = json.optString("id").takeIf { it.isNotBlank() } ?: return null
        val encrypted = info.optString("encrypted_media_url")
        if (encrypted.isBlank()) return null
        return Song(
            id = id,
            title = text(json.optString("title")),
            artists = info.optJSONObject("artistMap")?.optJSONArray("primary_artists").objects().mapNotNull(::artist),
            album = info.optString("album").takeIf { it.isNotBlank() }?.let(::text),
            albumId = info.optString("album_id").takeIf { it.isNotBlank() },
            durationSeconds = info.optString("duration").toIntOrNull(),
            image = artwork(json.optString("image")),
            year = json.optString("year").takeIf { it.isNotBlank() },
            explicit = json.optString("explicit_content") == "1",
            encryptedMediaUrl = encrypted,
            has320 = info.optString("320kbps").equals("true", ignoreCase = true),
        )
    }

    private fun album(json: JSONObject): Album? {
        val id = json.optString("id").takeIf { it.isNotBlank() } ?: return null
        val info = json.optJSONObject("more_info")
        return Album(
            id = id,
            title = text(json.optString("title")),
            artists = text(json.optString("subtitle")),
            image = artwork(json.optString("image")),
            year = json.optString("year").takeIf { it.isNotBlank() },
            songCount = info?.optString("song_count")?.toIntOrNull(),
        )
    }

    private fun playlist(json: JSONObject): Playlist? {
        val id = json.optString("id").takeIf { it.isNotBlank() } ?: return null
        return Playlist(
            id = id,
            title = text(json.optString("title")),
            subtitle = text(json.optString("subtitle")),
            image = artwork(json.optString("image")),
            songCount = json.optJSONObject("more_info")?.optString("song_count")?.toIntOrNull(),
        )
    }

    private fun artist(json: JSONObject): Artist? {
        val id = json.optString("id").takeIf { it.isNotBlank() } ?: return null
        val name = json.optString("name").ifBlank { json.optString("title") }.takeIf { it.isNotBlank() } ?: return null
        return Artist(id, text(name), artwork(json.optString("image")))
    }

    /** The same image at [ArtworkSize]; the API only names thumbnails. */
    internal fun artwork(url: String?): String? =
        url?.takeIf { it.startsWith("http") }?.replace(ImageSize, ArtworkSize)?.replaceFirst("http://", "https://")

    /** Titles come HTML-escaped (`&amp;`, `&quot;`, `&#039;`). */
    private fun text(value: String): String = org.jsoup.parser.Parser.unescapeEntities(value, false)

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else List(length()) { optJSONObject(it) }.filterNotNull()
}
