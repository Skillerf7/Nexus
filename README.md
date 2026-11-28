# NEXUS – Personal Intelligence & Device Control Platform

**Version 0.4.0-agent-core** · 2026-11-28

Lokale, modulare Android-Plattform (Kotlin + Jetpack Compose).  
Kein Cloud-KI-Zwang. Zielgerät: Samsung Galaxy S22+ (Android 13+).

## Implementierte Funktionen

| Bereich | Funktionen |
|---------|------------|
| **Dashboard** | Live Akku, RAM, Speicher + offene Tasks + letzte Notizen |
| **Assistant** | Agent Core: Intent Recognition → Planner → Tool Router → Execution Engine; Tools für Gerät, Notizen, Projekte; Rückfragen, Abbrechen, Protokoll (siehe `docs/09_Agent_Core.md`) |
| **Device** | Gerät, Akku, RAM, Speicher, Sensorliste (echte APIs) |
| **Knowledge** | Notizen erstellen, bearbeiten, löschen |
| **Projects** | Projekte + Aufgaben anlegen, abhaken, Fortschritt berechnen |
| **Network Lab** | Verbindungsstatus, WiFi-Infos, Ping |
| **Settings** | Dark Theme, Datenschutz-Hinweis, Version |
| **Architektur** | 15 Module, Room, DataStore, Agent Core, LocalAiEngine-Interface (nur NoOp, keine echte KI) |

## Module

`app` · `core` · `ui` · `database` · `settings` · `device` · `knowledge` · `projects`  
`automation` · `files` · `network` · `intelligence` · `localai` · `security` · `plugins`

## Bauen

1. Android Studio öffnen → Ordner `NEXUS`
2. Gradle Sync
3. API 33+ Emulator oder Gerät → Run

```bash
./gradlew :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`

## Noch ausstehend (laut Pflichtenheft)

- Echtes lokales LLM (Phase 4) – Interface ist vorbereitet
- Visueller Automation-Workflow-Editor
- File-Intelligence (Duplikate, Hash, Dokumentanalyse)
- Sensor-Live-Streams
- Backup/Restore, Plugin-System, vollständige Security-Oberfläche

Alles bleibt lokal. Keine simulierten Messwerte. Keine Fake-KI.
