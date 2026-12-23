/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.util.TreeMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Lossless files read as several byte ranges at once and handed to mpv in order, on the loopback
 * interface. The Windows side of the Android app's ParallelRangeDataSource, with the same numbers.
 *
 * Lossless hosts hold each connection to a few hundred KB/s or less: archive.org served one FLAC at
 * 299 KB/s on one connection and 984 KB/s over four (measured), and a 24-bit copy plays at
 * 250–600 KB/s. mpv reads a URL over one connection and can't be given ExoPlayer's kind of data
 * source, but it can read a local URL, so the parallel reader sits behind one.
 *
 * Every piece is passed on as its bytes arrive. Pieces are sized to take about [TargetPieceMs] at the
 * serving server's measured speed: Android's fixed ramp up to 1 MB pieces left mpv waiting on one big
 * piece over one slow connection while the other three sat idle (11.9 s to first sound at 60 KB/s per
 * connection, in ThrottledLosslessTest). A piece mpv is waiting on that brings nothing for [StallMs] is asked of the
 * fastest server that hasn't just stalled; once every server has had its turn the response ends, which
 * mpv reads as a dropped stream and DesktopPlayer resumes in place.
 *
 * archive.org needs more. A `/download/` URL is a redirect to one of the servers holding the item,
 * chosen without regard to speed: for the same file one served 224 KB/s, its twin 707 B/s, and the
 * cache the redirect picked 8–20 KB/s (measured). So the first piece is asked of the redirect and of
 * every server the item lists at once; the first to deliver serves the song, and a stall moves it on.
 * Its files also carry their cover in the header, 0.7–1.25 MB ahead of the first audio frame, and
 * once past it ffmpeg seeks back to that frame, twice, each time a new connection. Fetched bytes are
 * therefore kept ([Segments]), so going back costs nothing, and [prefetch] reads the next song's
 * header while this one plays.
 */
object LosslessRangeProxy {
    /** The first piece of a read, and every piece until the server's speed has been measured. */
    private const val FirstPieceBytes = 64L * 1024
    private const val MinPieceBytes = 64L * 1024
    private const val MaxPieceBytes = 1024L * 1024

    /** How long one piece should take at the serving server's speed. */
    private const val TargetPieceMs = 2_000L
    private const val Workers = 4
    private const val Ahead = 8
    private const val PieceAttempts = 3

    /**
     * No new bytes for this long, on the piece mpv is waiting on, counts as a stall. Android allows
     * 12 s, but archive.org's servers change speed minute to minute (one measured 224 KB/s, then 0 B/s
     * for 12 s). At 4 s, songs on a slow network flapped between servers.
     */
    private const val StallMs = 6_000L

    /** How long a server that stalled sits out before it is chosen again. */
    private const val SitOutMs = 30_000L
    private const val WaitSliceMs = 500L
    private const val ReadBytes = 32 * 1024
    private const val MaxRoutes = 8
    private const val MaxFiles = 16

    /** What [prefetch] reads of the next song: the largest cover seen (1.25 MB) and a few seconds of sound. */
    private const val PrefetchBytes = 2L * 1024 * 1024
    private const val ArchiveDownload = "https://archive.org/download/"

    /** What is known about one remote file, shared by every route and prefetch for it. */
    private class FileState(val url: String) {
        /** Every address the file can be read from; the first is [url] itself until a race reorders them. */
        @Volatile var candidates: List<String> = listOf(url)

        /** The address serving the file now, once a first piece has been read from it. */
        @Volatile var serving: String? = null
        @Volatile var total: Long? = null
        @Volatile var contentType: String? = null

        // Guarded by this.
        private val bytesPerMs = HashMap<String, Double>()
        private val stalledAt = HashMap<String, Long>()

        /** [bytes] arrived from [from] over [ms], counted from the first byte: folded into its running speed. */
        @Synchronized
        fun recordSpeed(from: String, bytes: Int, ms: Long) {
            if (bytes < MinMeasuredBytes || ms <= 0) return
            val sample = bytes / ms.toDouble()
            bytesPerMs[from] = bytesPerMs[from]?.let { it * 0.6 + sample * 0.4 } ?: sample
        }

