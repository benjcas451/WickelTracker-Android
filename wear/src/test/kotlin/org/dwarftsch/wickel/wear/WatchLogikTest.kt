package org.dwarftsch.wickel.wear

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** „Töpfchen“ auf der Uhr: Dashboard vom Handy lesen, Wahl treffen, Eintrag anfragen. */
class WatchLogikTest {

    private fun dashboard(stoffwindel: Boolean, toepfchen: Boolean) = alsDashboard(
        JSONObject().put("today_total", 2).put("stoffwindel_enabled", stoffwindel).put("toepfchen_enabled", toepfchen),
    )

    @Test
    fun `Dashboard nennt Toepfchen-Funktion und Merkmal des letzten Eintrags`() {
        val d = alsDashboard(
            JSONObject(
                """{"today_total":4,"stoffwindel_enabled":true,"toepfchen_enabled":true,"last_type":"urin",
                    "last_time":"2026-12-15T08:30:00Z","last_stoffwindel":false,"last_toepfchen":true}""",
            ),
        )
        assertTrue(d.toepfchenEnabled)
        assertTrue(d.lastToepfchen)
        assertFalse(d.lastStoffwindel)
        assertEquals(4, d.todayTotal)
    }

    @Test
    fun `Dashboard einer aelteren Handy-App kennt kein Toepfchen`() {
        val d = alsDashboard(
            JSONObject("""{"today_total":1,"stoffwindel_enabled":true,"last_type":"beides","last_stoffwindel":true}"""),
        )
        assertFalse(d.toepfchenEnabled)
        assertFalse(d.lastToepfchen)
        assertTrue(d.stoffwindelEnabled)
        assertTrue(d.lastStoffwindel)
    }

    @Test
    fun `ein Umschalter an schaltet den anderen aus`() {
        assertEquals(Zusatzwahl(toepfchen = true), Zusatzwahl(stoffwindel = true).mitToepfchen(true))
        assertEquals(Zusatzwahl(stoffwindel = true), Zusatzwahl(toepfchen = true).mitStoffwindel(true))
        assertEquals(Zusatzwahl(), Zusatzwahl(toepfchen = true).mitToepfchen(false))
        assertEquals(Zusatzwahl(toepfchen = true), Zusatzwahl(toepfchen = true).mitStoffwindel(false))
    }

    @Test
    fun `nur am Handy eingeschaltete Funktionen gehen mit dem Eintrag mit`() {
        val wahl = Zusatzwahl(toepfchen = true)
        assertEquals(wahl, wahl.fuerEintrag(dashboard(stoffwindel = false, toepfchen = true)))
        assertEquals(Zusatzwahl(), wahl.fuerEintrag(dashboard(stoffwindel = true, toepfchen = false)))
        assertEquals(Zusatzwahl(), wahl.fuerEintrag(null))
        assertEquals(Zusatzwahl(), Zusatzwahl(stoffwindel = true).fuerEintrag(dashboard(stoffwindel = false, toepfchen = true)))
    }

    @Test
    fun `Anfrage an das Handy nennt das Merkmal`() {
        val topf = eintragArgumente("urin", Zusatzwahl(toepfchen = true))
        assertEquals("urin", topf.getString("typ"))
        assertEquals(true, topf.get("toepfchen"))
        assertEquals(false, topf.get("stoffwindel"))
        val stoff = eintragArgumente("beides", Zusatzwahl(stoffwindel = true))
        assertEquals(false, stoff.get("toepfchen"))
        assertEquals(true, stoff.get("stoffwindel"))
    }

    @Test
    fun `Anhang fuer Bestaetigung und letzte Zeile`() {
        assertEquals("", Zusatzwahl().anhang)
        assertEquals(" · Stoffwindel", Zusatzwahl(stoffwindel = true).anhang)
        assertEquals(" · Töpfchen", Zusatzwahl(toepfchen = true).anhang)
    }
}
