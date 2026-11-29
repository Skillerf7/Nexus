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

    /**
     * v3 -> v4: LifeContext (Orte, Wetter-Cache), Kleiderschrank (Items, Bilder) und
     * Rechercheprotokoll. Rein additiv – bestehende Tabellen und Daten bleiben unverändert.
     */
    val MIGRATION_3_4 = object : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `saved_locations` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, " +
                    "`latitude` REAL NOT NULL, " +
                    "`longitude` REAL NOT NULL, " +
                    "`country` TEXT, " +
                    "`role` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_saved_locations_name` ON `saved_locations` (`name`)")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `weather_snapshots` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`locationName` TEXT NOT NULL, " +
                    "`latitude` REAL NOT NULL, " +
                    "`longitude` REAL NOT NULL, " +
                    "`fetchedAt` INTEGER NOT NULL, " +
                    "`source` TEXT NOT NULL, " +
                    "`summary` TEXT NOT NULL, " +
                    "`payloadJson` TEXT NOT NULL)"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_weather_snapshots_locationName` ON `weather_snapshots` (`locationName`)"
            )

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `clothing_items` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, " +
                    "`category` TEXT NOT NULL, " +
                    "`description` TEXT NOT NULL, " +
                    "`material` TEXT, " +
                    "`warmth` INTEGER NOT NULL, " +
                    "`windproof` TEXT NOT NULL, " +
                    "`waterproof` TEXT NOT NULL, " +
                    "`notes` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, " +
                    "`updatedAt` INTEGER NOT NULL)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_clothing_items_category` ON `clothing_items` (`category`)")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `clothing_images` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`itemId` INTEGER NOT NULL, " +
                    "`path` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, " +
                    "`dominantColors` TEXT NOT NULL, " +
                    "`labels` TEXT NOT NULL, " +
                    "`isPrimary` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`itemId`) REFERENCES `clothing_items`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_clothing_images_itemId` ON `clothing_images` (`itemId`)")

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `research_sessions` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`query` TEXT NOT NULL, " +
                    "`status` TEXT NOT NULL, " +
                    "`summary` TEXT, " +
                    "`createdAt` INTEGER NOT NULL, " +
                    "`finishedAt` INTEGER)"
            )

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `research_sources` (" +
                    "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`sessionId` INTEGER NOT NULL, " +
                    "`title` TEXT NOT NULL, " +
                    "`url` TEXT, " +
                    "`excerpt` TEXT NOT NULL, " +
                    "`capturedAt` INTEGER NOT NULL, " +
                    "FOREIGN KEY(`sessionId`) REFERENCES `research_sessions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_research_sources_sessionId` ON `research_sources` (`sessionId`)")
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_2_3, MIGRATION_3_4)
}
