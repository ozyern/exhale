/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.ozyern.exhale.desktop.ui.glass.GlassHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.Assert.assertEquals
import org.junit.Test

/** A click on a recent search, held as long as a hand holds one, has to search for it. */
@OptIn(ExperimentalComposeUiApi::class)
class RecentSearchesTest {
    @Test
    fun aClickedSearchIsLookedUp() {
        val picked = ArrayList<String>()
        val focus = FocusRequester()
        val model = SearchModel(CoroutineScope(Dispatchers.Unconfined + Job()))
        val scene = ImageComposeScene(1000, 700, Density(1f)) {
            MaterialTheme {
                GlassHost(solid = true) {
                    Box(Modifier.fillMaxSize()) { SearchHead(model, listOf("first song", "second song", "third song"), focus, onFocus = {}, onPick = { picked += it }) }
                }
            }
        }
        var now = 0L
        fun run(ms: Int) = repeat(ms / 16) {
            now += 16_000_000L
            scene.render(now)
        }
        fun click(at: Offset) {
            scene.sendPointerEvent(PointerEventType.Move, at)
            run(48)
            scene.sendPointerEvent(PointerEventType.Press, at)
            run(400)
            scene.sendPointerEvent(PointerEventType.Release, at)
            run(400)
        }
        run(200)
        click(Offset(120f, 18f))
        run(600)
        // The heading, then rows of forty: the middle of the second.
        click(Offset(120f, 146f))
        scene.close()
        assertEquals(listOf("second song"), picked)
    }
}
