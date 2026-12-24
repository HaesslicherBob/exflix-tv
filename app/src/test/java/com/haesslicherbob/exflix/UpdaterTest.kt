package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.data.Api
import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.AppUpdate
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class UpdaterTest {
    private val server = MockWebServer()
    private lateinit var api: Api

    @Before fun start() { server.start(); api = Api(server.url("/").toString()) }
    @After fun stop() = server.shutdown()

    private fun offer(code: Int) = AppUpdate(code, "1.$code", "", 10, "ab", "/api/v1/app/apk/x.apk")

    @Test fun onlyNewerVersionsAreOffered() {
        assertNull(Updater.newer(null, 12))
        assertNull(Updater.newer(offer(12), 12))
        assertNull(Updater.newer(offer(11), 12))
        val o = offer(13)
        assertSame(o, Updater.newer(o, 12))
    }

    @Test fun updateScreenOpensOnlyBeforeAnythingElseWasOpened() {
        assertTrue(Updater.canInterrupt(listOf(Screen.Home)))
        assertTrue(Updater.canInterrupt(listOf(Screen.Profiles)))
        assertFalse(Updater.canInterrupt(listOf(Screen.Home, Screen.Search)))
        assertFalse(Updater.canInterrupt(listOf(Screen.Search)))
        assertEquals(6L * 3600 * 1000, Updater.CHECK_INTERVAL_MS)
    }

    @Test fun hexIsLowercaseAndPadded() = assertEquals("00ff0a", Updater.hex(byteArrayOf(0, -1, 10)))

    @Test fun offerIsReadAndAskedForTheAppId() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"version_code":13,"version_name":"1.3.0","notes":"Neu","size":99,"sha256":"ab","url":"/api/v1/app/apk/a.b.apk","x":1}"""))
        val u = api.appUpdate("com.haesslicherbob.exflix")!!
        assertEquals(listOf(13, "1.3.0", "Neu", 99L), listOf(u.versionCode, u.versionName, u.notes, u.size))
        assertEquals("/api/v1/app/update?app=com.haesslicherbob.exflix", server.takeRequest().path)
        assertEquals(server.url("/api/v1/app/apk/a.b.apk").toString(), api.apkRequest(u).url.toString())
    }

    @Test fun noOfferMeansNull() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404).setBody("""{"detail":"Keine Aktualisierung hinterlegt"}"""))
        assertNull(api.appUpdate("a.b"))
    }

    @Test fun otherErrorsStayErrors() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(500).setBody("kaputt"))
        try { api.appUpdate("a.b"); fail() } catch (e: ApiError) { assertEquals(500, e.status) }
    }

    @Test fun signedMessageIsTheAgreedFormat() {
        val u = AppUpdate(14, "1.4.0", "", 1234, "ABCDEF", "/x.apk")
        assertEquals("exflix-update-v1\ncom.a.b\n14\n1234\nabcdef\n", Updater.signedMessage("com.a.b", u))
    }

    @Test fun signatureMustMatchMessageAndKey() {
        val gen = java.security.KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }
        val pair = gen.generateKeyPair()
        val other = gen.generateKeyPair()
        val message = Updater.signedMessage("com.a.b", AppUpdate(14, "1.4.0", "", 1234, "abcdef", "/x.apk"))
        val sig = java.util.Base64.getEncoder().encodeToString(
            java.security.Signature.getInstance("SHA256withRSA").run { initSign(pair.private); update(message.toByteArray()); sign() })
        assertTrue(Updater.verifySignature(pair.public, message, sig))
        assertFalse("anderer Inhalt (z. B. untergeschobene Prüfsumme)", Updater.verifySignature(pair.public, message.replace("abcdef", "abcdee"), sig))
        assertFalse("fremder Schlüssel", Updater.verifySignature(other.public, message, sig))
        assertFalse("keine Unterschrift", Updater.verifySignature(pair.public, message, null))
        assertFalse("Müll", Updater.verifySignature(pair.public, message, "kein base64!"))
    }

    @Test fun offerCarriesTheSignature() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"version_code":13,"version_name":"1.3.0","size":99,"sha256":"ab","url":"/x.apk","signature":"QUJD"}"""))
        assertEquals("QUJD", api.appUpdate("a.b")!!.signature)
    }
}
