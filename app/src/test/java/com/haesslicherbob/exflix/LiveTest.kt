package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.data.Api
import com.haesslicherbob.exflix.data.LiveChannel
import com.haesslicherbob.exflix.data.LiveList
import com.haesslicherbob.exflix.ui.filterChannels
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
}
