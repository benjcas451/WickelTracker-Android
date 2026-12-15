package org.dwarftsch.wickel

import org.junit.Assert.assertEquals
import org.junit.Test

/** „Stoffwindel“ und „Töpfchen“ für den nächsten Eintrag: nie beides. */
class ZusatzwahlTest {

    @Test
    fun `beide stehen anfangs auf Nein`() {
        assertEquals(Zusatzwahl(stoffwindel = false, toepfchen = false), Zusatzwahl())
    }

    @Test
    fun `Toepfchen Ja stellt Stoffwindel auf Nein`() {
        val wahl = Zusatzwahl(stoffwindel = true).mitToepfchen(true)
        assertEquals(Zusatzwahl(stoffwindel = false, toepfchen = true), wahl)
    }

    @Test
    fun `Stoffwindel Ja stellt Toepfchen auf Nein`() {
        val wahl = Zusatzwahl(toepfchen = true).mitStoffwindel(true)
        assertEquals(Zusatzwahl(stoffwindel = true, toepfchen = false), wahl)
    }

    @Test
    fun `Nein laesst das andere unveraendert`() {
        assertEquals(Zusatzwahl(toepfchen = true), Zusatzwahl(toepfchen = true).mitStoffwindel(false))
        assertEquals(Zusatzwahl(stoffwindel = true), Zusatzwahl(stoffwindel = true).mitToepfchen(false))
        assertEquals(Zusatzwahl(), Zusatzwahl(toepfchen = true).mitToepfchen(false))
    }

    @Test
    fun `ausgeschaltete Funktion geht nicht mit dem Eintrag mit`() {
        val wahl = Zusatzwahl(toepfchen = true)
        assertEquals(Zusatzwahl(), wahl.fuerEintrag(stoffwindelFunktion = true, toepfchenFunktion = false))
        assertEquals(wahl, wahl.fuerEintrag(stoffwindelFunktion = false, toepfchenFunktion = true))
        val stoff = Zusatzwahl(stoffwindel = true)
        assertEquals(Zusatzwahl(), stoff.fuerEintrag(stoffwindelFunktion = false, toepfchenFunktion = true))
        assertEquals(stoff, stoff.fuerEintrag(stoffwindelFunktion = true, toepfchenFunktion = true))
    }

    @Test
    fun `Anhang fuer die Meldung nach dem Eintragen`() {
        assertEquals("", Zusatzwahl().anhang)
        assertEquals(" · Stoffwindel", Zusatzwahl(stoffwindel = true).anhang)
        assertEquals(" · Töpfchen", Zusatzwahl(toepfchen = true).anhang)
    }
}
