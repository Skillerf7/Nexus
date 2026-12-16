# NEXUS – Agent Core (Arbeitspaket B) und Vorarbeiten

Stand: 2026-11-28 · Version 0.4.0-agent-core

## Wichtiger Vorbehalt zum Prüfstatus

Dieser Stand wurde **ohne Compiler, Gradle und Android SDK** geschrieben und nur durch Lesen,
Gegenlesen und eine Python-Simulation der Erkennungsregeln geprüft.

| Prüfung | Status |
|---|---|
| Kotlin kompiliert | **nicht ausgeführt** |
| Unit-Tests laufen | **nicht ausgeführt** (Tests sind geschrieben, siehe unten) |
| Room-Migration 2→3 gegen echtes Schema | **nicht ausgeführt** |
| App auf dem Gerät | **nicht getestet** |

Maßgeblich ist der GitHub-Workflow. Er führt jetzt zusätzlich
`:intelligence:testDebugUnitTest` aus und lädt die Testergebnisse als Artefakt hoch.

## 1. Vorarbeiten

| # | Änderung | Datei(en) |
|---|---|---|
| 1 | Echte Migrationen. `fallbackToDestructiveMigration()` entfernt. Neue `MIGRATION_2_3`. Verbleibend: `fallbackToDestructiveMigrationFrom(1)`, da das v1-Schema unbekannt ist | `database/Migrations.kt`, `NexusDatabase.kt` |
| 2 | Knowledge und Network Lab erreichbar: zwei Buttons im Dashboard | `DashboardScreen.kt`, `NexusNavHost.kt` |
| 3 | Dark-Theme-Schalter wirkt: `MainActivity` liest `SettingsRepository.darkTheme` statt fest `true` | `MainActivity.kt` |
| 4 | `RuleEngine`: "Programm" löste RAM aus, jetzt Wortgrenzen und RAM-Prüfung zuerst. Klasse bleibt als Legacy bestehen, wird nicht mehr benutzt | `RuleEngine.kt` |
| 5 | Dashboard: Flows werden nur einmal erzeugt (`remember`) | `DashboardScreen.kt` |

Hinweis zum Light-Theme: Es existiert, ist aber nicht überarbeitet worden.

## 2. Architektur des Agent Core

Paket `com.nexus.intelligence.agent`, keine UI- und keine Android-Framework-Abhängigkeit.

```
Eingabe
  -> AgentMemory            (Kontext, offene Rückfrage)
  -> IntentRecognizer       (Absichten + Parameter)
  -> Planner                (Plan aus Schritten)
  -> PlanValidator          (prüft JEDEN Plan, egal von wem)
  -> ExecutionEngine        (Reihenfolge, Abhängigkeiten, Abbruch, Bestätigung)
  -> ToolRouter             (einziger Zugang zu den Modulen)
  -> Tool (Device | Notes | Projects | Help)
  -> ResponseComposer       (verständlicher deutscher Text)
  -> AgentMemory
```

| Komponente | Datei | Aufgabe |
|---|---|---|
| Datentypen | `AgentModels.kt` | Intent, ConversationTurn, PendingInput, AgentContext, AgentResponse |
| Tool-Schicht | `Tool.kt` | Tool, ToolActionSpec, ParamSpec, ToolCall, ToolResult, FailureKind, ToolRegistry, ToolRouter |
| Intent Recognition | `IntentRecognizer.kt`, `RuleBasedIntentRecognizer.kt` | Schnittstelle, Composite, regelbasierte Wortlisten-Erkennung |
| Planner | `Planner.kt`, `RuleBasedPlanner.kt` | Schnittstelle, Composite, PlanValidator, Vorlagen-Planner |
| Execution Engine | `ExecutionEngine.kt` | Schrittstatus, Abhängigkeiten, Abbruch, Bestätigung, Listener |
| Memory | `AgentMemory.kt` | InMemoryAgentMemory, PersistentAgentMemory (Room `conversations`/`messages`) |
| Antworttext | `ResponseComposer.kt` | Erfolg, Fehler, fehlende Berechtigung, nicht verfügbar |
| Zentrale | `AgentCore.kt` | Verbindet alles, Rückfragen, Abbruch einer Rückfrage |
| Tools | `tools/DeviceTool.kt`, `NotesTool.kt`, `ProjectsTool.kt`, `HelpTool.kt` | rufen DeviceInfoProvider, NoteRepository, ProjectRepository auf |
| Protokoll | `persistence/RoomExecutionRecorder.kt` | schreibt Aufträge, Schritte, Logzeilen in Room |

