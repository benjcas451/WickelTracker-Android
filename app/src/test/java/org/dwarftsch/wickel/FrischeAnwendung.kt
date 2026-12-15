package org.dwarftsch.wickel

import androidx.lifecycle.ViewModelProvider
import org.junit.rules.ExternalResource

/**
 * Sorgt dafür, dass die Activity eines Tests mit der Anwendung *dieses* Tests
 * arbeitet.
 *
 * Robolectric legt je Test eine neue `Application` an. Die
 * `AndroidViewModelFactory` merkt sich aber prozessweit die erste, die sie
 * gesehen hat, und reicht sie an jedes weitere `AndroidViewModel` – das
 * `HomeViewModel` läse dann Einstellungen und Datenbank eines früheren Tests.
 * Auf einem Gerät gibt es nur eine `Application`, dort ist das belanglos.
 *
 * Als Regel mit `order = 0` vor die Compose-Regel setzen; [vorStart] läuft,
 * bevor die Activity startet.
 */
class FrischeAnwendung(private val vorStart: () -> Unit = {}) : ExternalResource() {

    override fun before() {
        vergissGemerkteAnwendung()
        vorStart()
    }

    override fun after() = vergissGemerkteAnwendung()

    private fun vergissGemerkteAnwendung() {
        val klasse = ViewModelProvider.AndroidViewModelFactory::class.java
        val feld = klasse.declaredFields.singleOrNull {
            java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type == klasse
        } ?: error("AndroidViewModelFactory merkt sich die Anwendung anders als erwartet – Regel anpassen.")
        feld.isAccessible = true
        feld.set(null, null)
    }
}
