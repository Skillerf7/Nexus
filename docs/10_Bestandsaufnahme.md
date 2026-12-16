# NEXUS – Bestandsaufnahme (Arbeitspaket A)

Stand: 2026-11-28 · Grundlage: `Nexus-main.zip` (128 Dateien, ca. 7.250 Zeilen Text/Code), Version `0.4.0-agent-core`.
In diesem Arbeitsschritt wurde **keine Projektdatei außer diesem Bericht verändert**.

## 0. Prüfstatus (ehrlich)

| Prüfung | Ergebnis |
|---|---|
| Kotlin kompiliert | **nicht geprüft** – kein Android SDK, Zugriff auf dl.google.com und services.gradle.org gesperrt |
| Unit-Tests (76 `@Test` in `:intelligence`) | **nicht ausgeführt** (Build nicht möglich) |
| APK gebaut | **nein** |
| Auf Gerät getestet | **nein** |

Alle Aussagen unten stammen aus dem Lesen des Quellcodes. Auch die Vorgängerversion (`docs/09_Agent_Core.md`) wurde laut eigener Angabe ohne Compiler geschrieben: **Der Stand 0.4.0 ist vermutlich nie kompiliert worden.** Maßgeblich ist der GitHub-Workflow `.github/workflows/build.yml`.

## 1. Module (15, alle in `settings.gradle.kts`)

| Modul | Inhalt | Status |
|---|---|---|
| app | MainActivity, NexusApplication (manuelles DI), Navigation, 7 Compose-Screens | vorhanden |
| core | `NexusLogger` (Timber), `NexusResult` | vorhanden |
| ui | Compose-Theme (Farben, Typo) | vorhanden |
| database | Room v3, 11 Entities, 5 DAOs, Migration 2→3 | vorhanden |
| settings | DataStore (Dark Theme, Akzent, Erststart, Modellwahl) | vorhanden |
| device | `DeviceInfoProvider` (Akku, RAM, Speicher, Sensoren) | vorhanden |
| knowledge | `NoteRepository` | vorhanden |
| projects | `ProjectRepository` | vorhanden |
| network | `NetworkDiagnostics` (Status, WLAN, Ping) | vorhanden |
| intelligence | Agent Core, Tools, Room-Protokoll, Tests | vorhanden |
| localai | `LocalAiEngine`-Interface + `NoOpLocalAiEngine` | nur Interface |
| automation, files, plugins, security | **nur leeres Manifest + build.gradle.kts, kein Kotlin-Code** | leer |

Build-Konfiguration: AGP 8.7.2, Kotlin 2.0.21, KSP 2.0.21-1.0.25, Compose BOM 2024.10.01, Room 2.6.1, minSdk 33, compileSdk/targetSdk 35, JDK 17, Gradle 8.9 laut Wrapper.

## 2. Funktionsstatus

### FUNKTIONIERT (nach Code-Lektüre implementiert; Kompilierung ungeprüft)
- Geräteinfos (Akku, RAM, Speicher, Info) über echte Android-APIs
- Notizen: anlegen, bearbeiten, löschen, suchen (Room)
- Projekte und Aufgaben: anlegen, abhaken, Fortschritt
- Network Lab: Status, WLAN-Infos, Ping
- Einstellungen: Dark-Theme-Schalter wirkt (MainActivity liest DataStore)
- Agent Core: Memory → IntentRecognizer → Planner → PlanValidator → ExecutionEngine → ToolRouter → Tools → ResponseComposer
  - ToolRouter prüft Tool, Aktion, unbekannte und fehlende Parameter; Exceptions werden zu `ToolResult.Failure`
  - ExecutionEngine: Status je Schritt, Abhängigkeiten (abhängige Schritte werden übersprungen), Cancel-Handling, Bestätigungspflicht für `DESTRUCTIVE`, ein Schritt gilt nur bei `Success` als erfolgreich
  - Protokoll in Room (`agent_tasks`, `agent_task_steps`, `agent_execution_logs`) über `RoomExecutionRecorder`
  - Rückfragen bei fehlenden Parametern, Abbruchwörter
  - Tools: `device`, `notes`, `projects`, `help`

