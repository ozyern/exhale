/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.integrations

import com.ozyern.exhale.connect.ConnectAction
import com.ozyern.exhale.connect.ConnectHost
import com.ozyern.exhale.connect.ConnectMessage
import com.ozyern.exhale.connect.ConnectTrack
import com.ozyern.exhale.connect.LibrarySync
import com.ozyern.exhale.connect.PlayEntry
import com.ozyern.exhale.connect.positionAt
import com.ozyern.exhale.connect.receivedNow
import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.desktop.data.ListeningLog
import com.ozyern.exhale.connect.PairStore
import com.ozyern.exhale.connect.PairedDevice
import com.ozyern.exhale.desktop.player.DesktopPlayer
import com.ozyern.exhale.desktop.player.PlayerState
import com.ozyern.exhale.innertube.models.Artist
import com.ozyern.exhale.innertube.models.SongItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

/**
 * Exhale Connect on Windows: the phone side of the Wi-Fi link lands here. Pair once from Settings →
 * Connected devices; after that the phone finds this PC and connects by itself whenever both are on
 * the same Wi-Fi. A connected phone sees what is playing here and can control it, and either side
 * can hand what it is playing over to the other.
 */
object DesktopConnect {
    private val _devices = MutableStateFlow<List<PairedDevice>>(emptyList())
    /** Every phone this PC has paired with. */
    val devices: StateFlow<List<PairedDevice>> = _devices.asStateFlow()

    private val _connected = MutableStateFlow<Set<String>>(emptySet())
    /** Ids of the paired phones linked right now. */
    val connected: StateFlow<Set<String>> = _connected.asStateFlow()

    private val _pairingCode = MutableStateFlow<String?>(null)
    /** The code to show while pairing is open. */
    val pairingCode: StateFlow<String?> = _pairingCode.asStateFlow()

    private val _phone = MutableStateFlow<Pair<String, ConnectMessage.NowPlaying>?>(null)
    /** What the connected phone is playing, and which phone: drives the PC's remote for it. */
    val phone: StateFlow<Pair<String, ConnectMessage.NowPlaying>?> = _phone.asStateFlow()

    private val _phoneLyrics = MutableStateFlow<ConnectMessage.Lyrics?>(null)
    /** The timed lyrics of what the phone is playing, as it sent them; check the song id. */
    val phoneLyrics: StateFlow<ConnectMessage.Lyrics?> = _phoneLyrics.asStateFlow()

    /** The lyrics of this PC's song, last told to the phones: sent again when a phone comes in. */
    @Volatile private var ownLyrics: ConnectMessage.Lyrics? = null

    private var host: ConnectHost? = null
    private var library: LibrarySync? = null
    private var player: DesktopPlayer? = null
    private var scope: CoroutineScope? = null

