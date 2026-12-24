/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.player

import com.ozyern.exhale.connect.ConnectAction
import com.ozyern.exhale.innertube.models.SongItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors

class RemoteVolumeTest {
    @Test
    fun theSliderMovesTheDeviceThatPlays() = runBlocking {
        val ui = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + ui)
        val sent = ArrayList<Long>()
        withContext(ui) {
            val player = DesktopPlayer(scope)
            player.setVolume(70)
            val phone = DesktopPlayer.Remote("phone", { action, value -> if (action == ConnectAction.VOLUME) sent += value!! }, { _, _ -> })
            val queue = listOf(SongItem(id = "a", title = "A", artists = emptyList(), thumbnail = ""))
            fun report(volume: Int) = player.mirror(phone, queue, 0, 0.0, playing = true, jumped = false, volume = volume)

            report(33)
            assertEquals(33, player.state.value.volume)
            for (v in 34..60) player.setVolume(v)
            report(33)
            assertEquals("an older report pulled the slider back", 60, player.state.value.volume)
            delay(250)
            assertEquals(60L, sent.last())
            assertTrue("every step of a drag was sent: $sent", sent.size <= 3)
            player.toggleMute()
            delay(150)
            assertEquals(0L, sent.last())
            delay(1_100)
            report(47)
            assertEquals(47, player.state.value.volume)
            player.endMirror()
            assertEquals("this PC's own volume was lost", 70, player.state.value.volume)
            player.close()
        }
        scope.cancel()
        ui.close()
    }
}
