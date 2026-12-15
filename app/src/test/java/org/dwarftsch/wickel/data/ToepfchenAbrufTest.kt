package org.dwarftsch.wickel.data

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.dwarftsch.wickel.WickelType
import org.dwarftsch.wickel.ui.VerlaufLeser
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/**
 * Das Merkmal „Töpfchen“ gegen einen nachgestellten Server: lesen (auch von
 * Antworten ohne das Feld), senden, Ablehnung. Alle Antworten sind erfunden.
 */
class ToepfchenAbrufTest {
    private lateinit var server: MockWebServer

    @Before fun start() { server = MockWebServer().apply { start() } }
    @After fun stopp() { server.shutdown() }

    private fun dienst() = ApiService(baseUrl = server.url("/wickel-tracker/").toString(), apiKey = "test-schluessel")

    private fun antwort(text: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(text)

    private fun zeitraum(extra: String = "") = """{"total":4,"urin":50,"stuhlgang":25,"beides":25,"stoffwindelPct":25$extra}"""

    @Test
    fun `Statistik nennt Anteil und Merkmal am letzten Eintrag`() = runBlocking {
        val mit = zeitraum(""","toepfchenPct":50""")
        server.enqueue(
            antwort(
                """{"today":$mit,"week":$mit,"threeWeeks":$mit,"month":${zeitraum(""","toepfchenPct":7""")},
                   "last":{"type":"urin","time":"2026-12-15T09:30:00+01:00","stoffwindel":false,"toepfchen":true}}""",
            ),
        )
        val stats = dienst().getStats()
        assertEquals(50, stats.today.toepfchenPct)
        assertEquals(7, stats.month.toepfchenPct)
        assertEquals(25, stats.today.stoffwindelPct)
        assertTrue(stats.last.toepfchen)
        assertFalse(stats.last.stoffwindel)
    }

    @Test
    fun `Antwort ohne die neuen Felder heisst nein und null Prozent`() = runBlocking {
        val ohne = zeitraum()
        server.enqueue(
            antwort(
                """{"today":$ohne,"week":$ohne,"threeWeeks":$ohne,"month":$ohne,
                   "last":{"type":"beides","time":"2026-12-15T09:30:00+01:00","stoffwindel":true}}""",
            ),
        )
        val stats = dienst().getStats()
        assertEquals(0, stats.today.toepfchenPct)
        assertFalse(stats.last.toepfchen)
        assertTrue(stats.last.stoffwindel)
        assertEquals(WickelType.BEIDES, stats.last.type)
    }

    @Test
    fun `Toepfchen-Eintrag wird mit dem Merkmal gesendet`() = runBlocking {
        server.enqueue(antwort("""{"ok":true,"id":7,"typ":"urin","zeit":"09:30","toepfchen":true}"""))
        dienst().addEntry(WickelType.URIN, toepfchen = true)
        val anfrage = server.takeRequest()
        assertEquals("POST", anfrage.method)
        assertEquals("/wickel-tracker/api.php?action=wickeln", anfrage.path)
        val koerper = JSONObject(anfrage.body.readUtf8())
        assertEquals("urin", koerper.getString("typ"))
        assertEquals(true, koerper.get("toepfchen"))
        assertEquals(false, koerper.get("stoffwindel"))
    }

    @Test
    fun `ohne Toepfchen fehlt das Feld im Koerper`() = runBlocking {
        server.enqueue(antwort("""{"ok":true,"id":8,"typ":"stuhlgang","zeit":"09:31"}"""))
        server.enqueue(antwort("""{"ok":true,"id":9,"typ":"urin","zeit":"09:32"}"""))
        dienst().addEntry(WickelType.STUHLGANG, stoffwindel = true)
        val mitStoffwindel = JSONObject(server.takeRequest().body.readUtf8())
        assertFalse(mitStoffwindel.has("toepfchen"))
        assertEquals(true, mitStoffwindel.get("stoffwindel"))
        dienst().addEntry(WickelType.URIN)
        assertFalse(JSONObject(server.takeRequest().body.readUtf8()).has("toepfchen"))
    }

    @Test
    fun `Ablehnung des Servers wird mit seinem Text gemeldet`() = runBlocking {
        server.enqueue(antwort("""{"error":"Töpfchen ist für diese Familie noch nicht eingerichtet"}""", 500))
        try {
            dienst().addEntry(WickelType.URIN, toepfchen = true)
            fail("Fehler erwartet")
        } catch (fehler: ApiException) {
            assertEquals(500, fehler.statusCode)
            assertEquals("Töpfchen ist für diese Familie noch nicht eingerichtet", fehler.message)
        }
    }

    /** Prüfung, keine neue Funktion: Der Verlauf zeichnet, was der Server schickt. */
    @Test
    fun `Verlauf liest das zusaetzliche Diagramm Toepfchen pro Tag`() = runBlocking {
        val beispiel = JSONObject(javaClass.getResource("/verlauf/wickel-30t.json")!!.readText())
        val diagramme = beispiel.getJSONArray("diagramme")
        val werte = List(30) { it % 3 }.joinToString(",")
        val neu = JSONObject(
            """{"id":"toepfchen","art":"balken","titel":"Töpfchen pro Tag","einheit":"","gestapelt":false,
                "reihen":[{"id":"toepfchen","name":"Töpfchen","farbe":"data-4","werte":[$werte]}],"linie":null}""",
        )
        // Der Server setzt es gleich hinter „Wechsel pro Tag“.
        val liste = (0 until diagramme.length()).map { diagramme.getJSONObject(it) }.toMutableList().apply { add(1, neu) }
        beispiel.put("diagramme", org.json.JSONArray(liste))
        server.enqueue(antwort(beispiel.toString()))

        val verlauf = VerlaufLeser.lesen(dienst().getVerlauf("30t"))
        assertEquals(listOf("wechsel", "toepfchen", "abstand", "anteile"), verlauf.diagramme.map { it.id })
        val toepfchen = verlauf.diagramme[1]
        assertTrue(toepfchen.bekannt)
        assertEquals("Töpfchen pro Tag", toepfchen.titel)
        assertEquals("data-4", toepfchen.reihen.single().farbe)
        assertEquals(30, toepfchen.reihen.single().werte.size)
    }
}
