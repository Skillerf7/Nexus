package com.nexus.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Echte, nicht-destruktive Migrationen für die NEXUS-Datenbank.
 *
 * Regeln:
 *  - Jede Schemaänderung bekommt ein eigenes Migration-Objekt und wird in
 *    [ALL] eingetragen.
 *  - Die SQL-Statements müssen exakt dem Schema entsprechen, das Room aus den
 *    Entities erzeugt (Spaltentypen, NOT NULL, Fremdschlüssel, Indexnamen).
 *    Room prüft das beim Öffnen und wirft sonst eine IllegalStateException.
 *  - Nach jedem Build `database/schemas/<version>.json` einchecken, damit
 *    spätere Migrationen gegen das exportierte Schema geprüft werden können.
 */
object NexusMigrations {

    /** v2 -> v3: Tabellen für Agent-Aufträge, Schritte und Ausführungsprotokoll. Bestehende Tabellen bleiben unverändert. */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `agent_tasks` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`userInput` TEXT NOT NULL, " +
                    "`goal` TEXT NOT NULL, " +
                    "`origin` TEXT NOT NULL, " +
                    "`status` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, " +
                    "`finishedAt` INTEGER)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `agent_task_steps` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`taskId` INTEGER NOT NULL, " +
                    "`stepKey` TEXT NOT NULL, " +
                    "`position` INTEGER NOT NULL, " +
                    "`description` TEXT NOT NULL, " +
                    "`tool` TEXT NOT NULL, " +
                    "`action` TEXT NOT NULL, " +
                    "`paramsJson` TEXT NOT NULL, " +
                    "`status` TEXT NOT NULL, " +
                    "`resultMessage` TEXT, " +
                    "`failureKind` TEXT, " +
                    "`startedAt` INTEGER, " +
                    "`finishedAt` INTEGER, " +
                    "FOREIGN KEY(`taskId`) REFERENCES `agent_tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_agent_task_steps_taskId` ON `agent_task_steps` (`taskId`)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `agent_execution_logs` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`taskId` INTEGER NOT NULL, " +
                    "`timestamp` INTEGER NOT NULL, " +
                    "`level` TEXT NOT NULL, " +
                    "`message` TEXT NOT NULL, " +
                    "FOREIGN KEY(`taskId`) REFERENCES `agent_tasks`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_agent_execution_logs_taskId` ON `agent_execution_logs` (`taskId`)"
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_2_3)
}
