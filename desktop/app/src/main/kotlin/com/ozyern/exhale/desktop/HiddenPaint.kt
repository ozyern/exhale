/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop

import java.awt.Window
import javax.swing.JComponent
import javax.swing.RepaintManager
import javax.swing.SwingUtilities

/**
 * Keeps Swing from painting Exhale's main window. Skia's surface covers all of it, yet on every maximise and
 * restore Swing filled the whole frame underneath in software, twice, for up to 60 ms nobody could see.
 * Other windows, and this one while a video's native surface is in it, are painted as usual.
 */
object HiddenPaint {
    /** Native surfaces (a music video) showing in the window. */
    @Volatile var surfaces = 0

    private class Manager(private val covered: Window) : RepaintManager() {
        override fun addDirtyRegion(c: JComponent, x: Int, y: Int, w: Int, h: Int) {
            if (surfaces == 0 && SwingUtilities.getWindowAncestor(c) === covered) return
            super.addDirtyRegion(c, x, y, w, h)
        }

        override fun addDirtyRegion(window: Window, x: Int, y: Int, w: Int, h: Int) {
            if (surfaces == 0 && window === covered) return
            super.addDirtyRegion(window, x, y, w, h)
        }
    }

    fun install(window: Window) = RepaintManager.setCurrentManager(Manager(window))
}
