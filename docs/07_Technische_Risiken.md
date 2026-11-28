# NEXUS – Technische Risiken und Einschränkungen

## 1. Hardware-Risiken (S22+)

| Risiko | Wahrscheinlichkeit | Auswirkung | Mitigation |
|--------|---------------------|------------|------------|
| Unzureichender RAM für LLM | Hoch | App stürzt ab oder wird vom System gekillt | Vorab-RAM-Check, Modell entladen, kleines Default-Modell, Fail-safe |
| Thermisches Throttling | Hoch | Sehr langsame Inferenz | Inferenz abbrechen erlauben, Status anzeigen, kurze Sessions |
| Unterschiedliche SoCs (Exynos vs Snapdragon) | Mittel | Unterschiedliche Performance / GPU-Unterstützung | Backend wählen, das beide bedient; messbar machen |

## 2. Android-Plattform-Einschränkungen

| Einschränkung | Konsequenz |
|---------------|------------|
| Hintergrund-Limits (Doze, App Standby) | Keine permanenten Dienste; WorkManager sparsam nutzen |
| Speicherzugriff (Scoped Storage) | Nur freigegebene Verzeichnisse / SAF |
| Sensor- und Akku-Infos | Manche Werte sind ab Android 10+ eingeschränkt oder null |
| Kein Root | Keine tiefen System-Diagnosen möglich |
| Play-Store-Richtlinien (später) | Keine Angriffs-Tools, transparente Berechtigungen |

## 3. Lokale KI – Spezifische Risiken

- Modelllizenzen (nur klar freigegebene Modelle verwenden)
- Binary-Größe der nativen Bibliotheken
- Wartungsaufwand der JNI-/Native-Schicht
- Kein Garantie, dass ein bestimmtes Modell stabil läuft → muss getestet werden

## 4. Architektur- und Entwicklungsrisiken

| Risiko | Mitigation |
|--------|------------|
| Feature-Creep | Strikte Phasen-Trennung, keine vorgezogenen Features |
| Zu komplexe Modulabhängigkeiten | Nur über Interfaces + EventBus kommunizieren |
| Ungetestete Edge-Cases | Jede Phase hat Pflichttests (siehe Pflichtenheft §19) |
| Emulator ≠ echtes Gerät | Kritische Features (KI, Sensoren, Performance) auf realem S22+ testen |

## 5. Datenschutz & Sicherheit

- Keine Cloud-KI als Fallback → bewusst akzeptierter Funktionsverlust offline
- Keystore-Nutzung für sensible Daten
- Keine Telemetrie ohne explizite Zustimmung

## 6. Projekt-Risiken

- Sehr großer Scope → Gefahr, dass nie ein fertiges Produkt entsteht
- **Gegenmaßnahme:** Phase 1 muss eine echte, installierbare App liefern. Jede weitere Phase muss für sich allein Wert stiften.

---

**Fazit:**  
Das größte technische Risiko ist die lokale KI auf 8 GB RAM. Deshalb wird sie bewusst erst in Phase 4 angegangen und mit einem klaren Fail-safe-Design versehen. Alle anderen Module müssen auch ohne KI voll funktionsfähig sein.
