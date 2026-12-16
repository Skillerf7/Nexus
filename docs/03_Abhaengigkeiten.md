# NEXUS – Bibliotheken und Abhängigkeiten

## Version Catalog (libs.versions.toml) – empfohlene Basis

```toml
[versions]
agp = "8.7.2"
kotlin = "2.0.21"
compose-bom = "2024.10.01"
core-ktx = "1.15.0"
lifecycle = "2.8.7"
activity-compose = "1.9.3"
navigation-compose = "2.8.3"
hilt = "2.52"
room = "2.6.1"
datastore = "1.1.1"
coroutines = "1.9.0"
timber = "5.0.1"
material3 = "1.3.1"

[libraries]
androidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "core-ktx" }
androidx-lifecycle-runtime-ktx = { group = "androidx.lifecycle", name = "lifecycle-runtime-ktx", version.ref = "lifecycle" }
androidx-lifecycle-viewmodel-compose = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-compose", version.ref = "lifecycle" }
androidx-activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activity-compose" }
androidx-navigation-compose = { group = "androidx.navigation", name = "navigation-compose", version.ref = "navigation-compose" }

androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "compose-bom" }
androidx-compose-ui = { group = "androidx.compose.ui", name = "ui" }
androidx-compose-ui-graphics = { group = "androidx.compose.ui", name = "ui-graphics" }
androidx-compose-ui-tooling-preview = { group = "androidx.compose.ui", name = "ui-tooling-preview" }
androidx-compose-material3 = { group = "androidx.compose.material3", name = "material3" }
androidx-compose-material-icons = { group = "androidx.compose.material", name = "material-icons-extended" }

androidx-room-runtime = { group = "androidx.room", name = "room-runtime", version.ref = "room" }
androidx-room-ktx = { group = "androidx.room", name = "room-ktx", version.ref = "room" }
androidx-room-compiler = { group = "androidx.room", name = "room-compiler", version.ref = "room" }

androidx-datastore-preferences = { group = "androidx.datastore", name = "datastore-preferences", version.ref = "datastore" }

kotlinx-coroutines-android = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-android", version.ref = "coroutines" }

hilt-android = { group = "com.google.dagger", name = "hilt-android", version.ref = "hilt" }
hilt-compiler = { group = "com.google.dagger", name = "hilt-compiler", version.ref = "hilt" }
hilt-navigation-compose = { group = "androidx.hilt", name = "hilt-navigation-compose", version = "1.2.0" }

timber = { group = "com.jakewharton.timber", name = "timber", version.ref = "timber" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
android-library = { id = "com.android.library", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
hilt = { id = "com.google.dagger.hilt.android", version.ref = "hilt" }
ksp = { id = "com.google.devtools.ksp", version = "2.0.21-1.0.25" }
```

## Phase-1-Abhängigkeiten (Minimal)

| Bibliothek | Zweck |
|------------|-------|
| Jetpack Compose + Material 3 | UI |
| Navigation Compose | Navigation |
| Lifecycle + ViewModel Compose | ViewModels |
| Room | Lokale Datenbank |
| DataStore Preferences | Einstellungen |
| Kotlin Coroutines + Flow | Asynchronität |
| Timber | Logging |
| Hilt (optional in Phase 1) | DI |

## Spätere Phasen (nur zur Planung)

| Phase | Zusätzliche Bibliotheken |
|-------|--------------------------|
| 4 (Local AI) | LiteRT / ONNX Runtime Mobile / llama.cpp Android Bindings (nach realem Test) |
| 4 | Optional: MediaPipe, TensorFlow Lite |
| 7 | Apache Commons IO / OkHttp (nur für optionale Online-Funktionen) |
| 8 | Eigene Plugin-Interfaces (kein dynamisches ClassLoading ohne strenge Kontrolle) |

## Wichtige Regeln

- Keine unnötigen Abhängigkeiten
- Alle Versionen über Version Catalog steuern
- Keine Cloud-KI-SDKs (OpenAI, Gemini etc.) als Pflichtabhängigkeit
- Lokale KI-Bibliotheken erst nach realem Hardware-Test auf S22+ festlegen
