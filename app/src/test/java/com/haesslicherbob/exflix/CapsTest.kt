package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.ui.clock
import org.junit.Assert.assertEquals
import org.junit.Test

class CapsTest {
    @Test fun onlyWhatTheDeviceCan() {
        val caps = capsFrom(setOf("video/avc", "video/hevc", "audio/mp4a-latm"), setOf("eac3"))
        assertEquals(listOf("h264", "hevc"), caps.videoCodecs) // h264 zuerst: Ziel der Umwandlung
        assertEquals(listOf("aac", "eac3", "pcm_s16le", "pcm_s24le"), caps.audioCodecs)
    }

    @Test fun clockText() = assertEquals(listOf("0:05", "43:17", "1:58:53"), listOf(5_000L, 2_597_000L, 7_133_000L).map(::clock))
}
