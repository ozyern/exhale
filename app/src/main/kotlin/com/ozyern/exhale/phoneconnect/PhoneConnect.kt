/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.phoneconnect

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.ozyern.exhale.connect.Beacon
import com.ozyern.exhale.connect.ConnectAction
import com.ozyern.exhale.connect.ConnectClient
import com.ozyern.exhale.connect.ConnectMessage
import com.ozyern.exhale.connect.ConnectStatus
import com.ozyern.exhale.connect.PairStore
import com.ozyern.exhale.connect.PairedDevice
import com.ozyern.exhale.connect.positionAt
import com.ozyern.exhale.connect.receivedNow
import com.ozyern.exhale.extensions.metadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.InetAddress

/**
 * Exhale Connect on the phone: keeps the Wi-Fi link to the paired Exhale for Windows by itself.
 *
 * Pair once from Settings → Connected devices. After that the link comes back on its own whenever
 * the phone is on the same Wi-Fi as the PC (a network change, the app coming back) without anyone
 * pressing connect. The playback service plugs its player in through [attach], so the PC sees what
 * the phone plays and can control it, and either side can hand playback to the other.
 */
object PhoneConnect {
    private val _status = MutableStateFlow<ConnectStatus>(ConnectStatus.Unpaired)
    val status: StateFlow<ConnectStatus> = _status.asStateFlow()

    private val _devices = MutableStateFlow<List<PairedDevice>>(emptyList())
    val devices: StateFlow<List<PairedDevice>> = _devices.asStateFlow()

    private val _pc = MutableStateFlow<ConnectMessage.NowPlaying?>(null)
    /** What the connected PC is playing: drives the phone's remote for it. */
    val pc: StateFlow<ConnectMessage.NowPlaying?> = _pc.asStateFlow()

    private val _pcLyrics = MutableStateFlow<ConnectMessage.Lyrics?>(null)
    /** The timed lyrics of what the PC is playing, as it sent them; check the song id. */
    val pcLyrics: StateFlow<ConnectMessage.Lyrics?> = _pcLyrics.asStateFlow()

    /** The lyrics of the phone's own song, last told to the PC: sent again when a link opens. */
    @Volatile private var ownLyrics: ConnectMessage.Lyrics? = null

    /** The playback side: what the phone is playing, and how to obey the PC. */
    interface Player {
        fun nowPlaying(): ConnectMessage.NowPlaying
        fun command(command: ConnectMessage.Command)
        fun handoff(handoff: ConnectMessage.Handoff)
        /** Pauses after handing playback to the PC. */
        fun pauseForHandoff()
        /** Ends the PC mirror by playing its song here, from the PC's place. False if none. */
        fun takeOverMirror(): Boolean
    }

    private val main = Handler(Looper.getMainLooper())
    private var library: PhoneLibrarySync? = null
    private var client: ConnectClient? = null
    private var store: PairStore? = null
    @Volatile private var player: Player? = null
    @Volatile private var broadcast: InetAddress? = null
    /** Every other address on the Wi-Fi's subnet, asked one by one when broadcasts are dropped. */
    @Volatile private var subnet: List<InetAddress> = emptyList()

    /** The app, for starting the player when the PC hands a song over while it is not running. */
    private var appContext: Context? = null

