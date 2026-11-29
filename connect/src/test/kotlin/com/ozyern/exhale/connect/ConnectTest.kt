package com.ozyern.exhale.connect

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.net.InetAddress
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ConnectProtocolTest {
    @Test fun messagesSurviveTheWire() {
        val track = ConnectTrack("abc123", "Espresso", "Sabrina Carpenter", "Short n' Sweet", "https://x/y.jpg", 175_000)
        val messages = listOf(
            ConnectMessage.Hello("pc", "Desk", "n0nce"),
            ConnectMessage.NowPlaying(track, playing = true, positionMs = 42_000, volume = 70, queue = listOf(track), index = 0, sentAtMs = 9),
            ConnectMessage.Command(ConnectAction.SEEK, 30_000),
            ConnectMessage.Handoff(listOf(track), 0, 12_345),
            ConnectMessage.Rejected(ConnectMessage.Rejected.Reason.WRONG_CODE),
            ConnectMessage.Ping,
            ConnectMessage.Lyrics("abc123", "[00:01.00]First line\n[00:04.50]Second"),
        )
        for (message in messages) {
            val line = ConnectCodec.encode(message)
            assertFalse("one message per line", '\n' in line)
            assertEquals(message, ConnectCodec.decode(line))
        }
    }

    @Test fun anUnknownLineIsSkippedNotFatal() {
        assertNull(ConnectCodec.decode("""{"type":"from_the_future","x":1}"""))
        assertNull(ConnectCodec.decode("not json"))
    }

    @Test fun thePositionRunsOnWhilePlayingAndStopsAtTheEnd() {
        val track = ConnectTrack("abc123", "Espresso", "Sabrina Carpenter", durationMs = 175_000)
        val playing = ConnectMessage.NowPlaying(track, playing = true, positionMs = 42_000, sentAtMs = 1_000)
        assertEquals(42_000, playing.positionAt(1_000))
        assertEquals(47_500, playing.positionAt(6_500))
        assertEquals(175_000, playing.positionAt(10_000_000))
        // A clock that reads earlier than the message never runs it backwards.
        assertEquals(42_000, playing.positionAt(0))
        val paused = playing.copy(playing = false)
        assertEquals(42_000, paused.positionAt(60_000))
    }

    @Test fun aMessageIsReStampedOnThisClock() {
        val sent = ConnectMessage.NowPlaying(null, playing = true, positionMs = 5_000, sentAtMs = 99_999_999)
        val received = sent.receivedNow(nowMs = 2_000)
        assertEquals(2_000, received.sentAtMs)
        assertEquals(6_000, received.positionAt(3_000))
    }
}

class PairingTest {
    @Test fun theSecretOnlyOpensWithTheRightCodeAndNonce() {
        val secret = Pairing.newSecret()
        val sealed = Pairing.seal(secret, "123456", "nonce-a")
        assertEquals(secret, Pairing.unseal(sealed, "123456", "nonce-a"))
        assertNull(Pairing.unseal(sealed, "654321", "nonce-a"))
        assertNull(Pairing.unseal(sealed, "123456", "nonce-b"))
    }

    @Test fun proofsAreBoundToTheirLink() {
        val secret = Pairing.newSecret()
        val proof = Pairing.secretProof(secret, "nonce-a", "phone")
        assertTrue(Pairing.matches(proof, Pairing.secretProof(secret, "nonce-a", "phone")))
        assertFalse(Pairing.matches(proof, Pairing.secretProof(secret, "nonce-b", "phone")))
        assertFalse(Pairing.matches(proof, Pairing.secretProof(Pairing.newSecret(), "nonce-a", "phone")))
        assertFalse(Pairing.matches(Pairing.codeProof("111111", "n", "phone"), Pairing.codeProof("111112", "n", "phone")))
    }

    @Test fun codesAreSixDigits() {
        repeat(200) { assertTrue(Pairing.newCode().matches(Regex("\\d{6}"))) }
    }
}

/** A PC and a phone on this machine: pair once, then the phone gets back in on its own. */
class ConnectLinkTest {
    private fun tempDir(name: String): File = Files.createTempDirectory("exhale-connect-$name").toFile()

    /** A free port, so a running Exhale on this machine never answers in the test's place. */
    private fun freePort(): Int = java.net.ServerSocket(0).use { it.localPort }

