package org.dwarftsch.wickel.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.dwarftsch.wickel.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.min

// ============================================================================
// Ansicht „Verlauf“ – Zeichnen (Guide, Abschnitt „Diagramme“).
// Gezeichnet wird, was in der Antwort steht, in der Reihenfolge von
// `diagramme[]`, mit Titeln, Namen und Einheiten vom Server. Farben nur über
// die Rollen data1 … data6. Keine Animation, keine Verläufe.
// ============================================================================

/** Rollenname aus dem Vertrag (`data-1` … `data-6`) → Farbe des Themes. */
@Composable
fun mhDatenFarbe(name: String): Color {
    val f = Mh.farben
    return when (name) {
        "data-2" -> f.data2
        "data-3" -> f.data3
        "data-4" -> f.data4
        "data-5" -> f.data5
        "data-6" -> f.data6
        else -> f.data1
    }
}

/** Beschriftung der Zeiträume im Schalter. */
fun mhZeitraumName(schluessel: String): String = when (schluessel) {
    "7t" -> "7 T"
    "30t" -> "30 T"
    "6m" -> "6 M"
    "1j" -> "1 J"
    "alles" -> "Alles"
    else -> schluessel
}

/** Zeitraum-Schalter (7 T · 30 T · 6 M · 1 J). */
@Composable
fun MhVerlaufSchalter(
    zeitraeume: List<String>,
    gewaehlt: String,
    onWahl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    MhSegmente(
        optionen = zeitraeume.map(::mhZeitraumName),
        gewaehlt = zeitraeume.indexOf(gewaehlt).coerceAtLeast(0),
        onWahl = { onWahl(zeitraeume[it]) },
        modifier = modifier,
    )
}

/**
 * Ganze Ansicht „Verlauf“: Zeitraum-Schalter, darunter je nach [zustand]
 * Ladeanzeige, Fehler mit „Erneut versuchen“ oder die Diagramme – mit Hinweis,
 * wenn der Stand aus dem Zwischenspeicher kommt oder ein Beispiel ist.
 * Scrollen übernimmt die aufrufende Ansicht.
 */
@Composable
fun MhVerlaufAnsicht(
    zustand: VerlaufZustand,
    zeitraeume: List<String>,
    zeitraum: String,
    onZeitraum: (String) -> Unit,
    onErneut: () -> Unit,
    modifier: Modifier = Modifier,
    kopf: (@Composable () -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Mh.abstand4)) {
        if (kopf != null) kopf()
        MhVerlaufSchalter(zeitraeume, zeitraum, onZeitraum)
        when (zustand) {
            VerlaufZustand.Laedt -> MhLaden(Modifier.height(160.dp))
            is VerlaufZustand.Fehler -> {
                MhHinweis(zustand.text, art = MhHinweisArt.Fehler)
                MhZweitButton("Erneut versuchen", onErneut, symbol = R.drawable.ic_mh_refresh)
            }
            is VerlaufZustand.Daten -> {
                if (zustand.beispiel) {
                    MhHinweis(
                        "Erfundene Zahlen, damit du die Ansicht siehst. Echte Diagramme gibt es mit Server-Verbindung.",
                        titel = "Beispieldaten",
                    )
                } else if (zustand.stand != null) {
                    val wann = remember(zustand.stand) {
                        SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale.GERMANY).format(Date(zustand.stand))
                    }
                    MhHinweis(
                        "Keine Verbindung. Angezeigt wird der zuletzt geladene Stand.",
                        titel = "Stand: $wann",
                        art = MhHinweisArt.Warnung,
                        symbol = R.drawable.ic_mh_cloud_off,
                    )
                }
                MhVerlauf(zustand.antwort)
            }
        }
    }
}