Verdrahtung: `NexusApplication.buildAgent()`. Der Assistant-Screen kennt nur `AgentCore.handle()`.

### Erkannte Absichten

`device.battery`, `device.memory`, `device.storage`, `device.info`, `notes.list`, `notes.create`,
`notes.search`, `projects.list`, `projects.create`, `projects.create_with_task`, `tasks.open`,
`tasks.add`, `agent.help`. Mehrere Absichten pro Satz sind möglich ("Akku und Speicher").

Erkannt, aber **nicht gebaut** (ehrliche Meldung statt Fake-Antwort): `weather.forecast`,
`web.search`, `outfit.recommend`.

### Fehlerbehandlung

| Situation | Verhalten |
|---|---|
| Parameter fehlt | Rückfrage, nächste Eingabe füllt den Parameter, "abbrechen" bricht ab |
| Funktion nicht gebaut | `UNSUPPORTED` mit Hinweis auf das geplante Arbeitspaket |
| Tool nicht registriert / Aktion unbekannt | `FailureKind.UNAVAILABLE` |
| `SecurityException` im Tool | `FailureKind.PERMISSION_MISSING` mit Namen der Berechtigung |
| Sonstige Exception im Tool | `FailureKind.EXECUTION_ERROR`, Text wird angezeigt |
| Abhängiger Schritt, Vorgänger fehlgeschlagen | `SKIPPED`, wird nie ausgeführt |
| Aktion mit Risiko `DESTRUCTIVE` | läuft nur nach Bestätigung (aktuell gibt es keine solche Aktion) |
| Abbruch durch Benutzer | Schritte `CANCELLED`, Bericht an Listener/Protokoll, dann Weiterwurf |
| Plan ungültig | wird nicht ausgeführt, `AgentResponse.Kind.ERROR` |

## 3. Lokales LLM: wie es später ohne Umbau eingehängt wird

Es ist **kein LLM eingebaut**. `NoOpLocalAiEngine` meldet `EngineStatus.NoBackend` und der Agent
sagt das dem Benutzer auch so.

`LocalAiEngine` wurde nur **abwärtskompatibel** erweitert: neue Methode `status()` mit
Standardimplementierung und `sealed interface EngineStatus` (NoBackend, NoModelLoaded, Ready, Failed).
Bestehende Methoden blieben unverändert.

Einhängepunkte (alle bereits vorhanden):

1. **Intent Recognition:** `LlmIntentRecognizer : IntentRecognizer` schreiben, `Intent.source = LLM`,
   in `CompositeIntentRecognizer(listOf(RuleBased…, LlmIntentRecognizer(engine)))` eintragen.
   Die Regeln bleiben der schnelle, zuverlässige Pfad.
2. **Planner:** `LlmPlanner : Planner` schreiben (liefert denselben `Plan`-Typ, `origin = LLM`),
   in `CompositePlanner` hinter `RuleBasedPlanner` stellen. Der Prompt kann direkt aus
   `ToolRegistry.all()` (Namen, Beschreibungen, Parameter) erzeugt werden.
3. **Sicherheit:** Jeder Plan geht in `AgentCore` durch `PlanValidator`. Erfundene Tools, Aktionen
   oder Parameter werden abgelehnt (Test `invalid_plan_from_any_planner_is_never_executed`).
   `DESTRUCTIVE`-Aktionen brauchen weiterhin eine Bestätigung.
4. **Verdrahtung:** nur `NexusApplication.buildAgent()` ändern. Engine, Router, Tools, Memory,
   UI und Datenbank bleiben unverändert.

