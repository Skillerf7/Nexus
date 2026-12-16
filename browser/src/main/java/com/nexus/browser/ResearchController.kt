package com.nexus.browser

import com.nexus.core.result.NexusResult
import com.nexus.database.dao.ResearchDao
import com.nexus.database.entity.ResearchSessionEntity
import com.nexus.database.entity.ResearchSourceEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

data class CapturedSource(val title: String, val url: String?, val excerpt: String)

data class ResearchOutcome(val sessionId: Long, val sources: List<CapturedSource>, val summary: String, val usedLocalAi: Boolean)

/**
 * Sichtbare Recherche: Brave öffnen, Suchergebnisse lesen, einzelne Ergebnisse öffnen, Quellen speichern,
 * zusammenfassen. Jeder Schritt wird im [LiveActionTracker] gezeigt. Scheitert ein Schritt, wird das gemeldet –
 * es wird nie so getan, als wäre etwas gelesen worden, das nicht gelesen wurde.
 *
 * Grenzen: Kein Umgehen von Captchas, Anmeldungen oder Zugriffsschranken – trifft die Recherche auf so etwas, stoppt sie.
 */
class ResearchController(
    private val opener: BrowserOpener,
    private val driver: BrowserDriver,
    private val dao: ResearchDao,
    private val tracker: LiveActionTracker,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    /**
     * @param summarizer lokale KI; liefert null, wenn keine verfügbar ist (dann wird extraktiv zusammengefasst)
     */
    suspend fun research(
        query: String,
        maxSources: Int = 2,
        summarizer: (suspend (String) -> String?)? = null
    ): NexusResult<ResearchOutcome> {
        if (query.isBlank()) return NexusResult.error("Es wurde kein Suchbegriff angegeben.")
        if (!opener.isInstalled()) return NexusResult.error(BrowserConstants.NOT_INSTALLED, code = "BRAVE_MISSING")
        if (!driver.isConnected) {
            return NexusResult.error(
                "Zum Lesen der Seiten braucht NEXUS die Bedienungshilfe. Aktiviere sie unter Einstellungen → Berechtigungen → " +
                    "Browser-Steuerung. Ohne sie kann ich die Suche nur in Brave öffnen („Suche … in Brave öffnen“).",
                code = "ACCESSIBILITY_OFF"
            )
        }

        val planned = QueryPlanner.plan(query, recencyHint())
        val sessionId = dao.insertSession(ResearchSessionEntity(query = query, status = "RUNNING", createdAt = clock()))
        val sources = ArrayList<CapturedSource>()
        tracker.begin("Recherche: $query", "Brave wird geöffnet", "Suchergebnisse lesen")
        var status = "FAILED"
        var summary: String? = null
        try {
            tracker.action("Brave öffnen und „${planned.searchQuery}“ suchen", "Ergebnisse lesen", browser = "wird gestartet")
            when (val r = opener.open(opener.searchUrl(planned.searchQuery))) {
                is NexusResult.Error -> return fail(r.message)
                else -> Unit
            }
            tracker.stepDone("Brave mit der Suche geöffnet")

            val searchTexts = waitForContent() ?: return fail("Brave hat keine lesbare Seite angezeigt (Zeitlimit). Ist Brave im Vordergrund?")
            blockedReason(searchTexts)?.let { return fail(it) }
            val searchUrl = driver.currentUrl()
            sources.add(CapturedSource("Suchergebnisse für „$query“", searchUrl, searchTexts.joinToString(" ").take(EXCERPT_MAX)))
            tracker.stepDone("Suchergebnisseite gelesen")

            // Browser-Oberfläche (Rewards, Shields, Banner …) ist nie ein Ergebnis; Titel mit Themenbezug zuerst.
            val rawCandidates = driver.resultCandidates()
            val candidates = rawCandidates
                .filterNot { ResultRelevance.looksLikeBrowserUi(it) }
                .sortedByDescending { ResultRelevance.titleScore(planned, it) }
                .take(maxSources * 3)
            if (candidates.isEmpty()) {
                tracker.error("Keine anklickbaren Ergebnisse erkannt")
            }
            var opened = 0
            var rejected = rawCandidates.count { ResultRelevance.looksLikeBrowserUi(it) }
            for (title in candidates) {
                if (opened >= maxSources) break
                tracker.action("Ergebnis öffnen: $title", "Seite lesen", browser = "lädt", source = title)
                val before = driver.currentUrl()
                if (!driver.clickByTitle(title)) {
                    tracker.error("Ergebnis nicht klickbar: $title")
                    continue
                }
                delay(PAGE_LOAD_MS)
                val texts = waitForContent()
                if (texts == null) {
                    tracker.error("Seite nicht lesbar: $title")
                    continue
                }
                val blocked = blockedReason(texts)
                val url = driver.currentUrl()
                if (blocked != null) {
                    tracker.error("$title: $blocked")
                } else if (url == before) {
                    tracker.error("Die Seite hat sich nicht geändert: $title")
                } else if (ResultRelevance.isInternalUrl(url) || ResultRelevance.isSearchEngineUrl(url)) {
                    rejected++
                    tracker.error("Verworfen (Browser-Seite, kein Ergebnis): $title")
                } else if (!ResultRelevance.isRelevantContent(planned, title, texts)) {
                    rejected++
                    tracker.error("Verworfen (passt nicht zum Thema): $title")
                } else {
                    sources.add(CapturedSource(title, url, texts.joinToString(" ").take(EXCERPT_MAX)))
                    opened++
                    tracker.stepDone("Quelle gelesen: $title")
                }
                tracker.action("Zurück zu den Ergebnissen", browser = "navigiert zurück")
                driver.goBack()
                delay(BACK_MS)
            }

            if (opened == 0) {
                return fail(
                    if (rejected > 0) {
                        "Keine ausreichenden Ergebnisse: $rejected geöffnete Seite(n) passten nicht zur Frage oder waren Browser-Oberfläche. " +
                            "Gespeichert ist nur die Suchergebnisseite."
                    } else {
                        "Es konnte keine Ergebnisseite geöffnet und gelesen werden. Gespeichert ist nur die Suchergebnisseite."
                    }
                )
            }

            tracker.action("Ergebnisse zusammenfassen", browser = "fertig")
            val prompt = buildPrompt(query, sources)
            val aiSummary = try { summarizer?.invoke(prompt) } catch (e: CancellationException) { throw e } catch (e: Exception) { null }
            val finalSummary = aiSummary ?: extractiveSummary(sources)
            summary = finalSummary
            status = "COMPLETED"
            tracker.stepDone("Zusammenfassung erstellt")
            return NexusResult.success(ResearchOutcome(sessionId, sources.drop(1), finalSummary, aiSummary != null))
        } catch (e: CancellationException) {
            status = "CANCELLED"
            tracker.error("Abgebrochen")
            throw e
        } finally {
            tracker.finish()
            withContext(NonCancellable) {
                sources.forEach { dao.insertSource(ResearchSourceEntity(sessionId = sessionId, title = it.title, url = it.url, excerpt = it.excerpt, capturedAt = clock())) }
                dao.finishSession(sessionId, status, summary, clock())
            }
        }
    }

    /** „Dezember 2026“ o. Ä. für Anfragen mit Aktualitätsbezug (Monat nach Systemuhr, deutsch). */
    private fun recencyHint(): String {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = clock() }
        val months = listOf("Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November", "Dezember")
        return "${months[cal.get(java.util.Calendar.MONTH)]} ${cal.get(java.util.Calendar.YEAR)}"
    }

    private fun <T> fail(message: String): NexusResult<T> {
        tracker.error(message)
        return NexusResult.error(message)
    }

    /** Wartet, bis Brave Text liefert. null = Zeitlimit. */
    private suspend fun waitForContent(): List<String>? {
        var waited = 0L
        while (waited <= CONTENT_TIMEOUT_MS) {
            val texts = driver.visibleTexts()
            if (texts.size >= MIN_TEXTS) return texts
            delay(POLL_MS)
            waited += POLL_MS
        }
        return null
    }

    companion object {
        const val EXCERPT_MAX = 3000
        private const val MIN_TEXTS = 6
        private const val POLL_MS = 500L
        private const val CONTENT_TIMEOUT_MS = 12_000L
        private const val PAGE_LOAD_MS = 3_500L
        private const val BACK_MS = 1_500L

        private val BLOCK_MARKERS = listOf(
            "captcha", "ich bin kein roboter", "i'm not a robot", "bestätigen sie, dass sie ein mensch",
            "verify you are human", "anmelden um fortzufahren", "sign in to continue", "bitte melden sie sich an"
        )

        /** Erkennt Captchas/Anmeldeschranken. Diese werden nie umgangen. */
        fun blockedReason(texts: List<String>): String? {
            val joined = texts.joinToString(" ").lowercase()
            return if (BLOCK_MARKERS.any { it in joined }) {
                "Die Seite verlangt ein Captcha oder eine Anmeldung. Das umgehe ich nicht – bitte erledige es selbst in Brave."
            } else {
                null
            }
        }

        fun buildPrompt(query: String, sources: List<CapturedSource>): String = buildString {
            append("Fasse die folgenden Webseiten-Auszüge sachlich auf Deutsch zusammen. Nenne nur Inhalte, die in den Auszügen stehen.\n")
            append("Frage: ").append(query).append("\n\n")
            sources.drop(1).forEachIndexed { i, s ->
                append("Quelle ${i + 1}: ${s.title} (${s.url ?: "URL unbekannt"})\n${s.excerpt}\n\n")
            }
        }

        fun extractiveSummary(sources: List<CapturedSource>): String = buildString {
            append("Zusammenfassung ohne lokale KI (kein Sprachmodell geladen) – hier die erfassten Auszüge:\n")
            sources.drop(1).forEach { s ->
                val firstSentences = s.excerpt.split(Regex("(?<=[.!?])\\s+")).filter { it.length > 30 && !ResultRelevance.looksLikeBrowserUi(it) }.take(2).joinToString(" ")
                append("• ${s.title}\n  ${s.url ?: "URL nicht lesbar"}\n  ${firstSentences.ifBlank { s.excerpt.take(200) }}\n")
            }
        }.trimEnd()
    }
}
