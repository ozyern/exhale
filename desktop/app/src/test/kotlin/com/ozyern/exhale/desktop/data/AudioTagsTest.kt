package com.ozyern.exhale.desktop.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AudioTagsTest {
    @get:Rule val folder = TemporaryFolder()

    private val cover = byteArrayOf(0xFF.toByte(), 0xD8.toByte()) + ByteArray(150_000) { (it * 7).toByte() }
    private val tags = SongTags("Tum Hi Ho", "Arijit Singh", "Aashiqui 2", cover)

    private fun write(source: ByteArray): ByteArray {
        val from = folder.newFile().apply { writeBytes(source) }
        val to = File(folder.root, "tagged")
        assertTrue(AudioTags.write(from, to, tags))
        return to.readBytes()
    }

    private fun ByteArray.indexOf(part: ByteArray) = (0..size - part.size).firstOrNull { at -> part.indices.all { this[at + it] == part[it] } } ?: -1

    @Test
    fun `flac keeps its sound and its stream info`() {
        val info = ByteArray(34) { it.toByte() }
        val sound = ByteArray(5_000) { (it * 3).toByte() }
        // Stream info, then old padding, then the frames.
        val flac = "fLaC".toByteArray() + ByteBuffer.allocate(4).putInt(34).array() + info +
            ByteBuffer.allocate(4).putInt((1 shl 31) or (1 shl 24) or 100).array() + ByteArray(100) + sound
        val out = write(flac)
        assertArrayEquals(info, out.copyOfRange(8, 42))
        assertArrayEquals(sound, out.copyOfRange(out.size - sound.size, out.size))
        assertTrue(out.indexOf("TITLE=Tum Hi Ho".toByteArray()) > 0)
        assertTrue(out.indexOf(cover) > 0)
    }

    private fun box(type: String, vararg parts: ByteArray) =
        ByteBuffer.allocate(8 + parts.sumOf { it.size }).putInt(8 + parts.sumOf { it.size }).put(type.toByteArray()).apply { parts.forEach(::put) }.array()

    @Test
    fun `mp4 chunks are still where the header says`() {
        val ftyp = box("ftyp", ByteArray(16))
        val sound = "the sound itself".toByteArray()
        fun moov(at: Int) = box("moov", box("trak", box("mdia", box("minf", box("stbl", box("stco", ByteBuffer.allocate(12).putInt(0).putInt(1).putInt(at).array()))))))
        val at = ftyp.size + moov(0).size + 8
        val out = write(ftyp + moov(at) + box("mdat", sound))
        val stco = out.indexOf("stco".toByteArray())
        val now = ByteBuffer.wrap(out, stco + 12, 4).int
        assertArrayEquals(sound, out.copyOfRange(now, now + sound.size))
        assertTrue(out.indexOf("Arijit Singh".toByteArray()) > 0)
    }

    @Test
    fun `webm opus moves into ogg packet for packet`() {
        fun element(id: ByteArray, body: ByteArray) = id + ByteBuffer.allocate(4).putInt(0x10000000 or body.size).array() + body
        fun id(vararg bytes: Int) = ByteArray(bytes.size) { bytes[it].toByte() }
        val head = "OpusHead".toByteArray() + byteArrayOf(1, 2, 0x38, 1, 0x80.toByte(), 0xBB.toByte(), 0, 0, 0, 0, 0)
        // 20 ms packets, one of them exactly 255 bytes: the length that needs an extra zero in Ogg.
        val packets = List(120) { i -> ByteArray(if (i == 3) 255 else 100 + i) { i.toByte() }.also { it[0] = 0xFC.toByte() } }
        val blocks = packets.map { element(id(0xA3), byteArrayOf(0x81.toByte(), 0, 0, 0) + it) }.reduce(ByteArray::plus)
        val webm = element(id(0x1A, 0x45, 0xDF, 0xA3), ByteArray(8)) +
            element(id(0x18, 0x53, 0x80, 0x67), element(id(0x16, 0x54, 0xAE, 0x6B), element(id(0xAE), element(id(0x63, 0xA2), head))) + element(id(0x1F, 0x43, 0xB6, 0x75), blocks))
        val (read, granule) = readOgg(write(webm))
        assertArrayEquals(head, read[0])
        assertEquals("OpusTags", String(read[1], 0, 8))
        assertTrue(read[1].size > cover.size)
        assertEquals(packets.size, read.size - 2)
        packets.forEachIndexed { i, packet -> assertArrayEquals(packet, read[i + 2]) }
        assertEquals(120L * 960, granule)
    }

    private fun readOgg(ogg: ByteArray): Pair<List<ByteArray>, Long> {
        val packets = mutableListOf<ByteArray>()
        val open = ByteArrayOutputStream()
        var at = 0
        var granule = 0L
        while (at < ogg.size) {
            assertEquals("OggS", String(ogg, at, 4))
            java.lang.Long.reverseBytes(ByteBuffer.wrap(ogg, at + 6, 8).long).takeIf { it >= 0 }?.let { granule = it }
            val segments = ogg[at + 26].toInt() and 0xFF
            var body = at + 27 + segments
            for (i in 0 until segments) {
                val length = ogg[at + 27 + i].toInt() and 0xFF
                open.write(ogg, body, length)
                body += length
                if (length < 255) {
                    packets += open.toByteArray()
                    open.reset()
                }
            }
            at = body
        }
        return packets to granule
    }
}
