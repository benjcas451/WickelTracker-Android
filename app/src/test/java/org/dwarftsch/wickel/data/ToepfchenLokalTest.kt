package org.dwarftsch.wickel.data

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.dwarftsch.wickel.NIE_BEIDES
import org.dwarftsch.wickel.WickelStats
import org.dwarftsch.wickel.WickelType
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.UnknownHostException
import java.time.Instant

/**
 * „Töpfchen“ überall dort, wo die App selbst speichert: lokaler Modus,
 * Sicherung, Einstellung, Offline-Warteschlange. Alle Einträge sind erfunden.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ToepfchenLokalTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    /** Frischer Stand wie nach der Installation – Einstellungen eines vorigen Tests können stehen bleiben. */
    @Before
    fun einstellungenLeeren() {
        app.getSharedPreferences("wickel_settings", Context.MODE_PRIVATE).edit().clear().commit()
    }

    // ── Einstellung ─────────────────────────────────────────────────────────

    @Test
    fun `Toepfchen-Funktion ist anfangs aus und wird je Geraet gemerkt`() {
        assertFalse(AppSettings(app).toepfchenEnabled)
        AppSettings(app).toepfchenEnabled = true
        assertTrue(AppSettings(app).toepfchenEnabled)
        // Unabhängig von der Stoffwindel-Funktion.
        assertFalse(AppSettings(app).stoffwindelEnabled)
    }

    // ── Lokaler Modus ───────────────────────────────────────────────────────

    @Test
    fun `lokaler Eintrag mit Toepfchen erscheint als letzter und im Anteil`() = runBlocking {
        val dienst = DemoService(app)
        dienst.addEntry(WickelType.URIN, stoffwindel = true)
        dienst.addEntry(WickelType.STUHLGANG)
        dienst.addEntry(WickelType.URIN)
        dienst.addEntry(WickelType.BEIDES, toepfchen = true)
        val stats = dienst.getStats()
        assertTrue(stats.last.toepfchen)
        assertFalse(stats.last.stoffwindel)
        assertEquals(WickelType.BEIDES, stats.last.type)
        assertEquals(4, stats.today.total)
        assertEquals(25, stats.today.toepfchenPct)
        assertEquals(25, stats.today.stoffwindelPct)
        assertEquals(25, stats.month.toepfchenPct)
    }

    @Test
    fun `Zuruecknehmen entfernt den Toepfchen-Eintrag`() = runBlocking {
        val dienst = DemoService(app)
        dienst.addEntry(WickelType.URIN, time = Instant.now().minusSeconds(60))
        dienst.addEntry(WickelType.URIN, toepfchen = true)
        assertTrue(dienst.undoLast())
        val stats = dienst.getStats()
        assertFalse(stats.last.toepfchen)
        assertEquals(1, stats.today.total)
        assertEquals(0, stats.today.toepfchenPct)
    }

    @Test
    fun `lokaler Modus lehnt beide Merkmale zugleich ab wie der Server`() = runBlocking {
        val dienst = DemoService(app)
        try {
            dienst.addEntry(WickelType.URIN, stoffwindel = true, toepfchen = true)
            fail("Fehler erwartet")
        } catch (fehler: IllegalArgumentException) {
            assertEquals(NIE_BEIDES, fehler.message)
        }
        assertEquals(0, dienst.getStats().today.total)
    }

    @Test
    fun `Bestand einer aelteren App-Version bleibt erhalten`() = runBlocking {
        // Datenbank im Stand vor „Töpfchen“ (Version 2, ohne die Spalte).
        val datei = app.getDatabasePath("wickel_demo.db").apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(datei, null).use { db ->
            db.execSQL(
                "CREATE TABLE entries(id INTEGER PRIMARY KEY AUTOINCREMENT, type TEXT NOT NULL, " +
                    "time TEXT NOT NULL, stoffwindel INTEGER NOT NULL DEFAULT 0)",
            )
            db.execSQL("INSERT INTO entries(type, time, stoffwindel) VALUES('beides', '2026-12-01T08:00:00.000Z', 1)")
            db.version = 2
        }
        val dienst = DemoService(app)
        val alt = dienst.exportRows().single()
        assertEquals("beides", alt.type)
        assertEquals(1, alt.stoffwindel)
        assertEquals(0, alt.toepfchen)
        dienst.addEntry(WickelType.URIN, toepfchen = true)
        assertTrue(dienst.getStats().last.toepfchen)
    }

    // ── Sicherung ───────────────────────────────────────────────────────────

    @Test
    fun `Sicherung nimmt das Merkmal mit und stellt es wieder her`() = runBlocking {
        val dienst = DemoService(app)
        dienst.addEntry(WickelType.URIN, stoffwindel = true, time = Instant.parse("2026-12-01T08:00:00Z"))
        dienst.addEntry(WickelType.STUHLGANG, toepfchen = true, time = Instant.parse("2026-12-01T09:00:00Z"))
        val text = LocalBackupService.exportJson(dienst.exportRows())
        val eintraege = JSONObject(text).getJSONArray("entries")
        assertEquals(0, eintraege.getJSONObject(0).getInt("toepfchen"))
        assertEquals(1, eintraege.getJSONObject(1).getInt("toepfchen"))

        val gelesen = LocalBackupService.parseUndValidiere(text)
        dienst.replaceAll(emptyList())
        dienst.replaceAll(gelesen)
        val zurueck = dienst.exportRows()
        assertEquals(listOf(0, 1), zurueck.map { it.toepfchen })
        assertEquals(listOf(1, 0), zurueck.map { it.stoffwindel })
    }

    @Test
    fun `aeltere Sicherung ohne das Feld bleibt lesbar`() {
        val alt = """{"format":1,"app":"wickel","exported_at":"2026-11-01T10:00:00",
            "entries":[{"id":1,"type":"urin","time":"2026-11-01T08:00:00.000Z","stoffwindel":1}]}"""
        val zeile = LocalBackupService.parseUndValidiere(alt).single()
        assertEquals(0, zeile.toepfchen)
        assertEquals(1, zeile.stoffwindel)
    }

    @Test
    fun `Sicherung mit beiden Merkmalen an einem Eintrag wird abgelehnt`() {
        val beides = """{"format":1,"app":"wickel","entries":[
            {"id":5,"type":"urin","time":"2026-11-01T08:00:00.000Z","stoffwindel":1,"toepfchen":1}]}"""
        try {
            LocalBackupService.parseUndValidiere(beides)
            fail("Fehler erwartet")
        } catch (fehler: IllegalArgumentException) {
            assertEquals("Eintrag 5 ist zugleich Stoffwindel und Töpfchen.", fehler.message)
        }
        val unsinn = beides.replace("\"stoffwindel\":1,\"toepfchen\":1", "\"stoffwindel\":0,\"toepfchen\":3")
        try {
            LocalBackupService.parseUndValidiere(unsinn)
            fail("Fehler erwartet")
        } catch (fehler: IllegalArgumentException) {
            assertEquals("Eintrag 5 hat einen ungültigen Töpfchen-Wert.", fehler.message)
        }
    }

    // ── Offline ─────────────────────────────────────────────────────────────

    /** Server-Ersatz, der sich „vom Netz nehmen“ lässt. */
    private class Innen : WickelService {
        var offline = false
        val gesendet = mutableListOf<Triple<WickelType, Boolean, Boolean>>()

        override suspend fun getStats(): WickelStats {
            if (offline) throw UnknownHostException("kein Netz")
            return WickelStats()
        }

        override suspend fun addEntry(type: WickelType, stoffwindel: Boolean, toepfchen: Boolean, time: Instant?) {
            if (offline) throw UnknownHostException("kein Netz")
            gesendet += Triple(type, stoffwindel, toepfchen)
        }

        override suspend fun undoLast(): Boolean = false
        override fun dispose() = Unit
    }

    @Test
    fun `offline erfasster Toepfchen-Eintrag wartet, ueberlebt den Neustart und wird nachgeholt`() = runBlocking {
        val innen = Innen()
        val dienst = OfflineService(innen, OfflineSpeicher(app, "test"))
        dienst.getStats() // legt den Lesestand an, auf den offline zurückgegriffen wird
        innen.offline = true
        dienst.addEntry(WickelType.URIN, toepfchen = true)
        dienst.addEntry(WickelType.BEIDES, stoffwindel = true)

        val stand = dienst.getStats()
        assertEquals(2, stand.today.total)
        assertTrue(stand.last.stoffwindel)
        assertFalse(stand.last.toepfchen)

        // „Neustart“: neue Hülle über demselben Speicher.
        val nachNeustart = OfflineService(innen, OfflineSpeicher(app, "test"))
        assertEquals(2, nachNeustart.zustand.value.ausstehend)
        // Den jüngsten zurücknehmen: übrig bleibt der Töpfchen-Eintrag.
        assertTrue(nachNeustart.undoLast())
        assertTrue(nachNeustart.getStats().last.toepfchen)

        innen.offline = false
        assertEquals(emptyList<String>(), nachNeustart.nachholen())
        assertEquals(listOf(Triple(WickelType.URIN, false, true)), innen.gesendet)
        assertEquals(0, nachNeustart.zustand.value.ausstehend)
    }

    @Test
    fun `Warteschlange und Lesestand einer aelteren App-Version bleiben lesbar`() {
        val ordner = File(app.filesDir, "offline").apply { mkdirs() }
        File(ordner, "warteschlange_alt.json").writeText(
            """{"eintraege":[{"type":"stuhlgang","stoffwindel":true,"time":"2026-12-01T10:00:00Z"}]}""",
        )
        File(ordner, "stats_alt.json").writeText(
            """{"today":{"total":2,"urin_pct":50,"stuhlgang_pct":50,"beides_pct":0,"stoffwindel_pct":50},
                "last_type":"urin","last_time":"2026-12-01T09:00:00Z","last_stoffwindel":true}""",
        )
        val speicher = OfflineSpeicher(app, "alt")
        val eintrag = speicher.ladeWarteschlange().single()
        assertEquals(WickelType.STUHLGANG, eintrag.type)
        assertTrue(eintrag.stoffwindel)
        assertFalse(eintrag.toepfchen)
        val stats = speicher.ladeStats()!!
        assertEquals(0, stats.today.toepfchenPct)
        assertFalse(stats.last.toepfchen)
        assertTrue(stats.last.stoffwindel)
    }

    @Test
    fun `Lesestand merkt sich Anteil und Merkmal`() = runBlocking {
        val antwort = ToepfchenLokalTestDaten.statsMitToepfchen()
        val speicher = OfflineSpeicher(app, "stand")
        speicher.speichere(antwort)
        assertEquals(antwort, speicher.ladeStats())
    }
}

private object ToepfchenLokalTestDaten {
    fun statsMitToepfchen() = WickelStats(
        today = org.dwarftsch.wickel.PeriodStats(total = 4, urinPct = 50, stuhlgangPct = 25, beidesPct = 25, toepfchenPct = 50),
        week = org.dwarftsch.wickel.PeriodStats(total = 9, urinPct = 67, stuhlgangPct = 11, beidesPct = 22, stoffwindelPct = 11, toepfchenPct = 33),
        last = org.dwarftsch.wickel.LastEntry(WickelType.URIN, Instant.parse("2026-12-15T08:30:00Z"), toepfchen = true),
    )
}
