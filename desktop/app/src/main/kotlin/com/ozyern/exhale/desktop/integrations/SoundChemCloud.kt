/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.integrations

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
import com.ozyern.exhale.connect.soundchem.ChemVault
import com.ozyern.exhale.connect.soundchem.DriveAppData
import com.ozyern.exhale.connect.soundchem.GoogleSignIn
import com.ozyern.exhale.connect.soundchem.LoopbackRedirect
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.ListeningLog
import com.ozyern.exhale.innertube.models.Album
import com.ozyern.exhale.innertube.models.Artist
import com.ozyern.exhale.innertube.models.SongItem
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.WString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Your Sound Chem on the listener's other devices, and back again after a reinstall: kept in the hidden
 * app folder of their Google Drive, and told to the phone over Exhale Connect. Both go through one
 * [ChemSync], which is what keeps a play that came both ways from counting twice.
 */
object SoundChemCloud {
    private val clientId = System.getProperty("exhale.google.client").orEmpty()
    private val clientSecret = System.getProperty("exhale.google.secret").orEmpty()

    /** False in a build made without a Google client id: there is nobody to sign in with. */
    val isConfigured: Boolean get() = clientId.isNotEmpty()

    private val directory get() = File(DesktopPrefs.dataDir, "sound-chem")

    private val http by lazy {
        val client = OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
        ChemHttp { method, url, headers, body, type ->
            val request = Request.Builder().url(url).method(method, body?.toRequestBody(type?.toMediaType()))
            headers.forEach { (name, value) -> request.header(name, value) }
            client.newCall(request.build()).execute().use { ChemHttp.Reply(it.code, it.body.bytes()) }
        }
    }

    private val google by lazy { GoogleSignIn(http, WindowsVault(File(directory, "google.bin")), clientId, clientSecret) }

    private object Settings : ChemSettings {
        override var account: String?
            get() = DesktopPrefs.raw("sound_chem_account")
            set(value) = DesktopPrefs.putAll(mapOf("sound_chem_account" to value))
        override var signedIn: Boolean
            get() = isConfigured && DesktopPrefs.raw("sound_chem_signed_in") == "true"
            set(value) = DesktopPrefs.putAll(mapOf("sound_chem_signed_in" to value.toString()))
        override var lastSyncedAt: Long
            get() = DesktopPrefs.raw("sound_chem_synced_at")?.toLongOrNull() ?: 0
            set(value) = DesktopPrefs.putAll(mapOf("sound_chem_synced_at" to value.toString()))
        override var auto: Boolean
            get() = DesktopPrefs.raw("sound_chem_auto") != "false"
            set(value) = DesktopPrefs.putAll(mapOf("sound_chem_auto" to value.toString()))
    }

    private val _status = MutableStateFlow(ChemStatus())
    val status: StateFlow<ChemStatus> = _status.asStateFlow()

    private val service = ChemService(
        settings = Settings,
        cloud = { DriveAppData(http, google) },
        makeSync = {
            val ledger = ChemLedger(File(directory, "ledger"))
            val name = System.getenv("COMPUTERNAME")?.takeIf { it.isNotBlank() } ?: "Windows PC"
            ChemSync(ledger, Log, ChemDevice(ledger.deviceId, name, Platform), File(directory, "cloud"))
        },
        onStatus = { _status.value = it },
        onError = { System.err.println("Sound Chem sync: $it") },
    ).also { _status.value = it.status }

    /** How many of this PC's plays the service has been told of. */
    @Volatile private var told = 0

    /** After the window has settled. Nothing is read or asked for until a while after that. */
    fun start(scope: CoroutineScope) {
        service.start()
        scope.launch(Dispatchers.Default) {
            ListeningLog.recorded.collect {
                told = ListeningLog.recordedHere
                service.heard()
            }
        }
    }

    /** On the way out, after the song that was playing has been written down. */
    fun finish() {
        if (ListeningLog.recordedHere > told) service.heard()
        service.finish(timeoutMs = 2_500)
    }

    fun syncNow() = service.syncNow()

    fun setAuto(on: Boolean) = service.setAuto(on)

    /** Opens Google's page in the browser and waits for the answer. Cancelling the caller gives up on it. */
    suspend fun signIn(open: (String) -> Unit) {
        val redirect = withContext(Dispatchers.IO) { LoopbackRedirect() }
        redirect.use {
            val request = google.begin(redirect.uri)
            open(request.url)
            val query = suspendCancellableCoroutine { waiting ->
                waiting.invokeOnCancellation { redirect.close() }
                Thread({
                    try {
                        val answer = redirect.await()
                        if (waiting.isActive) waiting.resume(answer)
                    } catch (e: IOException) {
                        if (waiting.isActive) waiting.resumeWithException(e)
                    }
                }, "exhale-google-sign-in").apply { isDaemon = true }.start()
            }
            withContext(Dispatchers.IO) { google.finish(request, query) }
        }
        service.signedIn()
    }

    suspend fun signOut() {
        service.signedOut()
        withContext(Dispatchers.IO) { google.signOut() }
    }

