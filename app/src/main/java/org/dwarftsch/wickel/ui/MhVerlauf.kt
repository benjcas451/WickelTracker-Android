package org.dwarftsch.wickel.ui

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToLong

// ============================================================================
// Ansicht „Verlauf“ – Datenmodell und Helfer (ohne Oberfläche, mit JVM-Tests).
// Format: DesignGuide/docs/verlauf-vertrag.md, Version 1.
//
// Grundsatz: Der Server rechnet alle Zahlen aus, die App zeichnet nur.
// Hier entsteht deshalb nichts Fachliches – nur die Achsenskala, das
// Zahlformat und die Prozentanteile im Ring.
// ============================================================================

/** Vertragsversion, die dieser Baustein versteht. */
const val VERLAUF_VERSION = 1

data class VerlaufAntwort(
    val version: Int,
    val app: String,
    val zeitraum: String,
    val von: String,
    val bis: String,
    val buendel: String,
    val achse: List<VerlaufBuendel>,
    val zusammenfassung: List<VerlaufKennzahl>,
    val diagramme: List<VerlaufDiagramm>,
)

/** Ein Bündel der x-Achse: Tag, Woche oder Monat. */
data class VerlaufBuendel(val label: String, val lang: String, val teilweise: Boolean)

/** Kennzahl über den Diagrammen; [wert] ist schon als Text aufbereitet. */
data class VerlaufKennzahl(val name: String, val wert: String, val einheit: String)

data class VerlaufDiagramm(
    val id: String,
    /** `balken`, `kurve`, `kreis` – oder etwas, das diese Version noch nicht kennt. */
    val art: String,
    val titel: String,
    val einheit: String,
    val gestapelt: Boolean,
    /** Zeitgetreue Kurve (`"achse": "zeit"`): Punkte statt gebündelter Werte. */
    val zeitgetreu: Boolean,
    val reihen: List<VerlaufReihe>,
    val linie: VerlaufLinie?,
    val segmente: List<VerlaufSegment>,
) {
    val bekannt: Boolean get() = art == "balken" || art == "kurve" || art == "kreis"
}

data class VerlaufReihe(
    val id: String,
    val name: String,
    /** Rollenname `data-1` … `data-6`. */
    val farbe: String,
    /** Ein Wert je Bündel; `null` ist eine Lücke, kein Nullwert. */
    val werte: List<Double?>,
    val hervorheben: List<Boolean>?,
    val hervorhebenName: String?,
    val punkte: List<VerlaufPunkt>,
)

/** Messpunkt einer zeitgetreuen Kurve; [t] ist `JJJJ-MM-TT` oder `JJJJ-MM-TTThh:mm` (Berliner Zeit). */
data class VerlaufPunkt(val t: String, val w: Double)

data class VerlaufSegment(val id: String, val name: String, val farbe: String, val wert: Double)

data class VerlaufLinie(val wert: Double, val name: String)

/** Zustand der Ansicht; die App füllt ihn aus Abruf, Zwischenspeicher oder Beispiel. */
sealed interface VerlaufZustand {
    data object Laedt : VerlaufZustand
    data class Fehler(val text: String) : VerlaufZustand

    /**
     * [stand]: Zeitpunkt der gespeicherten Antwort (Millisekunden), wenn sie
     * ohne Verbindung aus dem Zwischenspeicher kommt. [beispiel]: fest
     * mitgelieferte Beispielantwort (Demo- bzw. lokaler Modus).
     */
    data class Daten(val antwort: VerlaufAntwort, val stand: Long? = null, val beispiel: Boolean = false) : VerlaufZustand
}

// ── Einlesen ────────────────────────────────────────────────────────────────

/** Liest eine Antwort nach Vertrag. Unbekannte Felder werden ignoriert. */
object VerlaufLeser {

