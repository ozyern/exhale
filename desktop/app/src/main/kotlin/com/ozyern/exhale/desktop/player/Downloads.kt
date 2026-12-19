/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.ozyern.exhale.desktop.data.AudioTags
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.SongTags
import com.ozyern.exhale.desktop.ui.resizedThumbnail
import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.Album
import com.ozyern.exhale.innertube.models.Artist
import com.ozyern.exhale.innertube.models.SongItem
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
enum class DownloadState { WAITING, RUNNING, DONE, FAILED }

@Serializable
data class Download(
    val id: String,
    val title: String,
    /** Each artist's name and, where there is one, their page. */
    val artists: List<Pair<String, String?>>,
    val album: String? = null,
    val albumId: String? = null,
    val thumbnail: String,
    val duration: Int? = null,
    val state: DownloadState = DownloadState.WAITING,
    val file: String? = null,
    /** Which copy the half-finished file on disk is of; another one can't carry on from it. */
    val copy: String? = null,
    val bytes: Long = 0,
    val mimeType: String = "",
    val bitrate: Int = 0,
    val sampleRate: Int? = null,
    val bitDepth: Int? = null,
    val lossless: Boolean = false,
    val source: String? = null,
    val loudnessDb: Double? = null,
    val error: String? = null,
) {
    fun song() = SongItem(
        id = id,
        title = title,
        artists = artists.map { (name, page) -> Artist(name = name, id = page) },
        album = if (album != null && albumId != null) Album(name = album, id = albumId) else null,
        duration = duration,
        thumbnail = thumbnail,
    )
}

/**
 * Songs kept on this PC, in Music\Exhale with their tags and covers in them. The list is written to
 * disk at every change and the sound as it arrives, so Exhale closing, or the power going, costs at
 * most the last piece: a download carries on from where its file stops.
 */
object Downloads {
    private const val PieceBytes = 4L shl 20
    private const val Tries = 4
    private const val FirstWaitMs = 2_000L

    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val index = File(DesktopPrefs.dataDir, "downloads.json")
    private val parts = File(DesktopPrefs.dataDir, "downloads-partial")

    private val _all = MutableStateFlow(read())

    /** Newest first. */
    val all = _all.asStateFlow()

    private val _progress = MutableStateFlow<Pair<String, Float>?>(null)

    /** The song arriving now and how much of it is here, 0..1. */
    val progress = _progress.asStateFlow()

    private var running: Job? = null

    val folder: File
        get() = File(DesktopPrefs.raw("download_folder")?.takeIf { it.isNotBlank() } ?: File(System.getProperty("user.home"), "Music\\Exhale").path)

    private fun http() = OkHttpClient.Builder().dns(IpFamily).proxy(YouTube.proxy).connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

    /** Takes songs waiting since last time, or added from now on, one after another. */
    fun start() {
        scope.launch {
            all.map { list -> list.lastOrNull { it.state == DownloadState.WAITING }?.id }.distinctUntilChanged().filterNotNull().collect { id ->
                val job = scope.launch { fetch(id) }
                running = job
                job.join()
                _progress.value = null
            }
        }
    }

    fun find(id: String): Download? = _all.value.firstOrNull { it.id == id }

    fun add(songs: List<SongItem>) {
        val fresh = songs.filter { song -> !OpenFlacSongs.isFlacId(song.id) && find(song.id)?.state.let { it == null || it == DownloadState.FAILED } }
        if (fresh.isEmpty()) return
        change { list ->
            val ids = fresh.map { it.id }.toSet()
            val kept = list.associateBy { it.id }
            fresh.asReversed().map { song ->
                // A failed one keeps what it had already fetched.
                kept[song.id]?.copy(state = DownloadState.WAITING, error = null) ?: Download(
                    id = song.id,
                    title = song.title,
                    artists = song.artists.map { it.name to it.id },
                    album = song.album?.name,
                    albumId = song.album?.id,
                    thumbnail = song.thumbnail,
                    duration = song.duration,
                )
            } + list.filterNot { it.id in ids }
        }
    }

