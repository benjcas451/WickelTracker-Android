package org.dwarftsch.wickel.data

import android.content.Context
import android.content.SharedPreferences

/** Welche Datenquelle die App verwendet. Namen identisch zur Flutter-App. */
enum class DataSourceMode(val gespeichert: String) {
    /** Die mTLS-Server-API. */
    API("api"),

    /** Server-API mit API-Key (X-API-Key-Header) statt Client-Zertifikat. */
    API_KEY("apiKey"),

    /**
     * Server-API hinter Cloudflare Access, ausgewiesen per Service Token
     * (`CF-Access-Client-Id`/`CF-Access-Client-Secret`).
     */
    CLOUDFLARE("cloudflare"),

    /** Immer die lokale SQLite-Datenbank. */
    DEMO("demo");

    companion object {
        fun fromGespeichert(value: String?): DataSourceMode =
            entries.firstOrNull { it.gespeichert == value } ?: DEMO
    }
}

/**
 * Lädt und speichert App-Einstellungen (SharedPreferences).
 *
 * Beim ersten Start nach dem Umstieg von der Flutter-App werden die dort
 * hinterlegten Werte übernommen: Flutters shared_preferences-Plugin speichert
 * unter `FlutterSharedPreferences` mit dem Präfix `flutter.`. Die Schlüssel-
 * namen selbst sind identisch geblieben.
 */
class AppSettings(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("wickel_settings", Context.MODE_PRIVATE)

    init {
        migriereVonFlutter(context.applicationContext)
    }

    var mode: DataSourceMode
        get() = DataSourceMode.fromGespeichert(prefs.getString(KEY_MODE, null))
        set(value) = prefs.edit().putString(KEY_MODE, value.gespeichert).apply()

    var apiKey: String
        get() = prefs.getString(KEY_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_API_KEY, value.trim()).apply()

    /** Basis-URL der mTLS-API; leer, solange keine hinterlegt ist. */
    var apiBaseUrl: String
        get() = ladeUrl(KEY_API_BASE_URL)
        set(value) = prefs.edit().putString(KEY_API_BASE_URL, value.trim()).apply()

    /** Basis-URL der API-Key-API; leer, solange keine hinterlegt ist. */
    var apiKeyBaseUrl: String
        get() = ladeUrl(KEY_API_KEY_BASE_URL)
        set(value) = prefs.edit().putString(KEY_API_KEY_BASE_URL, value.trim()).apply()

    /** Basis-URL der API hinter Cloudflare Access; leer, solange keine hinterlegt ist. */
    var cloudflareBaseUrl: String
        get() = ladeUrl(KEY_CLOUDFLARE_BASE_URL)
        set(value) = prefs.edit().putString(KEY_CLOUDFLARE_BASE_URL, value.trim()).apply()

    /**
     * Client-ID des Cloudflare Service Tokens; endet üblicherweise auf
     * `.access`.
     */
    var cfAccessClientId: String
        get() = prefs.getString(KEY_CF_CLIENT_ID, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CF_CLIENT_ID, value.trim()).apply()

    /** Client-Secret des Cloudflare Service Tokens. */
    var cfAccessClientSecret: String
        get() = prefs.getString(KEY_CF_CLIENT_SECRET, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CF_CLIENT_SECRET, value.trim()).apply()

    /**
     * Das hinterlegte Service Token, oder null solange eine Hälfte fehlt –
     * mit einer Hälfte weist Cloudflare die Anfrage genauso ab wie ganz ohne.
     */
    fun cfServiceToken(): CloudflareServiceToken? =
        CloudflareServiceToken.of(cfAccessClientId, cfAccessClientSecret)

    /** Zeigt beim Eintragen die Stoffwindel-Umschaltfläche an. */
    var stoffwindelEnabled: Boolean
        get() = prefs.getBoolean(KEY_STOFFWINDEL, false)
        set(value) = prefs.edit().putBoolean(KEY_STOFFWINDEL, value).apply()

    /** Zeigt beim Eintragen die Töpfchen-Umschaltfläche an. */
    var toepfchenEnabled: Boolean
        get() = prefs.getBoolean(KEY_TOEPFCHEN, false)
        set(value) = prefs.edit().putBoolean(KEY_TOEPFCHEN, value).apply()

    /** SAF-Ordner-URI der Zertifikate; null, solange keiner gewählt wurde. */
    var certFolderUri: String?
        get() = prefs.getString(KEY_CERT_FOLDER_URI, null)
        set(value) = prefs.edit().putString(KEY_CERT_FOLDER_URI, value).apply()

    private fun ladeUrl(key: String): String {
        val url = prefs.getString(key, "").orEmpty().trim()
        if (url.isEmpty()) return ""
        return if (url.endsWith("/")) url else "$url/"
    }

    private fun migriereVonFlutter(context: Context) {
        if (prefs.getBoolean(KEY_MIGRIERT, false)) return

        val flutter = context.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
        val editor = prefs.edit()
        for (key in listOf(KEY_MODE, KEY_API_KEY, KEY_API_BASE_URL, KEY_API_KEY_BASE_URL, KEY_CERT_FOLDER_URI)) {
            val wert = flutter.getString("flutter.$key", null)
            if (wert != null && !prefs.contains(key)) {
                editor.putString(key, wert)
            }
        }
        // Bool-Einstellung: shared_preferences legt sie als Boolean ab.
        if (flutter.contains("flutter.$KEY_STOFFWINDEL") && !prefs.contains(KEY_STOFFWINDEL)) {
            editor.putBoolean(KEY_STOFFWINDEL, flutter.getBoolean("flutter.$KEY_STOFFWINDEL", false))
        }
        editor.putBoolean(KEY_MIGRIERT, true).apply()
    }

    private companion object {
        const val KEY_MODE = "data_source_mode"
        const val KEY_API_KEY = "api_key"
        const val KEY_API_BASE_URL = "api_base_url"
        const val KEY_API_KEY_BASE_URL = "api_key_base_url"
        const val KEY_CLOUDFLARE_BASE_URL = "cloudflare_base_url"
        const val KEY_CF_CLIENT_ID = "cf_access_client_id"
        const val KEY_CF_CLIENT_SECRET = "cf_access_client_secret"
        const val KEY_CERT_FOLDER_URI = "cert_folder_uri"
        const val KEY_STOFFWINDEL = "stoffwindel_enabled"
        const val KEY_TOEPFCHEN = "toepfchen_enabled"
        const val KEY_MIGRIERT = "migriert_von_flutter"
    }
}
