# Lokale KI in NEXUS (llama.cpp, GGUF)

Stand dieses Dokuments: beschreibt, was im Code steht und was **geprüft** bzw. **ungeprüft** ist.

## Architektur
- `localai/gguf/GgufReader` liest nur den GGUF-Header (Magic, Version, Metadaten, Tensor-Infos) und prüft anhand der Tensorgrößen, ob die Datei vollständig ist. Fehlende Werte bleiben `null` (nichts wird geraten).
- `localai/model/ModelScanner` durchsucht den gewählten Ordner (3 Ebenen, max. 2000 Einträge) und vergibt Status: kompatibel, unbekannte Architektur (Laden wird versucht), nicht unterstützt (ONNX, TFLite, geteilte GGUF, mmproj …), beschädigt, unvollständig (auch `.part`/`.crdownload`), Berechtigung fehlt. Duplikate werden markiert.
- `ModelSource`/`SafModelSource`: Zugriff nur über das Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`, persistierte Leseberechtigung nur für den gewählten Ordner). Kein `MANAGE_EXTERNAL_STORAGE`, kein fester Pfad.
- `ModelRegistry`: merkt Ordner, Modellliste, ausgeblendete Einträge, aktives Modell und Autoload-Schalter (SharedPreferences). Originaldateien werden nie verändert oder gelöscht.
- `AppStorageModelFileProvider`: llama.cpp braucht einen Dateipfad. Das Modell wird mit Platzprüfung, Fortschritt, Abbruch, Größen- und Header-Prüfung in den app-internen Speicher kopiert (wiederverwendet, wenn bereits vorhanden; alte Kopien werden nach erfolgreicher Aktivierung entfernt).
- `LlamaCppEngine` (implementiert `LocalAiEngine`): Aktivierung = prüfen → RAM-Abschätzung → Datei bereitstellen → altes Modell entladen → laden → Smoke-Test → erst dann „aktiv“. Scheitert der Wechsel, wird das vorherige Modell soweit möglich wiederhergestellt. Generierung streamt, ist abbrechbar und unterstützt Stop-Sequenzen. Tokens/s werden nur nach Messung angezeigt.
- Native Seite: `localai/src/main/cpp` (`nexus_llama.cpp` + CMake). llama.cpp wird beim Build per `FetchContent` in der Version aus `nexusLlamaTag` (Standard `v1.0.0`) geholt, nur arm64-v8a, CPU, konservative Basis (`GGML_NATIVE=OFF`), 16-KB-Seitengröße, immer Release-Optimierung.
- Agent: Regeln zuerst. Erkennen sie nichts, darf das Modell **nur lesende** Absichten aus einem festen Katalog wählen (`LocalModelIntentRecognizer`); die Ausgabe wird streng geparst und läuft danach durch Validator/Router/Bestätigungen. Freie Antworten des Modells sind als „Antwort des lokalen Modells“ gekennzeichnet.

## Benutzung
Einstellungen → KI & Modelle → Ordner wählen (z. B. „KI“) → Modell **Aktivieren**. Dateiauswahl allein aktiviert nichts. Kontextlänge und Threads sind einstellbar (gelten ab der nächsten Aktivierung). Autoload ist standardmäßig aus. Bei kritischem Speichermangel (`onTrimMemory`) wird das Modell freigegeben.

## Build
- CI: `.github/workflows/build.yml` installiert NDK `27.0.12077973` und CMake `3.22.1`, baut das APK und prüft, dass `lib/arm64-v8a/libnexus_llama.so` enthalten ist.
- Scheitert der native Teil: Workflow manuell mit `native=false` starten (APK ohne Runtime; die App meldet dann ehrlich „kein KI-Backend“). Lokal: `-PnexusNative=false`.
- llama.cpp-Version ändern: `-PnexusLlamaTag=<tag>`.

## Prüfstatus (ehrlich)
| Teil | Status |
|---|---|
| GGUF-Reader, Scanner, Registry, Datei-Provider, Engine-Logik, Intent-Recognizer | Unit-Tests geschrieben; **lokal nicht ausgeführt** (kein Kotlin/Gradle in der Entwicklungsumgebung). Erst der GitHub-Build zeigt, ob sie kompilieren und grün sind. |
| JNI-Brücke und CMake | geschrieben gegen die öffentliche `llama.h`-API (`llama_model_load_from_file`, `llama_init_from_model`, `llama_sampler_*`, `llama_vocab_is_eog`, …); **nicht kompiliert**. Passt die API der gepinnten Version nicht, bricht der native Build mit einer Compilerfehlermeldung ab. |
| Echte Inferenz auf dem Galaxy S22+ | **nicht getestet**. Geschwindigkeit, Speicherbedarf und Akkuverbrauch sind unbekannt, bis auf dem Gerät gemessen wurde. |
| Speicherschätzung | grobe Rechnung (Dateigröße + F16-KV-Cache + Pauschale), nur ein Hinweis. |

## Bekannte Grenzen
- Geteilte GGUF-Dateien und Vision-Modelle werden erkannt, aber nicht geladen.
- Pro Anfrage wird ein frischer Kontext angelegt (kein Gesprächsgedächtnis im Kontext; der Agent liefert die letzten Turns im Prompt).
- Stop-Sequenzen werden nach dem Erzeugen erkannt; ein Teil der Stop-Sequenz kann kurz sichtbar sein, bevor abgeschnitten wird.
- Keine GPU/NPU-Beschleunigung.
