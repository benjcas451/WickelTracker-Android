package org.dwarftsch.wickel

import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId

/**
 * Art des Wickel-Eintrags. [apiValue] ist exakt der String, den die API
 * erwartet bzw. liefert (urin, stuhlgang, beides). [label] ist die Anzeige
 * wie auf der Webseite. Datenfarben und Reihenfolge der Anzeige liegen in
 * ui/WickelTyp.kt.
 */
enum class WickelType(val label: String, val apiValue: String) {
    URIN("Urin", "urin"),
    STUHLGANG("Nur Stuhlgang", "stuhlgang"),
    BEIDES("Urin + Stuhlgang", "beides");

    companion object {
        fun fromApi(value: String?): WickelType =
            entries.firstOrNull { it.apiValue == value?.lowercase() } ?: URIN
    }
}

/**
 * Statistik eines Zeitraums: Gesamtzahl + Prozentanteil je Typ
 * (so liefert es `GET api.php?action=stats`).
 */
data class PeriodStats(
    val total: Int = 0,
    val urinPct: Int = 0,
    val stuhlgangPct: Int = 0,
    val beidesPct: Int = 0,
    val stoffwindelPct: Int = 0,
    val toepfchenPct: Int = 0,
) {
    fun pctOf(type: WickelType): Int = when (type) {
        WickelType.URIN -> urinPct
        WickelType.STUHLGANG -> stuhlgangPct
        WickelType.BEIDES -> beidesPct
    }

    companion object {
        val LEER = PeriodStats()
    }
}

/** Letzter Eintrag (Typ + Zeitpunkt) oder „keiner“. */
data class LastEntry(
    val type: WickelType? = null,
    val time: Instant? = null,
    val stoffwindel: Boolean = false,
    val toepfchen: Boolean = false,
) {
    val isEmpty: Boolean get() = type == null
}

/** Ablehnung eines Eintrags mit beiden Merkmalen – derselbe Text wie beim Server. */
const val NIE_BEIDES = "Ein Eintrag ist entweder Stoffwindel oder Töpfchen, nicht beides"

/**
 * Stand der beiden Umschaltflächen „Stoffwindel“ und „Töpfchen“ für den
 * nächsten Eintrag. Ein Eintrag ist höchstens eines von beiden: Wer das eine
 * auf „Ja“ stellt, stellt das andere auf „Nein“. Beide dürfen „Nein“ sein.
 */
data class Zusatzwahl(val stoffwindel: Boolean = false, val toepfchen: Boolean = false) {
    fun mitStoffwindel(ja: Boolean): Zusatzwahl = Zusatzwahl(stoffwindel = ja, toepfchen = toepfchen && !ja)

    fun mitToepfchen(ja: Boolean): Zusatzwahl = Zusatzwahl(stoffwindel = stoffwindel && !ja, toepfchen = ja)

    /**
     * Was mit dem Eintrag tatsächlich mitgeht: nur Merkmale, deren Funktion in
     * den Einstellungen eingeschaltet ist.
     */
    fun fuerEintrag(stoffwindelFunktion: Boolean, toepfchenFunktion: Boolean): Zusatzwahl =
        Zusatzwahl(stoffwindel = stoffwindelFunktion && stoffwindel, toepfchen = toepfchenFunktion && toepfchen)

    /** Anhang für Meldungen, etwa „ · Töpfchen“; leer ohne Merkmal. */
    val anhang: String
        get() = when {
            stoffwindel -> " · Stoffwindel"
            toepfchen -> " · Töpfchen"
            else -> ""
        }
}

/**
 * Vollständige Statistik-Antwort (`action=stats`): Zeiträume heute / Woche /
 * 3 Wochen / Monat plus letzter Eintrag.
 */
data class WickelStats(
    val today: PeriodStats = PeriodStats.LEER,
    val week: PeriodStats = PeriodStats.LEER,
    val threeWeeks: PeriodStats = PeriodStats.LEER,
    val month: PeriodStats = PeriodStats.LEER,
    val last: LastEntry = LastEntry(),
)

/**
 * Liest einen ISO-8601-Zeitstempel tolerant: mit Offset (`+02:00`), mit `Z`
 * (auch mit Dart-Mikrosekunden) oder ganz ohne Zeitzone (dann lokale Zeit,
 * wie in Dart).
 */
fun parseIsoZeit(text: String): Instant {
    runCatching { return Instant.parse(text) }
    runCatching { return OffsetDateTime.parse(text).toInstant() }
    return LocalDateTime.parse(text).atZone(ZoneId.systemDefault()).toInstant()
}
