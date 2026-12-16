package com.nexus.intelligence.context
import com.nexus.database.dao.PersonalContextDao
import com.nexus.database.entity.*

class PersonalContextEngine(private val dao: PersonalContextDao, private val clock: () -> Long = { System.currentTimeMillis() }) {
    suspend fun setPreference(key: String, value: String) = dao.upsertPreference(PersonalPreferenceEntity(key, value, clock()))
    suspend fun getPreference(key: String): String? = dao.getPreference(key)?.value
    suspend fun recordEvent(type: String, summary: String, ttlMs: Long? = DEFAULT_EVENT_TTL_MS) {
        val now = clock()
        dao.insertEvent(ContextEventEntity(type = type, summary = summary.trim().take(MAX_SUMMARY), createdAt = now, expiresAt = ttlMs?.let { now + it }))
        dao.purgeExpired(now)
    }
    suspend fun recentEvents(limit: Int = 20) = dao.recentEvents(clock(), limit).also { dao.purgeExpired(clock()) }
    suspend fun openWorkflows() = dao.openWorkflows()
    suspend fun upsertReminder(reminder: ReminderEntity): Long = dao.upsertReminder(reminder)
    suspend fun getReminderByKey(key: String) = dao.getReminderByKey(key)
    suspend fun getReminder(id: Long) = dao.getReminder(id)
    suspend fun cancelReminder(id: Long) = dao.cancelReminder(id, clock())
    suspend fun markReminderFired(id: Long) = dao.markFired(id, clock())
    suspend fun recordIncoming(packageName: String, title: String, text: String) {
        dao.insertIncoming(IncomingNotificationEntity(packageName = packageName, title = title.take(120), textSummary = text.take(MAX_SUMMARY), receivedAt = clock()))
        dao.purgeIncoming(clock() - 7L * 24 * 60 * 60 * 1000)
    }
    suspend fun recentIncoming(limit: Int = 20) = dao.recentIncoming(limit)
    companion object {
        const val MAX_SUMMARY = 240
        const val DEFAULT_EVENT_TTL_MS = 7L * 24 * 60 * 60 * 1000
        const val PREF_DAILY_BRIEFING_HOUR = "daily_briefing_hour"
        const val PREF_DAILY_BRIEFING_ENABLED = "daily_briefing_enabled"
        const val PREF_PERSONAL_PROJECT = "personal_project_name"
    }
}
