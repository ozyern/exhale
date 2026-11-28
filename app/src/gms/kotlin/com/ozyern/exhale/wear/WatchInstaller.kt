/*
 * Exhale Project (2026)
 * Licensed Under GPL-3.0 | see git history for contributors
 * Includes GPL-3.0 code from a third-party project; see NOTICE.
 */

package com.ozyern.exhale.wear

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import androidx.wear.remote.interactions.RemoteActivityHelper
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.ChannelClient
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import com.ozyern.exhale.wearlink.WearLink
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import timber.log.Timber
import java.io.File
import java.math.BigInteger
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Settings → Exhale for Wear OS: which watches have Exhale, whether it is this phone's build, and
 * putting it there without a computer.
 *
 * The phone APK carries the watch APK built with it and signed with the same key (`assets/wear/`,
 * see app/build.gradle.kts), so what it installs always pairs with it.
 *
 *  - **Updates** go over a Wearable channel to the watch app already there, which hands them to
 *    its own package installer (the watch's SelfUpdate).
 *  - **The first install** has nothing on the watch to receive it, and outside the Play Store only
 *    ADB can install there. So this phone is the ADB client, over the watch's Wireless debugging on
 *    the same Wi-Fi: the wearer turns that on once and types the six-digit pairing code in here.
 */
object WatchInstaller {
    private const val TAG = "ExhaleWear"
    private const val APK_ASSET = "wear/ExhaleWear.apk"
    private const val SHA_ASSET = "wear/ExhaleWear.sha256"
    private const val PAIRING_SERVICE = "_adb-tls-pairing._tcp"
    private const val CONNECT_SERVICE = "_adb-tls-connect._tcp"
    private const val WATCH_ACTIVITY = "com.ozyern.exhale.wear.WearActivity"

    /** How long after an install a silent watch is still taken as installed while it settles. */
    private const val SETTLE_MS = 60_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _watches = MutableStateFlow<List<WatchEntry>?>(null)

    /** Null until first looked for. */
    val watches: StateFlow<List<WatchEntry>?> = _watches.asStateFlow()

    private val _update = MutableStateFlow<WatchUpdateState>(WatchUpdateState.Idle)
    val update: StateFlow<WatchUpdateState> = _update.asStateFlow()

    private val _pairing = MutableStateFlow<WatchPairingState>(WatchPairingState.Idle)
    val pairing: StateFlow<WatchPairingState> = _pairing.asStateFlow()

    /** When this phone last installed onto each watch, by node. */
    private val installedAt = ConcurrentHashMap<String, Long>()

    @Volatile private var cachedHash: String? = null

    /** Whether this build carries a watch APK at all. */
    fun available(context: Context): Boolean = bundledHash(context) != null

    private fun bundledHash(context: Context): String? = cachedHash ?: runCatching {
        context.assets.open(SHA_ASSET).bufferedReader().use { it.readText().trim() }
    }.getOrNull()?.also { cachedHash = it }

    // ---- What is on the watches ----

    fun refresh(context: Context) {
        val app = context.applicationContext
        scope.launch {
            val nodes = runCatching {
                Tasks.await(Wearable.getNodeClient(app).connectedNodes, 10, TimeUnit.SECONDS)
            }.getOrElse {
                // No Wear OS companion on this phone at all.
                _watches.value = emptyList()
                return@launch
            }
            // Every watch is asked, whatever Play services' capability list says: that list lags an
            // install or an uninstall by minutes, and only the app answering proves it is there.
            val known = _watches.value.orEmpty().associateBy { it.nodeId }
            _watches.value = nodes.map { node ->
                WatchEntry(
                    nodeId = node.id,
                    name = node.displayName,
                    status = known[node.id]?.status?.takeIf { it != WatchAppStatus.NOT_INSTALLED } ?: WatchAppStatus.CHECKING,
                    versionName = known[node.id]?.versionName,
                )
            }
            nodes.forEach { node -> launch { ask(app, node.id) } }
        }
    }

    /** Asks one watch what it has and waits for the answer. */
    private suspend fun ask(app: Context, nodeId: String) {
        val askedAt = System.currentTimeMillis()
        runCatching {
            Tasks.await(
                Wearable.getMessageClient(app).sendMessage(nodeId, WearLink.WATCH_INFO_REQUEST_PATH, ByteArray(0)),
                10, TimeUnit.SECONDS,
            )
        }
        val uri = Uri.Builder().scheme(PutDataRequest.WEAR_URI_SCHEME).authority(nodeId).path(WearLink.WATCH_INFO_PATH).build()
        val answer = withTimeoutOrNull(12_000) {
            var found: com.google.android.gms.wearable.DataMap? = null
            while (found == null) {
                found = runCatching {
                    val items = Tasks.await(Wearable.getDataClient(app).getDataItems(uri), 5, TimeUnit.SECONDS)
                    try {
                        items.firstOrNull()?.let { DataMapItem.fromDataItem(it).dataMap }
                    } finally {
                        items.release()
                    }
                }.getOrNull()?.takeIf {
                    // A fresh answer, not one left from an earlier ask; the watch keeps the phone's
                    // time, so a little slack is enough.
                    it.getLong(WearLink.Keys.ANSWERED_AT_MS) >= askedAt - 5_000
                }
                if (found == null) delay(500)
            }
            found
        }
        // Just put there by this phone: a first answer can take a moment while the install settles.
        if (answer == null && System.currentTimeMillis() - (installedAt[nodeId] ?: 0L) < SETTLE_MS) return
        val status = when {
            // Only an answer proves the app is there: Play services goes on listing a watch's
            // capabilities for a while after the app is uninstalled.
            answer == null -> WatchAppStatus.NOT_INSTALLED
            answer.getString(WearLink.Keys.APK_SHA256) == bundledHash(app) -> WatchAppStatus.UP_TO_DATE
            else -> WatchAppStatus.UPDATE_AVAILABLE
        }
        _watches.update { list ->
            list?.map {
                if (it.nodeId != nodeId) it else it.copy(status = status, versionName = answer?.getString(WearLink.Keys.VERSION_NAME))
            }
        }
    }

    // ---- Updating a watch that has Exhale ----

    fun sendUpdate(context: Context, nodeId: String) {
        val app = context.applicationContext
        if (_update.value is WatchUpdateState.Sending) return
        _update.value = WatchUpdateState.Sending(nodeId)
        scope.launch {
            val result = runCatching {
                val apk = bundledApk(app)
                val client = Wearable.getChannelClient(app)
                val channel = Tasks.await(client.openChannel(nodeId, WearLink.APK_PATH), 20, TimeUnit.SECONDS)
                val closed = CompletableDeferred<Int>()
                val callback = object : ChannelClient.ChannelCallback() {
                    override fun onOutputClosed(c: ChannelClient.Channel, closeReason: Int, appSpecificErrorCode: Int) {
                        if (c.path == channel.path) closed.complete(closeReason)
                    }
                }
                Tasks.await(client.registerChannelCallback(channel, callback), 10, TimeUnit.SECONDS)
                Tasks.await(client.sendFile(channel, Uri.fromFile(apk)), 20, TimeUnit.SECONDS)
                // A few MB over Bluetooth is a minute or so.
                val reason = withTimeoutOrNull(5 * 60_000) { closed.await() }
                runCatching { client.unregisterChannelCallback(channel, callback) }
                when (reason) {
                    ChannelClient.ChannelCallback.CLOSE_REASON_NORMAL -> Unit
                    null, ChannelClient.ChannelCallback.CLOSE_REASON_CONNECTION_TIMEOUT -> error("the watch didn't answer")
                    ChannelClient.ChannelCallback.CLOSE_REASON_DISCONNECTED -> error("the watch disconnected")
                    else -> error("the transfer stopped ($reason)")
                }
            }
            if (result.isSuccess) openOnWatch(app, nodeId)
            _update.value = result.fold(
                onSuccess = { WatchUpdateState.Sent(nodeId) },
                onFailure = {
                    Timber.tag(TAG).w(it, "watch update failed")
                    WatchUpdateState.Failed(nodeId, it.message ?: it.javaClass.simpleName)
                },
            )
            // Give the watch a moment to install, then look again.
            delay(20_000)
            refresh(app)
        }
    }

    /**
     * Brings Exhale to the front on the watch, where Android's install prompt can show: a
     * background app may not open it itself.
     */
    private fun openOnWatch(app: Context, nodeId: String) {
        val intent = Intent(Intent.ACTION_VIEW)
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setData(Uri.parse("${WearLink.UPDATE_URI_SCHEME}://${app.packageName}/update"))
        runCatching { RemoteActivityHelper(app).startRemoteActivity(intent, nodeId).get(15, TimeUnit.SECONDS) }
            .onFailure { Timber.tag(TAG).w("couldn't open the watch app: ${it.message}") }
    }

    /** The bundled APK, as a file: sendFile and the ADB stream both want one. */
    private fun bundledApk(app: Context): File {
        val target = File(app.cacheDir, "wear/ExhaleWear.apk")
        val hash = bundledHash(app)
        val stamp = File(target.parentFile, "ExhaleWear.sha256")
        if (target.exists() && stamp.exists() && stamp.readText() == hash) return target
        target.parentFile?.mkdirs()
        app.assets.open(APK_ASSET).use { input -> target.outputStream().use { input.copyTo(it) } }
        stamp.writeText(hash.orEmpty())
        return target
    }

    // ---- The first install, over Wireless debugging ----

    private var nsd: NsdManager? = null
    private val listeners = mutableListOf<NsdManager.DiscoveryListener>()

    @Volatile private var pairingHost: String? = null
    @Volatile private var pairingPort: Int = 0

    /** host → the port its ADB server accepts connections on, once paired. */
    private val connectPorts = ConcurrentHashMap<String, Int>()

    /** Starts looking on the Wi-Fi for a watch showing its pairing code. */
    fun startPairing(context: Context) {
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            _pairing.value = WatchPairingState.Unsupported
            return
        }
        stopPairing()
        _pairing.value = WatchPairingState.Searching
        val manager = app.getSystemService(NsdManager::class.java) ?: return
        nsd = manager
        discover(manager, PAIRING_SERVICE) { host, port ->
            pairingHost = host
            pairingPort = port
            if (_pairing.value is WatchPairingState.Searching) _pairing.value = WatchPairingState.Found(host)
        }
        discover(manager, CONNECT_SERVICE) { host, port -> connectPorts[host] = port }
    }

    fun stopPairing() {
        nsd?.let { manager -> listeners.forEach { runCatching { manager.stopServiceDiscovery(it) } } }
        listeners.clear()
        nsd = null
        if (_pairing.value !is WatchPairingState.Installed) _pairing.value = WatchPairingState.Idle
    }

    /** Pairs with the code the watch is showing, connects, and installs the bundled APK. */
    fun pairAndInstall(context: Context, nodeId: String, code: String) {
        val app = context.applicationContext
        val host = pairingHost ?: return
        val port = pairingPort
        _pairing.value = WatchPairingState.Pairing
        scope.launch {
            val manager = runCatching { Adb(app) }.getOrElse {
                _pairing.value = WatchPairingState.Failed(it.message ?: "adb")
                return@launch
            }
            try {
                if (!manager.pair(host, port, code.trim())) error("pairing refused")
                // The connect service may only now be advertised for this pairing.
                val connectPort = withTimeoutOrNull(15_000) {
                    while (connectPorts[host] == null) delay(250)
                    connectPorts[host]
                } ?: error("watch not found after pairing")
                if (!manager.connect(host, connectPort)) error("connection refused")
                _pairing.value = WatchPairingState.Installing
                val apk = bundledApk(app)
                val output = manager.openStream("exec:cmd package install -r -S ${apk.length()}").use { stream ->
                    // Written and flushed but not closed: closing the output closes the whole
                    // stream, and the installer's answer would never be read. `-S` already says
                    // where the APK ends.
                    val out = stream.openOutputStream()
                    apk.inputStream().use { it.copyTo(out, 64 * 1024) }
                    out.flush()
                    withTimeoutOrNull(120_000) {
                        runInterruptible { readInstallerReply(stream.openInputStream()) }
                    } ?: error("the watch didn't answer")
                }
                Timber.tag(TAG).i("watch install: ${output.trim()}")
                if (!output.contains("Success")) error(output.trim().ifEmpty { "install failed" })
                // Opened once over the same connection: a just-installed app is "stopped" until it
                // first runs, and Play services will not wake it to answer the phone until then.
                runCatching {
                    manager.openStream("exec:am start -n ${app.packageName}/$WATCH_ACTIVITY").use { stream ->
                        withTimeoutOrNull(10_000) { runInterruptible { stream.openInputStream().read(ByteArray(256)) } }
                    }
                }
                installedAt[nodeId] = System.currentTimeMillis()
                _watches.update { list ->
                    list?.map { if (it.nodeId == nodeId) it.copy(status = WatchAppStatus.UP_TO_DATE) else it }
                }
                _pairing.value = WatchPairingState.Installed
                stopPairing()
                delay(5_000)
                refresh(app)
            } catch (error: Exception) {
                Timber.tag(TAG).w(error, "watch install failed")
                _pairing.value = WatchPairingState.Failed(error.message ?: error.javaClass.simpleName)
            } finally {
                runCatching { manager.disconnect() }
                runCatching { manager.close() }
            }
        }
    }

    /** Reads `cmd package install`'s answer up to its verdict, not to an end that may never come. */
    private fun readInstallerReply(input: java.io.InputStream): String {
        val text = StringBuilder()
        val buffer = ByteArray(1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            text.append(String(buffer, 0, read, Charsets.UTF_8))
            if ("Success" in text || "Failure" in text) break
        }
        return text.toString()
    }

    private fun discover(manager: NsdManager, type: String, onFound: (String, Int) -> Unit) {
        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(info: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                manager.resolveService(
                    info,
                    object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                        override fun onServiceResolved(info: NsdServiceInfo) {
                            @Suppress("DEPRECATION")
                            val host = info.host?.hostAddress ?: return
                            onFound(host, info.port)
                        }
                    },
                )
            }

            override fun onServiceLost(info: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        listeners += listener
        runCatching { manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    /**
     * The ADB client's identity: an RSA key and a self-signed certificate, made once and kept out
     * of backups, so a watch that was paired stays paired.
     */
    private class Adb(app: Context) : AbsAdbConnectionManager() {
        private val key: PrivateKey
        private val cert: Certificate

        init {
            setApi(Build.VERSION.SDK_INT)
            setTimeout(30, TimeUnit.SECONDS)
            val dir = File(app.noBackupFilesDir, "adb").apply { mkdirs() }
            val keyFile = File(dir, "adbkey.pk8")
            val certFile = File(dir, "adbkey.crt")
            if (keyFile.exists() && certFile.exists()) {
                key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
                cert = certFile.inputStream().use { CertificateFactory.getInstance("X.509").generateCertificate(it) }
            } else {
                val pair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
                val name = X500Name("CN=Exhale")
                val now = System.currentTimeMillis()
                val holder = JcaX509v3CertificateBuilder(
                    name,
                    BigInteger.valueOf(now),
                    Date(now - 86_400_000L),
                    Date(now + 30L * 365 * 86_400_000L),
                    name,
                    pair.public,
                ).build(JcaContentSignerBuilder("SHA256withRSA").build(pair.private))
                key = pair.private
                cert = JcaX509CertificateConverter().getCertificate(holder)
                keyFile.writeBytes(key.encoded)
                certFile.writeBytes(cert.encoded)
            }
        }

        override fun getPrivateKey(): PrivateKey = key
        override fun getCertificate(): Certificate = cert
        override fun getDeviceName(): String = "Exhale"
    }
}
