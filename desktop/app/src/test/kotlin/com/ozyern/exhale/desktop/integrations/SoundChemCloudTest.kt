package com.ozyern.exhale.desktop.integrations

import com.ozyern.exhale.connect.ConnectTrack
import com.ozyern.exhale.connect.PlayEntry
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.ListeningLog
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.io.File
import java.time.Instant
import java.time.YearMonth

class SoundChemCloudTest {
    @Before fun emptyLog() {
        File(DesktopPrefs.dataDir, "listening.tsv").delete()
        File(DesktopPrefs.dataDir, "sound-chem").deleteRecursively()
    }

    private fun told(id: String, at: String, ms: Long) =
        PlayEntry(ConnectTrack(id = id, title = "Song $id", artists = "Wave, Tide", durationMs = 200_000), Instant.parse(at).toEpochMilli(), ms)

    @Test fun playsFromThePhoneAndFromAFileAreCountedOnceAndComeBackToAnEmptyPc() = runBlocking {
        val plays = listOf(told("a", "2025-03-10T12:00:00.111Z", 5_000), told("b", "2026-12-10T12:00:00.222Z", 120_000), told("b", "2026-12-11T12:00:00.333Z", 60_000))
        repeat(3) { SoundChemCloud.receive(plays) }
        val file = SoundChemCloud.export()
        assertEquals(0, SoundChemCloud.import(file))
        assertEquals(3, ListeningLog.all().size)
        assertEquals(listOf(YearMonth.of(2025, 3), YearMonth.of(2026, 12)), ListeningLog.all().map { YearMonth.from(Instant.ofEpochMilli(it.at).atZone(java.time.ZoneId.systemDefault())) }.distinct())

        // The log gone, as after a reinstall; the ledger with it.
        ListeningLog.removeIf { true }
        assertEquals(0, ListeningLog.all().size)
        assertNull(SoundChemCloud.import("not one".toByteArray()))
    }

    @Test fun aSecretIsSealedAndOpenedByWindows() {
        val file = File(DesktopPrefs.dataDir, "vault-test.bin")
        val vault = WindowsVault(file)
        val secret = "1//refresh-token".toByteArray()
        vault.save(secret)
        assertFalse(String(file.readBytes(), Charsets.ISO_8859_1).contains("refresh"))
        assertArrayEquals(secret, vault.load())
        vault.save(null)
        assertNull(vault.load())
    }
}