        /** The next piece's size: about [TargetPieceMs] of the serving server's measured speed. */
        @Synchronized
        fun pieceBytes(): Long {
            val speed = serving?.let { bytesPerMs[it] } ?: return FirstPieceBytes
            return (speed * TargetPieceMs).toLong().coerceIn(MinPieceBytes, MaxPieceBytes)
        }

        /**
         * Moves the file off [failed]: to the fastest address measured, then one not yet tried, the
         * redirect last (a 302 before every piece, and it has landed on the slowest caches). Addresses
         * that stalled within [SitOutMs] come after all of those.
         */
        @Synchronized
        fun demote(failed: String) {
            val now = System.currentTimeMillis()
            stalledAt[failed] = now
            if (serving != failed) return
            val others = (candidates + listOfNotNull(serving)).distinct().filter { it != failed }
            if (others.isEmpty()) return
            val next = others.sortedWith(
                compareBy<String> { now - (stalledAt[it] ?: 0L) < SitOutMs }
                    .thenByDescending { bytesPerMs[it] ?: -1.0 }
                    .thenBy { it == url },
            ).first()
            serving = next
            val speed = bytesPerMs[next]?.let { " (${(it * 1000 / 1024).toInt()} KB/s before)" }.orEmpty()
            println("Exhale lossless: ${host(failed)} stalled, moving to ${host(next)}$speed")
        }
    }

    /** Too few bytes to say anything about a server's speed. */
    private const val MinMeasuredBytes = 32 * 1024

    private class Route(val file: FileState, val headers: StreamHeaders)

    private class Refused(val code: Int) : IOException("upstream $code")

    /**
     * Fetched bytes of recent files, by file and offset, so a reopen or a seek back is answered from
     * memory: mpv reopens at the start of the audio right after reading the cover art, and that read
     * must not go back to the network. mpv keeps its own cache of what it has played, so this only needs
     * the recent stretch; oldest segments go first once [BudgetBytes] is reached.
     */
    private object Segments {
        private const val BudgetBytes = 24L * 1024 * 1024
        private val byFile = HashMap<String, TreeMap<Long, ByteArray>>()
        private val order = ArrayDeque<Pair<String, Long>>()
        private var held = 0L

        @Synchronized
        fun put(url: String, at: Long, bytes: ByteArray) {
            if (bytes.isEmpty()) return
            val segments = byFile.getOrPut(url) { TreeMap() }
            segments.put(at, bytes)?.let { held -= it.size } ?: order.addLast(url to at)
            held += bytes.size
            while (held > BudgetBytes) {
                val (oldUrl, oldAt) = order.removeFirstOrNull() ?: break
                byFile[oldUrl]?.remove(oldAt)?.let { held -= it.size }
                if (byFile[oldUrl]?.isEmpty() == true) byFile.remove(oldUrl)
            }
        }

        /** The bytes held without a gap from [from], up to [max]; empty when [from] itself isn't held. */
        @Synchronized
        fun read(url: String, from: Long, max: Long): ByteArray {
            val segments = byFile[url] ?: return ByteArray(0)
            val out = java.io.ByteArrayOutputStream()
            var at = from
            while (out.size() < max) {
                val (start, bytes) = segments.floorEntry(at)?.let { it.key to it.value } ?: break
                val offset = at - start
                if (offset >= bytes.size) break
                val take = minOf(bytes.size - offset, max - out.size()).toInt()
                out.write(bytes, offset.toInt(), take)
                at += take
            }
            return out.toByteArray()
        }

        @Synchronized
        fun drop(url: String) {
            byFile.remove(url)?.values?.forEach { held -= it.size }
            order.removeAll { it.first == url }
        }
    }

    private val files = ConcurrentHashMap<String, FileState>()
    private val routes = ConcurrentHashMap<String, Route>()
    private val ids = AtomicLong(1)

    /** archive.org identifiers and the servers its metadata lists for them. */
    private val itemServers = ConcurrentHashMap<String, List<String>>()

    @Volatile private var server: HttpServer? = null

    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        // A stall is decided by StallMs across a whole piece, not by one slow read.
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private val background: ExecutorService = Executors.newCachedThreadPool { r -> Thread(r, "exhale-lossless-race").apply { isDaemon = true } }

