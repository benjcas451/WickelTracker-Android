# Wickel-Tracker (Android + Wear OS)

Native Android-App zur Erfassung von Wickel-Vorgängen (Urin / Stuhlgang /
Beides, optional Stoffwindel oder Töpfchen), mit eigenständiger Wear-OS-App. Kotlin,
Jetpack Compose, AGP 9 mit Built-in Kotlin. Portiert von einer Flutter-App —
Bestandsdaten und -einstellungen werden beim Update nahtlos übernommen
(Details unten).

Schwester-Repos: **WickelTracker-XCode** (iOS + watchOS, gleicher
Funktionsumfang, gleiches Design) sowie **StillzeitTracker-** und
**MedikamentenTracker-Android/-XCode** (gleiche Architektur- und
Design-Familie).

---

## Module

| Modul | Was | applicationId |
|---|---|---|
| `:app` | Telefon-App (Compose, Material 3) | `org.dwarftsch.wickel` |
| `:wear` | Wear-OS-App (Compose for Wear OS) | `org.dwarftsch.wickel` (namespace `…wickel.wear`) |

Beide Module tragen **dieselbe applicationId** — Voraussetzung dafür, dass
Play die Uhr-App als Wear-Variante derselben App ausliefert und die
Data-Layer-API Telefon und Uhr einander zuordnet. Deshalb niemals beide
Debug-Varianten wahllos installieren: `:wear:installDebug` würde auf einem
Telefon-Emulator die Telefon-App ersetzen. Immer gezielt per
`adb -s <gerät> install` arbeiten.

## Einrichtung auf einem neuen Gerät

1. Repo klonen, in **Android Studio** öffnen — fertig. Es gibt keine
   externen Abhängigkeiten außer Maven-Artefakten.
2. **JDK:** Der Gradle-Daemon provisioniert sich sein JDK (Version 25)
   selbst über `gradle/gradle-daemon-jvm.properties` (Foojay-Resolver).
   Ein zu neues JDK im PATH (z. B. 26) kann den Launcher brechen; dann
   `JAVA_HOME` auf das JBR von Android Studio setzen
   (`/Applications/Android Studio.app/Contents/jbr/Contents/Home`).
3. **Signing (nur für Release-Builds nötig):** `key.properties` nach dem
   Muster von `key.properties.example` im Repo-Root anlegen. Datei und
   Keystore (`*.jks`) sind gitignored und dürfen **nie** eingecheckt
   werden. Die Apps der Familie teilen sich denselben Upload-Keystore —
   Play prüft den Fingerprint beim Upload und lehnt Debug-signierte
   Bundles ab. Ohne `key.properties` signieren Release-Builds automatisch
   mit dem Debug-Key (lokal baubar, aber nicht Play-tauglich).

## Bauen & Testen

```bash
# Debug-APKs
./gradlew :app:assembleDebug :wear:assembleDebug

# Release (signiert, falls key.properties vorhanden)
./gradlew :app:assembleRelease :wear:assembleRelease

# Play-Bundles; buildNumber steuert den versionCode (siehe Versionierung)
./gradlew :app:bundleRelease :wear:bundleRelease -PbuildNumber=123

# Wear-App gezielt auf dem Uhr-Emulator installieren und starten
adb -s <wear-emulator> install -r wear/build/outputs/apk/debug/wear-debug.apk
adb -s <wear-emulator> shell am start \
  -n org.dwarftsch.wickel/org.dwarftsch.wickel.wear.MainActivity
```

Die Wear-App verlangt keine gekoppelte Uhr zum Starten — ohne erreichbares
Telefon zeigt sie den zuletzt gespiegelten Stand bzw. „Handy nicht
erreichbar“ mit Reconnect-Button.

## Versionierung

- `versionName`: manuell in `app/` und `wear/build.gradle.kts`.
  **Konvention:** Major/Minor (1.x.x, x.1.x) sind über alle Plattformen
  (Android **und** iOS) identisch; die Patch-Stelle darf pro Plattform
  divergieren.
- `versionCode`: `-PbuildNumber=<n>` (lokaler Fallback im Buildfile).
  Die CI übergibt `100 + github.run_number`; die Uhr addiert fest `+1000`.
  Play verlangt strikt steigende Codes **pro Formfaktor-Track**; die
  Flutter-App nutzte `run_number` direkt (zuletzt ≤ 10), der 100er-Versatz
  liegt sicher darüber.

## CI / Releases (`.github/workflows/build-aab.yml`)

