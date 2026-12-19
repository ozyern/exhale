/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.ozyern.exhale.desktop.data.AppSettings
import com.ozyern.exhale.innertube.NewPipeUtils
import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.YouTubeClient
import com.ozyern.exhale.innertube.models.response.PlayerResponse
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.net.Proxy
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class StreamHeaders(
    val userAgent: String,
    val origin: String?,
    val referer: String?,
) {
    /**
     * One set of headers for two streams. mpv sends the same headers to the picture and the sound, so
     * when they come from different clients each one's Origin and Referer has to survive; a web URL is
     * refused without them, and a native-client URL never minds them being there.
     */
    fun merge(other: StreamHeaders?): StreamHeaders =
        if (other == null) this else copy(origin = origin ?: other.origin, referer = referer ?: other.referer)
}

/** A song as a video: the picture, its sound (unless the picture already carries it), and where from. */
data class ResolvedVideo(
    val videoUrl: String,
    val audioUrl: String?,
    val headers: StreamHeaders,
    val quality: String,
    val clientName: String,
    /** The picture's own shape, so the surface can be cut to it instead of letterboxing inside it. */
    val aspect: Float = 16f / 9f,
    /** The heights this video actually has, so nothing is offered that it can't deliver. */
    val available: List<Int> = emptyList(),
)

