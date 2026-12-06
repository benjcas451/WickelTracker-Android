package org.dwarftsch.wickel.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.dwarftsch.wickel.ui.VerlaufLeser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * Der Abruf für die Ansicht „Verlauf“ gegen einen nachgestellten Server:
 * richtige Adresse, Schutz wie bei den übrigen Aufrufen, Fehler als Meldung.
 * Die Antwort ist ein erfundenes Beispiel nach Vertrag.
 */
class VerlaufAbrufTest {
    private lateinit var server: MockWebServer

    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stopp() { server.shutdown() }

    private fun dienst() = ApiService(baseUrl = server.url("/wickel-tracker/").toString(), apiKey = "test-schluessel")

    @Test
    fun `fragt den Verlauf mit Zeitraum und Schluessel ab`() = runBlocking {
        val beispiel = javaClass.getResource("/verlauf/wickel-30t.json")!!.readText()
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(beispiel))
        val antwort = VerlaufLeser.lesen(dienst().getVerlauf("30t"))
        val anfrage = server.takeRequest()
        assertEquals("GET", anfrage.method)
        assertEquals("/wickel-tracker/api.php?action=verlauf&zeitraum=30t", anfrage.path)
        assertEquals("test-schluessel", anfrage.getHeader("X-API-Key"))
        assertEquals("wickel", antwort.app)
        assertEquals(30, antwort.achse.size)
    }

    @Test
    fun `Fehler des Servers kommt als Meldung mit Statuscode`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"Unbekannter Zeitraum"}"""))
        try {
            dienst().getVerlauf("9x")
            fail("Fehler erwartet")
        } catch (e: ApiException) {
            assertEquals(400, e.statusCode)
            assertTrue(e.message.orEmpty().contains("Unbekannter Zeitraum"))
        }
    }

    @Test
    fun `fehlende Verbindung ist ein Netzwerkfehler`() = runBlocking {
        val adresse = server.url("/wickel-tracker/").toString()
        server.shutdown()
        try {
            ApiService(baseUrl = adresse, apiKey = "test-schluessel").getVerlauf("30t")
            fail("Fehler erwartet")
        } catch (e: Exception) {
            assertTrue(Netzfehler.aus(e) != null)
        }
    }
}