    fun start(player: DesktopPlayer, scope: CoroutineScope) {
        if (host != null) return
        this.player = player
        this.scope = scope
        val store = PairStore(dataDir())
        val sync = LibrarySync(dataDir())
        library = sync
        _devices.value = store.devices()
        val created = ConnectHost(
            store = store,
            selfName = ::pcName,
            onPeersChanged = { devices ->
                _devices.value = devices
                _connected.value = host?.connectedIds().orEmpty()
                val phone = _phone.value
                if (phone != null && phone.first !in _connected.value) {
                    _phone.value = null
                    _phoneLyrics.value = null
                    // The phone's gone: its song stays here, paused, ready to play on.
                    scope.launch(Dispatchers.Main) { player.endMirror(); lastPhone = null }
                }
            },
            onMessage = { peerId, message -> scope.launch(Dispatchers.Main) { handle(peerId, message) } },
            log = ::logConnect,
            onPeerJoined = { peerId ->
                // The code is spent the moment a phone pairs with it.
                _pairingCode.value = null
                host?.send(peerId, nowPlaying(player))
                // Likes and history both ways: everything once on arrival, then changes as they happen.
                host?.send(peerId, sync.snapshot())
                ownLyrics?.let { host?.send(peerId, it) }
            },
        )
        host = created
        scope.launch(Dispatchers.IO) { created.start() }

        // What is playing, sent when it changes: the song, play/pause, a seek, the queue, the volume.
        // The phone carries the position forward between messages from [ConnectMessage.NowPlaying.sentAtMs].
        scope.launch {
            player.state
                .map { s -> Snapshot(s.current?.id, s.isPlaying && !s.isLoading && !s.isBuffering, s.seekGeneration, s.volume, s.index, s.queue.size) }
                .distinctUntilChanged()
                // The phone's own song shown here is not news to the phone.
                .collect { if (player.remoteDevice.value == null) sendState() }
        }
        // The playing song's lyrics, for the phone (and its watch) to show in step with it. Asked
        // once the duration is known, as the player's own lyrics are, so both share one lookup.
        scope.launch {
            player.state
                .map { s -> s.current?.let { it to (s.durationSeconds > 0) } }
                .distinctUntilChanged()
                .collectLatest { pair ->
                    val (song, durationKnown) = pair ?: return@collectLatest
                    if (!durationKnown || player.remoteDevice.value != null) return@collectLatest
                    val lyrics = runCatching {
                        com.ozyern.exhale.desktop.lyrics.LyricsRepository.lyricsFor(song, player.state.value.durationSeconds.toInt())
                    }.getOrNull()
                    val message = ConnectMessage.Lyrics(song.id, lyrics?.toLrc().orEmpty())
                    if (message != ownLyrics) {
                        ownLyrics = message
                        host?.broadcast(message)
                    }
                }
        }
        // Likes: whatever changed here since last time is told to the phone.
        scope.launch(Dispatchers.IO) {
            DesktopPrefs.favorites.collect { favorites ->
                val changes = sync.localLikes(favorites.map { it.toTrack() })
                if (changes.isNotEmpty()) host?.broadcast(ConnectMessage.Library(likes = changes))
            }
        }
        // Plays: each one this PC's listening log records, with how long it was heard, so the
        // phone's listening time counts it too. And once, the history from before plays were shared
        // in full (it goes out with every snapshot from then on).
        scope.launch(Dispatchers.IO) {
            val seeded = sync.seedPlays { ListeningLog.all().map { PlayEntry(it.song.toTrack(), it.at, it.listenedMs) } }
            if (seeded.isNotEmpty()) host?.broadcast(ConnectMessage.Library(plays = seeded))
            ListeningLog.recorded.collect { event ->
                val plays = sync.localPlays(listOf(PlayEntry(event.song.toTrack(), event.at, event.listenedMs)))
                if (plays.isNotEmpty()) host?.broadcast(ConnectMessage.Library(plays = plays))
            }
        }

        // And now and then while playing, so a drift between the two clocks never builds up.
        scope.launch {
            while (true) {
                delay(15_000)
                if (player.state.value.isPlaying) sendState()
            }
        }
    }

    fun stop() {
        host?.stop()
        host = null
    }

    /**
     * Links coming and going, with the time, in connect.log beside the pairing data: what a flaky
     * connection is diagnosed from. Started afresh once it passes 256 KB, so it never grows unbounded.
     */
    private fun logConnect(line: String) {
        runCatching {
            val file = java.io.File(dataDir(), "connect.log")
            if (file.length() > 256 * 1024) file.delete()
            file.appendText("${java.time.LocalDateTime.now().withNano(0)} $line" + System.lineSeparator())
        }
    }

    /** Opens pairing: shows a code for two minutes. */
    fun startPairing() {
        _pairingCode.value = host?.openPairing()
        scope?.launch {
            delay(120_000)
            _pairingCode.value = null
        }
    }

    fun cancelPairing() {
        host?.closePairing()
        _pairingCode.value = null
    }

    fun forget(id: String) {
        host?.forget(id)
        _connected.value = host?.connectedIds().orEmpty()
    }

