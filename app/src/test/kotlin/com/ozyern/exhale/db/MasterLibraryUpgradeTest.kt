/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Installing this build over Exhale master (the OpenTune-based app, library schema 27) must keep
 * everyone's library: songs and their artists, likes, playlists, play history and lyrics.
 *
 * The library is made exactly as master made it, from master's own exported schema
 * (test resources: master-schema/27.json, copied from master's app/schemas), then opened the way
 * this build opens it on first launch after the update.
 */
@RunWith(RobolectricTestRunner::class)
// A bare Application: the app's own starts native settings storage and Koin, neither of which a JVM test has.
@Config(sdk = [35], application = android.app.Application::class)
class MasterLibraryUpgradeTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "song.db"
    private lateinit var dbFile: File

    @Before
    fun writeMastersLibrary() {
        dbFile = context.getDatabasePath(name)
        dbFile.parentFile?.mkdirs()
        listOf("", "-wal", "-shm", ForeignSchemaRepair.BACKUP_SUFFIX).forEach { File(dbFile.path + it).delete() }

        val schema = JSONObject(
            javaClass.classLoader!!.getResource("master-schema/27.json")!!.readText(),
        ).getJSONObject("database")

        val db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            val entities = schema.getJSONArray("entities")
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val table = entity.getString("tableName")
                db.execSQL(entity.getString("createSql").replace("\${TABLE_NAME}", table))
                val indices = entity.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) {
                    db.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", table))
                }
            }
            schema.optJSONArray("views")?.let { views ->
                for (i in 0 until views.length()) {
                    val view = views.getJSONObject(i)
                    db.execSQL(view.getString("createSql").replace("\${VIEW_NAME}", view.getString("viewName")))
                }
            }
            // Master's own identity, as Room left it: this file is master's, not this build's.
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) db.execSQL(setup.getString(i))

            // A small but complete library.
            db.execSQL("INSERT INTO song (id, title, duration, liked, totalPlayTime, thumbnailUrl) VALUES ('s1', 'Espresso', 175, 1, 525000, 'https://img/s1')")
            db.execSQL("INSERT INTO song (id, title, duration, liked, totalPlayTime) VALUES ('s2', 'Juno', 223, 0, 0)")
            db.execSQL("INSERT INTO artist (id, name, lastUpdateTime) VALUES ('a1', 'Sabrina Carpenter', 0)")
            db.execSQL("INSERT INTO song_artist_map (songId, artistId, position) VALUES ('s1', 'a1', 0), ('s2', 'a1', 0)")
            db.execSQL("INSERT INTO playlist (id, name) VALUES ('p1', 'Road trip')")
            db.execSQL("INSERT INTO playlist_song_map (playlistId, songId, position) VALUES ('p1', 's1', 0), ('p1', 's2', 1)")
            db.execSQL("INSERT INTO event (songId, timestamp, playTime) VALUES ('s1', 1700000000000, 175000)")
            db.execSQL("INSERT INTO lyrics (id, lyrics) VALUES ('s1', '[00:01.00]Now he''s thinking about me')")
            db.version = 27
        } finally {
            db.close()
        }
    }

    @After
    fun cleanUp() {
        listOf("", "-wal", "-shm", ForeignSchemaRepair.BACKUP_SUFFIX).forEach { File(dbFile.path + it).delete() }
    }

    @Test
    fun theUpdateKeepsTheWholeLibrary() {
        val upgraded = InternalDatabase.newInstance(context, name)
        try {
            val db = upgraded.openHelper.writableDatabase
            assertEquals(INTERNAL_DATABASE_VERSION, db.version)
            assertEquals(listOf("Espresso", "Juno"), db.strings("SELECT title FROM song ORDER BY title"))
            assertEquals(listOf("s1"), db.strings("SELECT id FROM song WHERE liked = 1"))
            assertEquals(listOf("Sabrina Carpenter", "Sabrina Carpenter"), db.strings(
                "SELECT a.name FROM song_artist_map m JOIN artist a ON a.id = m.artistId ORDER BY m.songId",
            ))
            assertEquals(listOf("s1", "s2"), db.strings(
                "SELECT songId FROM playlist_song_map WHERE playlistId = 'p1' ORDER BY position",
            ))
            assertEquals(listOf("Road trip"), db.strings("SELECT name FROM playlist"))
            assertEquals(listOf("s1"), db.strings("SELECT songId FROM event"))
            assertTrue(db.strings("SELECT lyrics FROM lyrics WHERE id = 's1'").single().contains("thinking about me"))
        } finally {
            upgraded.close()
        }
    }

    @Test
    fun masterLibraryIsCopiedAsideBeforeAnythingChanges() {
        InternalDatabase.newInstance(context, name).apply { openHelper.writableDatabase; close() }
        val backup = File(dbFile.path + ForeignSchemaRepair.BACKUP_SUFFIX)
        assertTrue("an untouched copy of master's library is kept", backup.exists())
        SQLiteDatabase.openDatabase(backup.path, null, SQLiteDatabase.OPEN_READONLY).use { copy ->
            assertEquals(27, copy.version)
            copy.rawQuery("SELECT COUNT(*) FROM song", null).use { it.moveToFirst(); assertEquals(2, it.getInt(0)) }
        }
    }

    @Test
    fun aSecondLaunchChangesNothing() {
        InternalDatabase.newInstance(context, name).apply { openHelper.writableDatabase; close() }
        val reopened = InternalDatabase.newInstance(context, name)
        try {
            assertEquals(listOf("Espresso", "Juno"), reopened.openHelper.writableDatabase.strings("SELECT title FROM song ORDER BY title"))
        } finally {
            reopened.close()
        }
    }

    private fun androidx.sqlite.db.SupportSQLiteDatabase.strings(sql: String): List<String> =
        query(sql).use { cursor -> buildList { while (cursor.moveToNext()) add(cursor.getString(0)) } }
}
