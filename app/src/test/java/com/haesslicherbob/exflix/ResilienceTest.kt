package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.PlayHint
import com.haesslicherbob.exflix.data.ProgressResult
import com.haesslicherbob.exflix.data.Version
import com.haesslicherbob.exflix.data.json
import com.haesslicherbob.exflix.ui.alternative
import com.haesslicherbob.exflix.ui.bufferShare
import com.haesslicherbob.exflix.ui.hintIsWarning
import com.haesslicherbob.exflix.ui.hintLine
import com.haesslicherbob.exflix.ui.withReason
import com.haesslicherbob.exflix.ui.noticeText
import com.haesslicherbob.exflix.ui.serverDown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResilienceTest {
    private val a = Version("a", "Anbieter A", selected = true)
    private val b = Version("b", "NAS")
    private val c = Version("c", "Anbieter C", available = false, note = "aus")
    private val d = Version("d", "Anbieter D")

    @Test fun nextSourceIsAvailableAndNotYetTried() {
        assertEquals("b", alternative(listOf(a, b, c, d), setOf("a"))?.id)
        assertEquals("d", alternative(listOf(a, b, c, d), setOf("a", "b"))?.id)
        assertNull(alternative(listOf(a, b, c, d), setOf("a", "b", "d")))
        assertNull(alternative(listOf(a), setOf("a")))
    }

    @Test fun serverRestartIsWaitedFor() {
        assertTrue(serverDown(ApiError("Keine Verbindung zum Server", 0)))
        assertTrue(serverDown(ApiError("Bad Gateway", 502)))
        assertTrue(serverDown(ApiError("Zeit", 504)))
        assertFalse(serverDown(ApiError("Kein Zugriff", 403)))
        assertFalse(serverDown(ApiError("Fehler", 500)))
    }

    @Test fun bufferBarFillsToTheGoal() {
        assertEquals(0f, bufferShare(0), 0f)
        assertEquals(.5f, bufferShare(4_000), 0.001f)
        assertEquals(1f, bufferShare(30_000), 0f)
        assertEquals(0f, bufferShare(-5), 0f)
    }

    @Test fun noticeCountsDown() {
        assertEquals("Wartung in 5 Min.: Update", noticeText("Update", 300))
        assertEquals("Wartung in 2 Min.: Update", noticeText("Update", 61))
        assertEquals("Wartung in 45 s: Update", noticeText("Update", 45))
        assertTrue(noticeText("Update", 0).startsWith("Wartung läuft"))
    }

    @Test fun progressResultCarriesTheNotice() {
        val r = json.decodeFromString<ProgressResult>("""{"saved":true,"played":false,"notice":{"text":"Wartung in 5 Minuten","in_s":300},"extra":1}""")
        assertEquals(300L, r.notice?.inS)
        assertNull(json.decodeFromString<ProgressResult>("""{"saved":true}""").notice)
    }

    @Test fun hintComesFromServerTextAndColorsWarnings() {
        val slow = json.decodeFromString<PlayHint>("""{"code":"langsam","severity":"warn","text":"Der Anbieter lädt gerade nur mit 0,8 MB/s.","rate_mbs":0.8,"loaded_percent":25}""")
        assertEquals("Der Anbieter lädt gerade nur mit 0,8 MB/s.", hintLine(slow))
        assertTrue(hintIsWarning(slow))
        assertEquals(25, slow.loadedPercent)
        val ok = json.decodeFromString<PlayHint>("""{"rate_mbs":8.0}""")
        assertNull(hintLine(ok)); assertFalse(hintIsWarning(ok)); assertNull(hintLine(null))
        assertFalse(hintIsWarning(PlayHint(text = "Andere Fassung springt ein.")))
    }

    @Test fun errorTextGetsTheReasonAppended() {
        val h = PlayHint(code = "abbruch", severity = "error", text = "Das Laden wurde unterbrochen.")
        assertEquals("Die Wiedergabe ist fehlgeschlagen. Das Laden wurde unterbrochen.", withReason("Die Wiedergabe ist fehlgeschlagen.", h))
        assertEquals("Die Wiedergabe ist fehlgeschlagen.", withReason("Die Wiedergabe ist fehlgeschlagen.", null))
    }
}