Manuell per *workflow_dispatch*. Ein Lauf:

1. baut signierte **APKs** (Telefon + Wear) und hängt sie an ein
   GitHub-Release (`v<version>-<run_number>`) — direkt installierbar,
2. baut zusätzlich **App Bundles** und lädt sie in die Play-Tracks
   (`alpha` bzw. `wear:alpha`) — nur wenn der Schalter `play_upload`
   (Default: an) gesetzt ist.

**Play-Besonderheiten (bei Stillzeit hart erarbeitet):**
- Wear OS braucht einen **eigenen Formfaktor-Track**, der in der Console
  einmalig aktiviert werden muss. Telefon- und Wear-Bundle werden in
  **getrennten Schritten** (= getrennten Play-Edits) hochgeladen.
- Track-Namen sind **case-sensitiv** — schlägt der Wear-Upload mit
  „track not found“ fehl, listet die Fehlermeldung die verfügbaren Namen.

Benötigte **Repository-Secrets** (nur Namen, Werte niemals dokumentieren;
identisch zu den Schwester-Repos): `PLAY_KEYSTORE_BASE64`,
`PLAY_KEYSTORE_PASSWORD`, `PLAY_KEY_ALIAS`, `PLAY_KEY_PASSWORD`,
`PLAY_SERVICE_ACCOUNT_JSON`.

## Herkunft & Datenmigration (Flutter → nativ)

Die App ersetzt eine Flutter-App unter derselben applicationId
(`org.dwarftsch.wickel`). Beim Update bleiben alle Nutzerdaten erhalten:

- **SQLite:** identische Datei `wickel_demo.db` (Standard-Datenbankpfad),
  Schema der Flutter-App (`user_version 2`, Upgrade-Pfad von v1 mit der
  `stoffwindel`-Spalte) plus `user_version 3` mit der Spalte `toepfchen`.
  Zeitstempel als ISO 8601 UTC (lexikalisch
  sortierbar); der Parser toleriert auch die Mikrosekunden-Präzision
  alter Dart-Einträge. `last`/`undo` sortieren nach `time`, nicht `id` —
  Uhr-Einträge können nachträglich mit älterem Zeitpunkt eintreffen.
- **Einstellungen:** einmalige Migration aus `FlutterSharedPreferences`
  (Keys mit Präfix `flutter.`), inklusive der **Bool**-Einstellung
  `stoffwindel_enabled` — siehe `AppSettings`.
- **SAF-Berechtigung** des Zertifikats-Ordners überlebt das Update.

## Sicherung & Gerätewechsel (Auto-Backup / D2D)

`app/src/main/res/xml/data_extraction_rules.xml` (API 31+) und
`backup_rules.xml` (bis API 30) sind bewusst als **Whitelist** gepflegt —
sobald ein `<include>` gesetzt ist, wandert ausschließlich das Aufgeführte
mit. Vorher standen dort die unveränderten Android-Studio-Vorlagen, also
komplett auskommentiert und ohne `<device-transfer>`; damit war ungeregelt,
was in ein Cloud-Backup geht.

| | Cloud-Backup | Geräte-Transfer (D2D) |
|---|---|---|
| Einträge (`wickel_demo.db`) | ✅ | ✅ |
| `wickel_settings.xml` (Server-URL, **API-Key**) | ❌ | ✅ |

Begründung: Das Cloud-Backup liegt bei Google, der Geräte-Transfer läuft
Ende-zu-Ende-verschlüsselt direkt zwischen zwei Geräten. Der API-Key steht
im Klartext in den Prefs und hat auf fremden Servern nichts zu suchen —
nach einer Cloud-Wiederherstellung sind die Einträge da, Server-Adresse und
Key müssen aber neu eingetragen werden.

Eingebunden wird jeweils der **ganze** Datenbank-Ordner (`domain="database"
path="."`), nicht nur die `.db`-Datei: SQLite läuft im WAL-Modus, ohne
`-wal` käme ein veralteter Stand zurück.

`cert_folder_uri` (SAF-Ordner der mTLS-Zertifikate) ist in beiden Fällen
wertlos — die persistierte Leseberechtigung gilt nur auf dem Gerät, das sie
erteilt hat. `CertSource` prüft `persistedUriPermissions` und fragt den
Ordner sauber neu ab.

Beim Ändern der Regeln daran denken: **jedes neue `<include>` erweitert die
Whitelist, jede neue Prefs-Datei fehlt sonst stillschweigend.**

