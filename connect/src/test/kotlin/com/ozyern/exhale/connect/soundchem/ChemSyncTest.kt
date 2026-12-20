package com.ozyern.exhale.connect.soundchem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.Instant

private const val MINUTE = 60_000L
private val December = Instant.parse("2026-12-20T09:00:00Z").toEpochMilli()

class ChemSyncTest {
    private fun dir(name: String): File = Files.createTempDirectory("exhale-chem-$name").toFile()

    private fun play(track: String, at: Long, heard: Long = 3 * MINUTE) = ChemPlay(
        ChemPlay.id(track, at), track, "Song $track", "Artist", listOf(ChemArtist("Artist", "UC$track")),
        durationMs = 4 * MINUTE, playedMs = heard, timestampUtc = at,
    )

    @Test
    fun aHistoryReadAgainInAnotherTimeZoneIsNotCountedTwice() {
        val drive = Drive()
        val old = App("phone", "android")
        val heard = (0 until 40).map { play("t${it % 5}", December + it * 7 * MINUTE + it) }
        old.hear(*heard.toTypedArray())
        old.sync.run(drive)

        // The same history, restored from a backup after flying five and a half hours west.
        val moved = App("phone-again", "android")
        moved.hear(*heard.map { play(it.trackId, it.timestampUtc + 330 * MINUTE) }.toTypedArray())
        moved.sync.run(drive)
        assertEquals(40, moved.shown.size)

        val fresh = App("pc", "windows")
        fresh.sync.run(drive)
        assertEquals(40, fresh.shown.size)

        // Taking one out takes it out under both of its times.
        moved.sync.drop(ids = setOf(moved.shown.first().id))
        moved.sync.run(drive)
        fresh.sync.run(drive)
        assertEquals(39, fresh.shown.size)
    }

    private class Drive : ChemCloud {
        val files = LinkedHashMap<String, Pair<String, ByteArray>>()
        var offline = false
        var reads = 0
        var writes = 0
        private var next = 0
        private fun entry(id: String) = files.getValue(id).let { (name, bytes) -> ChemCloud.Entry(id, name, bytes.contentHashCode().toString()) }
        private fun online() { if (offline) throw IOException("offline") }
        override fun list(): List<ChemCloud.Entry> { online(); return files.keys.map(::entry) }
        override fun read(entry: ChemCloud.Entry): ByteArray { online(); reads++; return files.getValue(entry.id).second }
        override fun write(name: String, existing: ChemCloud.Entry?, bytes: ByteArray): ChemCloud.Entry {
            online(); writes++
            val id = existing?.id ?: "file${next++}"
            files[id] = name to bytes
            return entry(id)
        }
        override fun delete(entry: ChemCloud.Entry) { online(); files.remove(entry.id) }
    }

    /** An app: its own history, kept as a plain list so that a play added twice shows. */
    private inner class App(name: String, private val platform: String) : ChemHistory {
        val shown = ArrayList<ChemPlay>()
        private val folder = dir(name)
        val ledger = ChemLedger(File(folder, "ledger"))
        val sync = ChemSync(ledger, this, ChemDevice(ledger.deviceId, name, platform), File(folder, "cache"))
        private var read = 0

        fun hear(vararg plays: ChemPlay) { shown += plays.map { it.copy(deviceId = ledger.deviceId, source = platform) } }
        override fun readInto(ledger: ChemLedger): Boolean {
            val fresh = shown.drop(read)
            read = shown.size
            ledger.add(fresh)
            return fresh.isNotEmpty()
        }
        override fun add(plays: List<ChemPlay>) { shown += plays }
        override fun remove(plays: List<ChemPlay>) {
            val gone = plays.map { it.id }.toSet()
            shown.removeAll { it.id in gone }
            read = shown.size
        }
        val ids get() = shown.map { it.id }.sorted()
    }

