package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.ui.Accent
import com.haesslicherbob.exflix.ui.Design
import com.haesslicherbob.exflix.ui.Look
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class DesignTest {
    @Test fun unbekanntes_oder_fehlendes_design_ist_klassisch() {
        assertEquals(Look.Klassisch, Design.parse(null))
        assertEquals(Look.Klassisch, Design.parse("gibtsnicht"))
        assertEquals(Look.Abendlicht, Design.parse("abendlicht"))
    }

    @Test fun wechsel_schaltet_reihum_und_aendert_die_farben() {
        Design.look = Look.Klassisch
        val classic = Accent
        assertEquals(Look.Abendlicht, Design.next)
        Design.look = Design.next
        assertNotEquals(classic, Accent)
        assertEquals(Look.Kompass, Design.next)
        Design.look = Design.next
        assertNotEquals(classic, Accent)
        assertEquals(Look.Klassisch, Design.next)
        Design.look = Look.Klassisch
    }
}
