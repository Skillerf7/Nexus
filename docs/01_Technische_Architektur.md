# NEXUS – Technische Architektur

**Version:** 1.0  
**Datum:** 2026-11-28  
**Zielgerät:** Samsung Galaxy S22+ (Android 13+)  
**Sprache:** Kotlin  
**UI:** Jetpack Compose + Material 3  

---

## 1. Architektur-Prinzipien

| Prinzip | Umsetzung |
|---------|-----------|
| **Lokal-first** | Alle Kernfunktionen (KI, Daten, Automatisierung) funktionieren ohne Internet |
| **Modularität** | Klare Modulgrenzen, Kommunikation nur über definierte Interfaces / Events |
| **Ressourcenbewusstsein** | Optimiert für 8 GB RAM, begrenztes thermisches Budget |
| **Clean Architecture** | Domain → Data → Presentation, MVVM + UseCases |
| **Fail-safe** | Fehlendes KI-Modell oder fehlende Berechtigungen dürfen die App nicht abstürzen lassen |
| **Transparenz** | Benutzer sieht jederzeit, was gespeichert/analysiert wird |

---

## 2. Schichten-Architektur

```
┌─────────────────────────────────────────────────────────────┐
│                    Presentation Layer                        │
│  (Jetpack Compose UI + ViewModels + Navigation)             │
├─────────────────────────────────────────────────────────────┤
│                    Domain Layer                              │
│  (UseCases, Domain Models, Repository Interfaces)           │
├─────────────────────────────────────────────────────────────┤
│                    Data Layer                                │
│  (Room, DataStore, File System, Local AI Engine, Network)   │
├─────────────────────────────────────────────────────────────┤
│                    Platform Layer                            │
│  (Android System Services, Sensors, WorkManager, Keystore)  │
└─────────────────────────────────────────────────────────────┘
```

### Modul-Kommunikation

- **Interfaces** pro Modul (z. B. `DeviceInfoProvider`, `NoteRepository`, `AiRouter`)
- **Event-Bus** (intern, über Kotlin Flow / SharedFlow) für lose Kopplung
- Keine direkten Modul-zu-Modul-Abhängigkeiten außer über `nexus-core`

---

## 3. Modul-Übersicht (Phase 1 Fokus)

| Modul | Verantwortung | Phase |
|-------|---------------|-------|
| `nexus-app` | Application-Entry, DI, Navigation Host | 1 |
| `nexus-core` | Gemeinsame Utils, Result-Typen, Logger, Events | 1 |
| `nexus-ui` | Designsystem, Theme, wiederverwendbare Composables | 1 |
| `nexus-database` | Room-Entities, DAOs, Migrations | 1 |
| `nexus-settings` | DataStore-basierte Einstellungen | 1 |
| `nexus-device-control` | Geräteinfos, Akku, RAM, Speicher, Sensoren | 2 |
| `nexus-intelligence` | Regel-Engine + KI-Router | 4 |
| `nexus-local-ai` | Modellverwaltung + Inferenz (LiteRT / llama.cpp etc.) | 4 |
| `nexus-knowledge` | Notizen, Tags, Suche | 3 |
| `nexus-project-manager` | Projekte, Tasks, Fortschritt | 5 |
| `nexus-automation` | Workflows, Trigger, Aktionen | 6 |
| `nexus-file-intelligence` | Dateiindex, Duplikate, Metadaten | 7 |
| `nexus-network-lab` | WLAN, Latenz, DNS-Diagnose | 7 |
| `nexus-plugin-system` | Plugin-Registry (intern zuerst) | 8 |
| `nexus-security` | Keystore, Verschlüsselung, Berechtigungen | 1+ |

---

## 4. Dependency Injection

- **Hilt** (empfohlen) oder manuelle Factory + CompositionLocal für Phase 1
- Alle Module stellen klare Interfaces bereit
- ViewModels erhalten UseCases / Repositories über Constructor Injection

---

## 5. Threading & Asynchronität

- Kotlin Coroutines + Flow überall
- `Dispatchers.IO` für DB, Datei, Netzwerk
- `Dispatchers.Default` für CPU-intensive Arbeit (später KI)
- Hauptthread nur für UI
- WorkManager für verzögerte / wiederkehrende Hintergrundaufgaben

---

## 6. Fehlerbehandlung

- Einheitlicher `NexusResult<T>` (Success / Error / Loading)
- Alle Fehler werden geloggt (Timber oder eigener Logger)
- Benutzerfreundliche Fehlermeldungen in der UI
- Keine stillen Fehler

---

## 7. Sicherheit (Grundlage Phase 1)

- Android Keystore für sensible Schlüssel
- Keine Hardcoded Secrets
- Klar getrennte Berechtigungsanfragen
- Daten bleiben lokal, solange der Benutzer nichts anderes aktiviert

---

*Dieses Dokument ist die verbindliche Architektur-Grundlage für alle weiteren Phasen.*
