/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.playback

import android.net.Uri
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import timber.log.Timber
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/**
 * Reads a lossless file as several byte ranges at once, handed on in order.
 *
 * The hosts lossless copies come from hold each connection to a few hundred KB/s or less (archive.org
 * served a 37 MB FLAC at 66 KB/s on one connection, where the song plays at 187 KB/s), so a single
 * stream fell behind the music and stalled it mid-song. Four connections side by side came to about
 * 1.3 MB/s.
 *
 * Each piece is handed on as its bytes arrive, not once it is whole: waiting for a whole 1 MB piece on
 * a 66 KB/s connection left the player with nothing for up to 15 s, a stall a few seconds into every
 * song and between pieces. The first pieces are small for the same reason, and grow once a lead is
 * built. A piece that stops arriving is given up on and its remainder fetched again rather than left
 * to hold playback in "buffering" for good.
 *
 * Only URIs [markParallel] was told about are read this way; everything else passes straight through.
 */
@UnstableApi
class ParallelRangeDataSource(private val upstream: DataSource.Factory) : DataSource {

    class Factory(private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource() = ParallelRangeDataSource(upstream)
    }

    /** One byte range, filled by a worker while the reader consumes what has arrived. */
    private class Piece(val at: Long, val length: Int) {
        val data = ByteArray(length)
        val lock = Object()
        /** Bytes of [data] that have arrived; guarded by [lock]. */
        var filled = 0
        var error: IOException? = null
        /** Bumped when the piece is fetched again: an older worker's late bytes are dropped. */
        var generation = 0
        var lastProgress = SystemClock.elapsedRealtime()
        var future: Future<*>? = null
        var retried = false
        val complete get() = filled >= length
    }

    private val listeners = mutableListOf<TransferListener>()
    private var direct: DataSource? = null
    private var spec: DataSpec? = null
    private var pool: ExecutorService? = null
    private val pending = ArrayDeque<Piece>()

    /** Absolute byte offsets: where the read ends (exclusive), and where the next unscheduled piece starts. */
    private var end = 0L
    private var scheduledUpTo = 0L
    private var current: Piece? = null
    private var currentOffset = 0
    private var scheduledCount = 0

    override fun addTransferListener(transferListener: TransferListener) {
        listeners += transferListener
    }

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        if (dataSpec.uri.toString() !in parallelUris) return openDirect(dataSpec)