Noch offen (bewusst nicht vorweggenommen): Prompt-Format, Parsen der LLM-Ausgabe, Backend
(llama.cpp / LiteRT), Modelldateien, Gerätetest. Ob ein LLM auf dem S22+ nutzbar schnell läuft,
ist ungeprüft.

## 4. Datenbank

Version 2 → 3, `NexusMigrations.MIGRATION_2_3`, bestehende Tabellen bleiben unberührt:

- `agent_tasks` (Auftrag: Eingabe, Ziel, Quelle, Status, Zeiten)
- `agent_task_steps` (Schritt: Tool, Aktion, Parameter als JSON, Status, Ergebnistext, Fehlerart; FK auf `agent_tasks`, CASCADE)
- `agent_execution_logs` (Logzeile mit Level; FK auf `agent_tasks`, CASCADE)

Die SQL-Statements wurden von Hand passend zu den Entities geschrieben. Room prüft sie beim
Öffnen der Datenbank; eine Abweichung würde als `IllegalStateException` beim Start sichtbar.
**Nicht auf einem Gerät verifiziert.** Nach dem ersten erfolgreichen Build
`database/schemas/3.json` einchecken.

Ein Migrationstest (`MigrationTestHelper`, androidTest) wurde **nicht** geschrieben, weil das
exportierte `2.json` fehlt.

## 5. Tests

Pfad: `intelligence/src/test/java/com/nexus/intelligence/agent/` (JUnit 4, kotlinx-coroutines-test).

| Datei | Prüft |
|---|---|
| `RuleBasedIntentRecognizerTest` | Erkennung, Parameter, keine Teilstring-Fehltreffer, Mehrfachabsichten, unbekannte Eingaben |
| `PlannerTest` | Planerzeugung, Abhängigkeiten, Rückfragen, nicht gebaute Funktionen, `PlanValidator` |
| `ToolRouterTest` | Routing, Parameterprüfung, Exceptions, Berechtigungen, Abbruch wird nicht verschluckt |
| `ExecutionEngineTest` | Reihenfolge, Überspringen, Fehlerstatus, Bestätigung, Listener, Abbruch |
| `AgentCoreTest` | Gesamtablauf mit Fake-Tools, Rückfrage-Dialog, ehrliche Meldungen, ungültiger Plan |

Die Tests benutzen `FakeTool`-Attrappen. **Nicht getestet** sind daher die echten
Implementierungen `DeviceTool`, `NotesTool`, `ProjectsTool`, `PersistentAgentMemory`,
`RoomExecutionRecorder` und die Compose-Oberfläche.

## 6. Bekannte Grenzen

- Erkennung nur für die oben genannten Satzmuster; freie Formulierungen werden nicht verstanden (dafür ist später das LLM da).
- Projektnamen für `tasks.add` müssen exakt oder eindeutig als Teiltreffer passen.
- Notizen/Projekte/Aufgaben können per Assistant angelegt und gelesen, **nicht gelöscht** werden.
- Eine Rückfrage wird durch einen Satz, der wie ein neuer Befehl klingt, ersetzt.
- Nur der Intelligence-Test-Task läuft im Workflow; andere Module haben keine Tests.
- Light-Theme ist nicht überarbeitet.

## 7. Geänderte und neue Dateien

Neu: `database/.../Migrations.kt`, `entity/AgentEntities.kt`, `dao/AgentTaskDao.kt`,
`intelligence/.../agent/*` (10 Dateien), `intelligence/.../tools/*` (5 Dateien),
`intelligence/.../persistence/RoomExecutionRecorder.kt`, `intelligence/src/test/.../agent/*` (6 Dateien),
`docs/09_Agent_Core.md`.

Geändert: `NexusDatabase.kt`, `LocalAiEngine.kt`, `RuleEngine.kt`, `intelligence/build.gradle.kts`,
`gradle/libs.versions.toml`, `NexusApplication.kt`, `MainActivity.kt`, `AssistantScreen.kt`,
`DashboardScreen.kt`, `NexusNavHost.kt`, `.github/workflows/build.yml`, `app/build.gradle.kts`
(Version 0.4.0-agent-core, versionCode 2), `README.md`, `docs/05_Datenbankschema.md`.
