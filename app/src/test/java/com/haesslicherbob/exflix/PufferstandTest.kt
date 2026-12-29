package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.data.PlayHint
import com.haesslicherbob.exflix.data.json
import org.junit.Assert.assertEquals
import org.junit.Test

class PufferstandTest {
    @Test fun hinweisKenntGeladeneAbschnitte() {
        val h = json.decodeFromString<PlayHint>("""{"loaded_percent":40,"buffered":[[0.0,0.4],[0.7,0.75]],"extra":1}""")
        assertEquals(listOf(listOf(0.0, 0.4), listOf(0.7, 0.75)), h.buffered)
        assertEquals(emptyList<List<Double>>(), json.decodeFromString<PlayHint>("""{"code":"langsam"}""").buffered)
    }
}
