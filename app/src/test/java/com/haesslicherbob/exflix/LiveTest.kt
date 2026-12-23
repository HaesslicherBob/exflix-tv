package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.data.Api
import com.haesslicherbob.exflix.data.LiveChannel
import com.haesslicherbob.exflix.data.LiveList
import com.haesslicherbob.exflix.data.LiveShow
import com.haesslicherbob.exflix.data.json
import com.haesslicherbob.exflix.data.LiveStatus
import com.haesslicherbob.exflix.ui.FAVORITES
import com.haesslicherbob.exflix.ui.channelByNumber
import com.haesslicherbob.exflix.ui.digitOf
import com.haesslicherbob.exflix.ui.waitText
import androidx.compose.ui.input.key.Key
import com.haesslicherbob.exflix.ui.filterChannels
import com.haesslicherbob.exflix.ui.imageAgeText
import com.haesslicherbob.exflix.ui.minutesText
import com.haesslicherbob.exflix.ui.rangeText
import com.haesslicherbob.exflix.ui.relativeText
import com.haesslicherbob.exflix.ui.showProgress
import java.time.ZoneId
import com.haesslicherbob.exflix.ui.zapTarget
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveTest {
    private val all = LiveList(listOf("Sport", "Nachrichten"), listOf(
        LiveChannel("1", 1, "Tagesschau", categories = listOf("Nachrichten")),
        LiveChannel("2", 2, "Sport 1", categories = listOf("Sport")),
        LiveChannel("3", 3, "Sport Extra", categories = listOf("Sport", "Nachrichten"))))

    @Test fun filtersByCategoryAndText() {
        assertEquals(listOf("1", "2", "3"), filterChannels(all, null, "").map { it.id })
        assertEquals(listOf("2", "3"), filterChannels(all, "Sport", "").map { it.id })
        assertEquals(listOf("3"), filterChannels(all, "Nachrichten", " EXTRA ").map { it.id })
        assertEquals(emptyList<String>(), filterChannels(all, "Sport", "tages").map { it.id })
    }

    @Test fun favoritesNumbersAndDigits() {
        val withFav = all.copy(channels = all.channels.map { if (it.id == "2") it.copy(favorite = true) else it })
        assertEquals(listOf("2"), filterChannels(withFav, FAVORITES, "").map { it.id })
        assertEquals(emptyList<String>(), filterChannels(all, FAVORITES, "").map { it.id })
        assertEquals("3", channelByNumber(all.channels, 3)?.id)
        assertNull(channelByNumber(all.channels, 9))
        assertEquals(7, digitOf(Key.Seven)); assertEquals(0, digitOf(Key.NumPad0)); assertNull(digitOf(Key.Enter))
    }

    @Test fun waitTextExplainsWhatHappens() {
        assertEquals("Sender wird geöffnet …", waitText("Sender wird geöffnet …", null, 1))
        assertEquals("Lädt … 5 s", waitText("Lädt", null, 5))
        val sw = LiveStatus("wechselt", "8 s kein Signal")
        assertEquals("Sender hakt (8 s kein Signal) – es geht gleich weiter, die Quelle wird gewechselt … 4 s", waitText("Lädt", sw, 4))
        assertEquals("Gerade liefert keine Quelle – es wird weiter versucht", waitText("Lädt", LiveStatus("wartet"), 2))
        assertEquals("Lädt … 13 s\nTipp: OK drücken und eine andere Quelle wählen (B)", waitText("Lädt", LiveStatus("laeuft", alternatives = listOf("B")), 13))
    }

    @Test fun zappingWrapsAndNeedsTwoChannels() {
        val order = listOf("1", "2", "3")
        assertEquals("2", zapTarget(order, "1", 1))
        assertEquals("3", zapTarget(order, "1", -1))
        assertEquals("1", zapTarget(order, "3", 1))
        assertNull(zapTarget(listOf("1"), "1", 1))
        assertNull(zapTarget(order, "x", 1))
    }

    @Test fun apiReadsChannelsAndBuildsStreamUrl() = runBlocking {
        val server = MockWebServer().apply { start() }
        server.enqueue(MockResponse().setBody("""{"categories":["Sport"],"channels":[{"id":"3","number":1,"name":"Tagesschau","logo":"/api/v1/live/3/logo","group":"DE","categories":["Sport"],"neu":1}]}"""))
        val api = Api(server.url("/").toString()).apply { profileId = "p1" }
        val l = api.live()
        assertEquals("Tagesschau", l.channels.single().name)
        assertEquals("/api/v1/live?profile_id=p1", server.takeRequest().path)
        assertEquals(server.url("/api/v1/live/3/stream?profile_id=p1").toString(), api.liveStream("3"))
        server.shutdown()
    }

    @Test fun programmeTimes() {
        val s = LiveShow("Nachrichten", 1_000.0, 2_800.0)
        assertEquals("läuft", relativeText(s, 1_000.0))
        assertEquals("vor 30 Min.", relativeText(s, 4_600.0))
        assertEquals("in 1 Std. 5 Min.", relativeText(LiveShow("x", 3_900.0, 5_000.0), 0.0))
        assertEquals("in 2 Std.", relativeText(LiveShow("x", 7_200.0, 9_000.0), 0.0))
        assertEquals("1 Min.", minutesText(1))
        assertEquals(0.5f, showProgress(s, 1_900.0), 0.001f)
        assertEquals(0f, showProgress(null, 1_900.0), 0f)
        assertEquals(1f, showProgress(s, 9_999.0), 0f)
    }

    @Test fun rangeTextShowsWeekdayOnlyOnOtherDays() {
        val utc = ZoneId.of("UTC")
        val day = 1_766_000_000.0   // 17.12.2025, 19:33 UTC
        assertEquals("19:40–20:10", rangeText(LiveShow("x", day + 400, day + 2_200), day, utc))
        val next = rangeText(LiveShow("x", day + 86_400, day + 88_200), day, utc)
        assertEquals("19:33–20:03", next.substringAfterLast(" "))
        assert(next.contains("18.12.")) { next }
    }

    @Test fun apiReadsProgramme() = runBlocking {
        val server = MockWebServer().apply { start() }
        server.enqueue(MockResponse().setBody("""{"time":150.5,"programmes":[{"title":"Tagesschau","start":100,"stop":200,"description":"Nachrichten"},{"title":"Wetter","start":200,"stop":300,"description":null}]}"""))
        server.enqueue(MockResponse().setBody("""{"time":150,"categories":[],"channels":[{"id":"3","name":"T","now":{"title":"A","start":100,"stop":200},"next":null}]}"""))
        val api = Api(server.url("/").toString()).apply { profileId = "p1" }
        val epg = api.liveEpg("3")
        assertEquals("/api/v1/live/3/epg?profile_id=p1", server.takeRequest().path)
        assertEquals(listOf("Tagesschau", "Wetter"), epg.programmes.map { it.title })
        assertEquals(100.0, epg.programmes[0].start, 0.0)
        assertNull(epg.programmes[1].description)
        val list = api.live()
        assertEquals(150.0, list.time!!, 0.0)
        assertEquals("A", list.channels[0].now!!.title)
        assertNull(list.channels[0].next)
        server.shutdown()
    }

    @Test fun apiReadsAndSwitchesStreams() = runBlocking {
        val server = MockWebServer().apply { start() }
        server.enqueue(MockResponse().setBody("""{"current":"11","streams":[{"id":"10","label":"1 Stream · RTL FHD","disturbed":true},{"id":"11","label":"2 Stream"}]}"""))
        server.enqueue(MockResponse().setBody("""{"ok":true}"""))
        val api = Api(server.url("/").toString()).apply { profileId = "p1" }
        val s = api.liveStreams("3")
        assertEquals("11", s.current)
        assertEquals(listOf(true, false), s.streams.map { it.disturbed })
        server.takeRequest()
        api.liveSelect("3", "10")
        val r = server.takeRequest()
        assertEquals("POST", r.method)
        assertEquals("/api/v1/live/3/streams", r.path)
        assertEquals("""{"profile_id":"p1","stream":"10"}""", r.body.readUtf8())
        server.shutdown()
    }

    @Test fun previewImageAndAgeText() = runBlocking {
        val server = MockWebServer().apply { start() }
        server.enqueue(MockResponse().setHeader("X-Alter", "300").setBody("JPEG"))
        server.enqueue(MockResponse().setResponseCode(404))
        val api = Api(server.url("/").toString()).apply { profileId = "p1" }
        val img = api.livePreview("3")!!
        assertEquals(300, img.age)
        assertEquals("JPEG", String(img.bytes))
        assertEquals("/api/v1/live/3/preview?profile_id=p1", server.takeRequest().path)
        assertNull(api.liveProgrammeImage("3", 100.0))
        assertEquals("/api/v1/live/3/programme-image?profile_id=p1&start=100.0", server.takeRequest().path)
        assertEquals("", imageAgeText(30))
        assertEquals("Standbild von vor 5 Min.", imageAgeText(300))
        assertEquals("Standbild von vor 2 Std.", imageAgeText(7200))
        server.shutdown()
    }

    @Test fun catchupUrlAndFlags() {
        val api = Api("http://s:1/").apply { profileId = "p1" }
        assertEquals("http://s:1/api/v1/live/3/catchup?start=1766000000&profile_id=p1", api.liveCatchup("3", 1_766_000_000.0))
        val s = json.decodeFromString<LiveShow>("""{"title":"A","start":1,"stop":2,"catchup":true}""")
        assertEquals(true, s.catchup)
        assertEquals(false, json.decodeFromString<LiveShow>("""{"title":"A","start":1,"stop":2}""").catchup)
        assertEquals(3, json.decodeFromString<LiveChannel>("""{"id":"1","name":"x","archive_days":3}""").archiveDays)
    }
}