        // The first piece is opened here only for its headers: its Content-Range says how long the
        // file is, which every later piece is planned against. Its body is read by a worker, so the
        // player gets the first bytes as soon as they land.
        val start = dataSpec.position
        val firstLength = if (dataSpec.length == C.LENGTH_UNSET.toLong()) RAMP.first() else minOf(RAMP.first(), dataSpec.length)
        val first = newSource()
        val opened = first.open(dataSpec.buildUpon().setPosition(start).setLength(firstLength).build())
        val total = first.contentRangeLength()
        if (total == null) {
            // No ranges here after all (a plain 200): read it the ordinary way.
            runCatching { first.close() }
            parallelUris.remove(dataSpec.uri.toString())
            return openDirect(dataSpec)
        }
        end = if (dataSpec.length == C.LENGTH_UNSET.toLong()) total else minOf(total, start + dataSpec.length)
        val firstPieceLength = minOf(if (opened == C.LENGTH_UNSET.toLong()) firstLength else opened, end - start)
        val executor = Executors.newFixedThreadPool(WORKERS) { r -> Thread(r, "exhale-parallel-range").apply { isDaemon = true } }
        pool = executor
        val head = Piece(start, firstPieceLength.toInt())
        pending.addLast(head)
        scheduledUpTo = start + head.length
        scheduledCount = 1
        head.future = executor.submit { fill(head, 0, first) }
        scheduleAhead()
        return end - start
    }

    private fun openDirect(dataSpec: DataSpec): Long {
        val source = newSource()
        direct = source
        return source.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        direct?.let { return it.read(buffer, offset, length) }
        var piece = current
        if (piece == null || currentOffset >= piece.length) {
            piece = pending.removeFirstOrNull() ?: return C.RESULT_END_OF_INPUT
            if (piece.length == 0) return C.RESULT_END_OF_INPUT
            current = piece
            currentOffset = 0
            scheduleAhead()
        }
        val available = awaitBytes(piece, currentOffset)
        val n = minOf(length, available - currentOffset)
        System.arraycopy(piece.data, currentOffset, buffer, offset, n)
        currentOffset += n
        return n
    }

    /** Keeps [AHEAD] pieces in flight past the one being read, growing along [RAMP]. */
    private fun scheduleAhead() {
        val executor = pool ?: return
        while (scheduledUpTo < end && pending.size < AHEAD) {
            val size = RAMP[minOf(scheduledCount, RAMP.lastIndex)]
            val piece = Piece(scheduledUpTo, minOf(size, end - scheduledUpTo).toInt())
            pending.addLast(piece)
            piece.future = executor.submit { fill(piece, 0, null) }
            scheduledUpTo += piece.length
            scheduledCount++
        }
    }

    /**
     * Waits until [piece] holds more than [from] bytes and returns how many it holds. A piece that has
     * made no progress for [STALL_MS] has its remainder fetched once more on a fresh connection; if that
     * stalls too, the read fails and the player reconnects.
     */
    private fun awaitBytes(piece: Piece, from: Int): Int {
        synchronized(piece.lock) {
            while (true) {
                if (piece.filled > from) return piece.filled
                piece.error?.let { throw it }
                val idle = SystemClock.elapsedRealtime() - piece.lastProgress
                if (idle >= STALL_MS) {
                    if (piece.retried) throw IOException("Range at ${piece.at} stalled twice")
                    Timber.tag(TAG).w("Range at ${piece.at} stalled at ${piece.filled}/${piece.length}; fetching the rest again")
                    piece.retried = true
                    piece.generation++
                    piece.lastProgress = SystemClock.elapsedRealtime()
                    piece.future?.cancel(true)
                    val generation = piece.generation
                    if (pool == null) throw IOException("Closed")
                    // Its own thread, not the pool's queue: behind the pieces ahead it would wait its turn
                    // while the player waits on it.
                    val retry = java.util.concurrent.FutureTask<Unit> { fill(piece, generation, null) }
                    piece.future = retry
                    Thread(retry, "exhale-parallel-range-retry").apply { isDaemon = true }.start()
                    continue
                }
                try {
                    piece.lock.wait(minOf(STALL_MS - idle, WAIT_SLICE_MS).coerceAtLeast(1L))
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw java.io.InterruptedIOException("Interrupted waiting for range at ${piece.at}")
                }
            }
        }
    }

    /**
     * Fills [piece] from where it stands, on [opened] if given (already open at the piece's start),
     * else on fresh connections, retrying a failed connection from the bytes already in hand.
     */
    private fun fill(piece: Piece, generation: Int, opened: DataSource?) {
        val base = spec ?: return
        val chunk = ByteArray(READ_BYTES)
        var source = opened
        var attempt = 0
        while (true) {
            val from = synchronized(piece.lock) {
                if (piece.generation != generation) return
                // A piece queued behind busy workers is not stalled: its clock starts with its fetch.
                if (attempt == 0) piece.lastProgress = SystemClock.elapsedRealtime()
                piece.filled
            }
            if (from >= piece.length) {
                source?.let { runCatching { it.close() } }
                return
            }
            try {
                if (source == null) {
                    if (Thread.currentThread().isInterrupted) return
                    source = newSource()
                    source.open(base.buildUpon().setPosition(piece.at + from).setLength((piece.length - from).toLong()).build())
                }
                while (true) {
                    val want = minOf(chunk.size, piece.length - synchronized(piece.lock) { piece.filled })
                    if (want <= 0) break
                    val read = source.read(chunk, 0, want)
                    if (read == C.RESULT_END_OF_INPUT) {
                        if (synchronized(piece.lock) { piece.complete }) break
                        throw IOException("Range at ${piece.at} ended early")
                    }
                    synchronized(piece.lock) {
                        if (piece.generation != generation) return
                        System.arraycopy(chunk, 0, piece.data, piece.filled, read)
                        piece.filled += read
                        piece.lastProgress = SystemClock.elapsedRealtime()
                        piece.lock.notifyAll()
                    }
                }
                runCatching { source.close() }
                return
            } catch (e: IOException) {
                source?.let { runCatching { it.close() } }
                source = null
                if (e is java.io.InterruptedIOException || Thread.currentThread().isInterrupted) return
                attempt++
                Timber.tag(TAG).w("Range at ${piece.at} failed (attempt $attempt): ${e.message}")
                if (attempt >= PIECE_ATTEMPTS) {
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

    private fun newSource(): DataSource = upstream.createDataSource().also { s -> listeners.forEach(s::addTransferListener) }

    override fun getUri(): Uri? = direct?.uri ?: spec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = direct?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            direct?.close()
        } finally {
            direct = null
            current?.future?.cancel(true)
            pending.forEach { it.future?.cancel(true) }
            pending.clear()
            pool?.shutdownNow()
            pool = null
            current = null
            currentOffset = 0
            scheduledCount = 0
            spec = null
        }
    }

    companion object {
        private const val TAG = "ParallelRange"
        /** Piece sizes from the read position on: small first so the song starts and builds a lead fast. */
        private val RAMP = longArrayOf(128L * 1024, 256L * 1024, 256L * 1024, 512L * 1024, 1024L * 1024)
        private const val WORKERS = 4
        private const val AHEAD = 8
        private const val PIECE_ATTEMPTS = 3
        /** No new bytes on a piece for this long counts as a stall. */
        private const val STALL_MS = 12_000L
        private const val WAIT_SLICE_MS = 500L
        private const val READ_BYTES = 32 * 1024

        private val parallelUris: MutableSet<String> = ConcurrentHashMap.newKeySet()

        /** Reads of [uri] from here on go over parallel ranges. */
        fun markParallel(uri: Uri) {
            if (parallelUris.size > 64) parallelUris.clear()
            parallelUris += uri.toString()
        }
    }
}