/** Kennzahlen und alle Diagramme einer Antwort. */
@Composable
fun MhVerlauf(antwort: VerlaufAntwort, modifier: Modifier = Modifier) {
    if (antwort.version != VERLAUF_VERSION) {
        MhHinweis(
            "Der Server liefert ein neueres Format. Bitte die App aktualisieren, dann erscheinen die Diagramme wieder.",
            modifier = modifier,
            titel = "App-Update nötig",
        )
        return
    }
    Column(modifier.fillMaxWidth()) {
        val kennzahlen = antwort.zusammenfassung.take(3)
        if (kennzahlen.isNotEmpty()) Kennzahlen(kennzahlen)
        // Unbekannte Arten überspringen: der Vertrag wächst nur additiv.
        antwort.diagramme.filter { it.bekannt }.forEach { d ->
            Spacer(Modifier.height(Mh.abstand8))
            Text(
                d.titel,
                style = MhTypo.h3,
                color = Mh.farben.textStrong,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(Mh.abstand2))
            when {
                VerlaufMass.istLeer(d) -> MhLeer("Noch keine Werte in diesem Zeitraum")
                d.art == "kreis" -> Ring(d)
                d.zeitgetreu -> {
                    Zeitkurve(d, antwort)
                    Legende(d)
                    Tabelle(d, antwort)
                }
                else -> {
                    Gebuendelt(d, antwort)
                    Legende(d)
                    Tabelle(d, antwort)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Kennzahlen(kennzahlen: List<VerlaufKennzahl>) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Mh.abstand5),
        verticalArrangement = Arrangement.spacedBy(Mh.abstand3),
    ) {
        kennzahlen.forEach { k ->
            MhStat(k.wert, k.name, einheit = k.einheit.takeIf { it.isNotEmpty() }, modifier = Modifier.widthIn(min = 92.dp))
        }
    }
}

// ── Balken und gebündelte Kurve ─────────────────────────────────────────────

private data class Wahl(
    val titel: String,
    val zeilen: List<Triple<Color, String, String>>,
    val gesamt: String?,
    val links: Boolean,
    /** Breite der y-Achse: so weit rückt der Hinweis ein, damit er ihre Zahlen nicht verdeckt. */
    val achse: androidx.compose.ui.unit.Dp,
)

@Composable
private fun Gebuendelt(d: VerlaufDiagramm, antwort: VerlaufAntwort) {
    val f = Mh.farben
    val dichte = LocalDensity.current
    val messer = rememberTextMeasurer()
    val achsStil = MhTypo.chip.copy(fontSize = 11.sp, color = f.textSecondary)
    val achse = antwort.achse
    val n = achse.size
    val gestapelt = d.art == "balken" && d.gestapelt
    val farben = d.reihen.map { mhDatenFarbe(it.farbe) }

    var hoechst = 0.0
    for (i in 0 until n) {
        var summe = 0.0
        d.reihen.forEach { r -> r.werte.getOrNull(i)?.let { summe = if (gestapelt) summe + it else maxOf(summe, it) } }
        hoechst = maxOf(hoechst, summe)
    }
    d.linie?.let { hoechst = maxOf(hoechst, it.wert) }
    val schritte = VerlaufMass.skala(hoechst)
    val max = schritte.last()

    val yTexte = remember(schritte, achsStil) { schritte.map { messer.measure(VerlaufMass.zahl(it), achsStil) } }
    val xTexte = remember(achse, achsStil) { achse.map { messer.measure(it.label, achsStil) } }
    val linieText = remember(d.linie, achsStil) { d.linie?.let { messer.measure(it.name, achsStil.copy(color = f.textTertiary)) } }
    val linksPx = (yTexte.maxOfOrNull { it.size.width } ?: 0) + with(dichte) { 6.dp.toPx() }
    val randPx = with(dichte) { 6.dp.toPx() }
    val achsHoehePx = (xTexte.maxOfOrNull { it.size.height } ?: 0).toFloat()
    val hoehe = 164.dp + with(dichte) { achsHoehePx.toDp() } + 8.dp

    var wahl by remember(antwort, d.id) { mutableStateOf<Int?>(null) }
    val ansage = remember(antwort, d.id) {
        d.titel + ". " + achse.indices.joinToString("; ") { i ->
            achse[i].lang + ": " + d.reihen.joinToString(", ") { "${it.name} ${VerlaufMass.zahl(it.werte.getOrNull(i), d.einheit)}" }
        }
    }

    Box(Modifier.fillMaxWidth()) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(hoehe)
                .semantics { contentDescription = ansage }
                .pointerInput(antwort, d.id) {
                    detectTapGestures { pos ->
                        val platz = (size.width - randPx - linksPx) / maxOf(1, n)
                        val idx = ((pos.x - linksPx) / platz).toInt()
                        wahl = if (pos.x < linksPx || idx !in 0 until n || idx == wahl) null else idx
                    }
                },
        ) {
            val rechts = size.width - randPx
            val oben = 10.dp.toPx()
            val unten = size.height - achsHoehePx - 8.dp.toPx()
            val platz = (rechts - linksPx) / maxOf(1, n)
            fun y(w: Double) = (unten - (w / max) * (unten - oben)).toFloat()
            fun xMitte(i: Int) = linksPx + platz * (i + 0.5f)

            wahl?.let { drawRect(f.surfaceSubtle, Offset(linksPx + platz * it, oben), Size(platz, unten - oben)) }
            gitter(schritte, yTexte, linksPx, rechts, f.border, ::y)

            if (d.art == "balken") {
                val gesamt = min(22.dp.toPx(), platz * 0.68f)
                val neben = if (gestapelt) 1 else maxOf(1, d.reihen.size)
                val bb = gesamt / neben
                val radius = CornerRadius(2.dp.toPx())
                for (i in 0 until n) {
                    var basis = 0.0
                    d.reihen.forEachIndexed { ri, r ->
                        val w = r.werte.getOrNull(i) ?: return@forEachIndexed
                        if (w <= 0) return@forEachIndexed
                        val x = xMitte(i) - gesamt / 2 + if (gestapelt) 0f else ri * bb
                        val yOben = y(basis + w)
                        val yUnten = y(basis)
                        var alpha = 1f
                        r.hervorheben?.let { alpha *= if (it.getOrNull(i) == true) 1f else 0.45f }
                        if (achse[i].teilweise) alpha *= 0.7f
                        drawRoundRect(
                            farben[ri].copy(alpha = alpha),
                            Offset(x, yOben),
                            Size(if (gestapelt) gesamt else maxOf(1f, bb - 1.dp.toPx()), maxOf(1f, yUnten - yOben)),
                            // Gestapelt ohne Lücke: nur einzelne Balken sind gerundet.
                            if (gestapelt && d.reihen.size > 1) CornerRadius.Zero else radius,
                        )
                        if (gestapelt) basis += w
                    }
                }
            } else {
                d.reihen.forEachIndexed { ri, r ->
                    val pfad = Path()
                    var offen = false
                    for (i in 0 until n) {
                        val w = r.werte.getOrNull(i)
                        if (w == null) {
                            offen = false
                            continue
                        }
                        if (offen) pfad.lineTo(xMitte(i), y(w)) else pfad.moveTo(xMitte(i), y(w))
                        offen = true
                    }
                    drawPath(pfad, farben[ri], style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    if (n <= 31) {
                        for (i in 0 until n) {
                            val w = r.werte.getOrNull(i) ?: continue
                            punkt(Offset(xMitte(i), y(w)), 3.dp.toPx(), farben[ri], f.bg)
                        }
                    }
                }
            }

            hilfslinie(d.linie, linieText, 0.0, max, linksPx, rechts, f.textTertiary, ::y)

            val breitestes = (xTexte.maxOfOrNull { it.size.width } ?: 0) + 12.dp.toPx()
            val schritt = VerlaufMass.labelSchritt(n, rechts - linksPx, maxOf(28.dp.toPx(), breitestes))
            for (i in 0 until n) {
                if ((n - 1 - i) % schritt != 0) continue
                val t = xTexte[i]
                val x = (xMitte(i) - t.size.width / 2f).coerceIn(0f, size.width - t.size.width)
                drawText(t, topLeft = Offset(x, unten + 6.dp.toPx()))
            }
        }

        wahl?.let { i ->
            val zeilen = d.reihen.mapIndexed { ri, r -> Triple(farben[ri], r.name, VerlaufMass.zahl(r.werte.getOrNull(i), d.einheit)) }
            val gesamt = if (gestapelt && d.reihen.size > 1) {
                val werte = d.reihen.mapNotNull { it.werte.getOrNull(i) }
                if (werte.isEmpty()) "–" else VerlaufMass.zahl(werte.sum(), d.einheit)
            } else {
                null
            }
            HinweisKarte(
                Wahl(
                    achse[i].lang + if (achse[i].teilweise) " (läuft noch)" else "", zeilen, gesamt,
                    links = i >= n / 2, achse = with(dichte) { linksPx.toDp() },
                ),
            )
        }
    }
}

// ── Zeitgetreue Kurve (Messwerte) ───────────────────────────────────────────

@Composable
private fun Zeitkurve(d: VerlaufDiagramm, antwort: VerlaufAntwort) {
    val f = Mh.farben
    val dichte = LocalDensity.current
    val messer = rememberTextMeasurer()
    val achsStil = MhTypo.chip.copy(fontSize = 11.sp, color = f.textSecondary)
    val farben = d.reihen.map { mhDatenFarbe(it.farbe) }

    // (Reihe, Punkt, Lage in Tagen)
    val punkte = remember(d) {
        d.reihen.flatMapIndexed { ri, r -> r.punkte.mapNotNull { p -> VerlaufMass.tage(p.t)?.let { Triple(ri, p, it) } } }
    }
    val schritte = remember(d) { VerlaufMass.bereich(punkte.map { it.second.w } + listOfNotNull(d.linie?.wert)) }
    val (t0, t1) = remember(d, antwort.von, antwort.bis) {
        val a = VerlaufMass.tage(antwort.von)
        val b = VerlaufMass.tage(antwort.bis)?.plus(1.0)
        if (a != null && b != null && b > a) a to b
        else (punkte.minOfOrNull { it.third } ?: 0.0) - 0.5 to (punkte.maxOfOrNull { it.third } ?: 1.0) + 0.5
    }

    val yTexte = remember(schritte, achsStil) { schritte.map { messer.measure(VerlaufMass.zahl(it), achsStil) } }
    val xTexte = remember(t0, t1, achsStil) {
        listOf(0.0, 0.5, 1.0).map { messer.measure(VerlaufMass.kurzDatum(t0 + (t1 - 1 - t0).coerceAtLeast(0.0) * it), achsStil) }
    }
    val linieText = remember(d.linie, achsStil) { d.linie?.let { messer.measure(it.name, achsStil.copy(color = f.textTertiary)) } }
    val linksPx = (yTexte.maxOfOrNull { it.size.width } ?: 0) + with(dichte) { 6.dp.toPx() }
    val randPx = with(dichte) { 6.dp.toPx() }
    val innenPx = with(dichte) { 6.dp.toPx() }
    val achsHoehePx = (xTexte.maxOfOrNull { it.size.height } ?: 0).toFloat()
    val obenPx = with(dichte) { 10.dp.toPx() }
    val hoehe = 164.dp + with(dichte) { achsHoehePx.toDp() } + 8.dp
    val min = schritte.first()
    val max = schritte.last()

    var wahl by remember(d, antwort) { mutableStateOf<Int?>(null) }
    val ansage = remember(d) {
        d.titel + ". " + punkte.joinToString("; ") { (ri, p, _) ->
            "${VerlaufMass.datumText(p.t)}: ${d.reihen[ri].name} ${VerlaufMass.zahl(p.w, d.einheit)}"
        }
    }

    fun lage(breite: Float, hoehePx: Float, t: Double, w: Double): Offset {
        val rechts = breite - randPx
        val unten = hoehePx - achsHoehePx - with(dichte) { 8.dp.toPx() }
        val x = linksPx + innenPx + ((t - t0) / (t1 - t0)).toFloat() * (rechts - linksPx - 2 * innenPx)
        val y = unten - ((w - min) / (max - min)).toFloat() * (unten - obenPx)
        return Offset(x, y)
    }

    Box(Modifier.fillMaxWidth()) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(hoehe)
                .semantics { contentDescription = ansage }
                .pointerInput(d, antwort) {
                    detectTapGestures { pos ->
                        val naechster = punkte.indices.minByOrNull { i ->
                            val o = lage(size.width.toFloat(), size.height.toFloat(), punkte[i].third, punkte[i].second.w)
                            hypot(o.x - pos.x, o.y - pos.y)
                        }
                        val nah = naechster?.let {
                            val o = lage(size.width.toFloat(), size.height.toFloat(), punkte[it].third, punkte[it].second.w)
                            hypot(o.x - pos.x, o.y - pos.y) <= 28.dp.toPx()
                        } ?: false
                        wahl = if (nah && naechster != wahl) naechster else null
                    }
                },
        ) {
            val rechts = size.width - randPx
            val unten = size.height - achsHoehePx - 8.dp.toPx()
            fun y(w: Double) = (unten - ((w - min) / (max - min)) * (unten - obenPx)).toFloat()

            gitter(schritte, yTexte, linksPx, rechts, f.border, ::y)
            hilfslinie(d.linie, linieText, min, max, linksPx, rechts, f.textTertiary, ::y)

            d.reihen.forEachIndexed { ri, _ ->
                val eigene = punkte.filter { it.first == ri }
                if (eigene.size > 1) {
                    val pfad = Path()
                    eigene.forEachIndexed { i, (_, p, t) ->
                        val o = lage(size.width, size.height, t, p.w)
                        if (i == 0) pfad.moveTo(o.x, o.y) else pfad.lineTo(o.x, o.y)
                    }
                    drawPath(pfad, farben[ri], style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
                eigene.forEach { (_, p, t) -> punkt(lage(size.width, size.height, t, p.w), 3.5.dp.toPx(), farben[ri], f.bg) }
            }
            wahl?.let { i ->
                val (ri, p, t) = punkte[i]
                drawCircle(farben[ri], 5.dp.toPx(), lage(size.width, size.height, t, p.w))
            }

            // Achsenbeschriftung: Anfang, Mitte, Ende des Zeitraums.
            xTexte.forEachIndexed { i, t ->
                val x = when (i) {
                    0 -> linksPx
                    1 -> linksPx + (rechts - linksPx) / 2 - t.size.width / 2f
                    else -> rechts - t.size.width
                }
                drawText(t, topLeft = Offset(x, unten + 6.dp.toPx()))
            }
        }

        wahl?.let { i ->
            val (ri, p, t) = punkte[i]
            HinweisKarte(
                Wahl(
                    VerlaufMass.datumText(p.t),
                    listOf(Triple(farben[ri], d.reihen[ri].name, VerlaufMass.zahl(p.w, d.einheit))),
                    null,
                    links = (t - t0) / (t1 - t0) >= 0.5,
                    achse = with(dichte) { linksPx.toDp() },
                ),
            )
        }
    }
}

// ── Gemeinsames Zeichnen ────────────────────────────────────────────────────

private fun DrawScope.gitter(
    schritte: List<Double>,
    texte: List<TextLayoutResult>,
    links: Float,
    rechts: Float,
    farbe: Color,
    y: (Double) -> Float,
) {
    schritte.forEachIndexed { i, s ->
        val yy = y(s)
        drawLine(farbe, Offset(links, yy), Offset(rechts, yy), strokeWidth = 1.dp.toPx())
        val t = texte[i]
        drawText(t, topLeft = Offset(links - 6.dp.toPx() - t.size.width, yy - t.size.height / 2f))
    }
}

/** Hilfslinie (Tagesziel, 38 °C): gestrichelt und neutral, mit Namen am rechten Ende. */
private fun DrawScope.hilfslinie(
    linie: VerlaufLinie?,
    text: TextLayoutResult?,
    min: Double,
    max: Double,
    links: Float,
    rechts: Float,
    farbe: Color,
    y: (Double) -> Float,
) {
    if (linie == null || linie.wert < min || linie.wert > max) return
    val yy = y(linie.wert)
    drawLine(
        farbe, Offset(links, yy), Offset(rechts, yy), strokeWidth = 1.dp.toPx(),
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())),
    )
    if (text != null) drawText(text, topLeft = Offset(rechts - text.size.width, (yy - text.size.height - 2.dp.toPx()).coerceAtLeast(0f)))
}

