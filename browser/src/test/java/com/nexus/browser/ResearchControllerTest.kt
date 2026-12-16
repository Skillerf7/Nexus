package com.nexus.browser

import com.nexus.core.result.NexusResult
import com.nexus.database.dao.ResearchDao
import com.nexus.database.entity.ResearchSessionEntity
import com.nexus.database.entity.ResearchSourceEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeDao : ResearchDao {
    val sessions = ArrayList<ResearchSessionEntity>()
    val sources = ArrayList<ResearchSourceEntity>()
    var finalStatus: String? = null
    override suspend fun insertSession(session: ResearchSessionEntity): Long { sessions.add(session); return sessions.size.toLong() }
    override suspend fun finishSession(id: Long, status: String, summary: String?, finishedAt: Long) { finalStatus = status }
    override suspend fun insertSource(source: ResearchSourceEntity): Long { sources.add(source); return sources.size.toLong() }
    override fun observeRecent(limit: Int): Flow<List<ResearchSessionEntity>> = flowOf(sessions)
    override suspend fun getSources(sessionId: Long) = sources.toList()
}

private class FakeOpener(var installed: Boolean = true) : BrowserOpener {
    val opened = ArrayList<String>()
    override fun isInstalled() = installed
    override fun open(url: String): NexusResult<Unit> { opened.add(url); return NexusResult.success(Unit) }
    override fun searchUrl(query: String) = "https://search.example/?q=$query"
}

private class FakeDriver(var connected: Boolean = true) : BrowserDriver {
    var page = 0 // 0 = Suche, 1 = Artikel
    var clickWorks = true
    var captcha = false
    override val isConnected get() = connected
    override fun visibleTexts(): List<String> =
        if (page == 0) List(10) { "Suchtext $it" } else if (captcha) List(10) { "Bitte Captcha lösen $it" }
        else List(10) { "Dies ist ein ausreichend langer Satz über lokale KI-Modelle Nummer $it." }
    override fun currentUrl() = if (page == 0) "https://search.example/?q=x" else "https://example.org/artikel"
    override fun resultCandidates() = listOf("Lokale KI-Modelle auf dem Smartphone nutzen")
    override fun clickByTitle(title: String): Boolean { if (clickWorks) page = 1; return clickWorks }
    override fun goBack(): Boolean { page = 0; return true }
}

class ResearchControllerTest {

    private fun controller(opener: FakeOpener, driver: FakeDriver, dao: FakeDao) =
        ResearchController(opener, driver, dao, LiveActionTracker(), clock = { 1L })

    @Test fun brave_missing_is_reported_and_nothing_is_started() = runTest {
        val dao = FakeDao()
        val r = controller(FakeOpener(installed = false), FakeDriver(), dao).research("ki")
        assertTrue(r is NexusResult.Error && r.code == "BRAVE_MISSING")
        assertTrue(dao.sessions.isEmpty())
    }

    @Test fun accessibility_off_is_reported_and_search_is_not_opened() = runTest {
        val opener = FakeOpener()
        val r = controller(opener, FakeDriver(connected = false), FakeDao()).research("ki")
        assertTrue(r is NexusResult.Error && r.code == "ACCESSIBILITY_OFF")
        assertTrue(opener.opened.isEmpty())
    }

    @Test fun successful_research_stores_sources_and_summarizes_extractively() = runTest {
        val dao = FakeDao()
        val r = controller(FakeOpener(), FakeDriver(), dao).research("lokale ki", maxSources = 1)
        val outcome = (r as NexusResult.Success).data
        assertEquals(1, outcome.sources.size)
        assertEquals("https://example.org/artikel", outcome.sources.single().url)
        assertTrue(outcome.summary.contains("ohne lokale KI"))
        assertEquals("COMPLETED", dao.finalStatus)
        assertEquals(2, dao.sources.size) // Suchseite + 1 Artikel
    }

    @Test fun captcha_stops_reading_and_is_not_faked_as_success() = runTest {
        val driver = FakeDriver().apply { captcha = true }
        val dao = FakeDao()
        val r = controller(FakeOpener(), driver, dao).research("ki", maxSources = 1)
        assertTrue(r is NexusResult.Error)
        assertEquals("FAILED", dao.finalStatus)
    }

    @Test fun click_failure_is_an_error_not_a_success() = runTest {
        val driver = FakeDriver().apply { clickWorks = false }
        val r = controller(FakeOpener(), driver, FakeDao()).research("ki")
        assertTrue(r is NexusResult.Error)
    }

    @Test fun block_marker_detection() {
        assertTrue(ResearchController.blockedReason(listOf("Bitte CAPTCHA lösen")) != null)
        assertEquals(null, ResearchController.blockedReason(listOf("Normaler Text")))
    }
}
