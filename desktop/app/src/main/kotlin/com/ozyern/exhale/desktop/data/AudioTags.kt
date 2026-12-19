/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.data

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/** A song's name, where it's from, and its cover as a JPEG or PNG. */
class SongTags(val title: String, val artist: String, val album: String?, val cover: ByteArray?)

/**
 * Writes a downloaded song's tags and cover into the file itself, so other players and Windows show
 * them too. The sound is copied across byte for byte. YouTube's Opus comes in WebM, which few players
 * read tags from, so it moves into Ogg, the container Opus files normally use; that isn't a re-encode.
 */
object AudioTags {
    enum class Container(val extension: String) { FLAC("flac"), MP4("m4a"), WEBM("opus"), OTHER("audio") }

    fun containerOf(file: File): Container {
        val head = ByteArray(12)
        val read = file.inputStream().use { it.readNBytes(head, 0, 12) }
        return when {
            read < 12 -> Container.OTHER
            String(head, 0, 4, Charsets.ISO_8859_1) == "fLaC" -> Container.FLAC
            String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp" -> Container.MP4
            ByteBuffer.wrap(head).int == 0x1A45DFA3 -> Container.WEBM
            else -> Container.OTHER
        }
    }

    /** [source] with [tags] in it, written to [target]. False when the container isn't one it knows. */
    fun write(source: File, target: File, tags: SongTags): Boolean {
        when (containerOf(source)) {
            Container.FLAC -> writeFlac(source, target, tags)
            Container.MP4 -> writeMp4(source, target, tags)
            Container.WEBM -> target.writeBytes(OggOpus.fromWebm(source.readBytes(), comments(tags, pictureInside = true)))
            Container.OTHER -> return false
        }
        return true
    }

    private fun isPng(image: ByteArray) = image.size > 3 && image[0] == 0x89.toByte() && image[1] == 'P'.code.toByte()

    // ── Vorbis comments: FLAC and Opus ──────────────────────────────────────

