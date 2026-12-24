/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.soundchem

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.core.content.edit
import com.music.innertube.models.Album
import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import com.ozyern.exhale.connect.PlayEntry
import com.ozyern.exhale.connect.soundchem.ChemArtist
import com.ozyern.exhale.connect.soundchem.ChemDevice
import com.ozyern.exhale.connect.soundchem.ChemHistory
import com.ozyern.exhale.connect.soundchem.ChemHttp
import com.ozyern.exhale.connect.soundchem.ChemLedger
import com.ozyern.exhale.connect.soundchem.ChemPlay
import com.ozyern.exhale.connect.soundchem.ChemService
import com.ozyern.exhale.connect.soundchem.ChemSettings
import com.ozyern.exhale.connect.soundchem.ChemStatus
import com.ozyern.exhale.connect.soundchem.ChemSync
import com.ozyern.exhale.connect.soundchem.DriveAppData
import com.ozyern.exhale.db.MusicDatabase
import com.ozyern.exhale.db.entities.AlbumEntity
import com.ozyern.exhale.db.entities.Event
import com.ozyern.exhale.db.entities.SongAlbumMap
import com.ozyern.exhale.db.entities.EventWithSong
import com.ozyern.exhale.models.MediaMetadata
import com.ozyern.exhale.models.toMediaMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import timber.log.Timber
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException

/**
 * Your Music Chem on the listener's other devices, and back again after a reinstall: kept in the hidden
 * app folder of their Google Drive, and told to the PC over Exhale Connect. Both go through one
 * [ChemSync], which is what keeps a play that came both ways from counting twice.
 */
object SoundChemCloud {
    /** False in a build made without a Google client id: there is nobody to sign in with. */
    val isConfigured: Boolean get() = GoogleAccess.isConfigured

    private lateinit var app: Application
    @Volatile private var service: ChemService? = null

    private val _status = MutableStateFlow(ChemStatus())
    val status: StateFlow<ChemStatus> = _status.asStateFlow()

    internal val http by lazy {
        val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
        ChemHttp { method, url, headers, body, type ->
            val request = Request.Builder().url(url).method(method, body?.toRequestBody(type?.toMediaType()))
            headers.forEach { (name, value) -> request.header(name, value) }
            client.newCall(request.build()).execute().use { ChemHttp.Reply(it.code, it.body.bytes()) }
        }
    }

    /** From the application's start, off the main thread: [watch] is what has to be on it. */
    fun init(application: Application, database: () -> MusicDatabase) {
        if (service != null) return
        app = application
        val made = ChemService(
            settings = Prefs(application),
            cloud = { DriveAppData(http, GoogleAccess.tokens(application)) },
            makeSync = {
                val directory = File(application.filesDir, "sound-chem")
                val ledger = ChemLedger(File(directory, "ledger"))
                ChemSync(ledger, RoomHistory(database()), ChemDevice(ledger.deviceId, deviceName(application), Platform), File(directory, "cloud"))
            },
            onStatus = { _status.value = it },
            onError = { Timber.tag("SoundChem").w(it, "Sync didn't go through") },
        )
        _status.value = made.status
        service = made
        made.start()
    }