    /** Takes [id] off this PC, or out of the queue. */
    fun remove(id: String) {
        val gone = find(id) ?: return
        if (_progress.value?.first == id || gone.state == DownloadState.RUNNING) running?.cancel()
        change { list -> list.filterNot { it.id == id } }
        scope.launch {
            running?.takeIf { it.isCancelled }?.join()
            partOf(id).delete()
            gone.file?.let { File(it).delete() }
        }
    }

    /** The song's own file, when it is here. */
    fun streamFor(id: String): ResolvedStream? {
        val here = find(id)?.takeIf { it.state == DownloadState.DONE } ?: return null
        val file = here.file?.let(::File)?.takeIf { it.isFile } ?: return null
        return ResolvedStream(
            url = file.path,
            headers = StreamHeaders(userAgent = "Exhale", origin = null, referer = null),
            mimeType = here.mimeType,
            bitrate = here.bitrate,
            clientName = "Downloads",
            loudnessDb = here.loudnessDb,
            sampleRate = here.sampleRate,
            bitDepth = here.bitDepth,
            lossless = here.lossless,
            sourceLabel = "Downloaded",
        )
    }

    /** The file for [id] wouldn't play: it is streamed instead, and can be downloaded afresh. */
    fun reject(id: String): Boolean {
        if (streamFor(id) == null) return false
        change { list -> list.map { if (it.id == id) it.copy(state = DownloadState.FAILED, error = "The file wouldn't play") else it } }
        return true
    }

    private suspend fun fetch(id: String) {
        val song = find(id)?.song() ?: return
        edit(id) { it.copy(state = DownloadState.RUNNING) }
        _progress.value = id to 0f
        var failure: Throwable? = null
        for (attempt in 0 until Tries) {
            if (attempt > 0) {
                delay(FirstWaitMs shl attempt)
                StreamResolver.forget(id)
            }
            failure = try {
                val stream = SongSources.choose(song).getOrThrow().takeUnless { it.isPlaylist() } ?: StreamResolver.resolve(id).getOrThrow()
                receive(id, stream)
                finish(id, song, stream)
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e
            }
            StreamLog.add("Exhale download: $id, try ${attempt + 1} — ${failure?.message}")
        }
        edit(id) { it.copy(state = DownloadState.FAILED, error = failure?.let { e -> if (e is IOException) "The connection dropped" else "No source had it" }) }
    }

    /** A list of pieces rather than a file. */
    private fun ResolvedStream.isPlaylist() = Regex("\\.(m3u8|mpd)(\\?|$)").containsMatchIn(url) || url.startsWith("data:") || "mpegurl" in mimeType || "dash" in mimeType

    /** Fetches what is missing of [stream], piece by piece onto the end of the partial file. */
    private suspend fun receive(id: String, stream: ResolvedStream) {
        parts.mkdirs()
        val part = partOf(id)
        if (!stream.url.startsWith("http", ignoreCase = true)) {
            Files.copy(File(stream.url).toPath(), part.toPath(), StandardCopyOption.REPLACE_EXISTING)
            return
        }
        val copy = listOf(stream.mimeType, stream.bitrate, stream.sampleRate, stream.sourceLabel).joinToString("|")
        if (find(id)?.copy != copy) {
            part.delete()
            edit(id) { it.copy(copy = copy) }
        }
        val http = http()
        val address = SongSources.address(stream)
        var total = Long.MAX_VALUE
        RandomAccessFile(part, "rw").use { file ->
            while (file.length() < total) {
                val from = file.length()
                val request = Request.Builder().url(address)
                    .header("User-Agent", stream.headers.userAgent)
                    .header("Range", "bytes=$from-${from + PieceBytes - 1}")
                    .apply {
                        stream.headers.origin?.let { header("Origin", it) }
                        stream.headers.referer?.let { header("Referer", it) }
                    }
                    .build()
                http.newCall(request).execute().use { response ->
                    if (response.code == 416 && from > 0) {
                        total = from
                        return@use
                    }
                    if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                    val whole = response.code == 200
                    // A server that doesn't do pieces sends the lot, from the beginning.
                    if (whole) file.setLength(0)
                    val length = response.body.contentLength()
                    total = if (whole) length.takeIf { it >= 0 } ?: Long.MAX_VALUE
                    else response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() ?: throw IOException("No length")
                    file.seek(file.length())
                    val buffer = ByteArray(1 shl 16)
                    val input = response.body.byteStream()
                    while (true) {
                        kotlin.coroutines.coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        file.write(buffer, 0, read)
                        if (total in 1 until Long.MAX_VALUE) _progress.value = id to (file.length().toFloat() / total).coerceIn(0f, 1f)
                    }
                    if (whole && length < 0) total = file.length()
                }
            }
        }
        if (part.length() == 0L) throw IOException("Nothing arrived")
    }