data class ResolvedStream(
    val url: String,
    val headers: StreamHeaders,
    val mimeType: String,
    val bitrate: Int,
    val clientName: String,
    /** YouTube's measured loudness for the track, for audio normalization. */
    val loudnessDb: Double?,
    val sampleRate: Int? = null,
    /** Bits per sample, when the source says — a lossless copy's other half. */
    val bitDepth: Int? = null,
    val lossless: Boolean = false,
    /** The lossless source this came from, named in the badge. Null for YouTube's own streams. */
    val sourceLabel: String? = null,
    /** When the address stops working, if it says so. */
    val expiresAt: Long? = null,
) {
    /** "Opus · 160 kbps · 48 kHz", or "FLAC · 24-bit/96 kHz · My library" off a lossless source. */
    fun describe(): String {
        val codec = Regex("""codecs="([^"]+)"""").find(mimeType)?.groupValues?.get(1) ?: mimeType
        val name = when {
            codec.startsWith("opus") -> "Opus"
            codec.startsWith("mp4a") -> "AAC"
            codec.contains("flac", ignoreCase = true) -> "FLAC"
            codec.contains("alac", ignoreCase = true) -> "ALAC"
            codec.contains("aiff", ignoreCase = true) -> "AIFF"
            codec.contains("wav", ignoreCase = true) -> "WAV"
            codec.startsWith("audio/") -> codec.removePrefix("audio/").uppercase(Locale.US)
            else -> codec
        }
        val quality = if (lossless) {
            listOfNotNull(bitDepth?.let { "$it-bit" }, sampleRate?.let(::formatSampleRate)).joinToString("/")
        } else {
            listOfNotNull("${bitrate / 1000} kbps", sampleRate?.let(::formatSampleRate)).joinToString(" · ")
        }
        return listOfNotNull(name, quality.takeIf { it.isNotEmpty() }, sourceLabel).joinToString(" · ")
    }
}

/**
 * Video id → a URL mpv can open. A port of the Android app's YTPlayerUtils: client fallback,
 * NewPipe deciphering, range-probe validation, and the quality, codec and stream-client settings.
 */
object StreamResolver {
    /** A URL for YouTube's own media servers, which answer only in the shape MediaProxy asks. */
    fun isYouTubeMedia(url: String): Boolean = url.substringAfter("://").substringBefore('/').endsWith(".googlevideo.com")

    // Same order as the Android app: its preferred ANDROID_VR first, then STREAM_FALLBACK_CLIENTS.
    private val clients: List<YouTubeClient> = listOf(
        YouTubeClient.ANDROID_VR_NO_AUTH,
        YouTubeClient.IOS,
        YouTubeClient.MOBILE,
        YouTubeClient.ANDROID_MUSIC,
        YouTubeClient.IOS_MUSIC,
        YouTubeClient.ANDROID_VR_1_61_48,
        YouTubeClient.ANDROID_VR_1_43_32,
        YouTubeClient.ANDROID_CREATOR,
        YouTubeClient.ANDROID_TESTSUITE,
        YouTubeClient.ANDROID_UNPLUGGED,
        YouTubeClient.IPADOS,
        YouTubeClient.VISIONOS,
        YouTubeClient.TVHTML5,
        YouTubeClient.TVHTML5_SIMPLY_EMBEDDED_PLAYER,
        YouTubeClient.WEB,
        YouTubeClient.WEB_CREATOR,
        YouTubeClient.WEB_REMIX,
    )

    /** Player & audio → Stream client. AUTO leaves the order to what last worked. */
    private fun preferredClient(): YouTubeClient? = when (AppSettings.current.streamClient) {
        "ANDROID_VR" -> YouTubeClient.ANDROID_VR_NO_AUTH
        "IOS" -> YouTubeClient.IOS
        "WEB_REMIX" -> YouTubeClient.WEB_REMIX
        "TVHTML5" -> YouTubeClient.TVHTML5
        "ANDROID_MUSIC" -> YouTubeClient.ANDROID_MUSIC
        else -> null
    }

    @Volatile private var httpFor: Pair<Proxy?, OkHttpClient>? = null

    /** Probes go through the same proxy as everything else. */
    private fun http(): OkHttpClient {
        val proxy = YouTube.proxy
        httpFor?.let { (p, client) -> if (p == proxy) return client }
        return OkHttpClient.Builder().proxy(proxy).dns(IpFamily).connectTimeout(6, TimeUnit.SECONDS).readTimeout(8, TimeUnit.SECONDS).build().also { httpFor = proxy to it }
    }

    /**
     * Which client works is decided by the network (bot checks, IP reputation), not the song,
     * so the last one that played goes first. Otherwise every track pays for the same run of
     * failed requests before reaching it.
     */
    @Volatile private var lastWorkingClient: YouTubeClient? = null

    /**
     * Clients that can't serve this network right now — asking for a sign-in, or handing out URLs that
     * stop answering. Which ones is decided by the network, not the song, so asking each of them again
     * for every track was most of the wait before a song started. They get another chance after a while.
     */
    private val deadUntil = ConcurrentHashMap<String, Long>()
    private const val DeadForMs = 10 * 60_000L

    // By version as well as name: the three ANDROID_VR builds and the two iOS ones are separate clients
    // as far as YouTube is concerned, and one being refused used to take all of them out.
    private fun deadKey(client: YouTubeClient) = "${client.clientName}@${client.clientVersion}"

    private fun isDead(client: YouTubeClient): Boolean {
        val until = deadUntil[deadKey(client)] ?: return false
        if (System.currentTimeMillis() < until) return true
        deadUntil.remove(deadKey(client))
        return false
    }

    private fun markDead(client: YouTubeClient, forMs: Long = DeadForMs) {
        deadUntil[deadKey(client)] = System.currentTimeMillis() + forMs
    }

    /**
     * A bot check can fall on one song and not the next, so it only sits a client out briefly. Benched
     * for the full ten minutes, one refused song took the clients that work down with it, and every song
     * after it failed without YouTube even being asked.
     */
    private const val BotCheckedForMs = 45_000L
    private const val BotChecksBeforeStopping = 3

    /** "Sign in to confirm you're not a bot": a verdict on this network, not on this song. */
    private fun isBotCheck(reason: String?): Boolean = reason != null && BotCheck.containsMatchIn(reason)
    private val BotCheck = Regex("not a bot|confirm you.re not|unusual traffic|Sign in to confirm", RegexOption.IGNORE_CASE)

    /** What a failure means to someone listening; the clients' own answers go to the log. */
    fun explain(error: Throwable, title: String): String =
        when {
            isBotCheck(error.message) -> "YouTube is asking this network to confirm it isn't a bot, so \"$title\" couldn't start. Signing in may help; otherwise try again in a few minutes."
            else -> "\"$title\" couldn't start. YouTube didn't offer a stream that plays."
        }

    /** The client that last offered a lossless rendition, asked first from then on. */
    @Volatile private var losslessClient: YouTubeClient? = null

    /**
     * Until when no client is expected to have a lossless rendition. Only some clients are ever offered
     * one, so while it may be out there a song asks a couple more before settling. A scan that finds
     * none isn't repeated for a while, because every extra request counts toward a bot check.
     */
    @Volatile private var noLosslessUntil = 0L
    private const val NoLosslessForMs = 30 * 60_000L
    private const val ClientsAskedForLossless = 3

    /** When the clients sitting out were last given a second chance after everyone else failed. */
    @Volatile private var secondChanceAt = 0L
    private const val SecondChanceEveryMs = 60_000L

    internal fun isLosslessMime(mimeType: String): Boolean {
        val mime = mimeType.lowercase(Locale.US)
        return "flac" in mime || "alac" in mime
    }

    /** The client known to deliver whole files here, tried before the long list. */
    private val proven = YouTubeClient.VISIONOS

    private class Kept(val until: Long, val session: String, val stream: ResolvedStream)

    /** Songs resolved a moment ago: replaying, or skipping back, shouldn't ask YouTube all over again. */
    private val cached = ConcurrentHashMap<String, Kept>()
    private const val CacheMs = 10 * 60_000L

    /** An address is dropped this long before it runs out, so a song never outlives the one it started on. */
    private const val ExpiryMarginMs = 20 * 60_000L

    /** Who is asking, how, and for what: an address issued under another answer to that isn't used. */
    private fun session(): String = with(AppSettings.current) {
        listOf(YouTube.cookie?.hashCode(), YouTube.proxy, IpFamily.ipv4Only, audioQuality, audioCodec, streamClient, preferLossless).joinToString("|")
    }

    suspend fun resolve(videoId: String): Result<ResolvedStream> {
        val session = session()
        cached[videoId]?.let { kept ->
            if (System.currentTimeMillis() < kept.until && kept.session == session) return Result.success(kept.stream)
            cached.remove(videoId)
        }
        return resolveFresh(videoId).onSuccess { stream ->
            if (cached.size > 60) cached.clear()
            val now = System.currentTimeMillis()
            val until = minOf(now + CacheMs, stream.expiresAt?.minus(ExpiryMarginMs) ?: Long.MAX_VALUE)
            if (until > now) cached[videoId] = Kept(until, session, stream)
        }
    }

    internal fun expiryOf(url: String): Long? = Regex("[?&/]expire[=/](\\d{9,11})").find(url)?.groupValues?.get(1)?.toLongOrNull()?.times(1_000)

    /** How long a client may take before the next one is asked beside it. */
    private const val SlowStartMs = 2_500L
    private const val AskedAtOnce = 3

    /**
     * The first of [clients] to come up with a stream. They are asked in turn, but one that is slow to
     * answer doesn't hold the rest up: the next is asked beside it, and whoever is still out when a
     * stream arrives is called off.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    internal suspend fun <C, S : Any> firstToAnswer(clients: List<C>, slowStartMs: Long = SlowStartMs, ask: suspend (C) -> S?): Pair<C, S>? = coroutineScope {
        val answers = Channel<Pair<C, S?>>(Channel.UNLIMITED)
        val waiting = ArrayDeque(clients)
        var out = 0
        fun askNext() {
            val client = waiting.removeFirstOrNull() ?: return
            out++
            launch { answers.send(client to ask(client)) }
        }
        askNext()
        while (out > 0) {
            val answer = select<Pair<C, S?>?> {
                answers.onReceive { it }
                if (waiting.isNotEmpty() && out < AskedAtOnce) onTimeout(slowStartMs) { null }
            }
            if (answer == null) {
                askNext()
                continue
            }
            out--
            val stream = answer.second
            if (stream != null) {
                coroutineContext.cancelChildren()
                return@coroutineScope answer.first to stream
            }
            if (out == 0) askNext()
        }
        null
    }

    /** Drops a cached URL that mpv couldn't play, so the retry asks YouTube for a fresh one. */
    fun forget(videoId: String) {
        cached.remove(videoId)
    }

    /** Fills the cache ahead of time; the result is only wanted for the next song's sake. */
    suspend fun warm(videoId: String) {
        resolve(videoId)
    }

    private suspend fun resolveFresh(videoId: String): Result<ResolvedStream> = withContext(Dispatchers.IO) {
        runCatching {
            val signatureTimestamp = NewPipeUtils.getSignatureTimestamp(videoId).getOrNull()
            val isLoggedIn = YouTube.cookie != null
            // Why each client/format fell through, so a failure says more than "no stream".
            val failures = Collections.synchronizedList(mutableListOf<String>())
            val botChecks = AtomicInteger()
            var movedToIpv4 = false

            suspend fun ask(client: YouTubeClient): ResolvedStream? {
                // Refused a few times running means this network is being refused. Every further ask
                // from a client that isn't signed in is another request toward keeping it that way.
                if (botChecks.get() >= BotChecksBeforeStopping && !client.loginSupported) return null
                val name = client.clientName
                val response = YouTube.player(videoId, null, client, signatureTimestamp)
                    .getOrElse { failure ->
                        failures += "$name: ${failure.message?.take(120)}"
                        // Turned away outright (a client version YouTube no longer accepts), not a network blip.
                        if (failure.message?.startsWith("Client request") == true) markDead(client)
                        return null
                    }
                val status = response.playabilityStatus.status
                if (status != "OK") {
                    val reason = response.playabilityStatus.reason.orEmpty()
                    failures += "$name: $status $reason"
                    when {
                        isBotCheck(reason) -> {
                            botChecks.incrementAndGet()
                            if (client != proven) markDead(client, BotCheckedForMs)
                        }
                        status == "LOGIN_REQUIRED" -> markDead(client)
                    }
                    return null
                }

                val candidates = audioCandidates(response)
                if (candidates.isEmpty()) failures += "$name: no audio formats"

                val headers = headersFor(client)
                var refused = 0
                var deciphered = false
                for (format in candidates.take(4)) {
                    val url = NewPipeUtils.getStreamUrl(format, videoId, client)
                        .getOrElse { failures += "$name/${format.itag}: ${it.message?.take(120)}"; continue }
                        .replace(Regex("cver=[^&]+"), "cver=${client.clientVersion}")
                    deciphered = true
                    val code = probe(url, headers)
                    if (code in 200..399 || code == 416) {
                        val loudness = response.playerConfig?.audioConfig?.let { it.loudnessDb ?: it.perceptualLoudnessDb }
                            ?: format.loudnessDb
                        return ResolvedStream(
                            playable(url, headers, client), headers, format.mimeType, format.bitrate, name, loudness,
                            format.audioSampleRate, lossless = isLosslessMime(format.mimeType), expiresAt = expiryOf(url),
                        )
                    }
                    failures += "$name/${format.itag}: HTTP $code"
                    if (code == 403 && IpFamily.refused(url)) {
                        StreamLog.add("Exhale: YouTube refuses IPv6 on this network, using IPv4 here from now on")
                        movedToIpv4 = true
                        return null
                    }
                    // Two refusals in a row and the rest of this client's formats are the same wall.
                    if (code == 403 && ++refused >= 2) {
                        markDead(client)
                        break
                    }
                }
                // Streams on offer, and not one whose address could be worked out: the same for every song.
                if (candidates.isNotEmpty() && !deciphered) markDead(client)
                return null
            }

            // Signed in, the listener's own session goes first: it is the least likely to be taken for a bot.
            val ownSession = YouTubeClient.WEB_REMIX.takeIf { isLoggedIn }
            val everyClient = listOfNotNull(preferredClient(), ownSession, losslessClient, lastWorkingClient, proven)
                .plus(clients)
                .distinct()
                .filter { !it.loginRequired || isLoggedIn }
            // The clients known to work are always asked, so a song is never failed without asking anyone.
            val rested = everyClient.filter { !isDead(it) || it == lastWorkingClient || it == proven }

            val lookingForLossless = System.currentTimeMillis() >= noLosslessUntil
            var settled: ResolvedStream? = null
            var settledClient: YouTubeClient? = null
            var asked = 0
            var left = rested
            while (left.isNotEmpty()) {
                val (client, stream) = firstToAnswer(left) { ask(it) } ?: break
                left = left.drop(left.indexOf(client) + 1)
                if (stream.lossless) {
                    losslessClient = client
                    lastWorkingClient = client
                    return@runCatching stream
                }
                if (settled == null) {
                    settled = stream
                    settledClient = client
                }
                if (!lookingForLossless || ++asked >= ClientsAskedForLossless) break
            }
            settled?.let { stream ->
                lastWorkingClient = settledClient
                if (lookingForLossless) noLosslessUntil = System.currentTimeMillis() + NoLosslessForMs
                return@runCatching stream
            }
            // The addresses that were refused were signed for the old one; every client gets a fresh start.
            if (movedToIpv4) {
                deadUntil.clear()
                firstToAnswer(everyClient) { ask(it) }?.let { (client, stream) ->
                    lastWorkingClient = client
                    return@runCatching stream
                }
            }

            // Nobody in the running had it. The clients sitting out get another say before the song is
            // given up on: they were benched for ten minutes, and a bot check often passes long before
            // that. Without this, every song kept failing after YouTube had stopped refusing.
            val now = System.currentTimeMillis()
            if (now - secondChanceAt >= SecondChanceEveryMs) {
                secondChanceAt = now
                for (client in everyClient - rested.toSet()) {
                    ask(client)?.let { stream ->
                        deadUntil.remove(deadKey(client))
                        lastWorkingClient = client
                        if (stream.lossless) losslessClient = client
                        return@runCatching stream
                    }
                }
            }

            error("No playable stream for $videoId — ${synchronized(failures) { failures.joinToString("; ") }}")
        }
    }

    /**
     * Direct URLs first (deciphering can fail), then the codec the listener picked, then bitrate —
     * under the quality ceiling if there is one. Same ceilings as the Android app.
     */
    private fun audioCandidates(response: PlayerResponse): List<PlayerResponse.StreamingData.Format> {
        val settings = AppSettings.current
        val playable = response.streamingData?.adaptiveFormats.orEmpty()
            .filter { it.isAudio && it.bitrate > 0 }
            .filter { it.url != null || it.signatureCipher != null || it.cipher != null }
        // YouTube also serves "stable volume" renditions with the dynamic range squashed. Same codec and
        // bitrate, flatter sound: only ever used when there's nothing else.
        val ordinary = playable.filterNot { it.isDynamicRangeCompressed() }.ifEmpty { playable }
        // Eclipsa Audio (IAMF) renditions need an IAMF renderer, which the audio engine doesn't have:
        // played as they are, only part of the mix would come out. The regular rendition is taken.
        val formats = ordinary.filterNot { ImmersiveAudio.isEclipsa(it.mimeType) }.ifEmpty { ordinary }
        val ceiling = when (settings.audioQuality) {
            "LOW" -> 70_000
            "HIGH" -> 256_000
            else -> null
        }
        // A lossless rendition is what "prefer FLAC" asks for, so only the data-saving setting rules it out.
        val pool = ceiling?.let { cap ->
            formats.filter { it.bitrate <= cap || (settings.audioQuality != "LOW" && isLosslessMime(it.mimeType)) }.ifEmpty { formats }
        } ?: formats
        // At Max, the best rendition goes first even when it needs deciphering (a Premium 256 kbps
        // Opus usually does); the loop in resolve() falls through to a direct URL if that fails.
        val bitrateFirst = settings.audioQuality == "MAX"
        return pool.sortedWith(
            // FLAC ahead of everything, even a codec picked by hand or a URL that needs no deciphering:
            // if it can't be opened, the loop in resolve() falls through to the next one.
            compareByDescending<PlayerResponse.StreamingData.Format> { settings.preferLossless && isLosslessMime(it.mimeType) }
                .thenByDescending {
                when (settings.audioCodec) {
                    "OPUS" -> "opus" in it.mimeType
                    "AAC" -> "mp4a" in it.mimeType
                    else -> false
                }
            }
                .thenByDescending { if (bitrateFirst) it.bitrate else 0 }
                // Opus over AAC at the same rate (Premium's 256 kbps pair, say): the newer codec holds
                // more of the music at any given bitrate, and it decodes through libopus here.
                .thenByDescending { settings.audioCodec == "AUTO" && "opus" in it.mimeType }
                .thenByDescending { it.url != null }
                .thenByDescending { it.bitrate },
        )
    }

    /**
     * The same song as a video: its picture and its sound, for "Switch to video".
     *
     * YouTube's only muxed rendition for music is 360p, so the good ones come as a video stream with no
     * sound and an audio stream of its own — mpv plays the pair together. The muxed one is the fallback
     * when a separate pair can't be had.
     */
    /** As far up as YouTube goes. A video that hasn't got it simply has nothing to match. */
    private const val MaxVideoHeight = 2160

    /** The listener's ceiling, or the highest there is. */
    private fun chosenHeight(): Int =
        AppSettings.current.videoQuality.toIntOrNull()?.coerceIn(144, MaxVideoHeight) ?: MaxVideoHeight

    suspend fun resolveVideo(videoId: String, maxHeight: Int = chosenHeight()): Result<ResolvedVideo> = withContext(Dispatchers.IO) {
        runCatching {
            val signatureTimestamp = NewPipeUtils.getSignatureTimestamp(videoId).getOrNull()
            val isLoggedIn = YouTube.cookie != null
            val failures = mutableListOf<String>()
            // iOS first. Its URLs come ready to play, where WEB_REMIX's are scrambled and depend on
            // YouTube's player script parsing cleanly — which it currently doesn't — and ANDROID's are
            // withheld altogether unless a proof token comes with the request. The rest follow as the
            // fallback they always were.
            val ordered = (listOf(proven, YouTubeClient.IPADOS, YouTubeClient.IOS) + clients).distinct()
            var fallback: ResolvedVideo? = null
            var best: ResolvedVideo? = null
            var bestHeight = 0
            for (client in ordered) {
                if (client.loginRequired && !isLoggedIn) continue
                if (isDead(client) && client != proven) continue
                val name = client.clientName
                val response = YouTube.player(videoId, null, client, signatureTimestamp)
                    .getOrElse { failures += "$name: ${it.message}"; continue }
                if (response.playabilityStatus.status != "OK") {
                    failures += "$name: ${response.playabilityStatus.status}"
                    if (response.playabilityStatus.status == "LOGIN_REQUIRED") markDead(client)
                    continue
                }
                val streaming = response.streamingData ?: continue
                val headers = headersFor(client)

                val offered = streaming.adaptiveFormats
                    .filter { !it.isAudio }
                    .mapNotNull { it.height }
                    .filter { it > 0 }
                    .distinct()
                    .sortedDescending()
                val pictures = streaming.adaptiveFormats
                    .filter { !it.isAudio && (it.height ?: 0) in 1..maxHeight }
                    .sortedWith(
                        // A direct URL first of all: a 720p that plays beats a 1080p that can't be unscrambled.
                        compareByDescending<PlayerResponse.StreamingData.Format> { it.url != null }
                            .thenByDescending { it.height ?: 0 }
                            // H.264 over VP9 at the same size: every decoder on Windows takes it in hardware.
                            .thenByDescending { "avc1" in it.mimeType }
                            .thenByDescending { it.bitrate },
                    )
                val sounds = audioCandidates(response)
                for (picture in pictures.take(5)) {
                    val videoUrl = NewPipeUtils.getStreamUrl(picture, videoId, client)
                        .getOrElse { failures += "$name/${picture.itag}: ${it.message}"; continue }
                        .replace(Regex("cver=[^&]+"), "cver=${client.clientVersion}")
                    val status = probe(videoUrl, headers)
                    if (status !in 200..399 && status != 416) {
                        failures += "$name/${picture.itag}: HTTP $status"
                        continue
                    }
                    // The sound is the easy half: this client's own track if it has one, and otherwise
                    // whatever the ordinary audio path already knows plays. A picture is not worth
                    // throwing away over the track that goes with it.
                    var ownItag = 0
                    val own = sounds.firstNotNullOfOrNull { sound ->
                        NewPipeUtils.getStreamUrl(sound, videoId, client).getOrNull()
                            ?.replace(Regex("cver=[^&]+"), "cver=${client.clientVersion}")
                            ?.takeIf { probe(it, headers) in 200..399 }
                            ?.also { ownItag = sound.itag }
                    }
                    val borrowed = if (own != null) null else resolve(videoId).getOrNull()
                    val audioUrl = own ?: borrowed?.url
                    if (audioUrl == null) {
                        failures += "$name/${picture.itag}: picture without sound"
                        continue
                    }
                    val label = picture.qualityLabel ?: "${picture.height}p"
                    val found = ResolvedVideo(
                        videoUrl = playable(videoUrl, headers, client, reissue(videoId, picture.itag, client)),
                        audioUrl = audioUrl?.let {
                            // Only this client's own track can be asked for again by itag; a borrowed one
                            // came from somewhere else and is short enough not to need it.
                            playable(it, headers, client, if (own != null) reissue(videoId, ownItag, client) else null)
                        },
                        headers = headers.merge(borrowed?.headers),
                        quality = label,
                        clientName = name,
                        aspect = picture.shape(),
                        available = offered,
                    )
                    // The height asked for, or the nearest the video has under it. A client that could only
                    // give something lower doesn't end the search: the next one may have the real thing.
                    val wanted = offered.filter { it <= maxHeight }.maxOrNull() ?: 0
                    val height = picture.height ?: 0
                    if (height >= wanted) return@runCatching found
                    if (height > bestHeight) {
                        best = found
                        bestHeight = height
                    }
                    break
                }

                // Nothing adaptive worked from this client. Its one muxed rendition is kept back, not
                // played: another client further down may still have the real picture, and handing back
                // 360p from the first would leave that never asked.
                if (fallback == null && best == null) {
                    val muxed = streaming.formats.orEmpty().filter { (it.height ?: 0) > 0 }.maxByOrNull { it.height ?: 0 }
                    if (muxed != null) {
                        val url = NewPipeUtils.getStreamUrl(muxed, videoId, client).getOrNull()
                            ?.replace(Regex("cver=[^&]+"), "cver=${client.clientVersion}")
                        if (url != null && probe(url, headers) in 200..399) {
                            fallback = ResolvedVideo(
                                videoUrl = playable(url, headers, client, reissue(videoId, muxed.itag, client)),
                                audioUrl = null,
                                headers = headers,
                                quality = muxed.qualityLabel ?: "${muxed.height}p",
                                clientName = name,
                                aspect = muxed.shape(),
                                available = offered.ifEmpty { listOfNotNull(muxed.height) },
                            )
                        }
                    }
                }
            }
            best?.let { return@runCatching it }
            fallback?.let { println("Exhale video: only ${it.quality} muxed from ${it.clientName} — ${failures.takeLast(6).joinToString("; ")}"); return@runCatching it }
            error("No video for $videoId — ${failures.joinToString("; ")}")
        }
    }

    /** Whether this song is a video at all: YouTube marks a plain audio track ATV, a video OMV or UGC. */
    suspend fun hasVideo(videoId: String): Boolean {
        videoKnown[videoId]?.let { return it }
        val answer = withContext(Dispatchers.IO) {
            runCatching {
                val response = YouTube.player(videoId, null, YouTubeClient.WEB_REMIX, NewPipeUtils.getSignatureTimestamp(videoId).getOrNull()).getOrNull()
                    ?: return@runCatching false
                if (response.playabilityStatus.status != "OK") return@runCatching false
                val type = response.videoDetails?.musicVideoType
                val pictures = response.streamingData?.adaptiveFormats.orEmpty().any { !it.isAudio }
                pictures && type != "MUSIC_VIDEO_TYPE_ATV"
            }.getOrDefault(false)
        }
        if (videoKnown.size > 200) videoKnown.clear()
        videoKnown[videoId] = answer
        return answer
    }

    private val videoKnown = ConcurrentHashMap<String, Boolean>()

    /** A format's width over its height, or the ordinary widescreen shape when it doesn't say. */
    private fun PlayerResponse.StreamingData.Format.shape(): Float {
        val w = width ?: return 16f / 9f
        val h = height ?: return 16f / 9f
        return if (w > 0 && h > 0) w.toFloat() / h.toFloat() else 16f / 9f
    }

    /** The DRC variant is marked in its URL (xtags=drc=1), plain or inside the signature cipher. */
    private fun PlayerResponse.StreamingData.Format.isDynamicRangeCompressed(): Boolean =
        listOfNotNull(url, signatureCipher, cipher).any { "drc%3D1" in it || "drc%253D1" in it || "drc=1" in it }

    /** Native app clients stream without Origin/Referer; web and TV clients are refused without them. */
    /**
     * A URL mpv can actually open.
     *
     * The iOS client's URLs are served only in bounded pieces — ask for the whole thing, as every
     * ffmpeg-based player does, and the answer is 403. Those go through [MediaProxy], which does the
     * asking in the shape YouTube will answer. Everything else is handed over untouched.
     */
    private fun playable(
        url: String,
        headers: StreamHeaders,
        client: YouTubeClient,
        renew: (() -> String?)? = null,
    ): String =
        if (client.clientName.uppercase(Locale.US) in RangedClients || IpFamily.ipv4Only) MediaProxy.serve(url, headers, renew) else url

    /**
     * How to be issued this same track again. A URL stops answering after enough of it has been read —
     * partway through a long video, or after a seek has walked through it twice — and the cure is a new
     * one rather than a smaller ask, so the proxy is given a way to get one.
     */
    private fun reissue(videoId: String, itag: Int, client: YouTubeClient): () -> String? = {
        runBlocking {
            runCatching {
                val signatureTimestamp = NewPipeUtils.getSignatureTimestamp(videoId).getOrNull()
                val response = YouTube.player(videoId, null, client, signatureTimestamp).getOrThrow()
                val streaming = response.streamingData
                val format = streaming?.adaptiveFormats?.firstOrNull { it.itag == itag }
                    ?: streaming?.formats?.firstOrNull { it.itag == itag }
                    ?: error("itag $itag is gone")
                NewPipeUtils.getStreamUrl(format, videoId, client).getOrThrow()
                    .replace(Regex("cver=[^&]+"), "cver=${client.clientVersion}")
            }.getOrNull()
        }
    }

    /** Clients whose media refuses an open-ended request. */
    private val RangedClients = setOf("IOS", "IOS_MUSIC")

    private fun headersFor(client: YouTubeClient): StreamHeaders {
        val name = client.clientName.uppercase(Locale.US)
        val webLike = name.startsWith("WEB") || name == "MWEB" || name.startsWith("TVHTML5")
        return StreamHeaders(
            userAgent = client.userAgent,
            origin = if (webLike) client.requestOrigin() else null,
            referer = if (webLike) client.requestReferer() else null,
        )
    }

    /**
     * HTTP status of a one-byte range request, or -1 if it never got an answer.
     *
     * The first byte proves nothing: the iOS client's URLs answer it and then refuse everything past
     * about a third of the file, so a song picked on that evidence plays a minute and stops. A byte
     * well into the stream is asked for as well; a client that can't serve it isn't playable.
     */
    private suspend fun probe(url: String, headers: StreamHeaders): Int {
        val (first, total) = probeRange(url, headers, "bytes=0-0")
        if (first !in 200..399 && first != 416) return first
        val length = Regex("""[?&]clen=(\d+)""").find(url)?.groupValues?.get(1)?.toLongOrNull() ?: total ?: return first
        if (length < 1_000_000) return first
        val deep = length * 6 / 10
        return probeRange(url, headers, "bytes=$deep-$deep").first
    }

    /** Status of one range request, and the stream's total length if the answer says. */
    private suspend fun probeRange(url: String, headers: StreamHeaders, range: String): Pair<Int, Long?> {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", headers.userAgent)
            .header("Range", range)
            .apply {
                headers.origin?.let { header("Origin", it) }
                headers.referer?.let { header("Referer", it) }
            }
            .build()
        // Called off with whoever asked, so a client that lost the race isn't left downloading.
        return suspendCancellableCoroutine { waiting ->
            val call = http().newCall(request)
            waiting.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) = waiting.resume(-1 to null)
                override fun onResponse(call: Call, response: Response) = response.use {
                    waiting.resume(it.code to it.header("Content-Range")?.substringAfterLast('/')?.toLongOrNull())
                }
            })
        }
    }
}