    /** A local address mpv can open for [url]; it stays valid until [forget], since every seek reopens it. */
    fun serve(url: String, headers: StreamHeaders): String {
        val port = ensureStarted() ?: return url
        val id = ids.getAndIncrement().toString(36)
        routes[id] = Route(fileFor(url), headers)
        if (routes.size > MaxRoutes) {
            routes.keys.sortedBy { it.toLongOrNull(36) ?: 0 }.take(routes.size - MaxRoutes).forEach(routes::remove)
        }
        return "http://127.0.0.1:$port/l/$id"
    }

    /**
     * Reads the start of [url] in the background (the server race, the cover, the first seconds), so
     * the song starts from memory when it comes up. Meant for the song queued next.
     */
    fun prefetch(url: String, headers: StreamHeaders) {
        if (!wants(url)) return
        val file = fileFor(url)
        val known = file.total
        if (known != null && Segments.read(url, 0, PrefetchBytes).size.toLong() >= minOf(PrefetchBytes, known)) return
        background.execute {
            runCatching {
                val route = Route(file, headers)
                val head = cachedOrFetchedHead(route, 0)
                val total = head.total ?: return@runCatching
                RangeReader(route, 0, minOf(PrefetchBytes, total) - 1, head.bytes).use { it.pumpTo(OutputStream.nullOutputStream()) }
            }.onFailure { println("Exhale lossless: prefetch of ${host(url)} stopped (${it.message})") }
        }
    }

    /** Drops every route serving [url] and what was kept of it. */
    fun forget(url: String) {
        routes.entries.removeIf { it.value.file.url == url }
        files.remove(url)
        Segments.drop(url)
    }

    /** Remote files only: a file on this PC is already read as fast as mpv can take it. */
    fun wants(url: String): Boolean = url.startsWith("http://", true) || url.startsWith("https://", true)

    private fun fileFor(url: String): FileState {
        if (files.size > MaxFiles && !files.containsKey(url)) {
            files.keys.filter { key -> routes.values.none { it.file.url == key } }.take(files.size - MaxFiles).forEach {
                files.remove(it)
                Segments.drop(it)
            }
        }
        return files.getOrPut(url) { FileState(url) }
    }

    @Synchronized
    private fun ensureStarted(): Int? {
        server?.let { return it.address.port }
        return runCatching {
            val created = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
            created.createContext("/l/") { exchange -> exchange.use(::respond) }
            created.executor = Executors.newCachedThreadPool { r -> Thread(r, "exhale-lossless-proxy").apply { isDaemon = true } }
            created.start()
            server = created
            created.address.port
        }.getOrElse {
            println("Exhale lossless: no range reader, playing direct (${it.message})")
            null
        }
    }

    private fun respond(exchange: HttpExchange) {
        val route = routes[exchange.requestURI.path.substringAfterLast('/')]
        if (route == null) {
            exchange.sendResponseHeaders(404, -1)
            return
        }
        val range = exchange.requestHeaders.getFirst("Range")?.removePrefix("bytes=")
        val from = range?.substringBefore('-')?.trim()?.toLongOrNull() ?: 0L
        val requestedTo = range?.substringAfter('-', "")?.trim()?.toLongOrNull()

        // mpv needs the file's length before a byte of body, so the first piece (or what is kept of it)
        // comes before the header: its Content-Range is that length.
        val head = try {
            cachedOrFetchedHead(route, from)
        } catch (e: Refused) {
            println("Exhale lossless: ${host(route.file.url)} refused with ${e.code} at byte $from")
            exchange.sendResponseHeaders(if (e.code in 400..599) e.code else 502, -1)
            return
        } catch (e: IOException) {
            println("Exhale lossless: no server answered at byte $from (${e.message})")
            exchange.sendResponseHeaders(504, -1)
            return
        }
        val total = head.total
        if (total == null) {
            // No ranges from this server: the whole file came back as the first piece's body.
            exchange.sendResponseHeaders(200, head.bytes.size.toLong())
            exchange.responseBody.use { it.write(head.bytes) }
            return
        }
        val to = (requestedTo ?: (total - 1)).coerceIn(from, total - 1)
        exchange.responseHeaders.add("Accept-Ranges", "bytes")
        exchange.responseHeaders.add("Content-Type", route.file.contentType ?: "application/octet-stream")
        exchange.responseHeaders.add("Content-Range", "bytes $from-$to/$total")
        val isHead = exchange.requestMethod.equals("HEAD", ignoreCase = true)
        exchange.sendResponseHeaders(206, if (isHead) -1 else to - from + 1)
        if (isHead) return

        RangeReader(route, from, to, head.bytes).use { reader ->
            try {
                exchange.responseBody.use { reader.pumpTo(it) }
            } catch (e: IOException) {
                // mpv closing the connection to seek elsewhere is the ordinary way a read ends.
                reader.failure?.let { println("Exhale lossless: read ended at byte ${reader.position} (${it.message})") }
            }
        }
    }