    private fun comments(tags: SongTags, pictureInside: Boolean): ByteArray {
        val fields = buildList {
            add("TITLE=${tags.title}")
            add("ARTIST=${tags.artist}")
            tags.album?.let { add("ALBUM=$it") }
            if (pictureInside) tags.cover?.let { add("METADATA_BLOCK_PICTURE=" + Base64.getEncoder().encodeToString(picture(it))) }
        }.map { it.toByteArray() }
        val vendor = "Exhale".toByteArray()
        return ByteBuffer.allocate(8 + vendor.size + fields.sumOf { 4 + it.size }).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(vendor.size).put(vendor).putInt(fields.size)
            fields.forEach { putInt(it.size).put(it) }
        }.array()
    }

    /** FLAC's picture block, front cover. Width, height and depth may be left for the reader to find. */
    private fun picture(image: ByteArray): ByteArray {
        val mime = (if (isPng(image)) "image/png" else "image/jpeg").toByteArray()
        return ByteBuffer.allocate(32 + mime.size + image.size)
            .putInt(3).putInt(mime.size).put(mime).putInt(0)
            .putInt(0).putInt(0).putInt(0).putInt(0)
            .putInt(image.size).put(image).array()
    }

    private fun writeFlac(source: File, target: File, tags: SongTags) = RandomAccessFile(source, "r").use { input ->
        input.seek(4)
        val kept = mutableListOf<Pair<Int, ByteArray>>()
        do {
            val header = input.readInt()
            val type = header ushr 24 and 0x7F
            val body = ByteArray(header and 0xFFFFFF).also(input::readFully)
            // 1 padding, 4 comments, 6 pictures: replaced or no longer needed.
            if (type !in setOf(1, 4, 6)) kept += type to body
        } while (header >= 0)
        kept += 4 to comments(tags, pictureInside = false)
        tags.cover?.let(::picture)?.takeIf { it.size < 1 shl 24 }?.let { kept += 6 to it }
        target.outputStream().buffered().use { out ->
            val data = DataOutputStream(out)
            data.writeBytes("fLaC")
            kept.forEachIndexed { i, (type, body) ->
                data.writeInt((if (i == kept.lastIndex) 1 shl 31 else 0) or (type shl 24) or body.size)
                data.write(body)
            }
            data.flush()
            copyRest(input, out)
        }
    }

    // ── MP4 ─────────────────────────────────────────────────────────────────

    private fun writeMp4(source: File, target: File, tags: SongTags) = RandomAccessFile(source, "r").use { input ->
        var moovAt = -1L
        var moovSize = 0L
        var mdatAt = -1L
        var at = 0L
        while (at + 8 <= input.length()) {
            input.seek(at)
            val short = input.readInt().toLong() and 0xFFFFFFFFL
            val type = ByteArray(4).also(input::readFully).toString(Charsets.ISO_8859_1)
            val size = when (short) {
                0L -> input.length() - at
                1L -> input.readLong()
                else -> short
            }
            if (size < 8) break
            if (type == "moov") { moovAt = at; moovSize = size }
            if (type == "mdat" && mdatAt < 0) mdatAt = at
            at += size
        }
        check(moovAt >= 0 && moovSize < Int.MAX_VALUE) { "No moov in this MP4" }
        val moov = ByteArray(moovSize.toInt()).also { input.seek(moovAt); input.readFully(it) }
        val grown = box("moov", withoutBox(moov.copyOfRange(8, moov.size), "udta"), udta(tags))
        // The sample tables hold places in the file, which move when the header in front of them grows.
        if (mdatAt > moovAt) shiftChunks(grown, 8, grown.size, grown.size - moov.size)
        target.outputStream().buffered().use { out ->
            input.seek(0)
            copy(input, out, moovAt)
            out.write(grown)
            input.seek(moovAt + moovSize)
            copyRest(input, out)
        }
    }

    private fun box(type: String, vararg bodies: ByteArray): ByteArray =
        ByteBuffer.allocate(8 + bodies.sumOf { it.size }).putInt(8 + bodies.sumOf { it.size }).put(type.toByteArray(Charsets.ISO_8859_1)).apply { bodies.forEach(::put) }.array()

    private fun udta(tags: SongTags): ByteArray {
        fun item(name: String, kind: Int, value: ByteArray) = box(name, box("data", ByteBuffer.allocate(8).putInt(kind).putInt(0).array(), value))
        val items = listOfNotNull(
            item("\u00A9nam", 1, tags.title.toByteArray()),
            item("\u00A9ART", 1, tags.artist.toByteArray()),
            tags.album?.let { item("\u00A9alb", 1, it.toByteArray()) },
            tags.cover?.let { item("covr", if (isPng(it)) 14 else 13, it) },
        )
        val handler = box("hdlr", ByteBuffer.allocate(25).putInt(0).putInt(0).put("mdirappl".toByteArray()).array())
        return box("udta", box("meta", ByteArray(4), handler, box("ilst", *items.toTypedArray())))
    }

    private fun boxes(data: ByteArray, from: Int, to: Int): Sequence<Triple<String, Int, Int>> = sequence {
        var at = from
        while (at + 8 <= to) {
            val size = ByteBuffer.wrap(data, at, 4).int
            if (size < 8 || at + size > to) return@sequence
            yield(Triple(String(data, at + 4, 4, Charsets.ISO_8859_1), at, size))
            at += size
        }
    }

    private fun withoutBox(data: ByteArray, type: String): ByteArray = ByteArrayOutputStream().apply {
        boxes(data, 0, data.size).filter { it.first != type }.forEach { (_, at, size) -> write(data, at, size) }
    }.toByteArray()

    private fun shiftChunks(data: ByteArray, from: Int, to: Int, by: Int) {
        for ((type, at, size) in boxes(data, from, to)) {
            val buffer = ByteBuffer.wrap(data)
            when (type) {
                "trak", "mdia", "minf", "stbl" -> shiftChunks(data, at + 8, at + size, by)
                "stco" -> repeat(buffer.getInt(at + 12)) { i -> (at + 16 + i * 4).let { buffer.putInt(it, buffer.getInt(it) + by) } }
                "co64" -> repeat(buffer.getInt(at + 12)) { i -> (at + 16 + i * 8).let { buffer.putLong(it, buffer.getLong(it) + by) } }
            }
        }
    }

    private fun copy(input: RandomAccessFile, out: java.io.OutputStream, count: Long) {
        val buffer = ByteArray(1 shl 16)
        var left = count
        while (left > 0) {
            val read = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
            if (read < 0) return
            out.write(buffer, 0, read)
            left -= read
        }
    }

    private fun copyRest(input: RandomAccessFile, out: java.io.OutputStream) = copy(input, out, Long.MAX_VALUE)
}

/** Opus packets out of a WebM file and into an Ogg one (RFC 3533, RFC 7845). */
internal object OggOpus {
    private const val Serial = 0x45584841
    private const val PacketsPerPage = 50

    // The elements that hold others; everything else is either wanted or stepped over.
    private val Containers = setOf(0x18538067L, 0x1654AE6BL, 0xAEL, 0x1F43B675L, 0xA0L)