    fun init(context: Context) {
        if (client != null) return
        val app = context.applicationContext
        appContext = app
        val pairs = PairStore(app.filesDir)
        store = pairs
        _devices.value = pairs.devices()
        watchWifi(app)
        library = runCatching {
            PhoneLibrarySync(
                directory = app.filesDir,
                database = org.koin.core.context.GlobalContext.get().get<com.ozyern.exhale.db.MusicDatabase>(),
                scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO),
                send = { message -> if (client?.isConnected == true) client?.send(message) },
            ).also { it.start() }
        }.getOrNull()
        client = ConnectClient(
            store = pairs,
            selfName = { deviceName(app) },
            broadcastAddress = { broadcast },
            directAddresses = { subnet },
            onStatus = { status ->
                _status.value = status
                _devices.value = pairs.devices()
                if (status is ConnectStatus.Connected) {
                    // Just in: tell the PC what is playing here, and swap libraries.
                    main.post { player?.let(::snapshotOf)?.let { client?.send(it) } }
                    library?.let { client?.send(it.snapshot()) }
                    ownLyrics?.let { client?.send(it) }
                } else {
                    _pc.value = null
                    _pcLyrics.value = null
                }
            },
            onMessage = { message -> main.post { handle(message) } },
            log = { line -> android.util.Log.i("ExhaleConnect", line) },
        ).also { it.start() }
    }

    /** The playback service plugs in here while it runs. */
    fun attach(player: Player) {
        this.player = player
        // A song the PC handed over before the player was up plays now.
        appContext?.let(HandoffWaiting::take)?.let { handoff -> main.post { player.handoff(handoff) } }
        if (client?.isConnected == true) snapshotOf(player)?.let { client?.send(it) }
    }

    fun detach(player: Player) {
        if (this.player === player) this.player = null
    }

    /** The player changed (song, play/pause, seek, queue): the PC hears about it. */
    fun playerChanged() {
        val p = player ?: return
        if (client?.isConnected == true) snapshotOf(p)?.let { client?.send(it) }
    }

    /**
     * What [player] is playing, or null when it cannot say yet. A failure here is logged, never
     * thrown: it runs inside the playback service, and an exception there took the whole app down
     * and the PC's link with it.
     */
    private fun snapshotOf(player: Player): ConnectMessage.NowPlaying? = runCatching { player.nowPlaying() }
        .onFailure { android.util.Log.w("ExhaleConnect", "could not read what is playing", it) }
        .getOrNull()

    /** The phone's song has these lyrics (empty: none): the PC shows them in step with it. */
    fun lyricsChanged(songId: String, lrc: String) {
        val message = ConnectMessage.Lyrics(songId, lrc)
        if (message == ownLyrics) return
        ownLyrics = message
        if (client?.isConnected == true) client?.send(message)
    }

    /** Try to reach the PC now rather than after the backoff (the app came back to the front). */
    fun nudge() = client?.nudge()

    suspend fun discover(): List<Beacon> = withContext(Dispatchers.IO) { client?.discover().orEmpty() }

    /** Looks for Exhale at an address the user typed (the PC shows it on its Connected devices page). */
    suspend fun discoverAt(host: String): List<Beacon> = withContext(Dispatchers.IO) { client?.discoverAt(host).orEmpty() }

    /** Pairs with [beacon] using the code on its screen. Null on success. */
    suspend fun pair(beacon: Beacon, code: String): ConnectMessage.Rejected.Reason? = withContext(Dispatchers.IO) {
        val reason = client?.pair(beacon, code.filter(Char::isDigit))
        _devices.value = store?.devices().orEmpty()
        reason
    }

    fun forget(id: String) {
        client?.forget(id)
        _devices.value = store?.devices().orEmpty()
    }

    /** Remote control of the PC. */
    fun commandPc(action: ConnectAction, value: Long? = null) {
        client?.send(ConnectMessage.Command(action, value))
    }

    /** The connected PC's name, or null while none is linked. */
    fun pcName(): String? = (status.value as? ConnectStatus.Connected)?.peer?.name

    /**
     * "Play here": the phone takes over what the PC is playing, from where it is, and the PC
     * pauses. False when the PC has nothing to hand over or the phone's player is not running.
     */
    fun takeOverFromPc(): Boolean {
        val p = player ?: return false
        if (client?.isConnected != true) return false
        // Mirrored already: the song is in the phone's player, so it simply plays on from here.
        if (PcMirror.active) return p.takeOverMirror()
        val remote = _pc.value ?: return false
        if (remote.track == null) return false
        val queue = remote.queue.ifEmpty { listOfNotNull(remote.track) }
        p.handoff(
            ConnectMessage.Handoff(
                queue = queue,
                index = remote.index.coerceIn(0, queue.lastIndex),
                positionMs = remote.positionAt(System.currentTimeMillis()),
            ),
        )
        commandPc(ConnectAction.PAUSE)
        return true
    }

    /**
     * A queue chosen on the phone while the PC's song is showing here: the PC plays it, from
     * [index] at [positionMs]. The phone's player holds the same queue, paused, so the mirror
     * carries straight on with the PC's report of it.
     */
    fun playOnPc(items: List<androidx.media3.common.MediaItem>, index: Int, positionMs: Long) {
        if (client?.isConnected != true) return
        val from = index.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        val queue = items.drop(from).take(HANDOFF_QUEUE).mapNotNull { it.metadata?.toTrack() }
        if (queue.isEmpty()) return
        client?.send(ConnectMessage.Handoff(queue, 0, positionMs.coerceAtLeast(0)))
    }

    /** Drops the link to the PC and finds it again straight away (Settings → Connected devices). */
    fun reconnect() = client?.reconnect()

    /** "Continue on PC": the PC takes over this queue where it is, and the phone pauses. */
    fun handOffToPc(): Boolean {
        val p = player ?: return false
        val state = p.nowPlaying()
        if (state.track == null || client?.isConnected != true) return false
        val sent = client?.send(ConnectMessage.Handoff(state.queue, state.index.coerceAtLeast(0), state.positionMs)) == true
        if (sent) p.pauseForHandoff()
        return sent
    }

    private fun handle(message: ConnectMessage) {
        when (message) {
            // On this phone's clock: the PC's may be seconds off, which showed as a jumpy position.
            is ConnectMessage.NowPlaying -> _pc.value = message.receivedNow()
            is ConnectMessage.Command -> player?.command(message)
            // The player may not be running (the app unused for a while): kept until it is.
            is ConnectMessage.Handoff -> player?.handoff(message)
                ?: appContext?.let { HandoffWaiting.hold(it, message, pcName()) }
            is ConnectMessage.Library -> library?.apply(message)
            is ConnectMessage.Lyrics -> _pcLyrics.value = message
            else -> Unit
        }
    }

    /**
     * Follows the Wi-Fi: its broadcast address is what the PC is asked on, and a new network is
     * a reason to look for the PC straight away.
     */
    private fun watchWifi(context: Context) {
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()
        runCatching {
            connectivity.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
                    learn(properties)
                    client?.nudge()
                }

                override fun onLost(network: Network) {
                    broadcast = null
                    subnet = emptyList()
                }
            })
        }
        // What the phone is on right now, without waiting for the first callback.
        runCatching {
            connectivity.activeNetwork?.let { network ->
                val caps = connectivity.getNetworkCapabilities(network)
                if (caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true ||
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true
                ) connectivity.getLinkProperties(network)?.let(::learn)
            }
        }
    }

    private fun learn(properties: LinkProperties) {
        broadcast = broadcastOf(properties)
        val link = properties.linkAddresses.firstOrNull { it.address is Inet4Address }
        subnet = link?.let { com.ozyern.exhale.connect.DiscoveryFinder.subnet(it.address, it.prefixLength) }.orEmpty()
    }

    private fun broadcastOf(properties: LinkProperties): InetAddress? {
        val link = properties.linkAddresses.firstOrNull { it.address is Inet4Address } ?: return null
        val address = link.address.address
        val prefix = link.prefixLength.coerceIn(0, 32)
        val ip = address.fold(0) { acc, b -> (acc shl 8) or (b.toInt() and 0xff) }
        val mask = if (prefix == 0) 0 else -1 shl (32 - prefix)
        val bcast = ip or mask.inv()
        return runCatching {
            InetAddress.getByAddress(byteArrayOf((bcast ushr 24).toByte(), (bcast ushr 16).toByte(), (bcast ushr 8).toByte(), bcast.toByte()))
        }.getOrNull()
    }

    /** Songs sent with a queue handed to the PC: plenty to play on, and the message stays small. */
    private const val HANDOFF_QUEUE = 100

    private fun deviceName(context: Context): String =
        runCatching { Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME) }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
}
