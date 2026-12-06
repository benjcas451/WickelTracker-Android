package org.dwarftsch.wickel.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Einlesen des Verlauf-Vertrags (Version 1) und die wenigen Rechenhelfer der
 * Oberfläche. Die Antworten liegen als erfundene Beispiele unter
 * src/test/resources/verlauf/ (aus DesignGuide/native/beispiele).
 */
class MhVerlaufTest {

    private fun lies(name: String): VerlaufAntwort =
        VerlaufLeser.lesen(javaClass.getResource("/verlauf/$name.json")!!.readText())

    @Test
    fun `liest Balken Kurve und Ring`() {
        val a = lies("wickel-30t")
        assertEquals(1, a.version)
        assertEquals("wickel", a.app)
        assertEquals("tag", a.buendel)
        assertEquals(30, a.achse.size)
        assertTrue(a.achse.last().teilweise)
        assertEquals(listOf("balken", "kurve", "kreis"), a.diagramme.map { it.art })
        val balken = a.diagramme[0]
        assertTrue(balken.gestapelt)
        assertEquals(3, balken.reihen.size)
        assertTrue(balken.reihen.all { it.werte.size == 30 })
        assertEquals("data-2", balken.reihen[0].farbe)
        assertEquals(3, a.diagramme[2].segmente.size)
        assertEquals(3, a.zusammenfassung.size)
    }

    @Test
    fun `null ist eine Luecke und kein Nullwert`() {
        val a = lies("wickel-6m")
        val werte = a.diagramme[0].reihen[0].werte
        assertEquals("woche", a.buendel)
        assertNull(werte[0])
        assertTrue(werte.last() != null)
    }

    @Test
    fun `Kennzahl darf Zahl oder Text sein`() {
        val a = lies("trinken-7t")
        assertEquals("2.000", a.zusammenfassung[0].wert)
        assertEquals("ml", a.zusammenfassung[0].einheit)
        assertEquals("4 von 7", a.zusammenfassung[2].wert)
    }

    @Test
    fun `Hervorhebung und Hilfslinie`() {
        val d = lies("trinken-7t").diagramme[0]
        assertEquals(7, d.reihen[0].hervorheben!!.size)
        assertEquals("Ziel erreicht", d.reihen[0].hervorhebenName)
        assertEquals(2000.0, d.linie!!.wert, 0.0)
        assertEquals("Tagesziel", d.linie!!.name)
        assertFalse(d.gestapelt)
    }

    @Test
    fun `zeitgetreue Kurve hat Punkte statt Werte`() {
        val a = lies("hellobaby-entwicklung-1j")
        assertEquals("kein", a.buendel)
        assertTrue(a.achse.isEmpty())
        val d = a.diagramme[0]
        assertTrue(d.zeitgetreu)
        assertTrue(d.reihen[0].punkte.size > 3)
        assertTrue(d.reihen[0].werte.isEmpty())
        assertFalse(VerlaufMass.istLeer(d))
    }

    @Test
    fun `leerer Zeitraum wird als leer erkannt`() {
        val a = lies("test-leer")
        assertTrue(a.diagramme.all { VerlaufMass.istLeer(it) })
        assertTrue(a.diagramme.last().segmente.isEmpty())
    }

    @Test
    fun `unbekannte Art und unbekannte Felder stoeren nicht`() {
        val a = lies("test-unbekannte-art")
        assertEquals(4, a.diagramme.size)
        assertEquals(listOf(true, false, true, true), a.diagramme.map { it.bekannt })
    }

    @Test
    fun `neuere Version wird gemeldet statt gezeichnet`() {
        assertEquals(2, lies("test-version-2").version)
        assertTrue(lies("test-version-2").version != VERLAUF_VERSION)
    }

    @Test
    fun `Skala hat vier Schritte ab null`() {
        assertEquals(listOf(0.0, 2.0, 4.0, 6.0, 8.0), VerlaufMass.skala(7.0))
        assertEquals(listOf(0.0, 2.5, 5.0, 7.5, 10.0), VerlaufMass.skala(9.1))
        assertEquals(listOf(0.0, 800.0, 1600.0, 2400.0, 3200.0), VerlaufMass.skala(2600.0))
        assertEquals(listOf(0.0, 0.25, 0.5, 0.75, 1.0), VerlaufMass.skala(0.0))
        assertEquals(listOf(0.0, 0.8, 1.6, 2.4, 3.2), VerlaufMass.skala(3.1))
    }

    @Test
    fun `Bereich fuer Messkurven beginnt nicht bei null`() {
        assertEquals(listOf(3.0, 4.25, 5.5, 6.75, 8.0), VerlaufMass.bereich(listOf(3.79, 7.71)))
        assertEquals(listOf(5.0, 5.25, 5.5, 5.75, 6.0), VerlaufMass.bereich(listOf(5.0)))
    }