Die In-App-Erklärung dazu steht in `DB_INFO_TEXT` (Einstellungen → „Aufbau
Datenbank“) und muss mitgezogen werden.

## Architektur (`:app`)

```
Models.kt                    WickelType/PeriodStats(%)/LastEntry/WickelStats, ISO-Parser
data/WickelService.kt        Interface der Datenquellen + Factory
data/DemoService.kt          lokale SQLite (sqflite-kompatibel, v2)
data/ApiService.kt           REST-Client (OkHttp; api.php-Actions + mTLS)
data/Netzfehler.kt           Einordnung: nie gesendet vs. mehrdeutig
data/OfflineService.kt       Offline-Hülle, Warteschlange + Lesestand,
                             Verbindungswache (ConnectivityManager)
data/CloudflareServiceToken.kt Service-Token-Header + Erkennung der
                             Access-Abweisung (Redirect auf die Login-Seite)
data/ClientCertificates.kt   PEM (crt/key) -> SSLSocketFactory, inkl. PKCS#1->#8
data/CertSource.kt           SAF-Ordner mit client.crt/client.key
data/AppSettings.kt          Prefs + Flutter-Migration (inkl. Bool)
data/LocalBackupService.kt   JSON-Backup, Format kompatibel zu iOS/Flutter (Import max. 16 MB)
wear/WearRequestService.kt   Data-Layer-RPC-Endpunkt für die Uhr
ui/…                         Compose-UI (Theme, Home, Settings, Dialoge)
```

**Datenquellen (vom Nutzer wählbar):** Server per mTLS-Client-Zertifikat,
Server per API-Key, Server hinter Cloudflare Access per Service Token oder
lokale SQLite ohne Sync. Die `api.php` verlangt den **API-Key in jedem Fall**
— auch hinter mTLS und auch hinter Access.

Der Cloudflare-Modus (seit 2.1.0) sendet zusätzlich `CF-Access-Client-Id` und
`CF-Access-Client-Secret` (Prefs-Schlüssel `cf_access_client_id`,
`cf_access_client_secret`). Beide Hälften gehen nur gemeinsam raus — ein
halbes Token weist Cloudflare genauso ab wie gar keines.

**Access-Abweisung:** Ohne gültiges Token antwortet Cloudflare nicht mit
einem Fehler, sondern leitet auf die Login-Seite des Teams um. OkHttp folgt
dem, sodass eine HTML-Seite mit Status 200 ankommt. `ApiService` erkennt das
am Host der finalen Anfrage (Subdomain von `cloudflareaccess.com`) bzw. an
einem 403 mit `cf-ray`-Header und meldet es als Token-Problem. Die Uhr ist
davon nicht betroffen: sie spricht hier ausschliesslich über das Telefon.

## Offline-Betrieb

Bricht die Verbindung weg, bleibt die App benutzbar. `OfflineService` legt
sich dafür über die Server-Quelle (nur in den Server-Modi, nicht im Demo).

**Lesen:** Nach jedem erfolgreichen Laden liegt die Statistik als JSON in
`filesDir/offline/`. Scheitert das Laden an einem Netzwerkfehler, zeigt die
App diesen Stand statt einer Fehlerseite.

**Schreiben:** Ein Eintrag, der nicht rausging, landet in einer Warteschlange
und geht raus, sobald die Verbindung steht. In die Warteschlange darf er
**nur** bei `UnknownHostException`, `ConnectException`,
`NoRouteToHostException` oder `SSLException` — dann hat er den Server
nachweislich nie erreicht. Ein `SocketTimeout` oder jede andere `IOException`
bleibt mehrdeutig: Der Server könnte den Eintrag längst haben, ein zweiter
Versuch legte dann einen zweiten an.

**`undoLast` wird bewusst nicht vorgemerkt.** Wartet noch ein Eintrag, nimmt
die App ihn direkt aus der Warteschlange — das ist eindeutig der zuletzt
erfasste. Ist die Warteschlange leer, muss der Server ran; offline meldet das
einen Fehler. Grund: Die API kennt für `undoLast` keine ID, beim Nachholen
träfe es womöglich einen Eintrag, den jemand anders inzwischen angelegt hat.

**Statistik.** Wartende Einträge erhöhen die Gesamtzahlen der Zeiträume und
setzen den „letzten Eintrag“. Die Prozentanteile bleiben, wie der Server sie
gemeldet hat: Sie liessen sich nur aus Rohdaten neu berechnen, die die API
nicht liefert.

