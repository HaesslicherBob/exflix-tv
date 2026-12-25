package com.haesslicherbob.exflix

import org.junit.Assert.assertEquals
import org.junit.Test

class TouchTest {
    @Test fun tabletWidthBecomesDesignWidth() {
        // 1280 px breites Tablet: 960 dp Entwurfsbreite ergeben 1,333 px je dp.
        assertEquals(1280f / 960f, designDensity(1280, 2f), 0.0001f)
        assertEquals(960f / DESIGN_WIDTH_DP * 2f, designDensity(1920, 1f), 0.0001f)
    }

    @Test fun unmeasuredKeepsSystemDensity() {
        assertEquals(2.5f, designDensity(0, 2.5f), 0f)
    }
}