    @Test fun pairOnceThenReconnectAndControl() {
        val hostStore = PairStore(tempDir("host"))
        val port = freePort()
        val received = CopyOnWriteArrayList<ConnectMessage>()
        val commandSeen = CountDownLatch(1)
        val host = ConnectHost(
            store = hostStore,
            selfName = { "Test PC" },
            onPeersChanged = {},
            onMessage = { _, message -> received += message; if (message is ConnectMessage.Command) commandSeen.countDown() },
            port = port,
            discoveryPort = freePort(),
        )
        host.start()
        try {
            val phoneStore = PairStore(tempDir("phone"))
            val connected = CountDownLatch(1)
            val nowPlaying = CountDownLatch(1)
            val client = ConnectClient(
                store = phoneStore,
                selfName = { "Test Phone" },
                broadcastAddress = { InetAddress.getLoopbackAddress() },
                onStatus = { if (it is ConnectStatus.Connected) connected.countDown() },
                onMessage = { if (it is ConnectMessage.NowPlaying) nowPlaying.countDown() },
            )

            val beacon = Beacon(hostStore.selfId, "Test PC", port).also { it.host = "127.0.0.1" }
            // A wrong code is turned away and pairs nothing.
            host.openPairing()
            assertEquals(ConnectMessage.Rejected.Reason.WRONG_CODE, client.pair(beacon, "000000"))
            assertTrue(phoneStore.devices().isEmpty())

            val code = host.openPairing()
            assertNull(client.pair(beacon, code))
            assertNotNull(phoneStore.device(hostStore.selfId))
            assertEquals(phoneStore.device(hostStore.selfId)!!.secret, hostStore.device(phoneStore.selfId)!!.secret)

            // No code from here on: the client finds its way back with the key alone.
            client.start()
            assertTrue("reconnects by itself", connected.await(10, TimeUnit.SECONDS))

            host.broadcast(ConnectMessage.NowPlaying(playing = true, sentAtMs = 1))
            assertTrue(nowPlaying.await(5, TimeUnit.SECONDS))
            assertTrue(client.send(ConnectMessage.Command(ConnectAction.TOGGLE)))
            assertTrue(commandSeen.await(5, TimeUnit.SECONDS))
            assertTrue(received.any { it is ConnectMessage.Command && it.action == ConnectAction.TOGGLE })
            client.stop()
        } finally {
            host.stop()
        }
    }

    /**
     * What the two apps do the moment a link comes up: the PC sends what is playing and its library
     * from onPeerJoined, the phone sends its library from onStatus. The link has to stay up after it.
     */
    @Test fun theLinkStaysUpAfterTheGreeting() {
        val hostStore = PairStore(tempDir("host3"))
        val port = freePort()
        val log = CopyOnWriteArrayList<String>()
        val track = ConnectTrack("abc123", "Espresso", "Sabrina Carpenter", "Short n' Sweet", "https://x/y.jpg", 175_000)
        lateinit var host: ConnectHost
        host = ConnectHost(
            store = hostStore,
            selfName = { "Test PC" },
            onPeersChanged = {},
            onMessage = { _, _ -> },
            onPeerJoined = { id ->
                host.send(id, ConnectMessage.NowPlaying(track, playing = true, queue = listOf(track), sentAtMs = 1))
                host.send(id, ConnectMessage.Library(likes = listOf(LikeEntry(track, true, 0)), full = true))
            },
            port = port,
            discoveryPort = freePort(),
            log = { log += it },
        )
        host.start()
        try {
            val phoneStore = PairStore(tempDir("phone3"))
            val connected = CountDownLatch(1)
            lateinit var client: ConnectClient
            client = ConnectClient(
                store = phoneStore,
                selfName = { "Test Phone" },
                broadcastAddress = { InetAddress.getLoopbackAddress() },
                onStatus = {
                    if (it is ConnectStatus.Connected) {
                        client.send(ConnectMessage.NowPlaying(track, playing = false, sentAtMs = 2))
                        client.send(ConnectMessage.Library(likes = listOf(LikeEntry(track, true, 0)), full = true))
                        connected.countDown()
                    }
                },
                onMessage = {},
            )
            val beacon = Beacon(hostStore.selfId, "Test PC", port).also { it.host = "127.0.0.1" }
            assertNull(client.pair(beacon, host.openPairing()))
            // The pairing link closes once the key is handed over; only the link after it counts.
            Thread.sleep(300)
            log.clear()
            client.start()
            assertTrue(connected.await(10, TimeUnit.SECONDS))
            Thread.sleep(3_000)
            assertTrue("still linked: $log", client.isConnected && phoneStore.selfId in host.connectedIds())
            assertEquals("one admit and no drops: $log", 1, log.count { it.startsWith("admitted") })
            assertTrue("no drops: $log", log.none { "closed" in it })
            client.stop()
        } finally {
            host.stop()
        }
    }