    /**
     * This PC's addresses on its local networks, for the phone to type in when the Wi-Fi drops the
     * broadcast it would otherwise find the PC with. Physical adapters only: no VPN or virtual ones.
     */
    fun localAddresses(): List<String> = runCatching {
        java.net.NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual && !it.isPointToPoint }
            .filterNot { iface ->
                val name = (iface.displayName + " " + iface.name).lowercase()
                listOf("virtual", "vmware", "hyper-v", "vethernet", "wsl", "tap", "tun", "vpn", "vgate", "loopback", "bluetooth").any { it in name }
            }
            .flatMap { iface -> iface.inetAddresses.toList() }
            .filterIsInstance<java.net.Inet4Address>()
            .filter { it.isSiteLocalAddress }
            .map { it.hostAddress }
            .distinct()
    }.getOrDefault(emptyList())

    /** The connected phone's name, or null when none is linked: names the "Continue on" item. */
    fun connectedPhoneName(): String? {
        val id = _connected.value.firstOrNull() ?: return null
        return _devices.value.firstOrNull { it.id == id }?.name ?: "phone"
    }

    /** Remote control of the phone from the PC. */
    fun commandPhone(action: ConnectAction, value: Long? = null) {
        val id = _phone.value?.first ?: _connected.value.firstOrNull() ?: return
        host?.send(id, ConnectMessage.Command(action, value))
    }

    /**
     * "Play here": this PC takes over what the phone is playing, from where it is, and the phone
     * pauses. False when the phone has nothing to hand over.
     */
    fun takeOverFromPhone(): Boolean {
        val player = player ?: return false
        val (peerId, remote) = _phone.value ?: return false
        // Showing the phone's song already: it simply plays on here, from the phone's place.
        if (player.remoteDevice.value != null) {
            lastPhone = null
            host?.send(peerId, ConnectMessage.Command(ConnectAction.PAUSE))
            player.carryOnHere()
            return true
        }
        val songs = remote.queue.ifEmpty { listOfNotNull(remote.track) }.map { it.toSongItem() }
        if (songs.isEmpty()) return false
        player.play(songs, remote.index.coerceIn(0, songs.lastIndex), remote.positionAt(System.currentTimeMillis()) / 1000.0, carryOn = true)
        host?.send(peerId, ConnectMessage.Command(ConnectAction.PAUSE))
        return true
    }

    /** "Continue on phone": the phone takes over this queue where it is, and this PC pauses. */
    fun handOffToPhone(to: String? = null): Boolean {
        val player = player ?: return false
        val id = to?.takeIf { it in _connected.value } ?: _connected.value.firstOrNull() ?: return false
        val state = player.state.value
        if (state.current == null) return false
        host?.send(
            id,
            ConnectMessage.Handoff(
                queue = state.queue.map { it.toTrack() },
                index = state.index,
                positionMs = (player.position.value * 1000).toLong(),
            ),
        )
        if (state.isPlaying) player.togglePlayPause()
        return true
    }

    private fun handle(peerId: String, message: ConnectMessage) {
        val player = player ?: return
        when (message) {
            is ConnectMessage.Command -> command(player, message)
            is ConnectMessage.Handoff -> {
                val songs = message.queue.map { it.toSongItem() }
                if (songs.isEmpty()) return
                // The music is coming here: no longer the phone's song on show, or it would go back.
                player.endMirror()
                lastPhone = null
                player.play(songs, message.index.coerceIn(0, songs.lastIndex), message.positionMs / 1000.0, carryOn = true)
                if (!message.play) scope?.launch { delay(1_500); if (player.state.value.isPlaying) player.togglePlayPause() }
            }
            // On this PC's clock: the phone's may be seconds off, which showed as a jumpy position.
            is ConnectMessage.NowPlaying -> {
                val received = message.receivedNow()
                _phone.value = peerId to received
                updateMirror(player, peerId, received)
                getReady(player, received)
            }
            is ConnectMessage.Library -> applyLibrary(message)
            is ConnectMessage.Lyrics -> _phoneLyrics.value = message
            else -> Unit
        }
    }

    private var preparing: kotlinx.coroutines.Job? = null
    private var prepared: String? = null

    /** What the phone is listening to, and what comes next there, made ready here: it may be asked for on this PC. */
    private fun getReady(player: DesktopPlayer, phone: ConnectMessage.NowPlaying) {
        val track = phone.track ?: return
        if (!phone.playing || track.id == prepared) return
        prepared = track.id
        preparing?.cancel()
        preparing = scope?.launch(Dispatchers.Main) {
            // Not for songs skipped past.
            delay(1_000)
            listOfNotNull(track, phone.queue.getOrNull(phone.index + 1)).distinctBy { it.id }.forEach { player.prepare(it.toSongItem()) }
        }
    }

    /** The phone's last word while it plays in this PC's player, to tell a seek from playback. */
    private var lastPhone: ConnectMessage.NowPlaying? = null

    /**
     * The phone's playback in this PC's own player while the phone plays and this PC does not, so
     * the bar, the player and its lyrics show it (see [DesktopPlayer.mirror]). It ends when the
     * phone has nothing; anything played here ends it too.
     */
    private fun updateMirror(player: DesktopPlayer, peerId: String, phone: ConnectMessage.NowPlaying) {
        val mirroring = player.remoteDevice.value != null
        val track = phone.track
        if (track == null) {
            if (mirroring) player.endMirror()
            lastPhone = null
            return
        }
        if (!mirroring && (!phone.playing || player.state.value.isPlaying)) return
        val now = System.currentTimeMillis()
        val previous = lastPhone
        val jumped = previous == null || previous.track?.id != track.id ||
            kotlin.math.abs(previous.positionAt(now) - phone.positionAt(now)) > 1_500
        val queue = phone.queue.ifEmpty { listOf(track) }
        val name = _devices.value.firstOrNull { it.id == peerId }?.name ?: "phone"
        player.mirror(
            source = DesktopPlayer.Remote(
                device = name,
                command = { action, value -> host?.send(peerId, ConnectMessage.Command(action, value)) },
                playThere = { songs, index ->
                    host?.send(
                        peerId,
                        ConnectMessage.Handoff(songs.drop(index).take(HANDOFF_QUEUE).map { it.toTrack() }, 0, 0L),
                    )
                },
            ),
            queue = queue.map { it.toSongItem() },
            index = phone.index.coerceIn(0, queue.lastIndex),
            positionSeconds = phone.positionAt(now) / 1000.0,
            playing = phone.playing,
            jumped = jumped,
            volume = phone.volume,
        )
        lastPhone = phone
    }

    /** Brings this PC's likes and history in line with what the phone sent. */
    private fun applyLibrary(message: ConnectMessage.Library) {
        val sync = library ?: return
        // Sound Chem counts from everything the phone told: what it already has, from here or from Google
        // Drive, it knows by itself.
        SoundChemCloud.receive(message.plays)
        val merge = sync.merge(message)
        if (merge.isEmpty) return
        merge.like.forEach { track -> if (!DesktopPrefs.isFavorite(track.id)) DesktopPrefs.toggleFavorite(track.toSongItem()) }
        merge.unlike.forEach { id -> DesktopPrefs.favorites.value.firstOrNull { it.id == id }?.let(DesktopPrefs::toggleFavorite) }
        if (merge.plays.isNotEmpty()) {
            // History in play order across both devices; what was here before pairing follows it.
            // This PC's own record of a song where it has one (it carries artist and album ids).
            val own = DesktopPrefs.history.value.associateBy { it.id }
            // This PC's record wins (it has artist and album ids) unless it lost its artists and the
            // other side still has them; then the other side's names stand in.
            val timed = sync.recentPlays().map { play ->
                val mine = own[play.track.id]
                if (mine != null && mine.artists.isNotEmpty()) mine else (mine?.withArtistsFrom(play.track) ?: play.track.toSongItem())
            }
            val timedIds = timed.mapTo(HashSet()) { it.id }
            val rebuilt = (timed + DesktopPrefs.history.value.filterNot { it.id in timedIds })
                // History entries that lost their artists earlier are mended from the ledger.
                .map { song -> if (song.artists.isEmpty()) sync.bestTrack(song.id)?.let(song::withArtistsFrom) ?: song else song }
            DesktopPrefs.replaceHistory(rebuilt)
        }
    }

    private fun command(player: DesktopPlayer, command: ConnectMessage.Command) {
        val state = player.state.value
        when (command.action) {
            ConnectAction.PLAY -> if (!state.isPlaying) player.togglePlayPause()
            ConnectAction.PAUSE -> if (state.isPlaying) player.togglePlayPause()
            ConnectAction.TOGGLE -> player.togglePlayPause()
            ConnectAction.NEXT -> player.next()
            ConnectAction.PREVIOUS -> player.previous()
            ConnectAction.SEEK -> command.value?.let { player.seekTo(it / 1000.0) }
            ConnectAction.VOLUME -> command.value?.let { player.setVolume(it.toInt().coerceIn(0, 100)) }
            // Counted from the playing song, as the queue in [nowPlaying] is.
            ConnectAction.SKIP_TO -> command.value?.let { player.skipTo(state.index + it.toInt()) }
        }
    }

    private fun sendState() {
        val player = player ?: return
        host?.broadcast(nowPlaying(player))
    }

    private fun nowPlaying(player: DesktopPlayer): ConnectMessage.NowPlaying {
        val state: PlayerState = player.state.value
        return ConnectMessage.NowPlaying(
            track = state.current?.toTrack(),
            // Only while the sound is really moving: a song still loading (or a stream waiting on
            // data) said "playing", the phone ran its lyrics on ahead, and they jumped back to the
            // start once the song began.
            playing = state.isPlaying && !state.isLoading && !state.isBuffering && player.remoteDevice.value == null,
            positionMs = (player.position.value * 1000).toLong(),
            volume = state.volume,
            // The phone shows what is up next; a few dozen is plenty and keeps the message small.
            queue = state.queue.drop(state.index.coerceAtLeast(0)).take(QUEUE_SENT).map { it.toTrack() },
            index = 0,
            sentAtMs = System.currentTimeMillis(),
        )
    }

    private data class Snapshot(val id: String?, val playing: Boolean, val seek: Int, val volume: Int, val index: Int, val size: Int)

    private fun pcName(): String = System.getenv("COMPUTERNAME")?.takeIf { it.isNotBlank() }
        ?.let { name -> name.lowercase().replaceFirstChar { it.uppercase() } } ?: "Exhale for Windows"

    private fun dataDir(): File = File(
        System.getenv("APPDATA")?.let(::File) ?: File(System.getProperty("user.home")),
        "Exhale",
    )

    private const val QUEUE_SENT = 50
    /** Songs sent with a queue handed to the phone: plenty to play on, and the message stays small. */
    private const val HANDOFF_QUEUE = 100

    /** Drops the links to the phones; each finds this PC again by itself in a second or two. */
    fun reconnect() {
        host?.reconnectAll()
    }
}

