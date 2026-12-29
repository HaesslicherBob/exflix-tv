package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.data.Card
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class WeiterschauenTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test fun folgeOeffnetSerieMitVorgewaehlterFolge() {
        val c = json.decodeFromString<Card>("""{"id":"e2","type":"episode","title":"Serie","series_id":"s1"}""")
        assertEquals(Screen.Title("s1", "e2"), c.screen())
    }

    @Test fun filmUndSerieOeffnenSichSelbst() {
        assertEquals(Screen.Title("m1"), json.decodeFromString<Card>("""{"id":"m1","type":"movie","title":"Film"}""").screen())
        assertEquals(Screen.Title("s1"), json.decodeFromString<Card>("""{"id":"s1","type":"series","title":"Serie"}""").screen())
    }

    @Test fun folgeOhneSerienIdOeffnetFolge() {
        assertEquals(Screen.Title("e2"), json.decodeFromString<Card>("""{"id":"e2","type":"episode","title":"Serie"}""").screen())
    }
}
