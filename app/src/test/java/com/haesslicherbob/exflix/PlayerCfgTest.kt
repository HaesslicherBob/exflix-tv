package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.ui.Autoplay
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

    @Test fun schaust_du_noch_fragt_nach_der_eingestellten_Zahl_Folgen() {
        Autoplay.reset()
        assertEquals(null, Autoplay.auto(3, 0)); assertEquals(null, Autoplay.auto(3, 0))
        assertEquals("Es liefen 3 Folgen ohne Eingabe.", Autoplay.auto(3, 0))
        Autoplay.input()
        assertEquals(null, Autoplay.auto(3, 0))
        Autoplay.reset()
        repeat(10) { assertEquals(null, Autoplay.auto(0, 0)) }   // 0 = nie
    }

    @Test fun einschlaf_timer_geht_durch_die_Stufen_und_fragt_nach_Ablauf() {
        Autoplay.reset()
        val t = 1_000_000L
        assertEquals(t + 15 * 60_000, Autoplay.cycleSleep(t))
        assertEquals(t + 30 * 60_000, Autoplay.cycleSleep(t))
        assertEquals("noch 30 min", Autoplay.sleepText(t))
        repeat(3) { Autoplay.cycleSleep(t) }
        assertEquals(0L, Autoplay.cycleSleep(t))
        assertEquals("Aus", Autoplay.sleepText(t))
        Autoplay.cycleSleep(t)
        assertEquals(null, Autoplay.auto(0, t + 14 * 60_000))
        assertEquals("Der Einschlaf-Timer ist abgelaufen.", Autoplay.auto(0, t + 15 * 60_000))
        Autoplay.reset()
    }

    @Test fun nachfragen_wird_je_Profil_gespeichert_Vorgabe_drei() {
        assertEquals(3, PlayerCfg().ask)
        assertEquals("Nie", PlayerCfg(ask = 0).askText())
        assertEquals("nach 4 Folgen ohne Eingabe", PlayerCfg(ask = 4).askText())
    }
}