    /** Bytes from a read position, with the file's length and, for a fresh read, the address a redirect landed on. */
    private class Head(val total: Long?, val bytes: ByteArray, val landed: String? = null)

    /** The bytes at [from]: what is kept, when the file's length is known and [from] is held; else the first piece. */
    private fun cachedOrFetchedHead(route: Route, from: Long): Head {
        val file = route.file
        val total = file.total
        if (total != null) {
            val kept = Segments.read(file.url, from, Long.MAX_VALUE)
            if (kept.isNotEmpty()) return Head(total, kept)
        }
        val head = readHead(route, from)
        head.total?.let { file.total = it }
        Segments.put(file.url, from, head.bytes)
        return head
    }

    /**
     * The first piece at [from]. The first time a file is read, every address it has is asked at once
     * and the first to deliver serves it from then on; after that, only the serving one is.
     */
    private fun readHead(route: Route, from: Long): Head {
        val file = route.file
        val to = from + FirstPieceBytes - 1
        file.serving?.let { serving ->
            return try {
                readWhole(route, serving, from, to)
            } catch (e: IOException) {
                file.demote(serving)
                readWhole(route, file.serving ?: file.url, from, to)
            }
        }
        val started = System.currentTimeMillis()
        val race = ExecutorCompletionService<Pair<String, Head>>(background)
        val calls = ConcurrentHashMap.newKeySet<Call>()
        fun enter(url: String) = race.submit { url to readWhole(route, url, from, to) { calls += it } }
        // The redirect goes first, and the item's own servers join once its metadata says which they are.
        enter(file.url)
        val mirrors = archiveMirrors(file.url).filter { it != file.url }
        mirrors.forEach(::enter)
        file.candidates = listOf(file.url) + mirrors
        var lastFailure: IOException? = null
        repeat(1 + mirrors.size) {
            val (entered, head) = runCatching { race.take().get() }.getOrElse { e ->
                lastFailure = (e.cause as? IOException) ?: IOException(e.cause?.message ?: e.message)
                null
            } ?: return@repeat
            calls.forEach(Call::cancel)
            file.serving = head.landed ?: entered
            file.candidates = listOf(entered) + file.candidates.filter { it != entered }
            if (mirrors.isNotEmpty()) {
                println("Exhale lossless: ${host(file.serving!!)} won of ${1 + mirrors.size} servers (first ${FirstPieceBytes / 1024} KB in ${System.currentTimeMillis() - started} ms)")
            }
            return head
        }
        throw lastFailure ?: IOException("no server answered")
    }

    /** [from]..[to] of [url], read whole, following a redirect. */
    private fun readWhole(route: Route, url: String, from: Long, to: Long, onCall: ((Call) -> Unit)? = null): Head {
        val call = http.newCall(request(route, url, from, to))
        onCall?.invoke(call)
        call.execute().use { response ->
            if (!response.isSuccessful) throw Refused(response.code)
            val total = if (response.code == 206) response.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull() else null
            response.header("Content-Type")?.let { route.file.contentType = it }
            return Head(total, response.body.bytes(), landed = response.request.url.toString())
        }
    }

    private fun request(route: Route, url: String, from: Long, to: Long): Request =
        Request.Builder()
            .url(url)
            .header("User-Agent", route.headers.userAgent)
            .header("Range", "bytes=$from-$to")
            .apply {
                route.headers.origin?.let { header("Origin", it) }
                route.headers.referer?.let { header("Referer", it) }
            }
            .build()

