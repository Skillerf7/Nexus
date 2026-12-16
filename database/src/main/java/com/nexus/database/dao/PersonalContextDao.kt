package com.nexus.database.dao
import androidx.room.*
import com.nexus.database.entity.*
import kotlinx.coroutines.flow.Flow

@Dao
interface PersonalContextDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertPreference(pref: PersonalPreferenceEntity)
    @Query("SELECT * FROM personal_preferences WHERE `key` = :key LIMIT 1") suspend fun getPreference(key: String): PersonalPreferenceEntity?
    @Query("DELETE FROM personal_preferences WHERE `key` = :key") suspend fun deletePreference(key: String)
    @Insert suspend fun insertEvent(event: ContextEventEntity): Long
    @Query("SELECT * FROM context_events WHERE expiresAt IS NULL OR expiresAt > :now ORDER BY createdAt DESC LIMIT :limit") suspend fun recentEvents(now: Long, limit: Int = 50): List<ContextEventEntity>
    @Query("DELETE FROM context_events WHERE expiresAt IS NOT NULL AND expiresAt < :now") suspend fun purgeExpired(now: Long)
    @Insert suspend fun insertWorkflow(wf: OpenWorkflowEntity): Long
    @Query("SELECT * FROM open_workflows WHERE status = 'open' OR status = 'paused' ORDER BY updatedAt DESC") suspend fun openWorkflows(): List<OpenWorkflowEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertReminder(reminder: ReminderEntity): Long
    @Update suspend fun updateReminder(reminder: ReminderEntity)
    @Query("SELECT * FROM reminders WHERE id = :id LIMIT 1") suspend fun getReminder(id: Long): ReminderEntity?
    @Query("SELECT * FROM reminders WHERE dedupeKey = :key LIMIT 1") suspend fun getReminderByKey(key: String): ReminderEntity?
    @Query("UPDATE reminders SET status = 'cancelled', updatedAt = :now WHERE id = :id") suspend fun cancelReminder(id: Long, now: Long)
    @Query("UPDATE reminders SET status = 'fired', updatedAt = :now WHERE id = :id") suspend fun markFired(id: Long, now: Long)
    @Insert suspend fun insertIncoming(n: IncomingNotificationEntity): Long
    @Query("SELECT * FROM incoming_notifications ORDER BY receivedAt DESC LIMIT :limit") suspend fun recentIncoming(limit: Int = 30): List<IncomingNotificationEntity>
    @Query("DELETE FROM incoming_notifications WHERE receivedAt < :before") suspend fun purgeIncoming(before: Long)
}