    @Test
    fun `Zahlen deutsch formatiert`() {
        assertEquals("2.500", VerlaufMass.zahl(2500.0))
        assertEquals("7,1", VerlaufMass.zahl(7.1))
        assertEquals("3,25 kg", VerlaufMass.zahl(3.254, "kg"))
        assertEquals("0", VerlaufMass.zahl(0.0))
        assertEquals("–", VerlaufMass.zahl(null))
        assertEquals("1.234.567,5", VerlaufMass.zahl(1234567.5))
        assertEquals("62 %", VerlaufMass.prozent(62.0, 100.0))
    }

    @Test
    fun `Zeitlage und Datumstext`() {
        assertEquals(0.0, VerlaufMass.tage("1970-01-01")!!, 0.0)
        assertEquals(20798.0, VerlaufMass.tage("2026-12-11")!!, 0.0)
        assertEquals(0.5, VerlaufMass.tage("2026-06-24T12:00")!! - VerlaufMass.tage("2026-06-24")!!, 1e-9)
        assertNull(VerlaufMass.tage("gestern"))
        assertEquals("24.06.2026", VerlaufMass.datumText("2026-06-24"))
        assertEquals("24.06.2026, 07:30", VerlaufMass.datumText("2026-06-24T07:30"))
        assertEquals("24.06.26", VerlaufMass.kurzDatum(VerlaufMass.tage("2026-06-24")!!))
        assertEquals("29.02.24", VerlaufMass.kurzDatum(VerlaufMass.tage("2024-02-29T23:59")!!))
    }

    private class Merker : VerlaufAblage {
        val daten = mutableMapOf<String, Pair<String, Long>>()
        override fun speichern(schluessel: String, json: String, jetzt: Long) { daten[schluessel] = json to jetzt }
        override fun laden(schluessel: String) = daten[schluessel]
    }

    private fun text(name: String) = javaClass.getResource("/verlauf/$name.json")!!.readText()

    private fun lade(ablage: VerlaufAblage, schluessel: String = "30t", abruf: suspend () -> String) =
        kotlinx.coroutines.runBlocking {
            ladeVerlaufVomServer(schluessel, ablage, { it is java.io.IOException }, { it.message.orEmpty() }, abruf)
        }

    @Test
    fun `Antwort vom Server wird gezeigt und gespeichert`() {
        val ablage = Merker()
        val z = lade(ablage) { text("wickel-30t") } as VerlaufZustand.Daten
        assertNull(z.stand)
        assertFalse(z.beispiel)
        assertEquals(30, z.antwort.achse.size)
        assertTrue(ablage.daten.containsKey("30t"))
    }

    @Test
    fun `ohne Verbindung erscheint der letzte Stand dieses Zeitraums`() {
        val ablage = Merker()
        ablage.speichern("30t", text("wickel-30t"), jetzt = 1234L)
        val z = lade(ablage) { throw java.net.UnknownHostException("kein Netz") } as VerlaufZustand.Daten
        assertEquals(1234L, z.stand)
        // Ein anderer Zeitraum hat keinen Stand: ein Satz statt leerer Diagramme.
        val ohne = lade(ablage, "6m") { throw java.net.UnknownHostException("kein Netz") }
        assertTrue(ohne is VerlaufZustand.Fehler && ohne.text.startsWith("Keine Verbindung"))
    }

    @Test
    fun `Serverfehler wird gemeldet und nicht mit altem Stand ueberdeckt`() {
        val ablage = Merker()
        ablage.speichern("30t", text("wickel-30t"), jetzt = 1L)
        val z = lade(ablage) { throw IllegalStateException("Fehler 401: Kein gültiger Schlüssel") }
        assertTrue(z is VerlaufZustand.Fehler && z.text.contains("401"))
    }

    @Test
    fun `unlesbare Antwort wird nicht gespeichert`() {
        val ablage = Merker()
        val z = lade(ablage) { "<html>Wartung</html>" }
        assertTrue(z is VerlaufZustand.Fehler)
        assertTrue(ablage.daten.isEmpty())
    }

    @Test
    fun `Beispielantwort ist als Beispiel gekennzeichnet`() {
        val z = beispielVerlauf(text("wickel-30t")) as VerlaufZustand.Daten
        assertTrue(z.beispiel)
        assertTrue(beispielVerlauf(null) is VerlaufZustand.Fehler)
    }

    @Test
    fun `Achsenbeschriftung wird ausgeduennt`() {
        assertEquals(1, VerlaufMass.labelSchritt(7, 300f, 28f))
        assertEquals(3, VerlaufMass.labelSchritt(30, 300f, 28f))
        assertEquals(1, VerlaufMass.labelSchritt(0, 300f, 28f))
    }
}
