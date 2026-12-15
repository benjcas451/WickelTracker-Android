package org.dwarftsch.wickel.wear

import org.dwarftsch.wickel.LastEntry
import org.dwarftsch.wickel.PeriodStats
import org.dwarftsch.wickel.WickelStats
import org.dwarftsch.wickel.WickelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** Was die Uhr vom Handy bekommt. */
class DashboardFuerUhrTest {

    private val stats = WickelStats(
        today = PeriodStats(total = 3),
        last = LastEntry(WickelType.URIN, Instant.parse("2026-12-15T08:30:00Z"), toepfchen = true),
    )

    @Test
    fun `nennt Toepfchen-Funktion und Merkmal des letzten Eintrags`() {
        val json = dashboardFuerUhr(stats, stoffwindelEnabled = false, toepfchenEnabled = true)
        assertTrue(json.getBoolean("toepfchen_enabled"))
        assertTrue(json.getBoolean("last_toepfchen"))
        assertFalse(json.getBoolean("stoffwindel_enabled"))
        assertFalse(json.getBoolean("last_stoffwindel"))
        assertEquals(3, json.getInt("today_total"))
        assertEquals("urin", json.getString("last_type"))
    }

    @Test
    fun `ohne Eintrag gibt es kein Merkmal`() {
        val json = dashboardFuerUhr(WickelStats(), stoffwindelEnabled = true, toepfchenEnabled = false)
        assertFalse(json.getBoolean("toepfchen_enabled"))
        assertFalse(json.has("last_toepfchen"))
        assertFalse(json.has("last_type"))
    }
}
