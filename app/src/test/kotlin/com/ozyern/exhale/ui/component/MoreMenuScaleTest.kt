/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.ui.component

import org.junit.Assert.assertEquals
import org.junit.Test

class MoreMenuScaleTest {
    /** The menu's first frame: nothing measured, nothing poured. A NaN here crashed the lyrics menu. */
    @Test
    fun `an unmeasured panel has a scale`() = assertEquals(0.01f, panelScale(0f, 0f), 0f)

    @Test
    fun `the rows follow the glass`() {
        assertEquals(1f, panelScale(264f, 264f), 0f)
        assertEquals(0.5f, panelScale(132f, 264f), 0f)
        assertEquals(1.04f, panelScale(104f, 100f), 1e-4f)
        assertEquals(0.01f, panelScale(0f, 264f), 0f)
    }
}
