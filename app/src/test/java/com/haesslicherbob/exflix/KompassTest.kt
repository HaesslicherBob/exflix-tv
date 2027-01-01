package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.data.Card
import com.haesslicherbob.exflix.ui.Brightness
import com.haesslicherbob.exflix.ui.Choice
import com.haesslicherbob.exflix.ui.decodeChoice
import com.haesslicherbob.exflix.ui.encodeChoice
import com.haesslicherbob.exflix.ui.choiceText
import com.haesslicherbob.exflix.ui.dayKey
import com.haesslicherbob.exflix.ui.episodeReasons
import com.haesslicherbob.exflix.ui.episodesFit
import com.haesslicherbob.exflix.ui.tally
import com.haesslicherbob.exflix.ui.Kind
import com.haesslicherbob.exflix.ui.Mood
import com.haesslicherbob.exflix.ui.Pick
import com.haesslicherbob.exflix.ui.Time
import com.haesslicherbob.exflix.ui.fitsTime
import com.haesslicherbob.exflix.ui.isLight
import com.haesslicherbob.exflix.ui.matchesGenres
import com.haesslicherbob.exflix.ui.cycleGenre
import com.haesslicherbob.exflix.ui.matchesMood
import com.haesslicherbob.exflix.ui.reasons
import com.haesslicherbob.exflix.ui.score
import com.haesslicherbob.exflix.ui.timeState
import com.haesslicherbob.exflix.ui.verify
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KompassTest {
    private fun movie(id: String, min: Int, genres: List<String> = listOf("Komödie"), year: Int = 1990, played: Boolean = false) =
        Card(id, "movie", id, runtimeMs = min * 60_000L, genres = genres, year = year, played = played)

    @Test fun laufzeit_und_restzeit() {
        assertTrue(fitsTime(movie("a", 90), Time.Medium, null))
        assertFalse("Restzeit 60 Min. reicht nicht für 90", fitsTime(movie("a", 90), Time.Medium, 3600))
        assertTrue(fitsTime(movie("a", 20), Time.Short, null))
        assertTrue(fitsTime(movie("a", 150), Time.Long, null))
        assertTrue("Serien gelten als passend", fitsTime(Card("s", "series", "s"), Time.Short, 60))
    }

    @Test fun stimmung() {
        assertTrue(matchesMood(movie("a", 90), Mood.Laugh))
        assertFalse(matchesMood(movie("a", 90, listOf("Drama")), Mood.Laugh))
        assertTrue(matchesMood(movie("a", 90, year = 1990), Mood.Classic))
        assertFalse(matchesMood(movie("a", 90, year = 2010), Mood.Classic))
        assertTrue(matchesMood(movie("a", 90, listOf("Drama")), Mood.Any))
    }

    @Test fun restzeit_kleinste_gilt_und_aufgebrauchte_werden_genannt() {
        val s = timeState(listOf("A" to null, "Kind" to 1200L, "B" to 5000L))
        assertEquals(1200L, s.restS); assertTrue(s.over.isEmpty())
        assertEquals(listOf("Kind"), timeState(listOf("Kind" to 0L)).over)
        assertEquals(null, timeState(listOf("A" to null)).restS)
    }

    @Test fun begruendung_und_punkte() {
        val r = reasons(movie("a", 105), listOf("Anna"), true, listOf("Markus", "Anna"))
        assertEquals(listOf("Steht auf der Liste von Anna", "Noch keiner von euch hat es gesehen", "Läuft ca. 105 Min.", "Komödie"), r)
        assertTrue(score(movie("a", 90, played = true), emptyList(), 0.0) < score(movie("b", 90), emptyList(), 0.0))
    }

    @Test fun helligkeit() {
        assertFalse(isLight(Brightness.Dark, 12)); assertTrue(isLight(Brightness.Light, 22))
        assertTrue(isLight(Brightness.Auto, 12)); assertFalse(isLight(Brightness.Auto, 20))
    }

    @Test fun mehrere_profile_strengste_regel() = runBlocking {
        val ranked = listOf("m1", "m2", "m3", "m4").map { Pick(movie(it, 90), emptyList(), true) }
        val seen = mutableSetOf<String>()
        // Kinderprofil „k“ darf m1 und m3 nicht sehen (null); „a“ hat m2 schon gesehen (true)
        val out = verify(ranked, listOf("k", "a"), seen, 3) { who, id ->
            when {
                who == "k" && id in setOf("m1", "m3") -> null
                who == "a" && id == "m2" -> true
                else -> false
            }
        }
        assertEquals(listOf("m2", "m4"), out.map { it.card.id })
        assertFalse("von Anna schon gesehen", out[0].unplayedForAll); assertTrue(out[1].unplayedForAll)
        assertEquals(setOf("m1", "m2", "m3", "m4"), seen)
        assertTrue("ohne weitere Profile zählt nur der Katalog", verify(ranked, emptyList(), mutableSetOf(), 3) { _, _ -> null }.size == 3)
    }

    @Test fun designwahl_kennt_kompass() {
        assertEquals(com.haesslicherbob.exflix.ui.Look.Kompass, com.haesslicherbob.exflix.ui.Design.parse("kompass"))
        assertEquals(Brightness.Dark, com.haesslicherbob.exflix.ui.Design.parseBrightness(null))
        assertEquals(Kind.Movie, com.haesslicherbob.exflix.ui.Choice().kind)
    }

    @Test fun serienabend_folgen_und_begruendung() {
        val ep = Card("e1", "episode", "Kleine Helden", subtitle = "S2 F4", progressText = "noch 31 Min.", runtimeMs = 42 * 60_000L, seriesId = "s1")
        assertEquals(2, episodesFit(ep, Time.Medium)); assertEquals(null, episodesFit(ep, Time.Any)); assertEquals(1, episodesFit(ep.copy(runtimeMs = 60 * 60_000L), Time.Short))
        assertEquals(listOf("S2 F4 · noch 31 Min.", "Zeit für 2 Folgen"), episodeReasons(ep, Time.Medium))
        assertTrue(fitsTime(ep.copy(runtimeMs = 99 * 60_000L), Time.Short, null))
    }

    @Test fun serienabend_prueft_die_serie_bei_anderen_profilen() = runBlocking {
        val ep = Card("e1", "episode", "x", seriesId = "s1")
        val asked = mutableListOf<String>()
        verify(listOf(Pick(ep, emptyList(), true)), listOf("k"), mutableSetOf(), 1) { _, id -> asked += id; false }
        assertEquals(listOf("s1"), asked)
    }

    @Test fun genre_regeln() {
        val krimi = movie("a", 90, listOf("Krimi", "Komödie"))
        assertTrue(matchesGenres(krimi, Choice(must = setOf("krimi"))))
        assertFalse(matchesGenres(krimi, Choice(must = setOf("Krimi", "Horror"))))
        assertFalse(matchesGenres(krimi, Choice(never = setOf("komödie"))))
        assertTrue(matchesGenres(movie("b", 90, emptyList()), Choice(never = setOf("Horror"))))
        assertFalse(matchesGenres(movie("b", 90, emptyList()), Choice(must = setOf("Krimi"))))
        var c = cycleGenre(Choice(), "Krimi"); assertEquals(setOf("Krimi"), c.must)
        c = cycleGenre(c, "Krimi"); assertEquals(emptySet<String>(), c.must); assertEquals(setOf("Krimi"), c.never)
        c = cycleGenre(c, "Krimi"); assertTrue(c.must.isEmpty() && c.never.isEmpty())
        val r = Choice(Time.Long, Kind.Movie, Mood.Any, setOf("Krimi", "Drama"), setOf("Horror"))
        assertEquals(r, decodeChoice(encodeChoice(r)))
        assertEquals("Film · Abendfüllend · Überrasch uns · mit Krimi + Drama · ohne Horror", choiceText(r))
    }

    @Test fun abend_assistent_merkt_wahl() {
        val c = Choice(Time.Long, Kind.Resume, Mood.Tense)
        assertEquals(c, decodeChoice(encodeChoice(c)))
        assertEquals(null, decodeChoice("kaputt")); assertEquals(null, decodeChoice(null))
        assertEquals("kompass_day:p1:3", dayKey("p1", 3))
        assertEquals("Serienabend · Abendfüllend · Spannend", choiceText(c))
    }

    @Test fun abstimmung() {
        assertEquals("b", tally(listOf("a", "b", "b"), listOf("a", "b", "c")))
        assertEquals("b", tally(listOf("a", "b"), listOf("b", "a", "c")))
        assertEquals("x", tally(emptyList(), listOf("x", "y")))
    }
}
