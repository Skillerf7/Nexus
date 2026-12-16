# NEXUS 0.5.0 – Abschlussbericht der Erweiterung

Stand: 2026-11-29. Ausgangsbasis: `Nexus-main.zip` (0.4.0-agent-core). Bestandsaufnahme: `docs/10_Bestandsaufnahme.md`.

## Prüfstatus – bitte zuerst lesen
| Prüfung | Ergebnis |
|---|---|
| Gradle-/APK-Build | **NICHT durchgeführt** – kein Android SDK, kein Zugriff auf Google-/Gradle-Server |
| Reine Kotlin-Teile (Agent Core, Planner, Wetter-Parser/-Text, Outfit-Engine, Pixel-/Farbanalyse, Recherche-Controller, DB-Entities/DAOs, Tools) | **Mit dem echten Kotlin-Compiler 2.0.21 kompiliert**, aber gegen Stubs für Room/Timber/org.json |
| Unit-Tests | **103 Tests ausgeführt, alle grün** – mit JUnit 4.13.2, einem `runTest`-Ersatz (echte Wartezeit statt virtueller Zeit) und einem org.json-Ersatz. Mit den echten Gradle-Abhängigkeiten ungetestet |
| Android-abhängiger Code (UI, Services, ImageStore, ML Kit, Standort, Bedienungshilfe, Manifest, Room-Schema-Validierung, Migration 3→4) | **Nicht kompiliert und nicht ausgeführt.** Nur auf Syntaxfehler geprüft (keine gefunden) |
| Auf dem Gerät getestet | **Nein** |
Es ist mit Compilerfehlern im Android-Teil zu rechnen (erster Build über den GitHub-Workflow). Dieser Bericht behauptet keinen funktionierenden Build.

## Tatsächlich neu (Code vorhanden)
- **Agent Core:** Datenfluss zwischen Plan-Schritten (`{{schritt.schlüssel}}`), Validator-Prüfung der Verweise, Zeitlimit je Aktion, `AgentCore.runTool` für UI-ausgelöste Aktionen. Beim Testen wurden 2 Fehler gefunden und behoben (Punkt in Schritt-IDs, Abhängigkeit zu übersprungenen Schritten).
- **Planner/Recognizer:** „Von Hamm nach Köln … Kleidung“ → Wetter Ausgangs-/Zielort → Outfit; Wetter, Kleiderschrank, Internetrecherche, „Brave öffnen“, Foto-Hinweis. Weiterhin wortlistenbasiert (kein Sprachmodell).
- **Datenbank v4:** `saved_locations`, `weather_snapshots`, `clothing_items`, `clothing_images`, `research_sessions`, `research_sources`; additive Migration 3→4.
- **LifeContext:** Open-Meteo (Geocoding + Vorhersage, kostenlos, ohne Schlüssel), Temperatur/gefühlt/Wind+Richtung/Regenwahrscheinlichkeit/Niederschlag/Luftfeuchte/Tendenz, heute/morgen/übermorgen, Cache nur mit Kennzeichnung, Quellenangabe; Standort grob und einmalig nur mit Berechtigung; Wetterbegrüßung (aus, Uhrzeit/Ort einstellbar, einmal pro Tag, nur beim App-Start).
- **Kleiderschrank:** Anlegen/Bearbeiten/Löschen (mit Bestätigung)/erneut fotografieren; Wärme, Wind-/Wasserdichtigkeit nur als Benutzerangabe, „unbekannt“ ist gültig.
- **Foto-Upload und lokale Analyse:** Büroklammer im Assistant und im Kleiderschrank; Bild wird verkleinert im privaten App-Speicher abgelegt (EXIF/GPS entfällt); Farbanalyse, Oberflächenschätzung, Objekterkennung mit ML Kit (Offline-Modell im APK); Kategorie-Vorschlag, den der Benutzer bestätigt.
- **Outfit-Engine:** Wärmesumme, Wind, Regen, Schuhe, Accessoires, Unsicherheiten, fehlende Teile; keine Bewertung von Körper oder Aussehen.
- **Browser-Agent:** `BraveLauncher` (Meldung, wenn Brave fehlt), Bedienungshilfe-Dienst (auf Brave beschränkt, keine Passwörter, Captcha-/Anmelde-Stopp), `ResearchController` (Suche, Ergebnisse öffnen, Quellen speichern, extraktive Zusammenfassung oder lokale KI, falls bereit), Live-Panel mit Abbrechen.
- **Assistant-UI:** Mikrofon mit Erklärdialog, animierte Wellenform, Sprachausgabe (aus), Abbrechen, Live-Aktionen.
- **Systemassistent:** `VoiceInteractionService` + Session-Service + Erkennungsdienst-Stub, `ASSIST`-Filter in `MainActivity`. Als „Digitaler Assistent“ wählbar (erwartet, ungetestet).
- **Berechtigungsübersicht** (Mikrofon, Standort, Bedienungshilfe, Assistentenrolle) in den Einstellungen.
- **Externe Agenten:** nur Schnittstelle + Registry (standardmäßig aus, Kosten- und Privatinhalt-Freigabe erzwungen); **kein Anbieter eingebaut**.

## Nicht umgesetzt / eingeschränkt
- **Kein lokales Sprachmodell.** Der Assistant versteht keine freie Sprache und beschreibt Fotos nicht frei wie ChatGPT/Grok. Dafür braucht es ein lokales Vision-Language-Modell (z. B. über llama.cpp) – das war ohne Build und Gerätetest nicht verantwortbar. `LocalAiEngine` ist der Anschlusspunkt.
- Material, Wärmeleistung und Winddichtigkeit aus Fotos: bewusst nicht möglich.
- Wetterwarnungen: Open-Meteo liefert keine amtlichen Warnungen – das steht in jeder Wetterausgabe.
- Aktivierungswort „Hey NEXUS“: nicht gebaut (bräuchte Dauer-Mikrofon).
- Samsung-Seitentaste: nur über Systemeinstellung „Digitaler Assistent“; per App weder prüf- noch erzwingbar.
- Brave bedienen: Suchanfrage wird per Such-URL übergeben (zuverlässiger als Tippen); Tippen in Eingabefelder ist nicht implementiert. Ergebnis-Erkennung hängt von der Zugänglichkeitsstruktur ab (Heuristik, ungetestet).
- Nicht angelegt: `TravelPlans`, `OutfitCombinations` (kein Bedarf im aktuellen Ablauf).
- Spracherkennung nutzt den Android-Systemdienst (kann je nach Gerät online laufen); Hinweis steht im Dialog.
- Module `automation`, `files`, `plugins` bleiben leer; deren Screens sind weiter Platzhalter.
- `allowBackup` wurde auf `false` gesetzt (private Fotos).

## Nächste Schritte
1. GitHub-Workflow laufen lassen, Compilerfehler im Android-Teil beheben, Tests mit echten Abhängigkeiten ausführen.
2. Auf dem S22+ prüfen: Foto-Upload, ML-Kit-Labels, Mikrofon, Standort, Bedienungshilfe + Brave, Assistentenauswahl.
3. Room-Schema (`database/schemas/`) beim ersten Build erzeugen und Migration 3→4 testen.
4. Danach lokales Sprach-/Vision-Modell hinter `LocalAiEngine`.
