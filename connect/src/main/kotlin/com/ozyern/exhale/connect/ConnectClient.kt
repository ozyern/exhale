/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.connect

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/** Where the phone's link to its PC stands. */
sealed class ConnectStatus {
    /** Nothing paired yet: the link waits for [ConnectClient.pair]. */
    data object Unpaired : ConnectStatus()
    data object Searching : ConnectStatus()
    data class Connected(val peer: PairedDevice) : ConnectStatus()
}

/**
 * The phone side. Once paired it keeps a link to its PC by itself: tries where the PC answered last,
 * then asks the Wi-Fi, connects, proves the shared key, and after a drop starts over with a short
 * backoff, so nobody ever has to "connect" again. [nudge] skips the wait (network back, app opened).
 */
class ConnectClient(
    private val store: PairStore,
    private val selfName: () -> String,
    /** The Wi-Fi's broadcast address, or null when not on Wi-Fi (then nothing is tried). */
    private val broadcastAddress: () -> InetAddress?,
    /** Addresses to ask one by one as well, for routers that drop broadcasts (the subnet). */
    private val directAddresses: () -> List<InetAddress> = { emptyList() },
    private val onStatus: (ConnectStatus) -> Unit,
    private val onMessage: (ConnectMessage) -> Unit,
    /** Why links come and go, for the app's log. */
    private val log: (String) -> Unit = {},
) {
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    private val lock = Object()
    @Volatile private var running = false
    @Volatile private var link: Link? = null
    @Volatile var status: ConnectStatus = ConnectStatus.Unpaired
        private set

    fun start() {
        if (running) return
        running = true
        Thread(::loop, "exhale-connect-client").apply { isDaemon = true }.start()
        Thread(::heartbeat, "exhale-connect-heartbeat").apply { isDaemon = true }.start()
    }

    fun stop() {
        running = false
        link?.close("connect stopped on this phone")
        nudge()
    }

    /** Try again now rather than after the backoff. */
    fun nudge() = synchronized(lock) { lock.notifyAll() }

    /** Set by [reconnect]: the next try goes at once, skipping the wait after a short-lived link. */
    @Volatile private var reconnectNow = false

    /** Drops the link (if any) and looks for the PC again at once: the Settings "Reconnect" button. */
    fun reconnect() {
        reconnectNow = true
        link?.close("reconnect asked for on this phone")
        nudge()
    }

    /**
     * Queues [message] for the PC; true when there is a link to send it on. The write happens on
     * this client's own sender thread, in order: callers are the player and the UI on Android's
     * main thread, where a socket write throws NetworkOnMainThreadException, and that ended every
     * link the moment it came up while something was playing.
     */
    fun send(message: ConnectMessage): Boolean {
        val current = link?.takeIf { it.isOpen } ?: return false
        outbox.execute { current.send(message) }
        return true
    }

    private val outbox = java.util.concurrent.Executors.newSingleThreadExecutor { task ->
        Thread(task, "exhale-connect-send").apply { isDaemon = true }
    }

    val isConnected: Boolean get() = link?.isOpen == true && link?.peerId != null

    /** PCs answering on this Wi-Fi right now, for the pairing screen. Blocks for about a second. */
    fun discover(): List<Beacon> {
        val direct = directAddresses()
        // UDP first; when nothing answers it, the connection port of every address on the Wi-Fi.
        return DiscoveryFinder.find(broadcastAddress(), direct).ifEmpty { DiscoveryFinder.probe(direct) }
    }

    /**
     * Asks one address the user typed in (the PC shows it in Settings → Connected devices): over UDP,
     * then straight at its connection port, so a typed address works whenever the PC can be reached.
     */
    fun discoverAt(host: String): List<Beacon> {
        val address = runCatching { InetAddress.getByName(host.trim()) }.getOrNull() ?: return emptyList()
        return DiscoveryFinder.find(null, listOf(address), timeoutMs = 1_200)
            .ifEmpty { DiscoveryFinder.probe(listOf(address), timeoutMs = 2_000) }
    }

    /**
     * Pairs with [beacon] using the [code] on its screen. Blocks until the PC answers.
     * Returns null on success, or why it did not work.
     */
    fun pair(beacon: Beacon, code: String): ConnectMessage.Rejected.Reason? {
        val result = AtomicReference<ConnectMessage.Rejected.Reason?>(ConnectMessage.Rejected.Reason.NOT_PAIRING)
        val done = CountDownLatch(1)
        val socket = open(beacon.host, beacon.port) ?: return ConnectMessage.Rejected.Reason.NOT_PAIRING
        var nonce: String? = null
        val pairing = Link(socket, onMessage = { l, message ->
            when (message) {
                is ConnectMessage.Hello -> {
                    if (message.version != CONNECT_PROTOCOL_VERSION) {
                        result.set(ConnectMessage.Rejected.Reason.VERSION); done.countDown(); l.close("pairing: another protocol version")
                    } else {
                        nonce = message.nonce
                        l.send(ConnectMessage.PairRequest(store.selfId, selfName(), Pairing.codeProof(code, message.nonce, store.selfId)))
                    }
                }
                is ConnectMessage.Welcome -> {
                    val secret = message.sealedSecret?.let { sealed -> nonce?.let { Pairing.unseal(sealed, code, it) } }
                    if (secret != null) {
                        store.save(PairedDevice(beacon.id, beacon.name, secret, beacon.host, beacon.port, System.currentTimeMillis()))
                        result.set(null)
                    }
                    done.countDown()
                    l.close(if (secret != null) "pairing done" else "pairing: the key did not open")
                }
                is ConnectMessage.Rejected -> { result.set(message.reason); done.countDown(); l.close("pairing rejected: ${message.reason}") }
                else -> Unit
            }
        }, onClosed = { done.countDown() })
        pairing.start("exhale-connect-pair")
        done.await(10, TimeUnit.SECONDS)
        pairing.close("pairing: no answer in time")
        if (result.get() == null) {
            link?.close("paired with another PC") // Drop any link to an older PC; the loop picks the new one up at once.
            nudge()
        }
        return result.get()
    }

    fun forget(peerId: String) {
        store.forget(peerId)
        if (link?.peerId == peerId) link?.close("forgotten on this phone")
        setStatus(if (store.devices().isEmpty()) ConnectStatus.Unpaired else ConnectStatus.Searching)
    }

    private fun loop() {
        var backoffMs = 2_000L
        // After a link that died young: how long before trying again, doubling while it keeps happening.
        var dropBackoffMs = DROP_BACKOFF_MIN_MS
        while (running) {
            val paired = store.devices()
            if (paired.isEmpty()) {
                setStatus(ConnectStatus.Unpaired)
                waitFor(30_000)
                continue
            }
            if (status !is ConnectStatus.Connected) setStatus(ConnectStatus.Searching)
            val connected = connectToAny(paired)
            if (connected != null) {
                backoffMs = 2_000L
                val openedAt = System.currentTimeMillis()
                // Hold here until the link drops.
                while (running && connected.isOpen) waitFor(5_000)
                log("link to ${connected.peerName} closed after ${System.currentTimeMillis() - openedAt} ms: ${connected.closeReason}")
                if (link === connected) link = null
                setStatus(if (store.devices().isEmpty()) ConnectStatus.Unpaired else ConnectStatus.Searching)
                // A link that dropped within seconds of coming up is not retried at once: reconnecting
                // on the instant (the close nudges this loop) turned whatever closed it into a
                // connect-disconnect loop many times a second. The wait is a plain sleep, so the nudges
                // that would cut it short are ignored; it resets once a link has stayed up.
                if (reconnectNow) {
                    reconnectNow = false
                    dropBackoffMs = DROP_BACKOFF_MIN_MS
                } else if (System.currentTimeMillis() - openedAt < STABLE_LINK_MS) {
                    sleepQuietly(dropBackoffMs)
                    dropBackoffMs = (dropBackoffMs * 2).coerceAtMost(DROP_BACKOFF_MAX_MS)
                } else {
                    dropBackoffMs = DROP_BACKOFF_MIN_MS
                }
                continue
            }
            if (reconnectNow) {
                reconnectNow = false
                backoffMs = 2_000L
                continue
            }
            waitFor(backoffMs)
            backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
        }
    }

    /** The most recently paired PC first; its last address first, then whatever answers on the Wi-Fi. */
    private fun connectToAny(paired: List<PairedDevice>): Link? {
        // No gate on knowing the Wi-Fi: a stale address fails in a moment, and the phone may not
        // have reported its network yet when a paired PC is right there.
        val ordered = paired.sortedByDescending { it.pairedAtMs }
        for (device in ordered) {
            val host = device.lastHost ?: continue
            authenticate(device, host, device.lastPort)?.let { return it }
        }
        val answering = discover().associateBy { it.id }
        for (device in ordered) {
            val beacon = answering[device.id] ?: continue
            authenticate(device, beacon.host, beacon.port)?.let {
                store.seenAt(device.id, beacon.host, beacon.port)
                return it
            }
        }
        return null
    }

    private fun authenticate(device: PairedDevice, host: String, port: Int): Link? {
        val socket = open(host, port) ?: return null
        val admitted = CountDownLatch(1)
        var ok = false
        val candidate = Link(socket, onMessage = { l, message ->
            if (l.peerId != null) {
                if (message !is ConnectMessage.Pong) onMessage(message)
                return@Link
            }
            when (message) {
                is ConnectMessage.Hello -> {
                    if (message.deviceId != device.id || message.version != CONNECT_PROTOCOL_VERSION) {
                        l.close("not this phone's PC, or another protocol version")
                    } else {
                        l.send(ConnectMessage.Auth(store.selfId, selfName(), Pairing.secretProof(device.secret, message.nonce, store.selfId)))
                    }
                }
                is ConnectMessage.Welcome -> {
                    l.peerId = device.id
                    l.peerName = device.name
                    ok = true
                    admitted.countDown()
                }
                is ConnectMessage.Rejected -> {
                    // The PC no longer knows this phone (forgotten there): stop trying it.
                    if (message.reason == ConnectMessage.Rejected.Reason.UNKNOWN_DEVICE) store.forget(device.id)
                    log("${device.name} turned this phone away: ${message.reason}")
                    l.close("rejected: ${message.reason}")
                }
                else -> Unit
            }
        }, onClosed = { admitted.countDown(); nudge() }, onHandlerError = { _, message, error ->
            log("could not handle ${message::class.simpleName}: ${error.javaClass.simpleName}: ${error.message}")
        })
        candidate.start("exhale-connect-link")
        admitted.await(6, TimeUnit.SECONDS)
        if (!ok) {
            candidate.close("no welcome in time")
            return null
        }
        link = candidate
        setStatus(ConnectStatus.Connected(store.device(device.id) ?: device))
        return candidate
    }

    private fun heartbeat() {
        while (running) {
            Thread.sleep(PING_EVERY_MS)
            if (isConnected) send(ConnectMessage.Ping)
        }
    }

    private fun open(host: String, port: Int): Socket? = runCatching {
        Socket().apply {
            connect(InetSocketAddress(host, port), 1_500)
            tcpNoDelay = true
            // The PC answers every ping, so silence past a few missed ones is a dead link.
            soTimeout = READ_TIMEOUT_MS
        }
    }.getOrNull()

    private fun waitFor(ms: Long) = synchronized(lock) { runCatching { lock.wait(ms) } }

    private fun sleepQuietly(ms: Long) = runCatching { Thread.sleep(ms) }

    private fun setStatus(next: ConnectStatus) {
        if (next == status) return
        status = next
        // The app's listener runs on this loop's thread: one that throws must not end the loop,
        // which would leave the phone never reconnecting until the app restarted.
        runCatching { onStatus(next) }.onFailure { error ->
            log("status listener failed on $next: ${error.javaClass.simpleName}: ${error.message}")
        }
    }

    companion object {
        /**
         * Often enough that a link the Wi-Fi dropped silently is noticed in seconds, not a minute:
         * until it is, everything sent on it goes nowhere, and the two devices fall out of step.
         */
        const val PING_EVERY_MS = 6_000L
        /** A link that lasts this long has settled; one that drops sooner is backed off from. */
        const val STABLE_LINK_MS = 10_000L
        const val DROP_BACKOFF_MIN_MS = 1_000L
        const val DROP_BACKOFF_MAX_MS = 30_000L
        /** Four missed pings; still over 20 s, so a phone on an older build (pinging every 20 s) keeps its link. */
        const val READ_TIMEOUT_MS = 25_000
    }
}