/** Timed lines as LRC, the form the phone reads; nothing for lyrics that are not timed. */
private fun com.ozyern.exhale.desktop.lyrics.Lyrics.toLrc(): String {
    val synced = this as? com.ozyern.exhale.desktop.lyrics.Lyrics.Synced ?: return ""
    return synced.lines.joinToString("\n") { line ->
        val centis = line.timeMs.coerceAtLeast(0) / 10
        "[%02d:%02d.%02d]%s".format(centis / 6000, centis / 100 % 60, centis % 100, line.text)
    }
}

internal fun SongItem.toTrack() = ConnectTrack(
    id = id,
    title = title,
    artists = artists.joinToString { it.name },
    album = album?.name,
    artworkUrl = thumbnail,
    durationMs = (duration ?: 0) * 1000L,
)

/** This song with [track]'s artist names when it has none of its own. */
private fun SongItem.withArtistsFrom(track: ConnectTrack): SongItem =
    if (artists.isNotEmpty() || track.artists.isBlank()) this
    else copy(artists = track.artists.split(", ").filter { it.isNotBlank() }.map { Artist(it, null) })

internal fun ConnectTrack.toSongItem() = SongItem(
    id = id,
    title = title,
    artists = artists.split(", ").filter { it.isNotBlank() }.map { Artist(it, null) },
    // No album: the phone sends its name but not its id, and an album page needs the id.
    duration = (durationMs / 1000).toInt().takeIf { it > 0 },
    thumbnail = artworkUrl.orEmpty(),
)