    @Test fun offlinePlaysOnBothSidesAddUpWithNothingLostOrDoubled() {
        val drive = Drive(); val phone = App("phone", "android"); val pc = App("pc", "windows")
        repeat(15) { phone.hear(play("p$it", December + it * 5 * MINUTE)) }
        repeat(10) { pc.hear(play("w$it", December + it * 7 * MINUTE)) }
        phone.sync.run(drive); pc.sync.run(drive); phone.sync.run(drive)
        assertEquals(25, phone.shown.size)
        assertEquals(phone.ids, pc.ids)
        assertEquals(25 * 3 * MINUTE, pc.shown.sumOf { it.playedMs })
        val writes = drive.writes
        repeat(5) { phone.sync.run(drive); pc.sync.run(drive) }
        assertEquals(25, phone.shown.size)
        assertEquals(25, pc.shown.size)
        assertEquals("a pass with nothing new writes nothing", writes, drive.writes)
        val reads = drive.reads
        repeat(5) { phone.sync.run(drive); pc.sync.run(drive) }
        assertEquals("nor reads again what it has read", reads, drive.reads)
    }

    @Test fun theSameSongAgainLaterIsAnotherPlay() {
        val drive = Drive(); val phone = App("phone", "android"); val pc = App("pc", "windows")
        phone.hear(play("a", December), play("a", December + 4 * MINUTE), play("a", December + 24 * 60 * MINUTE + 4_321))
        phone.sync.run(drive); pc.sync.run(drive)
        assertEquals(3, pc.shown.size)
    }

    @Test fun aFreshInstallGetsEveryMonthBack() {
        val drive = Drive(); val old = App("phone", "android"); val pc = App("pc", "windows")
        val months = listOf("2025-01-31T23:30:00Z", "2026-02-01T00:10:00Z", "2026-11-15T12:00:00Z", "2026-12-20T09:00:00Z").map { Instant.parse(it).toEpochMilli() }
        months.forEachIndexed { i, at -> repeat(i + 1) { n -> old.hear(play("m$i-$n", at + n * 5 * MINUTE)) } }
        pc.hear(play("pc", December + 999 * MINUTE))
        old.sync.run(drive); pc.sync.run(drive)

        val again = App("phone again", "android")
        val result = again.sync.run(drive)
        assertEquals(11, result.received)
        assertEquals("what is already up there isn't sent again", 0, result.sent)
        assertEquals(pc.ids, again.ids)
        assertEquals(
            mapOf("2025-01" to 1, "2026-02" to 2, "2026-11" to 3, "2026-12" to 5),
            again.shown.groupBy { it.month }.mapValues { it.value.size },
        )
        assertEquals(old.shown.first(), again.shown.first { it.trackId == "m0-0" })
    }

    @Test fun exhaleConnectAndGoogleDriveTellingTheSamePlayCountItOnce() {
        val drive = Drive(); val phone = App("phone", "android"); val pc = App("pc", "windows")
        phone.hear(play("a", December), play("b", December + 5 * MINUTE))
        phone.sync.run(drive)
        // Over the link first, with less to say about the song, then from Drive, then over the link again.
        val told = phone.shown.map { ChemPlay(it.id, it.trackId, it.title, it.artist, playedMs = it.playedMs, timestampUtc = it.timestampUtc) }
        assertEquals(2, pc.sync.receive(told))
        pc.sync.run(drive)
        assertEquals(0, pc.sync.receive(told))
        assertEquals(phone.ids, pc.ids)
        assertEquals("UCa", pc.ledger.plays().first().artists.single().id)
    }

    @Test fun twoDevicesWritingAtOnceLoseNothing() {
        val drive = Drive(); val phone = App("phone", "android"); val pc = App("pc", "windows")
        phone.hear(play("a", December)); pc.hear(play("b", December + MINUTE))
        // The PC lists before the phone has written, and writes after.
        val stale = object : ChemCloud by drive {
            override fun list(): List<ChemCloud.Entry> = drive.list().also { phone.sync.run(drive) }
        }
        pc.sync.run(stale)
        phone.sync.run(drive); pc.sync.run(drive)
        assertEquals(2, phone.shown.size)
        assertEquals(phone.ids, pc.ids)
    }