    fun lesen(text: String): VerlaufAntwort {
        val o = JSONObject(text)
        return VerlaufAntwort(
            version = o.optInt("version", 0),
            app = o.optString("app"),
            zeitraum = o.optString("zeitraum"),
            von = o.optString("von"),
            bis = o.optString("bis"),
            buendel = o.optString("buendel"),
            achse = o.optJSONArray("achse").objekte().map {
                VerlaufBuendel(it.optString("label"), it.optString("lang"), it.optBoolean("teilweise", false))
            },
            zusammenfassung = o.optJSONArray("zusammenfassung").objekte().map {
                val wert = it.opt("wert")
                VerlaufKennzahl(
                    name = it.optString("name"),
                    wert = if (wert is Number) VerlaufMass.zahl(wert.toDouble()) else wert?.takeIf { w -> w != JSONObject.NULL }?.toString() ?: "–",
                    einheit = it.optString("einheit"),
                )
            },
            diagramme = o.optJSONArray("diagramme").objekte().map(::diagramm),
        )
    }

    private fun diagramm(d: JSONObject) = VerlaufDiagramm(
        id = d.optString("id"),
        art = d.optString("art"),
        titel = d.optString("titel"),
        einheit = d.optString("einheit"),
        gestapelt = d.optBoolean("gestapelt", false),
        zeitgetreu = d.optString("achse") == "zeit",
        reihen = d.optJSONArray("reihen").objekte().map { r ->
            VerlaufReihe(
                id = r.optString("id"),
                name = r.optString("name"),
                farbe = r.optString("farbe"),
                werte = r.optJSONArray("werte").let { a ->
                    if (a == null) emptyList() else List(a.length()) { i -> if (a.isNull(i)) null else a.optDouble(i).takeIf { !it.isNaN() } }
                },
                hervorheben = r.optJSONArray("hervorheben")?.let { a -> List(a.length()) { i -> a.optBoolean(i, false) } },
                hervorhebenName = r.optString("hervorheben_name").takeIf { it.isNotEmpty() && !r.isNull("hervorheben_name") },
                punkte = r.optJSONArray("punkte").objekte().mapNotNull { p ->
                    val w = p.optDouble("w")
                    if (w.isNaN() || p.optString("t").isEmpty()) null else VerlaufPunkt(p.optString("t"), w)
                },
            )
        },
        linie = d.optJSONObject("linie")?.let { l ->
            val w = l.optDouble("wert")
            if (w.isNaN()) null else VerlaufLinie(w, l.optString("name"))
        },
        segmente = d.optJSONArray("segmente").objekte().mapNotNull { s ->
            val w = s.optDouble("wert")
            if (w.isNaN() || w <= 0) null else VerlaufSegment(s.optString("id"), s.optString("name"), s.optString("farbe"), w)
        },
    )

    private fun JSONArray?.objekte(): List<JSONObject> =
        if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
}

// ── Skala, Zahlformat, Zeit ─────────────────────────────────────────────────

/** Was die Oberfläche selbst ausrechnen darf: Achsenskala, Zahlformat, Zeitlage. Wie `web/diagramm.js`. */
object VerlaufMass {

    private val SCHRITTE = doubleArrayOf(1.0, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0, 8.0)

    /** Schöne Obergrenze mit vier gleichen Schritten ab 0. */
    fun skala(max: Double): List<Double> {
        if (!(max > 0)) return listOf(0.0, 0.25, 0.5, 0.75, 1.0)
        var p = 10.0.pow(floor(log10(max / 4)))
        var schritt: Double? = null
        while (schritt == null) {
            schritt = SCHRITTE.map { it * p }.firstOrNull { it * 4 >= max - 1e-9 }
            p *= 10
        }
        return List(5) { rund(schritt * it) }
    }

    /** Wertebereich für Messkurven, die nicht bei 0 beginnen (ganze Zahlen), in vier Schritten. */
    fun bereich(werte: List<Double>): List<Double> {
        val gueltig = werte.filter { it.isFinite() }
        if (gueltig.isEmpty()) return listOf(0.0, 0.25, 0.5, 0.75, 1.0)
        val min = floor(gueltig.min())
        var max = ceil(gueltig.max())
        if (max <= min) max = min + 1
        return List(5) { rund(min + (max - min) * it / 4) }
    }

    /** Jede wievielte Achsenbeschriftung gezeigt wird. */
    fun labelSchritt(anzahl: Int, breite: Float, platzJeLabel: Float): Int =
        if (anzahl <= 0 || breite <= 0f) 1 else maxOf(1, ceil(platzJeLabel / (breite / anzahl)).toInt())