    /** The item servers archive.org lists for a `/download/` URL, addressed directly. Empty for anything else. */
    private fun archiveMirrors(url: String): List<String> {
        if (!url.startsWith(ArchiveDownload)) return emptyList()
        val path = url.removePrefix(ArchiveDownload)
        val identifier = path.substringBefore('/')
        val servers = itemServers[identifier] ?: runCatching {
            val request = Request.Builder().url("https://archive.org/metadata/$identifier").header("User-Agent", "Exhale").build()
            val json = http.newBuilder().callTimeout(5, TimeUnit.SECONDS).build().newCall(request).execute().use { JSONObject(it.body.string()) }
            val dir = json.optString("dir").takeIf { it.isNotBlank() } ?: return@runCatching emptyList()
            val workable = json.optJSONArray("workable_servers")?.let { array -> List(array.length()) { array.optString(it) } }
                ?: listOfNotNull(json.optString("d1").takeIf { it.isNotBlank() }, json.optString("d2").takeIf { it.isNotBlank() })
            workable.filter { it.isNotBlank() }.map { "https://$it$dir" }
        }.getOrElse {
            println("Exhale lossless: no server list for $identifier (${it.message})")
            emptyList()
        }.also {
            if (itemServers.size > 500) itemServers.clear()
            itemServers[identifier] = it
        }
        return servers.map { "$it/${path.substringAfter('/')}" }
    }

    private fun host(url: String): String = url.substringAfter("://").substringBefore('/')

    /** One byte range, filled by a worker while the response is written from what has arrived. */
    private class Piece(val at: Long, val length: Int) {
        val data = ByteArray(length)
        @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
        val lock = Object()

        // Everything below is guarded by lock.
        var filled = 0
        var error: IOException? = null

        /** Bumped when the piece is fetched again: an older worker's late bytes are dropped. */
        var generation = 0
        var lastProgress = System.currentTimeMillis()
        var refetches = 0

        /** The request filling it now. Cancelled, not interrupted: OkHttp leaves an interrupted connection unusable. */
        var call: Call? = null
    }

    /**
     * [from]..[to] of [route], with up to [Ahead] pieces in flight on [Workers] connections past the one
     * being written. [first] holds the bytes from [from] already in hand.
     */
    private class RangeReader(private val route: Route, from: Long, private val to: Long, first: ByteArray) : AutoCloseable {
        private val pool: ExecutorService = Executors.newFixedThreadPool(Workers) { r -> Thread(r, "exhale-lossless-range").apply { isDaemon = true } }
        private val pending = ArrayDeque<Piece>()
        private var scheduledUpTo = from
        @Volatile private var closed = false

        var position = from
            private set
        var failure: IOException? = null
            private set

        init {
            val head = Piece(from, minOf(first.size.toLong(), to - from + 1).toInt())
            System.arraycopy(first, 0, head.data, 0, head.length)
            head.filled = head.length
            pending.addLast(head)
            scheduledUpTo = from + head.length
            scheduleAhead()
        }

        fun pumpTo(out: OutputStream) {
            while (true) {
                val piece = pending.removeFirstOrNull() ?: return
                scheduleAhead()
                var written = 0
                while (written < piece.length) {
                    val available = try {
                        awaitBytes(piece, written)
                    } catch (e: IOException) {
                        failure = e
                        throw e
                    }
                    out.write(piece.data, written, available - written)
                    position += available - written
                    written = available
                }
                out.flush()
            }
        }

        private fun scheduleAhead() {
            while (scheduledUpTo <= to && pending.size < Ahead) {
                val size = route.file.pieceBytes()
                val piece = Piece(scheduledUpTo, minOf(size, to - scheduledUpTo + 1).toInt())
                pending.addLast(piece)
                // Already kept from an earlier read of this stretch: no request at all.
                val kept = Segments.read(route.file.url, piece.at, piece.length.toLong())
                if (kept.size == piece.length) {
                    System.arraycopy(kept, 0, piece.data, 0, kept.size)
                    piece.filled = piece.length
                } else {
                    pool.execute { fill(piece, 0) }
                }
                scheduledUpTo += piece.length
            }
        }

