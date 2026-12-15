package org.dwarftsch.wickel.data

import org.json.JSONObject
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Portables JSON-Backup der lokalen Datenbank. Format identisch zur
 * Flutter-App (format=1, app=wickel), damit alte Backups weiterhin
 * wiederhergestellt werden können und umgekehrt. Das Feld `toepfchen` kam
 * später dazu: fehlt es, ist der Eintrag keiner; ältere Apps überlesen es.
 */
object LocalBackupService {

    private const val APP = "wickel"
    private const val FORMAT = 1

    /** Vorschlags-Dateiname für den Speichern-Dialog. */
    fun dateiname(): String =
        "wickel_backup_${LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm"))}.json"

    /** Serialisiert alle Zeilen als hübsch formatiertes Backup-JSON. */
    fun exportJson(rows: List<EntryRow>): String {
        val eintraege = rows.map { row ->
            linkedMapOf<String, Any?>(
                "id" to row.id,
                "type" to row.type,
                "time" to row.time,
                "stoffwindel" to row.stoffwindel,
                "toepfchen" to row.toepfchen,
            )
        }
        val payload = linkedMapOf<String, Any?>(
            "format" to FORMAT,
            "app" to APP,
            "exported_at" to LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME),
            "entries" to eintraege,
        )
        return JSONObject(payload as Map<*, *>).toString(2)
    }

    /**
     * Obergrenze für eine eingelesene Backup-Datei. Ein Backup dieser App
     * bleibt weit darunter. Die Grenze verhindert, dass eine versehentlich
     * gewählte Riesendatei beim Import den Arbeitsspeicher sprengt: Datei →
     * String → JSON-Baum belegt ein Vielfaches der Dateigröße, und das
     * System beendet die App dann ohne Rückfrage.
     */
    const val MAX_BACKUP_BYTES = 16 * 1024 * 1024

    /** Liest den Strom vollständig, bricht aber über [MAX_BACKUP_BYTES] ab. */
    fun leseBegrenzt(strom: java.io.InputStream): String {
        val puffer = java.io.ByteArrayOutputStream()
        val block = ByteArray(64 * 1024)
        while (true) {
            val gelesen = strom.read(block)
            if (gelesen < 0) break
            if (puffer.size() + gelesen > MAX_BACKUP_BYTES) {
                throw IllegalArgumentException(
                    "Die Datei ist größer als ${MAX_BACKUP_BYTES / (1024 * 1024)} MB " +
                        "und damit kein Backup dieser App.",
                )
            }
            puffer.write(block, 0, gelesen)
        }
        return puffer.toString(Charsets.UTF_8.name())
    }

    /**
     * Prüft ein Backup und liefert die Zeilen passend zum Tabellenschema.
     * Wirft [IllegalArgumentException] mit sprechender Meldung bei Problemen.
     */
    fun parseUndValidiere(text: String): List<EntryRow> {
        val decoded = runCatching { JSONObject(text) }.getOrElse {
            throw IllegalArgumentException("Die Datei ist kein gültiges JSON.")
        }
        if (decoded.optInt("format", -1) != FORMAT || decoded.optString("app") != APP) {
            throw IllegalArgumentException(
                "Nicht unterstütztes Backup-Format (falsche App oder Version).",
            )
        }
        val rawEntries = decoded.optJSONArray("entries")
            ?: throw IllegalArgumentException("Eintragsliste fehlt im Backup.")

        val result = mutableListOf<EntryRow>()
        val ids = mutableSetOf<Long>()
        for (index in 0 until rawEntries.length()) {
            val raw = rawEntries.optJSONObject(index)
                ?: throw IllegalArgumentException("Ungültiger Eintrag im Backup.")

            val id = raw.optLong("id", -1)
            if (id <= 0 || !ids.add(id)) {
                throw IllegalArgumentException("Ungültige oder doppelte Eintrags-ID.")
            }
            val type = raw.optString("type", "")
            if (org.dwarftsch.wickel.WickelType.entries.none { it.apiValue == type.lowercase() }) {
                throw IllegalArgumentException("Eintrag $id hat einen ungültigen Typ.")
            }
            val time = raw.optString("time", "")
            if (time.isEmpty() ||
                runCatching { org.dwarftsch.wickel.parseIsoZeit(time) }.isFailure
            ) {
                throw IllegalArgumentException("Eintrag $id hat einen ungültigen Zeitpunkt.")
            }
            val stoffwindel = raw.optInt("stoffwindel", -1)
            if (stoffwindel != 0 && stoffwindel != 1) {
                throw IllegalArgumentException("Eintrag $id hat einen ungültigen Stoffwindel-Wert.")
            }
            // Sicherungen aus der Zeit vor „Töpfchen“ haben das Feld nicht.
            val toepfchen = raw.optInt("toepfchen", if (raw.has("toepfchen")) -1 else 0)
            if (toepfchen != 0 && toepfchen != 1) {
                throw IllegalArgumentException("Eintrag $id hat einen ungültigen Töpfchen-Wert.")
            }
            if (stoffwindel == 1 && toepfchen == 1) {
                throw IllegalArgumentException("Eintrag $id ist zugleich Stoffwindel und Töpfchen.")
            }
            result.add(EntryRow(id, type, time, stoffwindel, toepfchen))
        }
        return result
    }
}