    @Test fun aSyncThatFailsIsMadeUpForLater() {
        val drive = Drive(); val phone = App("phone", "android"); val pc = App("pc", "windows")
        phone.hear(play("a", December)); drive.offline = true
        assertTrue(runCatching { phone.sync.run(drive) }.isFailure)
        phone.hear(play("b", December + 5 * MINUTE)); drive.offline = false
        phone.sync.run(drive); pc.sync.run(drive)
        assertEquals(phone.ids, pc.ids)
        assertEquals(2, pc.shown.size)
    }

    @Test fun mergingIsTheSameInEveryOrder() {
        val a = play("a", December).copy(title = "Song", albumId = "MPRE1", deviceId = "one")
        val b = play("a", December, heard = MINUTE).copy(title = "Song (Live)", album = "Album", artists = emptyList())
        assertEquals(a.combinedWith(b), b.combinedWith(a))
        assertEquals(a.combinedWith(b), a.combinedWith(b).combinedWith(b).combinedWith(a))
    }

    @Test fun clearedAndRemovedPlaysStayGoneEverywhere() {
        val drive = Drive(); val phone = App("phone", "android"); val pc = App("pc", "windows")
        val keep = play("keep", December + 60 * MINUTE)
        phone.hear(play("a", December), play("b", December + 5 * MINUTE), keep)
        phone.sync.run(drive); pc.sync.run(drive)
        assertEquals(3, pc.shown.size)
        phone.sync.drop(before = December, ids = setOf(ChemPlay.id("b", December + 5 * MINUTE)))
        phone.sync.run(drive); pc.sync.run(drive); phone.sync.run(drive)
        assertEquals(listOf(keep.id), phone.ids)
        assertEquals(listOf(keep.id), pc.ids)
        assertEquals(listOf(keep.id), App("new phone", "android").also { it.sync.run(drive) }.ids)
    }

    @Test fun anExportedFileBringsItAllToADeviceWithoutAnAccount() {
        val phone = App("phone", "android"); val pc = App("pc", "windows")
        repeat(40) { phone.hear(play("p$it", December - it * 24 * 60 * MINUTE)) }
        val file = phone.sync.export()
        assertEquals(40, pc.sync.import(file))
        assertEquals(0, pc.sync.import(file))
        assertEquals(phone.ids, pc.ids)
        assertNull(pc.sync.import("not a backup".toByteArray()))
    }

    @Test fun aFileFromANewerBuildOrADamagedOneIsLeftAlone() {
        val drive = Drive(); val pc = App("pc", "windows")
        val newer = ChemCodec.encode(ChemMonthFile(SOUND_CHEM_SCHEMA + 1, "2026-12", 0, emptyList(), listOf(play("x", December))))
        drive.write("sound_chem_2026-12_future.json.gz", null, newer)
        drive.write("sound_chem_2026-11_broken.json.gz", null, byteArrayOf(0x1f, 0x8b.toByte(), 1, 2))
        pc.hear(play("a", December)); pc.sync.run(drive)
        assertEquals(1, pc.shown.size)
        assertTrue(drive.files.values.any { (name, bytes) -> name.endsWith("future.json.gz") && bytes.contentEquals(newer) })
    }

    @Test fun theLedgerOutlivesARestart() {
        val folder = dir("restart")
        ChemLedger(folder).add(listOf(play("a", December), play("b", December - 40L * 24 * 60 * MINUTE)), cursor = 7)
        val again = ChemLedger(folder)
        assertEquals(2, again.size)
        assertEquals(7, again.cursor)
        assertEquals(ChemLedger(folder).deviceId, again.deviceId)
        assertTrue(again.unknown(listOf(play("a", December))).isEmpty())
        assertFalse(again.unknown(listOf(play("c", December))).isEmpty())
    }
}