### TEILWEISE IMPLEMENTIERT
- **Intent Recognition**: nur Wortlisten/Regex (`RuleBasedIntentRecognizer`, 255 Zeilen). Kein Verständnis über feste Vokabeln hinaus; `IntentSource.LLM` ist nur vorbereitet.
- **Task Planner**: nur feste Vorlagen (`RuleBasedPlanner`). **Es gibt keinen Datenfluss zwischen Schritten** (`PlanStep.call.params` ist statisch, ein Schritt kann das Ergebnis des vorigen nicht als Eingabe nutzen). Das Beispiel „Hamm → Köln, Wetter, Kleidung“ lässt sich damit nicht abbilden.
- **ExecutionEngine**: kein Timeout pro Schritt, keine Wiederholung, kein Nutzer-Abbruch-Handle außer Coroutine-Cancel.
- **Assistant-UI** (`AssistantScreen`): Chat mit Live-Schrittstatus über `ExecutionListener`. Kein Mikrofon, keine Wellenform, keine Sprachausgabe.
- **Datenbank**: Agent-Tabellen existieren. `database/schemas/` fehlt (wird erst beim ersten Build erzeugt), daher ist die Migration 2→3 nicht gegen ein echtes Schema validiert.
- **Navigation**: Die Routen `AUTOMATION` und `FILES` zeigen nur einen `PlaceholderScreen` („Wird in Phase 6/7 implementiert“). Das sind reine Oberflächen ohne Funktion.

### NICHT IMPLEMENTIERT
- Lokale KI: `NoOpLocalAiEngine` meldet ehrlich „kein Backend“. Keine Inferenz, kein Modell, keine Modellverwaltung.
- Bildverarbeitung / Visual Recognition
- Brave-Launcher, AccessibilityService, Browser-Recherche, Live Action Interface für den Browser
- Systemassistent (`VoiceInteractionService`, `ROLE_ASSISTANT`), Sprachaufnahme, Sprachausgabe
- Wetter, Standort, Wetterbriefing (Manifest enthält nur INTERNET, ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE)
- Kleiderdatenbank, Outfit-Engine
- Externe Agenten / Multi-Agenten-Schnittstelle
- Neue Entities (WeatherSnapshots, SavedLocations, TravelPlans, ClothingItems, ClothingImages, OutfitCombinations, ResearchSessions, ResearchSources). Vorhanden sind nur AgentTasks/-Steps/-Logs.
- Automation, Files, Plugins, Security (leere Module)
- Berechtigungsübersicht in der UI
- `FUTURE_FEATURES` im Planner meldet Wetter, Websuche und Outfit bereits ehrlich als „noch nicht eingebaut“

## 3. Probleme, Risiken, Architekturkonflikte

| # | Schwere | Problem |
|---|---|---|
| 1 | hoch | **Kein Build nachgewiesen.** Der Stand 0.4.0 wurde ohne Compiler geschrieben; Compilerfehler sind wahrscheinlich, aber unbekannt. |
| 2 | hoch | `gradle/wrapper/gradle-wrapper.jar` fehlt (nur `.properties` vorhanden). Der Workflow erzeugt es als Fallback; lokal geht `./gradlew` nicht. |
| 3 | mittel | Pläne haben keinen Datenfluss zwischen Schritten (siehe oben). Für Wetter→Kleidung-Ketten ist eine Erweiterung von `PlanStep`/`ToolCall` nötig (z. B. Referenzen auf Vorergebnisse). Das ist eine kompatible Erweiterung, kein Architekturwechsel. |
| 4 | mittel | `RuleEngine.kt` ist toter Legacy-Code (`execute` liefert nur Strings wie `"BATTERY_QUERY"`), wird laut Doku nicht mehr benutzt. Entfernen erst nach Prüfung auf Referenzen. |
| 5 | mittel | `intelligence` hängt direkt von `device`, `knowledge`, `projects` ab. Das ist akzeptabel, solange der Zugriff nur über `Tool` läuft. Neue Tools sollten dieselbe Regel einhalten. |
| 6 | mittel | `NexusApplication` loggt „Phase 1 Foundation“ (veraltet); `localAi = NoOpLocalAiEngine()` ist fest verdrahtet. |
| 7 | niedrig | `android:allowBackup="true"` – für eine App mit privaten Notizen/Kleiderbildern später überdenken. |
| 8 | niedrig | `fallbackToDestructiveMigrationFrom(1)` ist die einzige destruktive Stelle (begründet dokumentiert). |
| 9 | niedrig | Doku zählt „Version 3“; `README` sagt „Android 13+“ (minSdk 33 stimmt). Zielgerät laut Profil: Android 16. |
| 10 | info | CI-Workflow baut `:app`, testet nur `:intelligence`, prüft `automation`/`files`/`plugins` separat. `security` fehlt in dieser Prüfung. |

