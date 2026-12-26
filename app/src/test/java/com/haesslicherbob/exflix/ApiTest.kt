package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.data.Api
import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.ClientCaps
import com.haesslicherbob.exflix.data.PlaybackRequest
import com.haesslicherbob.exflix.data.ProgressRequest
import com.haesslicherbob.exflix.data.json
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

    @Test fun missingEpisodesAndSeasonsCanBeWished() = runBlocking {
        answer("""{"series_id":"s","seasons":[{"season":2,"title":"Staffel 2","count":4,"subtitle":"4 Folgen","upcoming":false,"extras":false,"wish":null}],
            "episodes":[{"season":1,"episode":3,"title":"Teil 3","subtitle":"S1 F3","overview":null,"upcoming":true,"wish":{"id":-3,"status":"offen","status_text":"Wartet auf Freigabe"}}],"orders":[{"id":"g1"}]}""")
        val m = api.missing("s")
        assertEquals(listOf("Staffel 2", 4), listOf(m.seasons.single().title, m.seasons.single().count))
        assertEquals(listOf(-3, true), listOf(m.episodes.single().wish!!.id, m.episodes.single().upcoming))
        assertEquals("/api/v1/series/s/missing?profile_id=p1", server.takeRequest().path)
        answer("""{"series_id":"s","seasons":[],"episodes":[]}""")
        api.missingWish("s", 2, null)
        val request = server.takeRequest()
        assertEquals("/api/v1/series/s/missing/wish", request.path)
        assertEquals("""{"profile_id":"p1","season":2,"episode":null}""", request.body.readUtf8())
    }

    @Test fun filtersAreRepeatedAndEncoded() = runBlocking {
        answer("""{"items":[],"total":0,"total_text":"0 Filme","start":0,"next_start":null,"message":"Nichts"}""")
        api.library("movies", listOf("f" to "genre:Action & Co", "f" to "year:1980s", "letter" to null))
        assertEquals(listOf("genre:Action & Co", "year:1980s"), server.takeRequest().requestUrl!!.queryParameterValues("f"))
    }

    @Test fun historyRecommendationAndSurprise() = runBlocking {
        answer("""{"items":[{"id":"a","type":"movie","title":"Matrix","badge":"Gestern","images":{}}],"message":null}""")
        val h = api.history()
        assertEquals(listOf("Matrix", "Gestern"), listOf(h.items.single().title, h.items.single().badge))
        assertEquals("/api/v1/history?profile_id=p1", server.takeRequest().path)

        answer("""{"ok":true,"message":"„Matrix“ ist an Luke empfohlen."}""")
        assertEquals("„Matrix“ ist an Luke empfohlen.", api.recommend("a", "p2", "Schau mal").message)
        val r = server.takeRequest()
        assertEquals(listOf("POST", "/api/v1/items/a/recommend"), listOf(r.method, r.path))
        val body = r.body.readUtf8()
        for (part in listOf("\"profile_id\":\"p1\"", "\"to_profile_id\":\"p2\"", "\"note\":\"Schau mal\"")) assertTrue(body, part in body)

        answer("""{"ok":true}""")
        api.hideRecommendation("a")
        val d = server.takeRequest()
        assertEquals(listOf("DELETE", "/api/v1/items/a/recommendation?profile_id=p1"), listOf(d.method, d.path))

        answer("""{"id":"b","type":"series","title":"Serie","images":{}}""")
        assertEquals("Serie", api.surprise("series", listOf("f" to "genre:Horror")).title)
        assertEquals(listOf("genre:Horror"), server.takeRequest().requestUrl!!.queryParameterValues("f"))

        answer("""{"detail":"Mit diesen Filtern gibt es nichts zum Überraschen"}""", 404)
        try { api.surprise("movies", emptyList()); fail() } catch (e: ApiError) { assertEquals(404, e.status) }
    }

    @Test fun detailKnowsRecommendationLabel() = runBlocking {
        answer("""{"id":"a","type":"movie","title":"Matrix","images":{},"recommendation_label":"Empfehlung ausblenden"}""")
        val d = api.item("a")
        assertEquals(listOf("movie", "Empfehlung ausblenden"), listOf(d.type, d.recommendationLabel))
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

    @Test fun progressTellsWhenNextWasPressed() {
        val plain = json.encodeToString(ProgressRequest.serializer(), ProgressRequest("a", "p1", "d.s", "stop", 60_000, 100_000))
        val next = json.encodeToString(ProgressRequest.serializer(), ProgressRequest("a", "p1", "d.s", "stop", 60_000, 100_000, true))
        assertTrue(""""next_pressed":false""" in plain)
        assertTrue(""""next_pressed":true""" in next)
    }

    @Test fun serverAddressIsForgiving() {
        assertEquals("http://192.168.1.110:8090/", Api.serverUrl(" 192.168.1.110:8090/ ").toString())
        assertEquals("https://tv.example/", Api.serverUrl("https://tv.example").toString())
        assertNull(Api.serverUrl("  "))
        assertNull(Api.serverUrl("http://a b"))
    }

    @Test fun downloadsListStartAndControl() = runBlocking {
        answer("""{"ready":true,"neu":1,"items":[{"id":7,"item_id":"a","title":"Matrix","status":"lädt","progress":0.42,"text":"Lädt 42 %",
            "provider":"Erster","provider_state":"used","provider_text":"Anbieter: Erster (genutzt)"}]}""")
        val d = api.downloads().items.single()
        assertEquals(listOf("a", "Lädt 42 %", 0.42f), listOf(d.itemId, d.text, d.progress))
        assertEquals(listOf("Erster", "used", "Anbieter: Erster (genutzt)"), listOf(d.provider, d.providerState, d.providerText))
        assertEquals("/api/v1/downloads", server.takeRequest().path)
        answer("""{"count":1}""")
        assertEquals(1, api.download("a").count)
        val start = server.takeRequest()
        assertEquals(listOf("POST", "/api/v1/items/a/download"), listOf(start.method, start.path))
        answer("""{"total":1,"providers":[{"id":3,"name":"Erster","version":"1080p","reachable":true,"count":1,"first_choice":true},
            {"id":4,"name":"Zweiter","version":"720p","reachable":false,"count":1,"first_choice":false}]}""")
        val p = api.downloadProviders("a").providers
        assertEquals(listOf("Erster", "Zweiter"), p.map { it.name })
        assertEquals(listOf(true, false), p.map { it.firstChoice })
        assertEquals("/api/v1/items/a/download/providers", server.takeRequest().path)
        answer("""{"count":1}""")
        assertEquals(1, api.download("a", 4).count)
        assertEquals("""{"provider":4}""", server.takeRequest().body.readUtf8())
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

    // ---- Zugang -----------------------------------------------------------------------------------------

    @Test fun deviceKeyGoesOnlyToTheOwnServer() = runBlocking {
        val key = Api(server.url("/").toString(), token = { "geheim-schluessel" })
        server.enqueue(MockResponse().setBody("""{"ok":true}"""))
        key.lockProfile("p1")
        assertEquals("Bearer geheim-schluessel", server.takeRequest().getHeader("Authorization"))
        // Ohne Schlüssel (noch nicht freigegeben) wird nichts gesendet
        server.enqueue(MockResponse().setBody("""{"name":"X","version":"1","ready":true,"last_refresh":null,"last_error":null,"index":{},"tmdb":false}"""))
        api.status()
        assertNull(server.takeRequest().getHeader("Authorization"))
        // Media-Player: Kopf nur für den eigenen Server
        assertEquals(mapOf("Authorization" to "Bearer geheim-schluessel"), key.mediaHeaders(server.url("/api/v1/stream/x").toString()))
    }

    @Test fun foreignAddressesFromTheServerAreNotLoaded() {
        val key = Api(server.url("/").toString(), token = { "k" })
        assertEquals(server.url("/api/v1/img/x?w=1").toString(), key.url("/api/v1/img/x?w=1"))
        assertEquals(Api.BLOCKED, key.url("http://evil.example/api/v1/img/x"))
        assertEquals(Api.BLOCKED, key.url("//evil.example/x"))
        assertEquals(Api.BLOCKED, key.url("https://127.0.0.1:1/x"))
        assertEquals(Api.BLOCKED, key.image("http://evil.example/p.jpg?a=1", 300))
    }

    @Test fun unknownDeviceAndMissingPinAreReported() = runBlocking {
        var rejected = 0; var locked = 0
        val a = Api(server.url("/").toString()).apply { onRejected = { rejected++ }; onLocked = { locked++ } }
        server.enqueue(MockResponse().setResponseCode(401).setHeader("X-Exflix-Fehler", "geraet").setBody("""{"detail":"Dieses Gerät ist nicht freigegeben"}"""))
        try { a.profiles(); fail() } catch (e: ApiError) { assertEquals(401, e.status) }
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"detail":"andere Ursache"}"""))
        try { a.profiles(); fail() } catch (e: ApiError) { assertEquals(401, e.status) }
        server.enqueue(MockResponse().setResponseCode(423).setBody("""{"detail":"Für dieses Profil ist die PIN nötig"}"""))
        try { a.profiles(); fail() } catch (e: ApiError) { assertEquals(423, e.status) }
        assertEquals(listOf(1, 1), listOf(rejected, locked))
    }

    @Test fun noRedirectsAreFollowed() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "http://evil.example/x"))
        try { api.profiles(); fail() } catch (e: ApiError) { assertEquals(302, e.status) }
        assertEquals(1, server.requestCount)
    }

    @Test fun pairingRoundTrip() = runBlocking {
        answer("""{"code":"ABCD-EFGH","poll":"geheim","expires_in":600,"interval":3}""")
        val s = api.authStart("Wohnzimmer")
        assertEquals(listOf("ABCD-EFGH", "geheim", 600, 3), listOf(s.code, s.poll, s.expiresIn, s.interval))
        assertEquals("""{"name":"Wohnzimmer"}""", server.takeRequest().body.readUtf8())
        answer("""{"status":"wartet","token":null}""")
        assertEquals("wartet", api.authPoll("geheim").status)
        answer("""{"status":"ok","token":"neuer-schluessel"}""")
        assertEquals("neuer-schluessel", api.authPoll("geheim").token)
    }

    @Test fun plainHttpOnlyInTheHomeNetwork() {
        for (ok in listOf("http://192.168.1.110:8090", "10.0.0.5:8090", "172.16.0.1", "172.31.255.1", "http://169.254.1.1", "localhost:8090", "http://tv.local", "http://exflix", "https://tv.example.org", "tv.example.org", "http://[::1]:8090", "http://[fd12::1]"))
            assertTrue("$ok sollte gehen", Api.serverUrl(ok) != null)
        for (bad in listOf("http://tv.example.org", "http://8.8.8.8:8090", "http://172.32.0.1", "http://192.169.1.1", "http://11.0.0.1", "ftp://x", "http://[2001:db8::1]"))
            assertNull("$bad sollte nicht gehen", Api.serverUrl(bad))
        assertEquals("https://tv.example.org/", Api.serverUrl("tv.example.org").toString())
        assertEquals("http://192.168.1.110:8090/", Api.serverUrl("192.168.1.110:8090").toString())
        assertTrue(Api.addressError("http://tv.example.org")!!.contains("Heimnetz"))
        assertNull(Api.addressError("192.168.1.2"))
    }
}

