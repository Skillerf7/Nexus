package com.nexus.browser

import com.nexus.core.result.NexusResult
import com.nexus.database.dao.ResearchDao
import com.nexus.database.entity.ResearchSessionEntity
import com.nexus.database.entity.ResearchSourceEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResultRelevanceTest {

    @Test fun politics_question_becomes_a_news_query_not_the_raw_sentence() {
        val p = QueryPlanner.plan("Was ist aktuell politisch los?", "Dezember 2026")
        assertTrue(p.isPolitics)
        assertEquals("aktuelle Nachrichten Politik Deutschland Dezember 2026", p.searchQuery)
    }

    @Test fun region_in_question_is_kept() {
        val p = QueryPlanner.plan("Was ist aktuell politisch in Österreich los?")
        assertTrue(p.searchQuery.contains("Österreich"))
    }

    @Test fun non_political_query_keeps_content_words_and_recency() {
        val p = QueryPlanner.plan("Recherchiere aktuelle Entwicklungen in der KI.")
        assertFalse(p.isPolitics)
        assertEquals("aktuell ki", p.searchQuery)
        assertEquals(setOf("ki"), p.topicTerms)
    }

    @Test fun brave_ui_labels_are_recognised() {
        assertTrue(ResultRelevance.looksLikeBrowserUi("Brave Rewards aktivieren und BAT verdienen"))
        assertTrue(ResultRelevance.looksLikeBrowserUi("Brave Shields und Datenschutz"))
        assertTrue(ResultRelevance.looksLikeBrowserUi("Einstellungen"))
        assertFalse(ResultRelevance.looksLikeBrowserUi("Koalition einigt sich auf Haushalt für das kommende Jahr"))
    }

    @Test fun internal_and_search_engine_urls() {
        assertTrue(ResultRelevance.isInternalUrl("brave://rewards"))
        assertTrue(ResultRelevance.isInternalUrl("https://brave.com/shields/"))
        assertFalse(ResultRelevance.isInternalUrl("https://www.tagesschau.de/inland"))
        assertTrue(ResultRelevance.isSearchEngineUrl("https://search.brave.com/search?q=x"))
        assertFalse(ResultRelevance.isSearchEngineUrl("https://www.tagesschau.de"))
    }

    @Test fun settings_page_is_not_relevant_for_a_political_question() {
        val p = QueryPlanner.plan("Was ist aktuell politisch los?")
        val texts = List(10) { "Brave Rewards und Shields konfigurieren, Werbeblocker Option Nummer $it für dein Gerät." }
        assertFalse(ResultRelevance.isRelevantContent(p, "Rewards", texts))
    }

    @Test fun news_article_is_relevant_for_a_political_question() {
        val p = QueryPlanner.plan("Was ist aktuell politisch los?")
        val texts = List(6) { "Die Bundesregierung und die Koalition streiten im Bundestag über den Haushalt, Opposition kritisiert $it." }
        assertTrue(ResultRelevance.isRelevantContent(p, "Haushaltsstreit", texts))
    }

    @Test fun too_little_text_is_not_a_source() {
        val p = QueryPlanner.plan("lokale ki")
        assertFalse(ResultRelevance.isRelevantContent(p, "lokale KI", listOf("lokale KI")))
    }
}

private class RelDao : ResearchDao {
    val sources = ArrayList<ResearchSourceEntity>()
    var finalStatus: String? = null
    override suspend fun insertSession(session: ResearchSessionEntity): Long = 1L
    override suspend fun finishSession(id: Long, status: String, summary: String?, finishedAt: Long) { finalStatus = status }
    override suspend fun insertSource(source: ResearchSourceEntity): Long { sources.add(source); return sources.size.toLong() }
    override fun observeRecent(limit: Int): Flow<List<ResearchSessionEntity>> = flowOf(emptyList())
    override suspend fun getSources(sessionId: Long) = sources.toList()
}

private class RelOpener : BrowserOpener {
    val opened = ArrayList<String>()
    override fun isInstalled() = true
    override fun open(url: String): NexusResult<Unit> { opened.add(url); return NexusResult.success(Unit) }
    override fun searchUrl(query: String) = "https://search.brave.com/search?q=$query"
}

/** Suchseite mit Brave-Rewards-Kandidaten (der gemeldete Fehler) und optional einem echten Nachrichtenartikel. */
private class RelDriver(private val withRealArticle: Boolean) : BrowserDriver {
    private var page = "search"
    override val isConnected = true
    override fun visibleTexts(): List<String> = when (page) {
        "search" -> List(10) { "Suchtext Nummer $it" }
        "rewards" -> List(10) { "Brave Rewards und Shields konfigurieren, Werbeblocker Option Nummer $it für dein Gerät." }
        else -> List(8) { "Die Bundesregierung und die Koalition streiten im Bundestag über den Haushalt, Opposition kritisiert $it." }
    }
    override fun currentUrl() = when (page) {
        "search" -> "https://search.brave.com/search?q=x"
        "rewards" -> "brave://rewards"
        else -> "https://www.beispiel-nachrichten.de/politik/haushalt"
    }
    override fun resultCandidates(): List<String> =
        if (withRealArticle) listOf("Haushaltsstreit in der Koalition geht weiter", "Brave Rewards aktivieren und verdienen")
        else listOf("Brave Rewards aktivieren und verdienen")
    override fun clickByTitle(title: String): Boolean { page = if (title.startsWith("Brave")) "rewards" else "article"; return true }
    override fun goBack(): Boolean { page = "search"; return true }
}

class ResearchRelevanceFlowTest {

    private fun controller(opener: RelOpener, driver: RelDriver, dao: RelDao) =
        ResearchController(opener, driver, dao, LiveActionTracker(), clock = { 1L })

    @Test fun politics_question_reports_no_sufficient_results_when_only_rewards_pages_exist() = runTest {
        val dao = RelDao()
        val opener = RelOpener()
        val r = controller(opener, RelDriver(withRealArticle = false), dao).research("Was ist aktuell politisch los?", maxSources = 1)
        // UI-Kandidaten werden schon vor dem Klick verworfen -> es wird nichts geöffnet/gelesen.
        assertTrue(r is NexusResult.Error)
        assertEquals("FAILED", dao.finalStatus)
        assertTrue(opener.opened.single().contains("aktuelle Nachrichten Politik Deutschland"))
        assertTrue(dao.sources.none { it.url == "brave://rewards" })
    }

    @Test fun politics_question_uses_the_real_article_and_never_the_rewards_page() = runTest {
        val dao = RelDao()
        val r = controller(RelOpener(), RelDriver(withRealArticle = true), dao).research("Was ist aktuell politisch los?", maxSources = 1)
        val outcome = (r as NexusResult.Success).data
        assertEquals("https://www.beispiel-nachrichten.de/politik/haushalt", outcome.sources.single().url)
        assertTrue(dao.sources.none { it.title.contains("Rewards") })
    }
}
