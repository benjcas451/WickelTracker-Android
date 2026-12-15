package org.dwarftsch.wickel.wear

import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

/** Das Dashboard, wie es die Handy-App liefert. */
data class Dashboard(
    val todayTotal: Int,
    val stoffwindelEnabled: Boolean,
    val lastType: String?,
    val lastTime: LocalDateTime?,
    val lastStoffwindel: Boolean,
    /** Fehlt bei einer Handy-App aus der Zeit vor „Töpfchen“: dann aus. */
    val toepfchenEnabled: Boolean = false,
    val lastToepfchen: Boolean = false,
)

/**
 * Stand der Umschalter „Stoffwindel“ und „Töpfchen“ für den nächsten Eintrag.
 * Ein Eintrag ist höchstens eines von beiden: Wer das eine einschaltet,
 * schaltet das andere aus. (Gleiche Regel wie in der Handy-App.)
 */
data class Zusatzwahl(val stoffwindel: Boolean = false, val toepfchen: Boolean = false) {
    fun mitStoffwindel(ja: Boolean): Zusatzwahl = Zusatzwahl(stoffwindel = ja, toepfchen = toepfchen && !ja)

    fun mitToepfchen(ja: Boolean): Zusatzwahl = Zusatzwahl(stoffwindel = stoffwindel && !ja, toepfchen = ja)

    /** Nur Merkmale, deren Funktion am Handy eingeschaltet ist. */
    fun fuerEintrag(dashboard: Dashboard?): Zusatzwahl = Zusatzwahl(
        stoffwindel = dashboard?.stoffwindelEnabled == true && stoffwindel,
        toepfchen = dashboard?.toepfchenEnabled == true && toepfchen,
    )

    /** Anhang für Anzeigen, etwa „ · Töpfchen“; leer ohne Merkmal. */
    val anhang: String
        get() = when {
            stoffwindel -> " · Stoffwindel"
            toepfchen -> " · Töpfchen"
            else -> ""
        }
}

/**
 * Argumente der Anfrage `createEntry` an die Handy-App. Eine ältere Handy-App
 * überliest `toepfchen`; sie bietet die Funktion aber auch gar nicht an.
 */
internal fun eintragArgumente(typApiValue: String, zusatz: Zusatzwahl): JSONObject = JSONObject()
    .put("typ", typApiValue)
    .put("stoffwindel", zusatz.stoffwindel)
    .put("toepfchen", zusatz.toepfchen)

internal fun alsDashboard(json: JSONObject) = Dashboard(
    todayTotal = json.optInt("today_total", 0),
    stoffwindelEnabled = json.optBoolean("stoffwindel_enabled", false),
    lastType = json.optString("last_type").takeIf { it.isNotEmpty() },
    lastTime = json.optString("last_time").takeIf { it.isNotEmpty() }?.let(::zeitAusText),
    lastStoffwindel = json.optBoolean("last_stoffwindel", false),
    toepfchenEnabled = json.optBoolean("toepfchen_enabled", false),
    lastToepfchen = json.optBoolean("last_toepfchen", false),
)

/** Die Handy-App schickt UTC-Zeitstempel mit "Z". */
private fun zeitAusText(text: String): LocalDateTime? =
    runCatching {
        OffsetDateTime.parse(text).atZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()
    }.recoverCatching {
        Instant.parse(text).atZone(ZoneId.systemDefault()).toLocalDateTime()
    }.getOrNull()
