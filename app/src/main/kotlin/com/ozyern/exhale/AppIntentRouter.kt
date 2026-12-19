/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale

import com.ozyern.exhale.utils.openSearchResults

import ai.onnxruntime.BuildConfig
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.coroutineScope
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavHostController
import com.ozyern.exhale.constants.ListenTogetherUsernameKey
import com.ozyern.exhale.models.toMediaMetadata
import com.ozyern.exhale.playback.PlayerConnection
import com.ozyern.exhale.playback.queues.YouTubeQueue
import com.ozyern.exhale.listentogether.ListenTogetherManager
import com.ozyern.exhale.di.ValueProvider
import com.ozyern.exhale.utils.dataStore
import com.ozyern.exhale.utils.get
import com.ozyern.exhale.utils.reportException
import com.music.innertube.YouTube
import com.music.innertube.models.WatchEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/** Routes a share/open-with/notification intent to the right screen or playback action. */
internal class AppIntentRouter(
    private val activity: MainActivity,
    private val currentPlayerConnection: () -> PlayerConnection?,
    private val listenTogetherManagerProvider: ValueProvider<ListenTogetherManager>,
    private val partyManagerProvider: ValueProvider<com.ozyern.exhale.jam.JamManager>,
) {

    companion object {
        /** A screen to open, for in-app launches (setup's "pair after setup"); only [OpenableRoutes]. */
        const val EXTRA_OPEN_ROUTE = "open_route"
        const val ROUTE_CONNECTED_DEVICES = "settings/connected_devices"
        const val ROUTE_SPOTIFY = "settings/spotify"
        const val ROUTE_BACKUP = "settings/backup_restore"
        private val OpenableRoutes = setOf(ROUTE_CONNECTED_DEVICES, ROUTE_SPOTIFY, ROUTE_BACKUP)
    }

    private val allowedIdPattern = Regex("^[A-Za-z0-9_\\-]+$")

    // Keep shared IDs from injecting extra route segments.
    private fun cleanId(raw: String?, min: Int = 4, max: Int = 64): String? {
        if (raw.isNullOrBlank()) return null

        val value = raw.trim()
        if (value.length !in min..max || !allowedIdPattern.matches(value)) return null
        return value
    }

    fun handleDeepLinkIntent(intent: Intent, navController: NavHostController) {
        if (intent.getBooleanExtra("open_update", false)) {
            intent.removeExtra("open_update")
            navController.navigate("update") { launchSingleTop = true }
            return
        }
        intent.getStringExtra(EXTRA_OPEN_ROUTE)?.let { route ->
            intent.removeExtra(EXTRA_OPEN_ROUTE)
            if (route in OpenableRoutes) {
                navController.navigate(route) { launchSingleTop = true }
                return
            }
        }
        if (handleDebugIntent(intent, navController)) return

        val uri = intent.data ?: intent.extras?.getString(Intent.EXTRA_TEXT)?.toUri() ?: return
        intent.data = null
        intent.removeExtra(Intent.EXTRA_TEXT)
        routeSharedLink(uri, navController)
    }

    private fun routeSharedLink(link: Uri, navController: NavHostController) {
        if (openPartyInvite(link, navController)) return
        if (joinListenRoom(link)) return

        val uri = schemeAsPath(link)
        when (uri.pathSegments.firstOrNull()) {
            "playlist" -> openPlaylist(uri, navController)
            "browse", "album" -> cleanId(uri.lastPathSegment)?.let { browseId ->
                navController.navigate("album/$browseId") { launchSingleTop = true }
            }
            "channel", "c", "artist" -> cleanId(uri.lastPathSegment)?.let { artistId ->
                navController.navigate("artist/$artistId") { launchSingleTop = true }
            }
            "search" -> openSearch(uri, navController)
            else -> openYouTubeLink(uri)
        }
    }

    /**
     * `exhale://watch?v=ID` puts the route in the host, where the routes below look for it in the
     * path: read it as `https://exhale.ozyern.me/watch?v=ID`. `exhale://exhale.ozyern.me/watch?...`
     * (what the website hands over) already has it in the path.
     */
    private fun schemeAsPath(uri: Uri): Uri {
        val host = uri.host
        if (!uri.scheme.equals("exhale", ignoreCase = true) || host.isNullOrBlank()) return uri
        if (host.equals(com.ozyern.exhale.utils.ShareUtils.DOMAIN, ignoreCase = true)) return uri
        return uri.buildUpon()
            .scheme("https")
            .authority(com.ozyern.exhale.utils.ShareUtils.DOMAIN)
            .path("/$host${uri.path.orEmpty()}")
            .build()
    }

    /** `exhale://party/CODE?server=...` opens the Party screen, which joins the code on arrival. */
    private fun openPartyInvite(uri: Uri, navController: NavHostController): Boolean {
        if (!uri.scheme.equals("exhale", ignoreCase = true) || !uri.host.equals("party", ignoreCase = true)) return false
        val code = cleanId(uri.pathSegments.firstOrNull(), min = 4, max = 16) ?: return true
        partyManagerProvider.get().offerInvite(code, uri.getQueryParameter("server"))
        navController.navigate("listen_together/party") { launchSingleTop = true }
        return true
    }

    private fun joinListenRoom(uri: Uri): Boolean {
        val rawCode = uri.getQueryParameter("code")
            ?: uri.getQueryParameter("room")
            ?: uri.pathSegments.getOrNull(1)
        val listenCode = cleanId(
            rawCode,
            min = 4,
            max = 16,
        )
        val isListenLink = uri.pathSegments.firstOrNull() == "listen" ||
            uri.host?.equals("listen", ignoreCase = true) == true
        if (listenCode == null || !isListenLink) return false

        // One listening session at a time: leaving any party first keeps two syncs off one player.
        partyManagerProvider.get().leave()
        val username = activity.dataStore.get(ListenTogetherUsernameKey, "").ifBlank { "Guest" }
        val manager = listenTogetherManagerProvider.get()
        manager.joinRoom(listenCode, username)
        return true
    }

    private fun openPlaylist(uri: Uri, navController: NavHostController) {
        val playlistId = cleanId(uri.getQueryParameter("list"), max = 128)
            ?: cleanId(uri.pathSegments.getOrNull(1), max = 128)
            ?: return
        if (!playlistId.startsWith("OLAK5uy_")) {
            navController.navigate("online_playlist/$playlistId") { launchSingleTop = true }
            return
        }

        activity.lifecycle.coroutineScope.launch(Dispatchers.IO) {
            YouTube.albumSongs(playlistId).onSuccess { songs ->
                cleanId(songs.firstOrNull()?.album?.id)?.let { browseId ->
                    withContext(Dispatchers.Main) {
                        navController.navigate("album/$browseId") { launchSingleTop = true }
                    }
                }
            }.onFailure { reportException(it) }
        }
    }

    private fun openSearch(uri: Uri, navController: NavHostController) {
        val query = uri.getQueryParameter("q")?.takeIf { it.isNotBlank() }?.take(200) ?: return
        navController.openSearchResults(query) {
            popUpTo("search/{query}") { inclusive = true }
        }
    }

    private fun openYouTubeLink(uri: Uri) {
        val path = uri.pathSegments.firstOrNull()
        val videoId = cleanId(
            when {
                path == "watch" -> uri.getQueryParameter("v") ?: uri.pathSegments.getOrNull(1)
                uri.host == "youtu.be" -> uri.pathSegments.firstOrNull()
                path == "song" || path == "v" -> uri.pathSegments.getOrNull(1) ?: uri.pathSegments.firstOrNull()
                else -> null
            },
            min = 6,
            max = 32,
        )
        val playlistId = cleanId(uri.getQueryParameter("list"), max = 128)
            ?: if (path == "playlist") cleanId(uri.pathSegments.getOrNull(1), max = 128) else null

        if (videoId != null || playlistId != null) {
            playFromYouTubeLink(videoId, playlistId)
        }
    }

    private fun handleDebugIntent(intent: Intent, navController: NavHostController): Boolean {
        // Debug intents let emulator tests open real destinations directly.
        if (!BuildConfig.DEBUG || !intent.hasExtra("debug_screen_route")) return false

        val route = intent.getStringExtra("debug_screen_route")
        val libraryFilter = intent.getStringExtra("debug_library_filter")
        intent.removeExtra("debug_screen_route")
        intent.removeExtra("debug_library_filter")

        if (!route.isNullOrBlank()) {
            activity.lifecycleScope.launch {
                if (libraryFilter != null) {
                    activity.dataStore.edit {
                        it[com.ozyern.exhale.constants.ChipSortTypeKey] = libraryFilter
                    }
                }
                runCatching {
                    navController.navigate(route) {
                        popUpTo(navController.graph.startDestinationId)
                        launchSingleTop = true
                    }
                }.onFailure { Timber.tag("ScreenPass").e(it, "Cannot open %s", route) }
            }
        }
        return true
    }

    private fun playFromYouTubeLink(
        videoId: String?,
        playlistId: String?,
    ) {
        activity.lifecycle.coroutineScope.launch(Dispatchers.IO) {
            YouTube.queue(videoId?.let(::listOf), playlistId)
                .onSuccess { queue ->
                    val firstItem = queue.firstOrNull()
                    withContext(Dispatchers.Main) {
                        currentPlayerConnection()?.playQueue(
                            YouTubeQueue(
                                endpoint = WatchEndpoint(
                                    videoId = firstItem?.id,
                                    playlistId = playlistId,
                                ),
                                preloadItem = firstItem?.toMediaMetadata(),
                            ),
                        )
                    }
                }
                .onFailure(::reportException)
        }
    }
}