    fun fromWebm(webm: ByteArray, comments: ByteArray): ByteArray {
        var head: ByteArray? = null
        val packets = mutableListOf<ByteArray>()
        var at = 0
        while (at < webm.size) {
            val (id, afterId) = number(webm, at, keepMarker = true) ?: break
            val (size, body) = number(webm, afterId, keepMarker = false) ?: break
            if (id in Containers) {
                at = body
                continue
            }
            val end = (body + size).coerceAtMost(webm.size.toLong()).toInt()
            when (id) {
                0x63A2L -> head = webm.copyOfRange(body, end)
                // A block: the track's number, a time and flags, then the packet.
                0xA3L, 0xA1L -> number(webm, body, keepMarker = false)?.let { (_, next) -> packets += webm.copyOfRange(next + 3, end) }
            }
            at = end
        }
        val opusHead = checkNotNull(head?.takeIf { it.size >= 19 && String(it, 0, 8) == "OpusHead" }) { "Not an Opus track" }
        check(packets.isNotEmpty()) { "No sound in this file" }
        return write(opusHead, "OpusTags".toByteArray() + comments, packets)
    }

    private fun write(head: ByteArray, tags: ByteArray, packets: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream(packets.sumOf { it.size } + tags.size + 65_536)
        var sequence = 0
        fun page(flags: Int, granule: Long, lacing: ByteArray, body: ByteArray) {
            val page = ByteBuffer.allocate(27 + lacing.size + body.size).order(ByteOrder.LITTLE_ENDIAN)
                .put("OggS".toByteArray()).put(0).put(flags.toByte()).putLong(granule).putInt(Serial).putInt(sequence++).putInt(0)
                .put(lacing.size.toByte()).put(lacing).put(body)
            page.putInt(22, crc(page.array()))
            out.write(page.array())
        }
        page(2, 0, lacing(head.size), head)
        // The tags carry the cover, which is longer than a page can be, so they run on over several.
        val tagLacing = lacing(tags.size)
        var from = 0
        for (start in tagLacing.indices step 255) {
            val part = tagLacing.copyOfRange(start, minOf(start + 255, tagLacing.size))
            val length = part.sumOf { it.toInt() and 0xFF }
            val ends = start + 255 >= tagLacing.size
            page(if (start > 0) 1 else 0, if (ends) 0 else -1, part, tags.copyOfRange(from, from + length))
            from += length
        }
        var granule = 0L
        var lacing = ByteArray(0)
        val body = ByteArrayOutputStream()
        var held = 0
        packets.forEachIndexed { i, packet ->
            val next = lacing(packet.size)
            if (held == PacketsPerPage || lacing.size + next.size > 255) {
                page(0, granule, lacing, body.toByteArray())
                lacing = ByteArray(0)
                body.reset()
                held = 0
            }
            lacing += next
            body.write(packet)
            held++
            granule += samples(packet)
            if (i == packets.lastIndex) page(4, granule, lacing, body.toByteArray())
        }
        return out.toByteArray()
    }

    private fun lacing(size: Int) = ByteArray(size / 255 + 1) { if (it < size / 255) 255.toByte() else (size % 255).toByte() }

    /** How long a packet plays, in samples at 48 kHz, from its first byte. */
    internal fun samples(packet: ByteArray): Int {
        if (packet.isEmpty()) return 0
        val toc = packet[0].toInt() and 0xFF
        val config = toc ushr 3
        val frame = when {
            config < 12 -> intArrayOf(480, 960, 1920, 2880)[config and 3]
            config < 16 -> intArrayOf(480, 960)[config and 1]
            else -> intArrayOf(120, 240, 480, 960)[config and 3]
        }
        return frame * when (toc and 3) {
            0 -> 1
            3 -> (packet.getOrElse(1) { 0 }.toInt() and 0x3F)
            else -> 2
        }
    }

    /** One of EBML's variable-length numbers and where it ends. */
    private fun number(data: ByteArray, at: Int, keepMarker: Boolean): Pair<Long, Int>? {
        if (at >= data.size) return null
        val first = data[at].toInt() and 0xFF
        val length = Integer.numberOfLeadingZeros(first) - 23
        if (length > 8 || at + length > data.size) return null
        var value = (if (keepMarker) first else first and (0xFF ushr length)).toLong()
        for (i in 1 until length) value = value shl 8 or (data[at + i].toLong() and 0xFF)
        return value to at + length
    }

    private val Table = IntArray(256) { n ->
        var r = n shl 24
        repeat(8) { r = if (r < 0) (r shl 1) xor 0x04C11DB7 else r shl 1 }
        r
    }

    private fun crc(data: ByteArray): Int = data.fold(0) { crc, byte -> (crc shl 8) xor Table[(crc ushr 24 xor byte.toInt()) and 0xFF] }
}