    /** What the phone told over Exhale Connect: everything it knows of, each time the link opens. */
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
                // A phone from before this was sent says nothing: the song's length stands in.
                playedMs = play.listenedMs.takeIf { it > 0 } ?: track.durationMs,
                timestampUtc = play.atMs,
            )
        }
        service.use({ it.receive(heard) })
    }

    suspend fun export(): ByteArray = onLedger { it.export() }

    /** How many plays were new, or null for a file that isn't a Sound Chem one. */
    suspend fun import(bytes: ByteArray): Int? = onLedger { it.import(bytes) }

    private suspend fun <T> onLedger(block: (ChemSync) -> T): T = suspendCancellableCoroutine { waiting ->
        service.use(block) { result -> if (waiting.isActive) waiting.resumeWith(result) }
    }

    private const val Platform = "windows"

    /** The listening log, as the ledger reads and adds to it. Read whole each time: it is in memory, and it can be swapped by hand. */
    private object Log : ChemHistory {
        override fun readInto(ledger: ChemLedger): Boolean {
            val before = ledger.size
            ledger.add(ListeningLog.all().map { it.toPlay(ledger.deviceId) })
            return ledger.size != before
        }

        override fun add(plays: List<ChemPlay>) = ListeningLog.add(plays.map { it.toEvent() })

        override fun remove(plays: List<ChemPlay>) {
            val gone = plays.mapTo(HashSet()) { it.id }
            ListeningLog.removeIf { ChemPlay.id(it.song.id, it.at) in gone }
        }
    }

    private fun ListeningLog.Event.toPlay(here: String) = ChemPlay(
        id = ChemPlay.id(song.id, at),
        trackId = song.id,
        title = song.title,
        artist = song.artists.joinToString { it.name },
        artists = song.artists.map { ChemArtist(it.name, it.id) },
        album = song.album?.name,
        albumId = song.album?.id,
        artworkUrl = song.thumbnail.ifBlank { null },
        durationMs = (song.duration ?: 0) * 1000L,
        playedMs = listenedMs,
        timestampUtc = at,
        source = source,
        deviceId = device.ifEmpty { if (source == Platform) here else "" },
    )

    private fun ChemPlay.toEvent() = ListeningLog.Event(
        at = timestampUtc,
        listenedMs = playedMs,
        song = SongItem(
            id = trackId,
            title = title,
            artists = artists.ifEmpty { listOf(ChemArtist(artist)) }.filter { it.name.isNotBlank() }.map { Artist(it.name, it.id) },
            album = albumId?.let { id -> album?.let { Album(it, id) } },
            duration = (durationMs / 1000).toInt().takeIf { it > 0 },
            thumbnail = artworkUrl.orEmpty(),
        ),
        source = source,
        device = deviceId,
    )
}

/** A file only this Windows account on this PC can open, sealed by Windows' own data protection (DPAPI). */
internal class WindowsVault(private val file: File) : ChemVault {
    @Structure.FieldOrder("size", "data")
    class Blob : Structure() {
        @JvmField var size = 0
        @JvmField var data: Pointer? = null
    }

    @Suppress("FunctionName")
    private interface Crypt32 : Library {
        fun CryptProtectData(input: Blob, description: WString?, entropy: Blob?, reserved: Pointer?, prompt: Pointer?, flags: Int, output: Blob): Boolean
        fun CryptUnprotectData(input: Blob, description: Pointer?, entropy: Blob?, reserved: Pointer?, prompt: Pointer?, flags: Int, output: Blob): Boolean
    }

    @Suppress("FunctionName")
    private interface Kernel32 : Library {
        fun LocalFree(memory: Pointer): Pointer?
    }

    private val crypt by lazy { Native.load("Crypt32", Crypt32::class.java) }
    private val kernel by lazy { Native.load("Kernel32", Kernel32::class.java) }

    override fun load(): ByteArray? = if (file.isFile) convert(file.readBytes()) { from, to -> crypt.CryptUnprotectData(from, null, null, null, null, NoUi, to) } else null

    override fun save(secret: ByteArray?) {
        if (secret == null) {
            file.delete()
            return
        }
        val sealed = convert(secret) { from, to -> crypt.CryptProtectData(from, null, null, null, null, NoUi, to) } ?: throw IOException("Windows wouldn't seal the sign-in")
        file.parentFile.mkdirs()
        file.writeBytes(sealed)
    }

    private fun convert(bytes: ByteArray, call: (Blob, Blob) -> Boolean): ByteArray? {
        val memory = Memory(bytes.size.toLong()).apply { write(0, bytes, 0, bytes.size) }
        val from = Blob().apply { size = bytes.size; data = memory }
        val to = Blob()
        if (!call(from, to)) return null
        val result = to.data ?: return null
        return result.getByteArray(0, to.size).also { kernel.LocalFree(result) }
    }

    private companion object {
        /** CRYPTPROTECT_UI_FORBIDDEN */
        const val NoUi = 0x1
    }
}
