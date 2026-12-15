package org.dwarftsch.wickel

import android.app.Application
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.dwarftsch.wickel.data.AppSettings
import org.dwarftsch.wickel.data.DataSourceMode
import org.dwarftsch.wickel.data.DemoService
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Startseite und Einstellungen mit „Töpfchen“, im lokalen Modus (erfundene Einträge). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ToepfchenStartseiteTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    /** Einstellungen stehen, bevor die Activity startet: Die Startseite liest sie beim Aufbau. */
    @get:Rule(order = 0)
    val anwendung = FrischeAnwendung {
        AppSettings(app).apply {
            mode = DataSourceMode.DEMO
            stoffwindelEnabled = true
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun schalter(titel: String) = compose.onNode(hasText(titel) and isToggleable())

    /** Die Startseite lädt im Hintergrund; erst danach stehen die Zeilen da. */
    private fun warteAufStartseite() {
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Urin").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun einstellungenUndZurueck(aktion: () -> Unit) {
        warteAufStartseite()
        compose.onNodeWithContentDescription("Einstellungen").performClick()
        compose.waitForIdle()
        aktion()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        warteAufStartseite()
    }

    private fun toepfchenFunktionEinschalten() = einstellungenUndZurueck {
        compose.onNodeWithText("Töpfchen-Funktion").performScrollTo().performClick()
        compose.waitForIdle()
    }

    @Test
    fun `ohne die Funktion gibt es keine Umschaltflaeche`() {
        warteAufStartseite()
        schalter("Stoffwindel").assertExists()
        schalter("Töpfchen").assertDoesNotExist()
    }

    @Test
    fun `Schalter in den Einstellungen merkt sich die Funktion und zeigt die Umschaltflaeche`() {
        toepfchenFunktionEinschalten()
        assertTrue(AppSettings(app).toepfchenEnabled)
        schalter("Töpfchen").assertExists().assertIsOff()
        schalter("Stoffwindel").assertExists().assertIsOff()
    }

    @Test
    fun `eine Umschaltflaeche auf Ja stellt die andere auf Nein`() {
        toepfchenFunktionEinschalten()
        schalter("Stoffwindel").performClick()
        schalter("Stoffwindel").assertIsOn()
        schalter("Töpfchen").performClick()
        schalter("Töpfchen").assertIsOn()
        schalter("Stoffwindel").assertIsOff()
        schalter("Stoffwindel").performClick()
        schalter("Stoffwindel").assertIsOn()
        schalter("Töpfchen").assertIsOff()
        // Beide dürfen auf Nein stehen.
        schalter("Stoffwindel").performClick()
        schalter("Stoffwindel").assertIsOff()
        schalter("Töpfchen").assertIsOff()
    }

    @Test
    fun `Eintrag mit Toepfchen Ja wird als Toepfchen gespeichert und Ja bleibt stehen`() {
        toepfchenFunktionEinschalten()
        schalter("Töpfchen").performClick()
        compose.onAllNodesWithText("Urin").onFirst().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Urin eingetragen · Töpfchen").fetchSemanticsNodes().isNotEmpty()
        }
        val letzter = runBlocking { DemoService(app).getStats().last }
        assertTrue(letzter.toepfchen)
        assertFalse(letzter.stoffwindel)
        schalter("Töpfchen").assertIsOn()
    }
}