**Abgearbeitet** wird vor jedem Laden und sobald der `ConnectivityManager`
wieder ein Netz meldet. Beim ersten Verbindungsfehler bricht der Durchlauf
ab, der Rest bleibt in der Reihenfolge stehen. Vom Server inhaltlich
zurückgewiesene Einträge fliegen raus und werden einmal gemeldet. Geschrieben
wird über eine Nebendatei mit anschliessendem Umbenennen, damit ein Absturz
mitten im Schreiben nicht die halbe Warteschlange hinterlässt.

Die Ablage hängt am Zugang (Modus + Basis-URL). Die Uhr bleibt aussen vor:
sie führt eine eigene Outbox.

## Ansicht „Verlauf“

Unter „Eintragen | Verlauf“ zeigt die App Diagramme über 7 Tage, 30 Tage,
6 Monate und 1 Jahr. **Der Server rechnet alles aus, die App zeichnet nur**
(Format: [`docs/verlauf-vertrag.md`](docs/verlauf-vertrag.md), Version 1). Kommt auf
dem Server ein Diagramm dazu, erscheint es ohne neues Release.

- `ui/MhVerlauf.kt`: Modell, Einlesen, Skala und Zahlformat, Zwischenspeicher,
  Ablauf „Server, sonst letzter Stand“. `ui/MhDiagramm.kt`: Balken, Kurve,
  Ring, Legende, Hinweis beim Antippen, Werte als Tabelle. Beide Dateien
  kommen unverändert aus dem Guide-Bausatz (`native/android`).
- **Ohne Verbindung** erscheint die zuletzt geladene Antwort des Zeitraums mit
  „Stand: …“; gibt es keine, ein Satz statt leerer Diagramme.
- **Demo-Modus:** fest mitgelieferte Beispielantwort
  (`assets/verlauf/wickel-*.json`, erfundene Zahlen), als Beispiel
  gekennzeichnet. Die App rechnet auch dort nichts selbst.
- Die Uhr-App hat keinen Verlauf.

## Watch-Protokoll (Data-Layer-API)

Die Uhr sendet `MessageClient.sendRequest` an den Pfad `/wickel/request`;
`WearRequestService` antwortet. JSON, UTF-8, gleiche Hülle wie bei den
Schwester-Apps:

```
Anfrage:  {"action": "...", "arguments": { ... }}
Antwort:  {"ok": true, "data": { ... }}  bzw.  {"ok": false, "error": "..."}
```

Aktionen: `getDashboard` (`today_total`, `stoffwindel_enabled`,
`toepfchen_enabled`, `last_type`/`last_time`/`last_stoffwindel`/
`last_toepfchen`), `createEntry`
(`{"typ": "urin", "stoffwindel": false, "toepfchen": false}`), `undoLast`.
Die Töpfchen-Felder kamen mit 2.3.0 dazu; fehlen sie (ältere App auf der
anderen Seite), heißt das „nein“. Die Uhr hat
**keine eigene Datenquelle** — alles läuft über die auf dem Telefon
gewählte Quelle. Sie spiegelt das letzte Dashboard lokal und bietet die
drei Typen als Ein-Tipp-Kacheln an (+ Umschalter „Stoffwindel“ und
„Töpfchen“, wenn die jeweilige Funktion am Telefon aktiviert ist; auf der
Uhr gilt die Wahl für einen Eintrag). Das Telefon meldet die Capability
`wickel_phone_app` (res/values/wear.xml).

## REST-API & Datenmodell

Basis-URL konfiguriert der Nutzer in den Einstellungen; alle Endpunkte
liegen unter `<Basis-URL>api.php`. Alle Antworten JSON.

| Endpunkt | Zweck |
|---|---|
| `POST api.php?action=wickeln` | Eintrag anlegen: `{"typ": "urin", "stoffwindel": false}` (Typen: urin, stuhlgang, beides; Server stempelt die Zeit selbst). Töpfchen-Eintrag: zusätzlich `"toepfchen": true` – die App sendet das Feld nur dann. Beide Merkmale zugleich lehnt der Server mit 400 ab |
| `GET api.php?action=stats` | Statistik je Zeitraum (today, week, threeWeeks, month) mit total + Prozentanteilen je Typ, `stoffwindelPct` und `toepfchenPct`, plus `last` (mit `stoffwindel`, `toepfchen`). Fehlende Felder gelten als 0 bzw. nein |
| `GET api.php?action=verlauf&zeitraum=7t\|30t\|6m\|1j` | Fertig gerechnete Antwort für die Ansicht „Verlauf“ (Verlauf-Vertrag Version 1): Achse, Kennzahlen, Diagramme |
| `GET api.php?action=last` | letzter Eintrag |
| `GET api.php?action=heute` | Anzahl heute |
| `POST api.php?action=undo_last` | letzten Eintrag löschen (404 = keiner vorhanden) |
| `POST api.php?action=undo` | Eintrag nach ID löschen: `{"id": 42}` |

