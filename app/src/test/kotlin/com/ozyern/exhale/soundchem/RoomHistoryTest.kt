/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.soundchem

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ozyern.exhale.connect.soundchem.ChemArtist
import com.ozyern.exhale.connect.soundchem.ChemCloud
import com.ozyern.exhale.connect.soundchem.ChemDevice
import com.ozyern.exhale.connect.soundchem.ChemLedger
import com.ozyern.exhale.connect.soundchem.ChemPlay
import com.ozyern.exhale.connect.soundchem.ChemSync
import com.ozyern.exhale.db.InternalDatabase
import com.ozyern.exhale.db.MusicDatabase
import com.ozyern.exhale.db.entities.Event
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class RoomHistoryTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val zone = TimeZone.getDefault()

    private class Drive : ChemCloud {
        val files = LinkedHashMap<String, ByteArray>()
        private fun entry(name: String) = ChemCloud.Entry(name, name, files.getValue(name).contentHashCode().toString())
        override fun list() = files.keys.map(::entry)
        override fun read(entry: ChemCloud.Entry) = files.getValue(entry.id)
        override fun write(name: String, existing: ChemCloud.Entry?, bytes: ByteArray): ChemCloud.Entry {
            files[name] = bytes
            return entry(name)
        }
        override fun delete(entry: ChemCloud.Entry) { files.remove(entry.id) }
    }

    private inner class Phone {
        val database = MusicDatabase(Room.inMemoryDatabaseBuilder(context, InternalDatabase::class.java).allowMainThreadQueries().build())
        private val folder: File = Files.createTempDirectory("exhale-room").toFile()
        val ledger = ChemLedger(File(folder, "ledger"))
        val sync = ChemSync(ledger, RoomHistory(database), ChemDevice(ledger.deviceId, "Phone", "android"), File(folder, "cache"))

        fun hear(track: String, at: LocalDateTime, ms: Long = 180_000) = runBlocking {
            database.withTransaction {
                insert(ChemPlay(id = "", trackId = track, title = "Song $track", artist = "Wave", artists = listOf(ChemArtist("Wave", "UCwave")), album = "Sea", albumId = "MPsea", artworkUrl = "https://example.com/a.jpg", durationMs = 200_000, playedMs = ms, timestampUtc = 0).toMediaMetadata())
                insert(Event(songId = track, timestamp = at, playTime = ms))
            }
        }

        fun events() = runBlocking { database.recentEvents(1_000).first() }
    }

    @After fun restoreZone() = TimeZone.setDefault(zone)

    @Test fun everyMonthComesBackToAnEmptyDatabase() {
        val drive = Drive()
        val old = Phone()
        listOf(LocalDateTime.of(2025, 3, 4, 8, 0, 1), LocalDateTime.of(2026, 1, 31, 23, 59, 2), LocalDateTime.of(2026, 12, 20, 9, 0, 3)).forEachIndexed { month, at ->
            repeat(5) { old.hear("m$month-$it", at.plusMinutes(it * 4L), 100_000L + it) }
        }
        old.sync.run(drive)

        val again = Phone()
        assertEquals(15, again.sync.run(drive).received)
        repeat(3) { assertEquals(0, again.sync.run(drive).received) }
        assertEquals(old.events().map { Triple(it.event.songId, it.event.timestamp, it.event.playTime) }, again.events().map { Triple(it.event.songId, it.event.timestamp, it.event.playTime) })
        val song = again.events().first().song
        assertEquals("UCwave", song.artists.single().id)
        assertEquals("MPsea", song.album?.id)
        assertEquals(3, again.ledger.monthNames().size)
        assertEquals(LocalDateTime.of(2025, 3, 4, 8, 0, 1), runBlocking { again.database.firstEvent().first() }?.event?.timestamp)
    }

    @Test fun restoredPlaysDoNotPushNewerOnesOutOfRecent() {
        val phone = Phone()
        phone.hear("now", LocalDateTime.of(2026, 12, 20, 12, 0))
        val at = Instant.parse("2025-05-05T10:00:00.123Z").toEpochMilli()
        phone.sync.receive(listOf(ChemPlay(ChemPlay.id("old", at), "old", "Old", "Wave", playedMs = 60_000, timestampUtc = at)))
        assertEquals(listOf("now", "old"), phone.events().map { it.event.songId })
    }

    @Test fun removedAndClearedPlaysGoFromTheDatabaseToo() {
        val drive = Drive()
        val one = Phone()
        val two = Phone()
        repeat(4) { one.hear("s$it", LocalDateTime.of(2026, 12, 1, 10, it, 7)) }
        one.sync.run(drive); two.sync.run(drive)
        val gone = one.events().first().event
        one.sync.drop(ids = setOf(ChemPlay.id(gone.songId, gone.timestamp.toEpochMs())))
        one.sync.run(drive); two.sync.run(drive)
        assertEquals(3, one.events().size)
        assertEquals(3, two.events().size)
        one.database.clearListenHistory()
        one.sync.drop(before = LocalDateTime.of(2026, 12, 2, 0, 0).toEpochMs())
        one.sync.run(drive); two.sync.run(drive)
        assertEquals(0, two.events().size)
        one.hear("after", LocalDateTime.of(2026, 12, 3, 0, 0))
        one.sync.run(drive); two.sync.run(drive)
        assertEquals(listOf("after"), two.events().map { it.event.songId })
    }

    @Test fun aPhoneThatHasTravelledDoesNotCountItsHistoryTwice() {
        val drive = Drive()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Kolkata"))
        val phone = Phone()
        repeat(10) { phone.hear("s$it", LocalDateTime.of(2026, 12, 1, 10, it, 7, 345_000_000)) }
        phone.sync.run(drive)
        TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
        phone.ledger.reset()
        phone.sync.run(drive)
        assertEquals(10, phone.events().size)
    }

    @Test fun theCursorSurvivesTheLastPlayBeingDeleted() {
        val phone = Phone()
        repeat(3) { phone.hear("s$it", LocalDateTime.of(2026, 12, 1, 10, it, 7)) }
        phone.sync.receive(emptyList())
        phone.database.delete(phone.events().first().event)
        phone.hear("s9", LocalDateTime.of(2026, 12, 1, 11, 0))
        phone.sync.receive(emptyList())
        assertEquals(true, phone.ledger.plays().any { it.trackId == "s9" })
        assertEquals(LocalDateTime.ofInstant(Instant.ofEpochMilli(phone.ledger.plays().last().timestampUtc), ZoneId.systemDefault()), LocalDateTime.of(2026, 12, 1, 11, 0))
    }
}
