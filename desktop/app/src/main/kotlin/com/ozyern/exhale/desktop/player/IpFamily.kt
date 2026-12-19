/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.ozyern.exhale.desktop.data.DesktopPrefs
import com.ozyern.exhale.innertube.YouTube
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.security.MessageDigest
import okhttp3.Dns

/**
 * Networks where YouTube's media servers turn IPv6 callers away. An address is signed for the IP that
 * asked for it, and on some networks the IPv6 one is refused every time, so once that has happened the
 * network is remembered and everything for YouTube goes over IPv4 there, from then on and after a
 * restart. Any other network is left to Windows' own choice. The Windows half of Android's IpFamilyMemory.
 */
object IpFamily : Dns {
    private const val Key = "ipv4_networks"
    private const val MaxNetworks = 40
    private const val LookAgainMs = 15_000L

    private var network: String? = null
    private var lookedAt = 0L

    val ipv4Only: Boolean get() = here()?.let { it in remembered() } == true

    /** YouTube's API client builds its own connections; it is given these rules once, at start. */
    fun install() {
        YouTube.dns = this
    }

    override fun lookup(hostname: String): List<InetAddress> {
        val all = Dns.SYSTEM.lookup(hostname)
        return if (ipv4Only) all.filterIsInstance<Inet4Address>().ifEmpty { all } else all
    }

    /** True when [url] was refused to an IPv6 caller and this network has just been moved to IPv4. */
    @Synchronized
    fun refused(url: String): Boolean {
        val here = here() ?: return false
        if (here in remembered() || !isSignedForIpv6(url)) return false
        DesktopPrefs.putAll(mapOf(Key to (remembered() + here).takeLast(MaxNetworks).joinToString(",")))
        // Connections already open are IPv6 ones; a new client has none.
        YouTube.dns = this
        return true
    }

    private fun remembered(): List<String> = DesktopPrefs.raw(Key).orEmpty().split(',').filter { it.isNotBlank() }

    @Synchronized
    private fun here(): String? {
        val now = System.currentTimeMillis()
        if (now - lookedAt > LookAgainMs) {
            lookedAt = now
            network = runCatching { identity() }.getOrNull()
        }
        return network
    }

    /** Tells networks apart by the subnets this PC sits in. Only a hash is kept, and it never leaves the PC. */
    private fun identity(): String? {
        val parts = NetworkInterface.getNetworkInterfaces().asSequence()
            .filter { it.isUp && !it.isLoopback && !it.isVirtual }
            .flatMap { card ->
                card.interfaceAddresses.filterNot { it.address.isLinkLocalAddress }.map { on ->
                    val bytes = on.address.address
                    "${card.name}:" + bytes.take(if (bytes.size == 4) 3 else 6).joinToString("") { "%02x".format(it) }
                }
            }
            .distinct().sorted().toList()
        if (parts.isEmpty()) return null
        return MessageDigest.getInstance("SHA-256").digest(parts.joinToString().toByteArray()).take(8).joinToString("") { "%02x".format(it) }
    }

    internal fun isSignedForIpv6(url: String): Boolean =
        Regex("[?&]ip=([^&]+)").find(url)?.groupValues?.get(1)?.let { ':' in it || "%3A" in it.uppercase() } == true
}
