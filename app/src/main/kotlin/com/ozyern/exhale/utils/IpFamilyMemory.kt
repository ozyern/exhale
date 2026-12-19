package com.ozyern.exhale.utils

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import com.music.innertube.YouTube
import com.music.innertube.models.IpVersion
import timber.log.Timber
import java.security.MessageDigest

/**
 * Which networks YouTube only serves over IPv4. A stream address is signed for the address family it
 * was asked for over, and some providers' IPv6 ranges are refused outright, so a network that turned
 * one down keeps to IPv4 from then on. Only an automatic choice is steered: an IP version picked in
 * settings stands.
 */
internal object IpFamilyMemory {
    private var store: SharedPreferences? = null
    private var chosen = IpVersion.AUTO
    private var network: String? = null

    fun watch(context: Context) {
        if (store != null) return
        store = context.getSharedPreferences("network_families", Context.MODE_PRIVATE)
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            manager.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onLinkPropertiesChanged(changed: Network, links: LinkProperties) = moveTo(identityOf(links))
                override fun onLost(lost: Network) = moveTo(null)
            })
        }.onFailure { Timber.w(it, "Network families won't be remembered") }
    }

    @Synchronized
    fun choose(version: IpVersion) {
        chosen = version
        apply()
    }

    /** True when [url] was refused for an IPv6 caller and this network has now been moved to IPv4. */
    @Synchronized
    fun refused(url: String): Boolean {
        val here = network ?: return false
        if (chosen != IpVersion.AUTO || YouTube.ipVersion == IpVersion.IPV4 || !isSignedForIpv6(url)) return false
        remembered().let { store?.edit()?.putStringSet(KEY, (it + here).toList().takeLast(MAX_NETWORKS).toSet())?.apply() }
        YouTube.ipVersion = IpVersion.IPV4
        return true
    }

    @Synchronized
    private fun moveTo(identity: String?) {
        if (identity == network) return
        network = identity
        apply()
    }

    private fun apply() {
        val wanted = if (chosen == IpVersion.AUTO && network != null && network in remembered()) IpVersion.IPV4 else chosen
        if (YouTube.ipVersion != wanted) YouTube.ipVersion = wanted
    }

    private fun remembered(): Set<String> = store?.getStringSet(KEY, null).orEmpty()

    /** Tells networks apart by their resolvers and gateways, which need no location permission. Never leaves the phone. */
    private fun identityOf(links: LinkProperties): String {
        val parts = links.dnsServers.mapNotNull { it.hostAddress } + links.routes.mapNotNull { it.gateway?.hostAddress }
        val digest = MessageDigest.getInstance("SHA-256").digest(parts.distinct().sorted().joinToString().toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    internal fun isSignedForIpv6(url: String): Boolean =
        Regex("[?&]ip=([^&]+)").find(url)?.groupValues?.get(1)?.let { ':' in it || "%3A" in it.uppercase() } == true

    private const val KEY = "ipv4Only"
    private const val MAX_NETWORKS = 40
}
