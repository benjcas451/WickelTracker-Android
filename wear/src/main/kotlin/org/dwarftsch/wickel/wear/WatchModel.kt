package org.dwarftsch.wickel.wear

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/**
 * Zustand der Uhr-Oberfläche: lädt das Dashboard von der Handy-App und legt
 * Einträge über sie an. Der letzte Stand wird lokal gespiegelt, damit die App
 * auch ohne erreichbares Handy sofort etwas anzeigen kann.
 */
class WatchModel(context: Context) {

    private val phone = PhoneConnection(context)
    private val cache =
        context.applicationContext.getSharedPreferences("wear_cache", Context.MODE_PRIVATE)

    var laedt by mutableStateOf(false)
        private set

    /** Fehlermeldung, wenn das Handy nicht erreichbar war o. Ä. */
    var fehler by mutableStateOf<String?>(null)
        private set

    var dashboard by mutableStateOf<Dashboard?>(null)
        private set

    /** Umschalter: nächster Eintrag ist eine Stoffwindel oder auf dem Töpfchen. */
    var zusatz by mutableStateOf(Zusatzwahl())
        private set

    fun setzeStoffwindel(ja: Boolean) {
        zusatz = zusatz.mitStoffwindel(ja)
    }

    fun setzeToepfchen(ja: Boolean) {
        zusatz = zusatz.mitToepfchen(ja)
    }

    /** Kurzbestätigung nach dem Anlegen („Urin“, darunter „gespeichert“). */
    var bestaetigung by mutableStateOf<String?>(null)
        private set

    /** apiValue des Typs, der gerade angelegt wird (deaktiviert die Kacheln). */
    var legtAn by mutableStateOf<String?>(null)
        private set

    init {
        // Letzten bekannten Stand sofort zeigen; frische Daten kommen gleich.
        cache.getString(CACHE_KEY, null)?.let { gespeichert ->
            runCatching { JSONObject(gespeichert) }.getOrNull()?.let { json ->
                dashboard = alsDashboard(json)
            }
        }
    }

    fun aktualisieren() {
        if (laedt) return
        laedt = true
        fehler = null
        phone.request(
            action = "getDashboard",
            arguments = null,
            onSuccess = { daten ->
                uebernehmen(daten)
                laedt = false
            },
            onError = { meldung ->
                laedt = false
                // Cache-Stand stehen lassen; nur den Fehler einblenden.
                fehler = meldung
            },
        )
    }

    /** Legt einen Eintrag vom [typApiValue] mit „jetzt“ an. */
    fun anlegen(typApiValue: String, label: String) {
        if (legtAn != null) return
        legtAn = typApiValue
        fehler = null
        val gewaehlt = zusatz.fuerEintrag(dashboard)
        phone.request(
            action = "createEntry",
            arguments = eintragArgumente(typApiValue, gewaehlt),
            onSuccess = { daten ->
                uebernehmen(daten)
                legtAn = null
                // Auf der Uhr gilt die Wahl nur für einen Eintrag.
                zusatz = Zusatzwahl()
                bestaetigung = label + gewaehlt.anhang
            },
            onError = { meldung ->
                legtAn = null
                fehler = meldung
            },
        )
    }

    fun bestaetigungGesehen() {
        bestaetigung = null
    }

    fun schliessen() = Unit

    private fun uebernehmen(daten: JSONObject) {
        dashboard = alsDashboard(daten)
        cache.edit().putString(CACHE_KEY, daten.toString()).apply()
    }

    private companion object {
        const val CACHE_KEY = "last_dashboard"
    }
}
