# NEXUS – Realistischer Plan für lokale KI auf Galaxy S22+

## Hardware-Rahmenbedingungen (S22+)

- 8 GB RAM (davon typisch 5–6 GB für Apps verfügbar)
- Exynos 2200 oder Snapdragon 8 Gen 1
- Begrenztes thermisches Budget → längere Inferenz führt zu Throttling
- Speicher: 128/256 GB, aber Modelle belegen 1–4+ GB

## Realistische Erwartungen

| Kriterium | Realistisch auf S22+ |
|-----------|----------------------|
| Modellgröße | 1B–3B Parameter (quantisiert Q4/Q5) |
| Kontextfenster | 2k–4k Tokens (höher wird langsam/RAM-intensiv) |
| Token/s | 5–15 Tokens/s (je nach Quantisierung & Backend) |
| RAM-Bedarf (geladen) | 1.5–3.5 GB |
| Kaltstart | 3–15 Sekunden |

## Empfohlene Modell-Strategie (Phase 4)

1. **Primär:** Kleines quantisiertes Modell (z. B. Phi-3-mini, Gemma-2B, Qwen2-1.5B oder vergleichbar in GGUF/Q4)
2. **Fallback:** Noch kleineres Modell oder reine Regel-Engine
3. **Kein Modell geladen:** App bleibt voll nutzbar (Dashboard, Device, Knowledge, Projects etc.)

## Technische Optionen (müssen real getestet werden)

| Backend | Vorteile | Nachteile | Status |
|---------|----------|-----------|--------|
| **llama.cpp (Android Port / JNI)** | Sehr gute Performance, GGUF, weit verbreitet | Native Build nötig | Hohe Priorität zum Testen |
| **LiteRT (ehem. TFLite)** | Offiziell Google, gut integriert | Weniger LLM-optimiert | Prüfen |
| **ONNX Runtime Mobile** | Flexibel | Größere Binary, ggf. schlechtere LLM-Perf | Alternative |
| **MediaPipe LLM Inference** | Einfache Integration | Modell- und Geräte-Einschränkungen | Evaluieren |

**Wichtig:** Keine Modellkompatibilität erfinden.  
In Phase 4 muss ein konkretes Modell auf einem echten S22+ geladen und gemessen werden (RAM, Tokens/s, Temperatur, Stabilität).

## Architektur der KI-Schicht (Phase 4)

```
User Input
    ↓
KI-Router
    ├── Regel-Engine (deterministisch, schnell)
    ├── Lokale DB / Memory Lookup
    ├── Modul-Interfaces (Device, Projects, Notes…)
    └── Lokales LLM (nur wenn nötig)
```

- Einfache Befehle → Regel-Engine (kein LLM)
- Komplexe Textaufgaben → LLM
- Immer offline-fähig

## Modellverwaltung (Anforderungen aus Pflichtenheft)

- Modelle lokal speichern / löschen
- Mehrere Modelle unterstützen (Wechsel)
- Status anzeigen (geladen, RAM, Größe)
- Laden abbrechen können
- Bei Speichermangel elegant fehlschlagen
- Kein automatisches Cloud-Fallback

## Risiken & Gegenmaßnahmen

| Risiko | Gegenmaßnahme |
|--------|---------------|
| OOM beim Laden | Vorab RAM prüfen, Modell entladen, klare Fehlermeldung |
| Thermisches Throttling | Inferenz limitieren, Status anzeigen, abbrechen erlauben |
| Zu langsames Modell | Kleineres Default-Modell, Streaming, Timeout |
| Lizenzprobleme | Nur Modelle mit klarer kommerzieller / App-Lizenz verwenden |

## Fazit für Phase 1

In Phase 1 wird **keine** KI-Inferenz implementiert.  
Es werden nur die strukturellen Grundlagen (Module, Interfaces, Settings für KI-Modelle) vorbereitet, damit Phase 4 sauber aufsetzen kann.
