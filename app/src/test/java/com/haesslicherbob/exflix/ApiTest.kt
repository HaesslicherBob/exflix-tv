package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.data.Api
import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.ClientCaps
import com.haesslicherbob.exflix.data.PlaybackRequest
import com.haesslicherbob.exflix.data.ProgressRequest
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class ApiTest {
    private val server = MockWebServer()
    private lateinit var api: Api

    @Before fun start() { server.start(); api = Api(server.url("/").toString()).apply { profileId = "p1" } }
    @After fun stop() = server.shutdown()

    private fun answer(body: String, code: Int = 200) = server.enqueue(MockResponse().setResponseCode(code).setBody(body))

    @Test fun homeIgnoresUnknownFieldsAndSendsProfile() = runBlocking {
        answer("""{"profile_id":"p1","generated_at":"x","neu":1,"hero":null,"rows":[{"id":"weiterschauen","title":"Weiterschauen","items":[
            {"id":"a","type":"episode","title":"Serie","subtitle":"S1 F2","year":null,"meta":["2003"],"genres":[],"images":{"card":"/api/v1/img/a?type=Primary"},
             "runtime_ms":100,"position_ms":25,"progress":0.25,"progress_text":"Noch 1 Min.","played":false,"badge":"Nächste Folge","play_label":"Fortsetzen"}]}]}""")
        val card = api.home().rows.single().items.single()
        assertEquals(listOf("Serie", "Fortsetzen", "Nächste Folge", 0.25f), listOf(card.title, card.playLabel, card.badge, card.progress))
        assertEquals("/api/v1/home?profile_id=p1", server.takeRequest().path)
        assertTrue(api.image(card.images.card, 400)!!.endsWith("/api/v1/img/a?type=Primary&w=400"))
    }

    @Test fun personComesWithFactsAndTitles() = runBlocking {
        answer("""{"id":"p","name":"Anna","image":"/api/v1/img/p?type=Primary&tag=p","biography":"Leben","facts":["Geboren: 3. Februar 1980 (45 Jahre)"],"extra":1,
            "items":[{"id":"a","type":"movie","title":"Matrix","meta":["als Eva","1999"],"images":{"poster":"/api/v1/img/a?type=Primary"}}],"message":null}""")
        val p = api.person("p")
        assertEquals(listOf("Anna", "Leben", "Matrix", "als Eva"), listOf(p.name, p.biography, p.items.single().title, p.items.single().meta.first()))
        assertEquals("/api/v1/persons/p?profile_id=p1", server.takeRequest().path)
    }

    @Test fun filtersAreRepeatedAndEncoded() = runBlocking {
        answer("""{"items":[],"total":0,"total_text":"0 Filme","start":0,"next_start":null,"message":"Nichts"}""")
        api.library("movies", listOf("f" to "genre:Action & Co", "f" to "year:1980s", "letter" to null))
        assertEquals(listOf("genre:Action & Co", "year:1980s"), server.takeRequest().requestUrl!!.queryParameterValues("f"))
    }

    @Test fun serverTextBecomesTheError() = runBlocking {
        answer("""{"detail":"Die Startseite wird gerade vorbereitet"}""", 503)
        try { api.home(); fail() } catch (e: ApiError) {
            assertEquals(503, e.status)
            assertEquals("Die Startseite wird gerade vorbereitet", e.message)
        }
    }

    @Test fun playbackRequestUsesServerNames() = runBlocking {
        answer("""{"item_id":"a","session_id":"d.s","title":"T","mode":"direct","url":"/api/v1/stream/a?version=v","start_ms":5,
            "versions":[],"audio_tracks":[],"subtitle_tracks":[{"index":2,"label":"DE","selected":false,"url":null}],"next":null}""")
        val info = api.playback(PlaybackRequest("a", "p1", client = ClientCaps(listOf("mkv"), listOf("hevc"), listOf("ac3"), 1_000_000)))
        assertNull(info.subtitleTracks.single().url)
        val body = server.takeRequest().body.readUtf8()
        for (name in listOf("\"item_id\":\"a\"", "\"start_ms\":null", "\"video_codecs\":[\"hevc\"]")) assertTrue(body, name in body)
    }

    @Test fun homeWaitsUntilStopIsSaved() = runBlocking {
        val order = mutableListOf<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                synchronized(order) { order += request.path!!.substringBefore('?') }
                return if (request.method == "POST") MockResponse().setBody("{}").setHeadersDelay(400, TimeUnit.MILLISECONDS)
                else MockResponse().setBody("""{"rows":[]}""")
            }
        }
        api.report(ProgressRequest("a", "p1", "d.s", "stop", 60_000, 100_000))
        val began = System.nanoTime()
        api.home()
        assertEquals(listOf("/api/v1/progress", "/api/v1/home"), order)
        assertTrue(System.nanoTime() - began > 300_000_000)
    }

    @Test fun serverAddressIsForgiving() {
        assertEquals("http://192.168.1.110:8090/", Api.serverUrl(" 192.168.1.110:8090/ ").toString())
        assertEquals("https://tv.example/", Api.serverUrl("https://tv.example").toString())
        assertNull(Api.serverUrl("  "))
        assertNull(Api.serverUrl("http://a b"))
    }

    @Test fun downloadsListStartAndControl() = runBlocking {
        answer("""{"ready":true,"neu":1,"items":[{"id":7,"item_id":"a","title":"Matrix","status":"lädt","progress":0.42,"text":"Lädt 42 %"}]}""")
        val d = api.downloads().items.single()
        assertEquals(listOf("a", "Lädt 42 %", 0.42f), listOf(d.itemId, d.text, d.progress))
        assertEquals("/api/v1/downloads", server.takeRequest().path)
        answer("""{"count":1}""")
        assertEquals(1, api.download("a").count)
        val start = server.takeRequest()
        assertEquals(listOf("POST", "/api/v1/items/a/download"), listOf(start.method, start.path))
        answer("""{"ok":true}""")
        api.downloadControl(7, "pause")
        assertEquals("/api/v1/downloads/7/pause", server.takeRequest().path)
        answer("""{"detail":"Downloads gibt es nur mit dem Medienlotsen"}""", 501)
        try { api.downloads(); fail() } catch (e: ApiError) { assertEquals(501, e.status) }
    }

    @Test fun playbackCarriesIntro() = runBlocking {
        answer("""{"item_id":"a","session_id":"d.s","title":"T","mode":"direct","url":"/x","start_ms":0,"versions":[],"audio_tracks":[],
            "subtitle_tracks":[],"next":null,"intro":{"start_ms":62500,"end_ms":82500}}""")
        val intro = api.playback(PlaybackRequest("a", "p1", client = ClientCaps(listOf("mkv"), listOf("hevc"), listOf("ac3"), 1_000_000))).intro!!
        assertEquals(listOf(62_500L, 82_500L), listOf(intro.startMs, intro.endMs))
        answer("""{"item_id":"b","session_id":"d.s","title":"T","mode":"direct","url":"/x","start_ms":0,"versions":[],"audio_tracks":[],"subtitle_tracks":[]}""")
        assertNull(api.playback(PlaybackRequest("b", "p1", client = ClientCaps(listOf("mkv"), listOf("hevc"), listOf("ac3"), 1_000_000))).intro)
    }

    @Test fun hideFromContinueWatching() = runBlocking {
        answer("""{"id":"m1","type":"movie","title":"Film","continue_label":"Aus Weiterschauen entfernen","images":{}}""")
        assertEquals("Aus Weiterschauen entfernen", api.item("m1").continueLabel)
        server.takeRequest()
        answer("""{"ok":true}""")
        assertTrue(api.hideContinue("m1").ok)
        val r = server.takeRequest()
        assertEquals("DELETE", r.method)
        assertEquals("/api/v1/items/m1/continue?profile_id=p1", r.path)
    }

    @Test fun trailerAndStatusFlag() = runBlocking {
        answer("""{"name":"Exflix","version":"1","ready":true,"trailers":"embed"}""")
        assertEquals("embed", api.status().trailers)
        answer("""{"name":"Exflix","version":"1","ready":true}""")
        assertEquals("off", api.status().trailers)
        server.takeRequest(); server.takeRequest()
        answer("""{"key":"k1","name":"Trailer","language":"de-DE","embed_url":"e","watch_url":"https://www.youtube.com/watch?v=k1","stream_url":null}""")
        val t = api.trailer("a")
        assertEquals(listOf("k1", "https://www.youtube.com/watch?v=k1", null), listOf(t.key, t.watchUrl, t.streamUrl))
        assertTrue(server.takeRequest().path!!.startsWith("/api/v1/items/a/trailer?"))
    }

    @Test fun playbackCarriesOutro() = runBlocking {
        answer("""{"item_id":"a","session_id":"d.s","title":"T","mode":"direct","url":"/x","start_ms":0,"versions":[],"audio_tracks":[],
            "subtitle_tracks":[],"outro":{"lead_ms":45000,"auto_ms":8000}}""")
        val caps = ClientCaps(listOf("mkv"), listOf("hevc"), listOf("ac3"), 1_000_000)
        val outro = api.playback(PlaybackRequest("a", "p1", client = caps)).outro!!
        assertEquals(listOf(45_000L, 8_000L), listOf(outro.leadMs, outro.autoMs))
    }
}