    /** Zahl im deutschen Format, höchstens zwei Nachkommastellen; `null` → „–“. */
    fun zahl(w: Double?, einheit: String = ""): String {
        if (w == null || !w.isFinite()) return "–"
        val hundertstel = (abs(w) * 100).roundToLong()
        val ganz = (hundertstel / 100).toString().reversed().chunked(3).joinToString(".").reversed()
        val rest = (hundertstel % 100).toInt()
        val nachkomma = when {
            rest == 0 -> ""
            rest % 10 == 0 -> "," + rest / 10
            else -> "," + rest.toString().padStart(2, '0')
        }
        val text = (if (w < 0 && hundertstel != 0L) "−" else "") + ganz + nachkomma
        return if (einheit.isNotEmpty()) "$text $einheit" else text
    }

    /** Anteil in Prozent ohne Nachkommastelle („62 %“). */
    fun prozent(wert: Double, summe: Double): String =
        if (summe > 0) "${(wert / summe * 100).roundToLong()} %" else "–"

    /** Hat das Diagramm nichts zu zeigen? */
    fun istLeer(d: VerlaufDiagramm): Boolean = when {
        d.art == "kreis" -> d.segmente.isEmpty()
        d.zeitgetreu -> d.reihen.none { it.punkte.isNotEmpty() }
        else -> d.reihen.none { r -> r.werte.any { it != null && it != 0.0 } }
    }

    /**
     * Lage eines Zeitpunkts als Tage seit 1970 (mit Tagesbruchteil). Der
     * Vertrag liefert Berliner Wandzeit; für die Lage auf der Achse wird sie
     * ohne Umrechnung übernommen. Ungültiges ergibt `null`.
     */
    fun tage(t: String): Double? {
        val m = Regex("""^(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2}))?""").find(t.trim()) ?: return null
        val (j, mo, tg) = m.destructured.toList().take(3).map { it.toInt() }
        val stunde = m.groupValues[4].toIntOrNull() ?: 0
        val minute = m.groupValues[5].toIntOrNull() ?: 0
        // Tage seit 1970-01-01 nach dem bürgerlichen Kalender (ohne java.time, läuft ab API 24).
        val y = if (mo <= 2) j - 1 else j
        val aera = Math.floorDiv(y, 400)
        val jahrInAera = y - aera * 400
        val tagImJahr = (153 * (mo + (if (mo > 2) -3 else 9)) + 2) / 5 + tg - 1
        val tagInAera = jahrInAera * 365 + jahrInAera / 4 - jahrInAera / 100 + tagImJahr
        return aera * 146097.0 + tagInAera - 719468 + (stunde * 60 + minute) / 1440.0
    }

    /** „24.06.2026“ bzw. „24.06.2026, 07:30“ aus dem Vertragsformat. */
    fun datumText(t: String): String {
        val m = Regex("""^(\d{4})-(\d{2})-(\d{2})(?:[T ](\d{2}):(\d{2}))?""").find(t.trim()) ?: return t
        val (j, mo, tg, st, mi) = m.destructured
        return "$tg.$mo.$j" + if (st.isNotEmpty()) ", $st:$mi" else ""
    }

    /** Kurzes Datum für die Zeitachse („24.06.26“) aus Tagen seit 1970. */
    fun kurzDatum(tage: Double): String {
        // Umkehrung von [tage] (bürgerlicher Kalender).
        val z = floor(tage).toLong() + 719468
        val aera = Math.floorDiv(z, 146097L)
        val tagInAera = z - aera * 146097
        val jahrInAera = (tagInAera - tagInAera / 1460 + tagInAera / 36524 - tagInAera / 146096) / 365
        val tagImJahr = tagInAera - (365 * jahrInAera + jahrInAera / 4 - jahrInAera / 100)
        val mp = (5 * tagImJahr + 2) / 153
        val tag = tagImJahr - (153 * mp + 2) / 5 + 1
        val monat = if (mp < 10) mp + 3 else mp - 9
        val jahr = jahrInAera + aera * 400 + if (monat <= 2) 1 else 0
        return "%02d.%02d.%02d".format(tag, monat, jahr % 100)
    }

