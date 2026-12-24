/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.car

import android.app.SearchManager
import android.content.ComponentName
import android.content.Intent
import android.media.session.MediaSession
import android.os.Bundle
import android.support.v4.media.session.MediaSessionCompat
import androidx.annotation.OptIn
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.Session
import androidx.car.app.media.MediaConstants
import androidx.car.app.media.MediaPlaybackManager
import androidx.car.app.validation.HostValidator
import androidx.core.os.BundleCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.ozyern.exhale.constants.MediaSessionConstants
import com.ozyern.exhale.playback.LockScreenLyrics
import com.ozyern.exhale.playback.MusicService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import timber.log.Timber

/** Exhale on car screens that draw templates. Other cars browse [MusicService] directly. */
class ExhaleCarAppService : CarAppService() {
    override fun createHostValidator(): HostValidator =
        HostValidator.Builder(applicationContext)
            .addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample)
            .build()

    override fun onCreateSession(): Session = ExhaleCarSession()
}

/** Everything a screen shows or plays goes through one browser on the music service. */
@OptIn(UnstableApi::class)
internal class ExhaleCarSession : Session(), DefaultLifecycleObserver {
    private var connection: ListenableFuture<MediaBrowser>? = null
    private var tokenRegistered = false

    init {
        lifecycle.addObserver(this)
    }

    override fun onCreate(owner: LifecycleOwner) {
        LockScreenLyrics.carControllers += this
        lifecycleScope.launch {
            try {
                registerPlayback(browser())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "Playback is not available to the car")
            }
        }
    }

    override fun onDestroy(owner: LifecycleOwner) {
        LockScreenLyrics.carControllers -= this
        connection?.let(MediaBrowser::releaseFuture)
        connection = null
    }

    override fun onCreateScreen(intent: Intent): Screen {
        handle(intent)
        return CarTabsScreen(carContext, this)
    }

    override fun onNewIntent(intent: Intent) = handle(intent)

    private fun handle(intent: Intent) {
        val query = intent.getStringExtra(SearchManager.QUERY)
        when {
            intent.action == MediaConstants.ACTION_SHOW_MEDIA_PLAYBACK -> lifecycleScope.launch { showPlayer() }
            query != null -> playSpoken(query, intent.extras)
        }
    }

    suspend fun browser(): MediaBrowser {
        val pending = connection ?: MediaBrowser.Builder(
            carContext,
            SessionToken(carContext, ComponentName(carContext, MusicService::class.java)),
        ).buildAsync().also { connection = it }
        return try {
            pending.await()
        } catch (e: Exception) {
            if (connection === pending && pending.isDone) connection = null
            throw e
        }
    }

    private suspend fun registerPlayback(browser: MediaBrowser) {
        val answer = browser.sendCustomCommand(MediaSessionConstants.CommandPlatformToken, Bundle.EMPTY).await()
        val token = BundleCompat.getParcelable(answer.extras, MediaSessionConstants.EXTRA_PLATFORM_TOKEN, MediaSession.Token::class.java)
            ?: return
        (carContext.getCarService(CarContext.MEDIA_PLAYBACK_SERVICE) as MediaPlaybackManager)
            .registerMediaPlaybackToken(MediaSessionCompat.Token.fromToken(token))
        tokenRegistered = true
    }

    suspend fun children(parentId: String): List<MediaItem> =
        browser().getChildren(parentId, 0, Int.MAX_VALUE, null).await().value.orEmpty()

    suspend fun search(query: String): List<MediaItem> =
        browser().getSearchResult(query, 0, Int.MAX_VALUE, null).await().value.orEmpty()

    fun play(item: MediaItem) = start { browser ->
        val node = CarNodes.parse(item.mediaId)
        val place = node.container?.toIntOrNull().takeIf { node.type == CarNodes.QUEUE }
        if (place != null) browser.seekToDefaultPosition(place) else browser.setMediaItem(item)
    }

    private fun playSpoken(query: String, extras: Bundle?) = start { browser ->
        browser.setMediaItem(
            MediaItem.Builder().setRequestMetadata(
                MediaItem.RequestMetadata.Builder().setSearchQuery(query).setExtras(extras).build(),
            ).build(),
        )
    }

    private fun start(load: (MediaBrowser) -> Unit) {
        lifecycleScope.launch {
            try {
                val browser = browser()
                load(browser)
                browser.prepare()
                browser.play()
                showPlayer()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.tag(TAG).w(e, "Could not start playback from the car")
            }
        }
    }

    /** The host refuses the playback template until it holds the session's token. */
    private suspend fun showPlayer() {
        if (!tokenRegistered) registerPlayback(browser())
        if (!tokenRegistered) return
        val screens = carContext.getCarService(ScreenManager::class.java)
        if (screens.stackSize == 0 || screens.top is CarPlayerScreen) return
        screens.popTo(CarPlayerScreen.MARKER)
        if (screens.top !is CarPlayerScreen) screens.push(CarPlayerScreen(carContext, this))
    }

    private companion object {
        const val TAG = "ExhaleCar"
    }
}