## 4. Erweiterungspunkte (bestehende Architektur bleibt)

- **Neue Funktionen = neue `Tool`-Implementierungen** (`id`, `actions`, `execute`), registriert in `NexusApplication.buildAgent()`. Der Router bleibt der einzige Zugang.
- **LLM später**: `CompositeIntentRecognizer` und `CompositePlanner` existieren bereits; `LocalAiEngine` ist das Interface für ein echtes Backend.
- **Datenbank**: neue Entities → `version = 4`, `MIGRATION_3_4` in `NexusMigrations.ALL`, additive `CREATE TABLE`.
- **Neue Module** (`security`, `automation`, `files` sind bereits angelegt) nehmen Browser-/Wetter-/Kleidungs-Code auf; `network` ist für Wetter-HTTP naheliegend.

## 5. Empfohlene Reihenfolge

1. **Build zuerst sichern**: Workflow auf GitHub laufen lassen, Compilerfehler und Testergebnisse des Ist-Stands beheben. Ohne das ist jede Erweiterung blind.
2. **B – Agent Core**: Datenfluss zwischen Plan-Schritten, Timeout/Abbruch, bessere Intent-Erkennung.
3. **E – LifeContext**: Wetter über Open-Meteo (kostenlos, ohne API-Schlüssel; Nutzungsbedingungen vor Einbau prüfen), `WeatherTool`, `SavedLocations`, `WeatherSnapshots`, Migration 3→4.
4. **F – Kleidung**: Kleiderkatalog (manuell erfassbar, Bild optional), Outfit-Regeln mit ausgewiesenen Unsicherheiten; lokale Bildanalyse erst nach Wahl eines Modells.
5. **D – Browser Agent**: `BrowserLauncher` (Intent, Brave-Paket `com.brave.browser`), danach AccessibilityService mit ausdrücklicher Aktivierung.
6. **C – Systemassistent**: `VoiceInteractionService`/`ROLE_ASSISTANT`; Samsung-Seitentaste ist herstellerabhängig und nur prüfbar, nicht zusagbar.
7. **Lokale KI**: llama.cpp/LiteRT-Anbindung hinter `LocalAiEngine`, nach Test auf dem S22+.

## 6. Nicht umsetzbar oder eingeschränkt (Vorab-Einschätzung)

- Aufruf über die Samsung-Seitentaste: auf One UI nur über die Systemeinstellung „Digitaler Assistent“ möglich, nicht programmatisch erzwingbar.
- „Hey NEXUS“-Aktivierungswort: braucht dauerhaft laufendes Mikrofon (Foreground-Service, Akku, Datenschutz); erst später und nur opt-in.
- Browser-Steuerung per AccessibilityService: hängt von der Zugänglichkeitsstruktur der Webseiten ab; Captchas/Logins werden bewusst nicht bedient.
- Vollständige Bildbewertung von Wärmeleistung/Winddichtigkeit aus Fotos: nicht seriös möglich, nur Angaben des Nutzers oder gekennzeichnete Schätzung.
