package com.nexus.knowledge

import com.nexus.core.result.NexusResult
import com.nexus.database.dao.NoteDao
import com.nexus.database.entity.NoteEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

class NoteRepository(private val noteDao: NoteDao) {

    fun getActiveNotes(): Flow<NexusResult<List<NoteEntity>>> {
        return noteDao.getActiveNotes()
            .map { NexusResult.success(it) }
            .catch { emit(NexusResult.error("Notizen konnten nicht geladen werden", it)) }
    }

    fun search(query: String): Flow<NexusResult<List<NoteEntity>>> {
        return noteDao.searchNotes(query)
            .map { NexusResult.success(it) }
            .catch { emit(NexusResult.error("Suche fehlgeschlagen", it)) }
    }

    suspend fun createNote(title: String, content: String): NexusResult<Long> {
        return try {
            val now = System.currentTimeMillis()
            val id = noteDao.insertNote(
                NoteEntity(
                    title = title,
                    content = content,
                    createdAt = now,
                    updatedAt = now
                )
            )
            NexusResult.success(id)
        } catch (e: Exception) {
            NexusResult.error("Notiz konnte nicht erstellt werden", e)
        }
    }

    suspend fun updateNote(note: NoteEntity): NexusResult<Unit> {
        return try {
            noteDao.updateNote(note.copy(updatedAt = System.currentTimeMillis()))
            NexusResult.success(Unit)
        } catch (e: Exception) {
            NexusResult.error("Notiz konnte nicht aktualisiert werden", e)
        }
    }

    suspend fun deleteNote(id: Long): NexusResult<Unit> {
        return try {
            noteDao.deleteNote(id)
            NexusResult.success(Unit)
        } catch (e: Exception) {
            NexusResult.error("Notiz konnte nicht gelöscht werden", e)
        }
    }
}