Lokale Tabelle: `entries(id, type, time, stoffwindel, toepfchen)`.

Die App nutzt davon nur `stats`, `wickeln`, `undo_last` und `verlauf`; `last`, `heute` und `undo` sind für
andere Programme da (z. B. Home Assistant).

### Eigenen Server einrichten

Die Server-Seite gehört nicht zu diesem Repo. Wer einen eigenen Server betreiben will, braucht HTTPS, PHP und
MariaDB/MySQL, diese Tabelle und eine `api.php`, die die Aufrufe oben beantwortet und den Header `X-API-Key`
prüft (sonst `401`). Dieselbe Anleitung steht in der App unter Einstellungen → „Aufbau API“ und
„Aufbau Datenbank“.

```sql
CREATE TABLE entries (
  id INT AUTO_INCREMENT PRIMARY KEY,
  type VARCHAR(20) NOT NULL,                        -- urin, stuhlgang, beides
  time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP, -- UTC
  stoffwindel TINYINT(1) NOT NULL DEFAULT 0,
  toepfchen TINYINT(1) NOT NULL DEFAULT 0           -- nie zugleich mit stoffwindel
) CHARACTER SET utf8mb4;
```

### Stoffwindel und Töpfchen

Beide Funktionen werden in den Einstellungen je Gerät eingeschaltet
(Standard aus) und zeigen dann auf der Startseite je eine Umschaltfläche für
den nächsten Eintrag. **Ein Eintrag ist entweder Stoffwindel oder Töpfchen,
nie beides:** Wer die eine auf „Ja“ stellt, stellt die andere auf „Nein“
(`Zusatzwahl` in `Models.kt`); beide dürfen auf „Nein“ stehen, „Ja“ bleibt
stehen, bis man es zurückstellt. Dieselbe Regel gilt im lokalen Modus
(Eintrag mit beiden Merkmalen wird abgelehnt), in der lokalen Sicherung
(Feld `toepfchen`, 0/1; fehlt es in einer älteren Sicherung, gilt 0) und in
der Offline-Warteschlange. Im Verlauf liefert der Server bei vorhandenen
Töpfchen-Einträgen ein zusätzliches Diagramm „Töpfchen pro Tag“; die App
zeichnet es ohne eigene Logik.

## Design-System „Minze & Honig“ 2.0

Quelle der Wahrheit im Code: `app/…/ui/MhTheme.kt` (Rollen hell/dunkel,
Figtree-Typo, Radien, Abstände) und `app/…/ui/MhBausteine.kt` (Kopf,
Buttons, Listen, Hinweise …) aus dem Bausatz des Design-Guides, dazu
`app/…/ui/WickelBausteine.kt` (Eintragszeilen, Typ-Punkte, Schalter).
Die Uhr nutzt `wear/…/ui/MhTheme.kt` (nur die Dunkel-Rollen, Figtree).
Komponenten benutzen nur Rollen (`Mh.farben.*`), nie Skalenwerte.

Kernregeln: Farbe ist Signal, keine Fläche; eine Hauptaktion je Ansicht;
Haarlinien statt Karten mit Schatten; Figtree nur 400/500/600; eigene
Liniensymbole (`res/drawable/ic_mh_*.xml`) statt Emojis und Material-Icons;
Dunkelmodus mit Grund `#1F2221`, Flächen `#262A28`, Linien `#343A36`.

**Wickel-Typen (wie auf der Webseite):** Urin = `data2` (Honig),
Urin + Stuhlgang = halb Honig, halb Minze (Balken `data1`),
Nur Stuhlgang = `data3` (Flieder) – immer als Punkt bzw. 4-dp-Balken
neben Text oder Zahl.

Schrift: Figtree (SIL OFL), Lizenz in `licenses/Figtree-OFL.txt` und in den
App-Assets (`OFL_FIGTREE.txt`).

## Sicherheit / was nie ins Repo darf

`key.properties`, `*.jks`, Play-Service-Account-JSON, API-Keys,
Server-URLs von Nutzern. Die `.gitignore` deckt das ab — bei neuen
Secrets zuerst dort eintragen, dann anlegen.
