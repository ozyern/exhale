package com.ozyern.exhale.viewmodels

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Restoring staged the settings under a name the settings store won't open, so every restore failed. */
class BackupArchiveStagedSettingsTest {
    @Test
    fun aBackedUpSettingsFileIsAcceptedOnceStaged() = inTemporaryDirectory { directory ->
        val saved = File(directory, "settings.preferences_pb")
        runBlocking {
            val job = Job()
            PreferenceDataStoreFactory.create(scope = CoroutineScope(job + Dispatchers.IO)) { saved }
                .edit { it[stringPreferencesKey("theme")] = "fruitcake" }
            job.cancelAndJoin()
        }

        BackupArchiveStagedSettingsValidator.validate(saved.copyTo(staged(directory, saved.name), overwrite = true))
    }

    @Test
    fun malformedSettingsAreStillRejected() = inTemporaryDirectory { directory ->
        val broken = staged(directory, "settings.preferences_pb").apply { writeBytes(byteArrayOf(0x80.toByte())) }
        assertThrows(Exception::class.java) { BackupArchiveStagedSettingsValidator.validate(broken) }
    }

    @Test
    fun stagedCopiesKeepTheirExtension() {
        assertEquals(".staged.preferences_pb", BackupArchiveEntryPolicy.stagedSuffix("settings.preferences_pb"))
        assertEquals(".staged.db", BackupArchiveEntryPolicy.stagedSuffix("song.db"))
        assertEquals(".staged", BackupArchiveEntryPolicy.stagedSuffix("song"))
    }

    private fun staged(directory: File, name: String): File =
        Files.createTempFile(directory.toPath(), "exhale-restore-$name-", BackupArchiveEntryPolicy.stagedSuffix(name)).toFile()

    private fun inTemporaryDirectory(block: (File) -> Unit) {
        val directory = Files.createTempDirectory("restore-settings").toFile()
        try {
            block(directory)
        } finally {
            directory.deleteRecursively()
        }
    }
}