/** Punkt einer Kurve: Grundfarbe innen, Datenfarbe als 2-dp-Rand. */
private fun DrawScope.punkt(mitte: Offset, radius: Float, farbe: Color, grund: Color) {
    drawCircle(grund, radius, mitte)
    drawCircle(farbe, radius, mitte, style = Stroke(2.dp.toPx()))
}

/** Schwebender Hinweis neben der angetippten Stelle, nicht darüber. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.HinweisKarte(w: Wahl) {
    val f = Mh.farben
    val form = RoundedCornerShape(Mh.radiusMd)
    Column(
        Modifier
            .align(if (w.links) Alignment.TopStart else Alignment.TopEnd)
            .padding(start = if (w.links) w.achse + Mh.abstand1 else Mh.abstand2, end = Mh.abstand2)
            .widthIn(max = 220.dp)
            .shadow(if (f.dunkel) 0.dp else 6.dp, form)
            .clip(form)
            .background(f.surfaceRaised)
            .border(1.dp, f.border, form)
            .padding(horizontal = Mh.abstand3, vertical = Mh.abstand2),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(w.titel, style = MhTypo.label, color = f.textStrong)
        w.zeilen.forEach { (farbe, name, wert) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MhPunkt(farbe, groesse = 8.dp)
                Text(name, style = MhTypo.chip, color = f.textSecondary, modifier = Modifier.weight(1f, fill = false))
                Text(wert, style = MhTypo.chip.copy(fontFeatureSettings = "tnum"), color = f.textStrong)
            }
        }
        if (w.gesamt != null) {
            Text("Gesamt ${w.gesamt}", style = MhTypo.chip.copy(fontFeatureSettings = "tnum"), color = f.textSecondary)
        }
    }
}

// ── Ring ────────────────────────────────────────────────────────────────────

@Composable
private fun Ring(d: VerlaufDiagramm) {
    val f = Mh.farben
    val farben = d.segmente.map { mhDatenFarbe(it.farbe) }
    val summe = d.segmente.sumOf { it.wert }
    val summeText = VerlaufMass.zahl(summe)
    val ansage = d.titel + ": " + d.segmente.joinToString(", ") {
        "${it.name} ${VerlaufMass.zahl(it.wert, d.einheit)}, ${VerlaufMass.prozent(it.wert, summe)}"
    }

    val ring: @Composable () -> Unit = {
        Box(Modifier.size(160.dp).semantics { contentDescription = ansage }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(160.dp)) {
                // Maße wie im Web: Außenradius 92, Innenradius 60 von 110.
                val dicke = size.minDimension * (92f - 60f) / 220f
                val radius = size.minDimension * (92f + 60f) / 2f / 220f
                val oben = Offset(center.x - radius, center.y - radius)
                var start = -90f
                d.segmente.forEachIndexed { i, s ->
                    val bogen = (s.wert / summe * 360).toFloat()
                    drawArc(farben[i], start, bogen, useCenter = false, topLeft = oben, size = Size(radius * 2, radius * 2), style = Stroke(dicke))
                    start += bogen
                }
            }
            // Die Mitte hat eine feste Größe: Schrift hier in dp statt sp, sonst ragt
            // sie bei großer Schrift in den Ring. Die Legende daneben wächst mit.
            val dichte = LocalDensity.current
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    summeText,
                    style = MhTypo.number.copy(fontSize = with(dichte) { (if (summeText.length > 5) 18.dp else 26.dp).toSp() }),
                    color = f.textStrong,
                    maxLines = 1,
                )
                Text(
                    d.einheit.ifEmpty { "gesamt" },
                    style = MhTypo.chip.copy(fontSize = with(dichte) { 12.dp.toSp() }),
                    color = f.textSecondary,
                    maxLines = 1,
                )
            }
        }
    }
    val legende: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(Mh.abstand2)) {
            d.segmente.forEachIndexed { i, s ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Mh.abstand2)) {
                    MhPunkt(farben[i])
                    Text(s.name, style = MhTypo.small, color = f.text, modifier = Modifier.weight(1f).padding(end = Mh.abstand2))
                    Text(VerlaufMass.zahl(s.wert, d.einheit), style = MhTypo.small.copy(fontFeatureSettings = "tnum"), color = f.textStrong)
                    Text(
                        VerlaufMass.prozent(s.wert, summe),
                        style = MhTypo.small.copy(fontFeatureSettings = "tnum"),
                        color = f.textSecondary,
                        modifier = Modifier.widthIn(min = 44.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    )
                }
            }
        }
    }

    val grosseSchrift = LocalDensity.current.fontScale > 1.3f
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // Ring links, Legende rechts; schmal, mit großer Schrift oder langen Namen
        // untereinander, damit Namen nicht mitten im Wort umbrechen.
        val langeNamen = d.segmente.any { it.name.length > 14 }
        if (maxWidth >= 340.dp && !grosseSchrift && !langeNamen) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ring()
                Spacer(Modifier.width(Mh.abstand5))
                legende(Modifier.weight(1f))
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Mh.abstand4)) {
                ring()
                legende(Modifier.fillMaxWidth())
            }
        }
    }
}

// ── Legende und Tabelle ─────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legende(d: VerlaufDiagramm) {
    val f = Mh.farben
    // Eine einzelne Reihe ohne Besonderheit braucht keine Legende: der Titel sagt es schon.
    if (d.reihen.size <= 1 && d.linie == null && d.reihen.firstOrNull()?.hervorhebenName == null) return
    FlowRow(
        Modifier.fillMaxWidth().padding(top = Mh.abstand2),
        horizontalArrangement = Arrangement.spacedBy(Mh.abstand4),
        verticalArrangement = Arrangement.spacedBy(Mh.abstand1),
    ) {
        d.reihen.forEach { r ->
            val farbe = mhDatenFarbe(r.farbe)
            LegendenEintrag(farbe, r.hervorhebenName ?: r.name)
            // Hervorgehobene Balken sind kräftig, alle anderen zurückgenommen.
            if (r.hervorhebenName != null) LegendenEintrag(farbe.copy(alpha = 0.45f), "sonst")
        }
        d.linie?.let { l ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Canvas(Modifier.size(width = 16.dp, height = 8.dp)) {
                    drawLine(
                        f.textTertiary, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())),
                    )
                }
                val wert = VerlaufMass.zahl(l.wert)
                Text(
                    if (l.name.contains(wert)) l.name else "${l.name} ${VerlaufMass.zahl(l.wert, d.einheit)}",
                    style = MhTypo.chip,
                    color = f.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun LegendenEintrag(farbe: Color, name: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        MhPunkt(farbe)
        Text(name, style = MhTypo.chip, color = Mh.farben.textSecondary)
    }
}

/** „Werte als Tabelle“ zum Aufklappen – auch die lesbare Fassung für Screenreader. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Tabelle(d: VerlaufDiagramm, antwort: VerlaufAntwort) {
    val f = Mh.farben
    var offen by rememberSaveable(d.id, antwort.zeitraum) { mutableStateOf(false) }
    MhTextButton(
        if (offen) "Tabelle ausblenden" else "Werte als Tabelle",
        { offen = !offen },
        symbol = if (offen) R.drawable.ic_mh_chevron_up else R.drawable.ic_mh_chevron_down,
        modifier = Modifier.padding(start = 0.dp),
    )
    if (!offen) return

    // Zeilen: (Zeitangabe, Werte je Reihe)
    val zeilen: List<Pair<String, List<Pair<String, String>>>> = if (d.zeitgetreu) {
        d.reihen.flatMap { r -> r.punkte.map { p -> VerlaufMass.datumText(p.t) to listOf(r.name to VerlaufMass.zahl(p.w, d.einheit)) } }
    } else {
        antwort.achse.mapIndexed { i, b ->
            (b.lang + if (b.teilweise) " (läuft noch)" else "") to d.reihen.map { it.name to VerlaufMass.zahl(it.werte.getOrNull(i), d.einheit) }
        }
    }
    val einzeln = d.reihen.size == 1
    Column(Modifier.fillMaxWidth()) {
        zeilen.forEachIndexed { i, (zeit, werte) ->
            if (i > 0) MhTrennlinie()
            if (einzeln) {
                Row(Modifier.fillMaxWidth().padding(vertical = Mh.abstand2), horizontalArrangement = Arrangement.spacedBy(Mh.abstand3)) {
                    Text(zeit, style = MhTypo.small, color = f.text, modifier = Modifier.weight(1f))
                    Text(werte.first().second, style = MhTypo.small.copy(fontFeatureSettings = "tnum"), color = f.textStrong)
                }
            } else {
                Column(Modifier.fillMaxWidth().padding(vertical = Mh.abstand2)) {
                    Text(zeit, style = MhTypo.small, color = f.text)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(Mh.abstand3)) {
                        werte.forEach { (name, wert) ->
                            Text("$name $wert", style = MhTypo.chip.copy(fontFeatureSettings = "tnum"), color = f.textSecondary)
                        }
                    }
                }
            }
        }
    }
}
