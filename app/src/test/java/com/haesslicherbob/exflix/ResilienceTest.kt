package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.ProgressResult
import com.haesslicherbob.exflix.data.Version
import com.haesslicherbob.exflix.data.json
import com.haesslicherbob.exflix.ui.alternative
import com.haesslicherbob.exflix.ui.bufferShare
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
}