    /** Syncs what was heard when the last of the app's screens goes away. */
    fun watch(application: Application) {
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            private var showing = 0
            override fun onActivityStarted(activity: Activity) { showing++ }
            override fun onActivityStopped(activity: Activity) {
                if (--showing == 0 && !activity.isChangingConfigurations) service?.leaving()
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    /** A play was written to the database. */
    fun heard() {
        service?.heard()
    }

    fun syncNow() {
        service?.syncNow()
    }

    fun setAuto(on: Boolean) {
        service?.setAuto(on)
    }

    internal fun signedIn() {
        service?.signedIn()
    }

    suspend fun signOut() {
        service?.signedOut()
        withContext(Dispatchers.IO) { GoogleAccess.signOut(app) }
    }

    /** What the PC told over Exhale Connect: everything it knows of, each time the link opens. */
    fun receive(plays: List<PlayEntry>) {
        if (plays.isEmpty()) return
        val heard = plays.map { play ->
            val track = play.track
            ChemPlay(
                id = ChemPlay.id(track.id, play.atMs),
                trackId = track.id,
                title = track.title,
                artist = track.artists,
                artists = track.artists.split(", ").filter { it.isNotBlank() }.map { ChemArtist(it) },
                album = track.album,
                artworkUrl = track.artworkUrl,
                durationMs = track.durationMs,
                // A PC from before this was sent says nothing: the song's length stands in.
                playedMs = play.listenedMs.takeIf { it > 0 } ?: track.durationMs,
                timestampUtc = play.atMs,
            )
        }
        service?.use({ it.receive(heard) })
    }

    /** The listening history was cleared here: it goes from Google Drive and the other devices too. */
    fun cleared() {
        val now = System.currentTimeMillis()
        service?.use({ it.drop(before = now) }) { syncNow() }
    }

    /** One play was removed from the history here. */
    fun removed(event: Event) {
        val id = ChemPlay.id(event.songId, event.timestamp.toEpochMs())
        service?.use({ it.drop(ids = setOf(id)) }) { heard() }
    }

    suspend fun export(): ByteArray = onLedger { it.export() }

    /** How many plays were new, or null for a file that isn't a Sound Chem one. */
    suspend fun import(bytes: ByteArray): Int? = onLedger { it.import(bytes) }

    private suspend fun <T> onLedger(block: (ChemSync) -> T): T = suspendCancellableCoroutine { waiting ->
        checkNotNull(service) { "Exhale is still starting" }.use(block) { result ->
            if (waiting.isActive) result.fold({ waiting.resumeWith(Result.success(it)) }, waiting::resumeWithException)
        }
    }

    /** Another history was restored over this one: it is read from the start on the next launch. */
    fun historyReplaced(context: Context) {
        File(context.filesDir, "sound-chem/ledger").deleteRecursively()
    }

    internal const val Platform = "android"

    private fun deviceName(context: Context): String =
        runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()?.takeIf { it.isNotBlank() } ?: Build.MODEL

    private class Prefs(context: Context) : ChemSettings {
        private val prefs = context.getSharedPreferences("sound_chem", Context.MODE_PRIVATE)
        override var account: String?
            get() = prefs.getString("account", null)
            set(value) = prefs.edit { putString("account", value) }
        override var signedIn: Boolean
            get() = isConfigured && prefs.getBoolean("signed_in", false)
            set(value) = prefs.edit { putBoolean("signed_in", value) }
        override var lastSyncedAt: Long
            get() = prefs.getLong("synced_at", 0)
            set(value) = prefs.edit { putLong("synced_at", value) }
        override var auto: Boolean
            get() = prefs.getBoolean("auto", true)
            set(value) = prefs.edit { putBoolean("auto", value) }
    }
}

/**
 * The play history in the database, as the ledger reads and adds to it. The cursor is the newest row read.
 *
 * The database keeps the phone's local time without saying which zone that was, so a row is turned into a
 * moment once, when it is first read, and the ledger keeps the answer: read again after a journey, the
 * whole history would look like plays never heard of.
 */
internal class RoomHistory(private val database: MusicDatabase) : ChemHistory {
    override fun readInto(ledger: ChemLedger): Boolean {
        // Fewer rows than were read already: another database was restored over this one.
        if (database.newestEventId() < ledger.cursor) ledger.reset()
        var any = false
        while (true) {
            val rows = database.eventsAfter(ledger.cursor, Page)
            if (rows.isEmpty()) return any
            any = true
            // Rows from before the ledger don't say where they were heard. Since then, what came from
            // another device is in the ledger before it is read here, so the rest was heard on this phone.
            val stamped = ledger.cursor > 0
            ledger.add(
                rows.map { row ->
                    val play = row.toPlay()
                    if (stamped && play.id !in ledger) play.copy(source = SoundChemCloud.Platform, deviceId = ledger.deviceId) else play
                },
                cursor = rows.last().event.id,
            )
        }
    }

    override fun add(plays: List<ChemPlay>) = runBlocking {
        plays.chunked(Page).forEach { page ->
            database.withTransaction {
                page.forEach { play ->
                    insert(play.toMediaMetadata())
                    val albumId = play.albumId
                    if (albumId != null && getSongByIdBlocking(play.trackId)?.album == null) {
                        // Enough for the album to be counted: Music Chem looks up the rest of one with no songs.
                        insert(AlbumEntity(id = albumId, title = play.album.orEmpty(), thumbnailUrl = play.artworkUrl, songCount = 0, duration = 0))
                        insert(SongAlbumMap(songId = play.trackId, albumId = albumId, index = 0))
                    }
                    insert(
                        Event(
                            songId = play.trackId,
                            timestamp = LocalDateTime.ofInstant(Instant.ofEpochMilli(play.timestampUtc), ZoneId.systemDefault()),
                            playTime = play.playedMs,
                        ),
                    )
                }
            }
        }
    }

    override fun remove(plays: List<ChemPlay>) = runBlocking {
        plays.chunked(Page).forEach { page ->
            database.withTransaction {
                page.forEach { deleteEvent(it.trackId, LocalDateTime.ofInstant(Instant.ofEpochMilli(it.timestampUtc), ZoneId.systemDefault())) }
            }
        }
    }

    private companion object {
        const val Page = 1_000
    }
}

internal fun LocalDateTime.toEpochMs(): Long = atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

internal fun EventWithSong.toPlay(): ChemPlay {
    val at = event.timestamp.toEpochMs()
    val track = song.toMediaMetadata()
    return ChemPlay(
        id = ChemPlay.id(event.songId, at),
        trackId = event.songId,
        title = track.title,
        artist = track.artists.joinToString { it.name },
        artists = track.artists.map { ChemArtist(it.name, it.id) },
        album = track.album?.title,
        albumId = track.album?.id,
        artworkUrl = track.thumbnailUrl,
        durationMs = track.duration.coerceAtLeast(0) * 1000L,
        playedMs = event.playTime.coerceAtLeast(0),
        timestampUtc = at,
    )
}

internal fun ChemPlay.toMediaMetadata(): MediaMetadata = SongItem(
    id = trackId,
    title = title,
    artists = artists.ifEmpty { listOf(ChemArtist(artist)) }.filter { it.name.isNotBlank() }.map { Artist(it.name, it.id) },
    album = albumId?.let { id -> album?.let { Album(it, id) } },
    duration = (durationMs / 1000).toInt().takeIf { it > 0 },
    thumbnail = artworkUrl.orEmpty(),
).toMediaMetadata()