    /** Pairs a phone with [pc] on [port] the way the app does, and returns its store. */
    private fun pairedPhone(pc: ConnectHost, hostStore: PairStore, port: Int): PairStore {
        val phoneStore = PairStore(tempDir("phone-paired"))
        val pairer = ConnectClient(phoneStore, { "Test Phone" }, { InetAddress.getLoopbackAddress() }, onStatus = {}, onMessage = {})
        val code = pc.openPairing()
        assertNull(pairer.pair(Beacon(hostStore.selfId, "Test PC", port).apply { host = "127.0.0.1" }, code))
        pairer.stop()
        return phoneStore
    }

    /** A phone that ends the link says why, and the PC's log carries it rather than a bare reset. */
    @Test fun theSideThatClosesSaysWhy() {
        val hostStore = PairStore(tempDir("host4"))
        val port = freePort()
        val log = CopyOnWriteArrayList<String>()
        val host = ConnectHost(hostStore, { "Test PC" }, {}, { _, _ -> }, port = port, discoveryPort = freePort(), log = { log += it })
        host.start()
        try {
            val phoneStore = pairedPhone(host, hostStore, port)
            val connected = CountDownLatch(1)
            val client = ConnectClient(phoneStore, { "Test Phone" }, { InetAddress.getLoopbackAddress() },
                onStatus = { if (it is ConnectStatus.Connected) connected.countDown() }, onMessage = {})
            client.start()
            assertTrue(connected.await(5, TimeUnit.SECONDS))
            client.stop()
            val stopped = { log.firstOrNull { "connect stopped on this phone" in it } }
            val deadline = System.currentTimeMillis() + 3_000
            while (stopped() == null && System.currentTimeMillis() < deadline) Thread.sleep(20)
            assertTrue("$log", stopped()?.contains("the other side closed it: connect stopped on this phone") == true)
            // The pairing link before it closed with its own reason too, not a bare "closed here".
            assertTrue("$log", log.any { "the other side closed it: pairing done" in it })
        } finally {
            host.stop()
        }
    }

    /** The app's status listener throwing on the loop's thread used to end the loop for good. */
    @Test fun aThrowingStatusListenerDoesNotStopTheLink() {
        val hostStore = PairStore(tempDir("host5"))
        val port = freePort()
        val host = ConnectHost(hostStore, { "Test PC" }, {}, { _, _ -> }, port = port, discoveryPort = freePort())
        host.start()
        try {
            val phoneStore = pairedPhone(host, hostStore, port)
            val client = ConnectClient(phoneStore, { "Test Phone" }, { InetAddress.getLoopbackAddress() },
                onStatus = { error("listener bug") }, onMessage = {})
            client.start()
            val deadline = System.currentTimeMillis() + 5_000
            while (!client.isConnected && System.currentTimeMillis() < deadline) Thread.sleep(20)
            assertTrue(client.isConnected)
            assertTrue(phoneStore.selfId in host.connectedIds())
            client.stop()
        } finally {
            host.stop()
        }
    }

    @Test fun aStrangerWithoutTheKeyIsTurnedAway() {
        val hostStore = PairStore(tempDir("host2"))
        val port = freePort()
        val host = ConnectHost(hostStore, { "PC" }, {}, { _, _ -> }, port = port, discoveryPort = freePort())
        host.start()
        try {
            val strangerStore = PairStore(tempDir("stranger"))
            // Claims to be paired, with a key the PC never gave out.
            strangerStore.save(PairedDevice(hostStore.selfId, "PC", Pairing.newSecret(), "127.0.0.1", port))
            val connected = CountDownLatch(1)
            val stranger = ConnectClient(strangerStore, { "Stranger" }, { InetAddress.getLoopbackAddress() },
                onStatus = { if (it is ConnectStatus.Connected) connected.countDown() }, onMessage = {})
            stranger.start()
            assertFalse(connected.await(4, TimeUnit.SECONDS))
            assertTrue(host.connectedIds().isEmpty())
            stranger.stop()
        } finally {
            host.stop()
        }
    }
}
