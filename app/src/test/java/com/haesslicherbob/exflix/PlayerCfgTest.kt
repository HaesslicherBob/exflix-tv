package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.ui.PlayerCfg
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerCfgTest {
    @Test fun weiterschalten_springt_am_Ende_zum_Anfang() {
        assertEquals(1.25f, PlayerCfg.next(PlayerCfg.speeds, 1f))
        assertEquals(.5f, PlayerCfg.next(PlayerCfg.speeds, 2f))
        assertEquals(PlayerCfg.sizes.first(), PlayerCfg.next(PlayerCfg.sizes, PlayerCfg.sizes.last()))
    }
    @Test fun texte() {
        assertEquals("1,5×", PlayerCfg(speed = 1.5f).speedText())
        assertEquals("2×", PlayerCfg(speed = 2f).speedText())
        assertEquals("+0,5 s", PlayerCfg(delayMs = 500).delayText())
        assertEquals("-1,0 s", PlayerCfg(delayMs = -1000).delayText())
    }
}
