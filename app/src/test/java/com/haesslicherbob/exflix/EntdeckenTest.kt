package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.data.Api
import com.haesslicherbob.exflix.data.Card
import com.haesslicherbob.exflix.data.Playback
import com.haesslicherbob.exflix.data.TasteState
import com.haesslicherbob.exflix.data.json
import com.haesslicherbob.exflix.ui.DiscoverKind
import com.haesslicherbob.exflix.ui.Shown
import com.haesslicherbob.exflix.ui.reasons
import com.haesslicherbob.exflix.ui.tasteBonus
import com.haesslicherbob.exflix.ui.tasteLearned
import com.haesslicherbob.exflix.ui.tasteProgress
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EntdeckenTest {
    @Test fun fortschritt_und_gelerntes() {
        assertTrue(tasteProgress(TasteState(known = 2, left = 4)).startsWith("Noch 4 Antworten"))
        assertTrue(tasteProgress(TasteState(known = 5, left = 1)).startsWith("Noch eine Antwort"))
        assertTrue(tasteProgress(TasteState(known = 8, ready = true)).contains("schon besser"))
        assertTrue(tasteProgress(TasteState(known = 20, ready = true)).contains("richtet sich nach deinem Geschmack"))
        assertEquals("", tasteProgress(null))
        assertEquals(listOf("Du magst: Komödie, Krimi", "Am liebsten aus den 1990er Jahren", "Eher nicht: Horror"),
            tasteLearned(TasteState(likes = listOf("Komödie", "Krimi"), dislikes = listOf("Horror"), decades = listOf("1990er"))))
        assertEquals(emptyList<String>(), tasteLearned(null))
    }

    @Test fun merkt_nur_die_letzten_gezeigten() {
        val s = Shown(3)
        s.add("a", "b"); s.add("c", "d")
        assertEquals(listOf("b", "c", "d"), s.list())
        s.clear()
        assertEquals(emptyList<String>(), s.list())
        assertEquals(DiscoverKind.Movies, DiscoverKind.All.next)
        assertEquals(DiscoverKind.All, DiscoverKind.Series.next)
    }

    @Test fun kompass_zaehlt_den_geschmack() {
        assertEquals(0.0, tasteBonus(emptyList()), 1e-9)
        assertEquals(1.2, tasteBonus(listOf(0.2)), 1e-9)
        assertEquals(-3.3, tasteBonus(listOf(0.3, -0.4)), 1e-9)
        assertEquals(-0.6, tasteBonus(listOf(-0.1)), 1e-9)
        val c = Card("m", "movie", "M", genres = listOf("Krimi"))
        assertEquals(listOf("Passt zu deinem Geschmack", "Krimi"), reasons(c, emptyList(), false, listOf("A"), 0.3))
        assertEquals(listOf("Passt zum Geschmack von euch", "Krimi"), reasons(c, emptyList(), false, listOf("A", "B"), 0.3))
        assertEquals(listOf("Krimi"), reasons(c, emptyList(), false, listOf("A"), 0.0))
    }

    @Test fun antworten_des_servers_lesen() {
        val state = json.decodeFromString<TasteState>("""{"ok":true,"known":3,"ready":false,"left":3,"likes":["Komödie"],"to_rate":[{"id":"m","type":"movie","title":"M"}]}""")
        assertEquals(3, state.known); assertEquals("M", state.toRate.single().title)
        assertTrue(json.decodeFromString<Playback>("""{"item_id":"m","session_id":"s","title":"M","mode":"direct","url":"u","start_ms":0,"rate":true}""").rate)
    }

    @Test fun api_ruft_die_richtigen_adressen() = runBlocking {
        val server = MockWebServer()
        repeat(4) { server.enqueue(MockResponse().setBody("""{"items":[],"state":{"known":1},"message":"leer"}""")) }
        server.start()
        val api = Api(server.url("/").toString()).apply { profileId = "p1" }
        api.tasteSwipe("movies", listOf("a", "b"))
        api.tasteAnswer("m", "love", "bewertung")
        api.tasteDuelAnswer("a", "b", "both")
        api.tasteForget()
        val swipe = server.takeRequest(); val answer = server.takeRequest(); val duel = server.takeRequest(); val forget = server.takeRequest()
        assertEquals("/api/v1/taste/swipe?profile_id=p1&kind=movies&count=6&exclude=a%2Cb", swipe.path)
        assertEquals("""{"profile_id":"p1","id":"m","answer":"love","source":"bewertung"}""", answer.body.readUtf8())
        assertEquals("""{"profile_id":"p1","a":"a","b":"b","pick":"both"}""", duel.body.readUtf8())
        assertEquals("DELETE", forget.method); assertEquals("/api/v1/taste?profile_id=p1", forget.path)
        server.shutdown()
    }
}