    private fun rund(x: Double) = (x * 1000).roundToLong() / 1000.0
}

// ── Zwischenspeicher und Ablauf ─────────────────────────────────────────────

/** Ablage für die letzte Antwort je Schlüssel (im Test eine Map, in der App [VerlaufSpeicher]). */
interface VerlaufAblage {
    fun speichern(schluessel: String, json: String, jetzt: Long = System.currentTimeMillis())

    /** Rohantwort und Zeitpunkt, oder `null`, wenn noch nichts gespeichert ist. */
    fun laden(schluessel: String): Pair<String, Long>?
}

/**
 * Letzte geladene Antwort je Schlüssel (z. B. „30t“ oder „30t/person-3“),
 * damit „Verlauf“ ohne Verbindung den letzten Stand zeigen kann. Gespeichert
 * wird die Rohantwort des Servers samt Zeitpunkt; gerechnet wird nichts.
 */
class VerlaufSpeicher(context: Context, name: String = "mh_verlauf") : VerlaufAblage {
    private val prefs = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

    override fun speichern(schluessel: String, json: String, jetzt: Long) {
        prefs.edit().putString("json/$schluessel", json).putLong("zeit/$schluessel", jetzt).apply()
    }

    override fun laden(schluessel: String): Pair<String, Long>? {
        val json = prefs.getString("json/$schluessel", null) ?: return null
        return json to prefs.getLong("zeit/$schluessel", 0L)
    }

    /** Beim Wechsel von Server oder Konto aufrufen, damit kein fremder Stand erscheint. */
    fun leeren() {
        prefs.edit().clear().apply()
    }
}

/**
 * Der ganze Ablauf für eine Antwort vom Server, in jeder App gleich:
 * abrufen, lesen, speichern. Schlägt der Abruf mit einem Netzwerkfehler fehl,
 * erscheint der zuletzt gespeicherte Stand dieses Schlüssels (mit „Stand: …“);
 * gibt es keinen, ein Satz statt leerer Diagramme. Andere Fehler (401, 400 …)
 * werden gemeldet und nie mit einem alten Stand überdeckt.
 *
 * @param abruf liefert die Rohantwort des Servers
 * @param istNetzfehler ob der Fehler heißt „keine Verbindung“
 * @param fehlertext lesbare Meldung für alle anderen Fehler
 */
suspend fun ladeVerlaufVomServer(
    schluessel: String,
    ablage: VerlaufAblage,
    istNetzfehler: (Throwable) -> Boolean,
    fehlertext: (Throwable) -> String,
    abruf: suspend () -> String,
): VerlaufZustand {
    val text = try {
        abruf()
    } catch (abbruch: kotlinx.coroutines.CancellationException) {
        throw abbruch
    } catch (fehler: Exception) {
        if (!istNetzfehler(fehler)) {
            return VerlaufZustand.Fehler("Der Verlauf konnte nicht geladen werden. ${fehlertext(fehler)}")
        }
        val alt = ablage.laden(schluessel)?.let { (gespeichert, zeit) ->
            runCatching { VerlaufZustand.Daten(VerlaufLeser.lesen(gespeichert), stand = zeit) }.getOrNull()
        }
        return alt ?: VerlaufZustand.Fehler("Keine Verbindung. Für diesen Zeitraum ist noch kein Stand gespeichert.")
    }
    val antwort = try {
        VerlaufLeser.lesen(text)
    } catch (fehler: Exception) {
        return VerlaufZustand.Fehler("Die Antwort des Servers ließ sich nicht lesen.")
    }
    ablage.speichern(schluessel, text)
    return VerlaufZustand.Daten(antwort)
}

/** Fest mitgelieferte Beispielantwort (Demo- bzw. lokaler Modus), als Beispiel gekennzeichnet. */
fun beispielVerlauf(text: String?): VerlaufZustand =
    text?.let { runCatching { VerlaufZustand.Daten(VerlaufLeser.lesen(it), beispiel = true) }.getOrNull() }
        ?: VerlaufZustand.Fehler("Für diesen Zeitraum gibt es kein Beispiel.")