        /**
         * Waits until [piece] holds more than [from] bytes and returns how many it holds. A piece with no
         * progress for [StallMs] moves the file to its next server and has its remainder fetched there on
         * a thread of its own (behind the pool's queue it would wait its turn while mpv waits on it). The
         * read fails once every server has stalled on it.
         */
        private fun awaitBytes(piece: Piece, from: Int): Int {
            synchronized(piece.lock) {
                while (true) {
                    if (piece.filled > from) return piece.filled
                    piece.error?.let { throw it }
                    if (closed) throw IOException("closed")
                    val idle = System.currentTimeMillis() - piece.lastProgress
                    if (idle >= StallMs) {
                        if (piece.refetches > route.file.candidates.size) throw IOException("range at ${piece.at} stalled on every server")
                        println("Exhale lossless: range at ${piece.at} stalled at ${piece.filled}/${piece.length}, fetching the rest elsewhere")
                        route.file.serving?.let(route.file::demote)
                        piece.refetches++
                        piece.generation++
                        piece.lastProgress = System.currentTimeMillis()
                        piece.call?.cancel()
                        val generation = piece.generation
                        Thread({ fill(piece, generation) }, "exhale-lossless-retry").apply { isDaemon = true }.start()
                        continue
                    }
                    try {
                        piece.lock.wait(minOf(StallMs - idle, WaitSliceMs).coerceAtLeast(1L))
                    } catch (e: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw IOException("interrupted waiting for range at ${piece.at}")
                    }
                }
            }
        }

        /** Fills [piece] from where it stands, retrying a failed connection from the bytes already in hand. */
        private fun fill(piece: Piece, generation: Int) {
            val chunk = ByteArray(ReadBytes)
            var attempt = 0
            while (true) {
                val from = synchronized(piece.lock) {
                    if (piece.generation != generation) return
                    // A piece queued behind busy workers is not stalled: its clock starts with its fetch.
                    if (attempt == 0) piece.lastProgress = System.currentTimeMillis()
                    piece.filled
                }
                if (from >= piece.length || closed) return
                val url = route.file.serving ?: route.file.url
                val call = http.newCall(request(route, url, piece.at + from, piece.at + piece.length - 1))
                synchronized(piece.lock) {
                    if (piece.generation != generation) return
                    piece.call = call
                }
                try {
                    call.execute().use { response ->
                        if (response.code != 206) throw Refused(response.code)
                        val stream = response.body.byteStream()
                        var firstByteAt = 0L
                        while (true) {
                            val want = minOf(chunk.size, piece.length - synchronized(piece.lock) { piece.filled })
                            if (want <= 0) break
                            val read = stream.read(chunk, 0, want)
                            if (read < 0) throw IOException("range at ${piece.at} ended early")
                            if (firstByteAt == 0L) firstByteAt = System.currentTimeMillis()
                            synchronized(piece.lock) {
                                if (piece.generation != generation) return
                                System.arraycopy(chunk, 0, piece.data, piece.filled, read)
                                piece.filled += read
                                piece.lastProgress = System.currentTimeMillis()
                                piece.lock.notifyAll()
                            }
                        }
                        route.file.recordSpeed(url, piece.length - from, System.currentTimeMillis() - firstByteAt)
                    }
                    Segments.put(route.file.url, piece.at, piece.data)
                    return
                } catch (e: IOException) {
                    if (closed || call.isCanceled()) return
                    attempt++
                    println("Exhale lossless: range at ${piece.at} from ${host(url)} failed (attempt $attempt): ${e.message}")
                    if (e is Refused) route.file.demote(url)
                    if (attempt >= PieceAttempts) {
                        synchronized(piece.lock) {
                            if (piece.generation == generation) {
                                piece.error = e
                                piece.lock.notifyAll()
                            }
                        }
                        return
                    }
                }
            }
        }

        override fun close() {
            closed = true
            pending.forEach { piece ->
                synchronized(piece.lock) {
                    piece.call?.cancel()
                    piece.lock.notifyAll()
                }
            }
            pending.clear()
            pool.shutdown()
        }
    }
}
