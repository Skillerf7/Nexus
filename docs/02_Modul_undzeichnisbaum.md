# NEXUS – Modul- und Verzeichnisbaum

## Empfohlene Gradle-Modulstruktur (Multi-Module)

```
NEXUS/
├── settings.gradle.kts
├── build.gradle.kts                          # Root
├── gradle/
│   └── libs.versions.toml                    # Version Catalog
├── gradle.properties
├── local.properties                          # (nicht committen)
│
├── app/                                      # nexus-app
│   ├── build.gradle.kts
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/nexus/app/
│       │   ├── NexusApplication.kt
│       │   ├── MainActivity.kt
│       │   ├── navigation/
│       │   │   ├── NexusNavHost.kt
│       │   │   └── Routes.kt
│       │   └── di/                           # Hilt/App Module
│       └── res/
│
├── core/                                     # nexus-core
│   ├── build.gradle.kts
│   └── src/main/java/com/nexus/core/
│       ├── result/NexusResult.kt
│       ├── logging/NexusLogger.kt
│       ├── events/NexusEventBus.kt
│       ├── util/
│       └── domain/
│
├── ui/                                       # nexus-ui
│   ├── build.gradle.kts
│   └── src/main/java/com/nexus/ui/
│       ├── theme/
│       │   ├── Color.kt
│       │   ├── Type.kt
│       │   ├── Theme.kt
│       │   └── Shape.kt
│       ├── components/                       # wiederverwendbare Composables
│       └── icons/
│
├── database/                                 # nexus-database
│   ├── build.gradle.kts
│   └── src/main/java/com/nexus/database/
│       ├── NexusDatabase.kt
│       ├── entity/
│       ├── dao/
│       ├── converter/
│       └── migration/
│
├── settings/                                 # nexus-settings
│   ├── build.gradle.kts
│   └── src/main/java/com/nexus/settings/
│       ├── SettingsRepository.kt
│       └── SettingsKeys.kt
│
├── device/                                   # nexus-device-control (Phase 2)
│   └── ...
│
├── intelligence/                             # nexus-intelligence (Phase 4)
│   └── ...
│
├── localai/                                  # nexus-local-ai (Phase 4)
│   └── ...
│
├── knowledge/                                # nexus-knowledge (Phase 3)
│   └── ...
│
├── projects/                                 # nexus-project-manager (Phase 5)
│   └── ...
│
├── automation/                               # nexus-automation (Phase 6)
│   └── ...
│
├── files/                                    # nexus-file-intelligence (Phase 7)
│   └── ...
│
├── network/                                  # nexus-network-lab (Phase 7)
│   └── ...
│
├── plugins/                                  # nexus-plugin-system (Phase 8)
│   └── ...
│
└── security/                                 # nexus-security
    └── ...
```

## Package-Struktur (Beispiel app)

```
com.nexus
├── app
│   ├── NexusApplication
│   ├── MainActivity
│   ├── navigation
│   └── di
├── core
├── ui
├── database
├── settings
└── ...
```

## Phase-1-Mindestmodule (werden jetzt umgesetzt)

- `app`
- `core`
- `ui`
- `database`
- `settings`

Alle weiteren Module werden erst in der jeweiligen Phase angelegt und sind bis dahin **nicht** vorhanden (kein leerer Platzhalter).
