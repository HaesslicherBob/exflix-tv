package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.ui.BACKGROUND_RELEASE_MS
import com.haesslicherbob.exflix.ui.endedEarly
import com.haesslicherbob.exflix.ui.jumpTarget
import com.haesslicherbob.exflix.ui.liveRetryDelayMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FehlbedienungTest {
    @Test fun spulenBeiUnbekannterDauerSpringtNichtAnDenAnfang() {
        assertEquals(70_000L, jumpTarget(60_000, 10_000, 0))
        assertEquals(50_000L, jumpTarget(60_000, -10_000, 0))
    }
    @Test fun spulenBleibtInnerhalbDerLaufzeit() {
        assertEquals(0L, jumpTarget(5_000, -10_000, 100_000))
        assertEquals(97_000L, jumpTarget(95_000, 30_000, 100_000))
        assertEquals(0L, jumpTarget(0, 10_000, 2_000))   // kürzer als 3 s
    }
    @Test fun fruehesEndeNurBeiGemessenerLaufzeit() {
        assertTrue(endedEarly(600_000, 2_857_000, true))
        assertFalse(endedEarly(600_000, 2_857_000, false))     // TMDB-Schätzung kann zu lang sein
        assertFalse(endedEarly(2_800_000, 2_857_000, true))
        assertFalse(endedEarly(10_000, null, true))
        assertFalse(endedEarly(10_000, 30_000, true))           // sehr kurze Clips
    }
    @Test fun liveWartezeitWaechstBisZuEinerGrenze() {
        assertEquals(listOf(4_000L, 8_000L, 16_000L, 30_000L, 30_000L), (1..5).map { liveRetryDelayMs(it) })
    }
    @Test fun hintergrundFristIstEndlich() { assertTrue(BACKGROUND_RELEASE_MS in 30_000..600_000) }
}