    private fun finish(id: String, song: SongItem, stream: ResolvedStream) {
        val part = partOf(id)
        val artist = song.artists.joinToString { it.name }
        val container = AudioTags.containerOf(part)
        val extension = if (container == AudioTags.Container.OTHER) if ("mpeg" in stream.mimeType) "mp3" else "audio" else container.extension
        folder.mkdirs()
        val target = freeName(listOf(song.artists.firstOrNull()?.name, song.title).filterNot { it.isNullOrBlank() }.joinToString(" - "), extension)
        val tagged = File(parts, "$id.tagged")
        val cover = runCatching { cover(song.thumbnail) }.getOrNull()
        val hasTags = runCatching { AudioTags.write(part, tagged, SongTags(song.title, artist, song.album?.name, cover)) }
            .onFailure { StreamLog.add("Exhale download: $id kept without tags — ${it.message}") }
            .getOrDefault(false)
        Files.move((if (hasTags) tagged else part).toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        part.delete()
        tagged.delete()
        edit(id) {
            it.copy(
                state = DownloadState.DONE, file = target.path, copy = null, bytes = target.length(), mimeType = stream.mimeType, bitrate = stream.bitrate,
                sampleRate = stream.sampleRate, bitDepth = stream.bitDepth, lossless = stream.lossless, source = stream.sourceLabel ?: "YouTube Music", loudnessDb = stream.loudnessDb, error = null,
            )
        }
        StreamLog.add("Exhale download: $id done, ${stream.describe()}")
    }

    private fun cover(thumbnail: String): ByteArray? {
        if (thumbnail.isBlank()) return null
        return http().newCall(Request.Builder().url(thumbnail.resizedThumbnail(1000)).build()).execute().use { response ->
            val bytes = response.body.bytes().takeIf { response.isSuccessful } ?: return null
            // Readers of tags know JPEG and PNG; anything else is turned into a JPEG.
            if (bytes.size > 3 && (bytes[0] == 0xFF.toByte() || bytes[0] == 0x89.toByte())) bytes
            else org.jetbrains.skia.Image.makeFromEncoded(bytes).encodeToData(org.jetbrains.skia.EncodedImageFormat.JPEG, 92)?.bytes
        }
    }

    private fun freeName(wanted: String, extension: String): File {
        val name = wanted.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().trimEnd('.').take(120).ifBlank { "Song" }
        return generateSequence(1) { it + 1 }.map { File(folder, if (it == 1) "$name.$extension" else "$name ($it).$extension") }.first { !it.exists() }
    }

    private fun partOf(id: String) = File(parts, id.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".part")

    private fun edit(id: String, how: (Download) -> Download) = change { list -> list.map { if (it.id == id) how(it) else it } }

    @Synchronized
    private fun change(how: (List<Download>) -> List<Download>) {
        _all.update(how)
        // Written beside the old list and swapped in, so a crash can't leave half a list.
        val next = File(index.path + ".new")
        runCatching {
            next.writeText(json.encodeToString(_all.value))
            Files.move(next.toPath(), index.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
    }

    private fun read(): List<Download> = runCatching { json.decodeFromString<List<Download>>(index.readText()) }.getOrDefault(emptyList())
        .map { if (it.state == DownloadState.RUNNING) it.copy(state = DownloadState.WAITING) else it }
}
