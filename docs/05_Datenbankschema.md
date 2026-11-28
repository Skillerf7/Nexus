# NEXUS – Datenbankschema (Room / SQLite)

## Grundprinzipien

- Alle Daten lokal
- Saubere Entities + DAOs
- Fremdschlüssel + Indizes
- Migrationen ab Version 1
- Keine unkontrollierten Zugriffe

## Phase-1-Entities (Minimal)

### 1. AppSettings (über DataStore, nicht Room)
Schlüssel-Wert-basiert (Theme, Dashboard-Layout, etc.)

### 2. DeviceSnapshot (vorbereitet für Phase 2)
```kotlin
@Entity(tableName = "device_snapshots")
data class DeviceSnapshotEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val batteryLevel: Int?,
    val batteryStatus: String?,
    val availableRamMb: Long?,
    val totalRamMb: Long?,
    val availableStorageMb: Long?,
    val totalStorageMb: Long?
)
```

### 3. Conversation + Message (vorbereitet für Phase 4)
```kotlin
@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isArchived: Boolean = false
)

@Entity(
    tableName = "messages",
    foreignKeys = [ForeignKey(
        entity = ConversationEntity::class,
        parentColumns = ["id"],
        childColumns = ["conversationId"],
        onDelete = ForeignKey.CASCADE
    )],
    indices = [Index("conversationId")]
)
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val conversationId: Long,
    val role: String,          // "user" | "assistant" | "system"
    val content: String,
    val timestamp: Long,
    val modelUsed: String? = null,
    val tokenCount: Int? = null
)
```

## Vollständiges Schema (Zielbild aller Phasen)

| Entity | Zweck | Phase |
|--------|-------|-------|
| ProjectEntity | Projekte | 5 |
| TaskEntity | Aufgaben | 5 |
| SubtaskEntity | Unteraufgaben | 5 |
| NoteEntity | Notizen | 3 |
| TagEntity | Tags | 3 |
| NoteTagCrossRef | Many-to-Many | 3 |
| ConversationEntity | Chat-Unterhaltungen | 4 |
| MessageEntity | Chat-Nachrichten | 4 |
| MemoryEntity | Persönliches Gedächtnis | 4 |
| AiModelEntity | Installierte Modelle | 4 |
| DeviceSnapshotEntity | Geräte-Snapshots | 2 |
| BatterySnapshotEntity | Akku-Verlauf | 2 |
| SensorRecordEntity | Sensorwerte | 2 |
| NetworkMeasurementEntity | Netzmessungen | 7 |
| AutomationWorkflowEntity | Workflows | 6 |
| AutomationTriggerEntity | Trigger | 6 |
| AutomationConditionEntity | Bedingungen | 6 |
| AutomationActionEntity | Aktionen | 6 |
| FileRecordEntity | Indexierte Dateien | 7 |
| FileHashEntity | Hashes | 7 |
| BackupEntity | Backup-Metadaten | 9 |
| PluginEntity | Plugins | 8 |

## Room-Datenbank

```kotlin
@Database(
    entities = [
        // Phase 1: zunächst nur die vorbereiteten Entities
        DeviceSnapshotEntity::class,
        ConversationEntity::class,
        MessageEntity::class
        // weitere werden in den jeweiligen Phasen hinzugefügt
    ],
    version = 1,
    exportSchema = true
)
abstract class NexusDatabase : RoomDatabase() {
    // DAOs
}
```

## Migrationen

- Ab Version 2 wird jede Schemaänderung über `Migration`-Objekte abgebildet (`NexusMigrations`, Datei `database/.../Migrations.kt`)
- Version 3 (MIGRATION_2_3): Tabellen `agent_tasks`, `agent_task_steps`, `agent_execution_logs`
- Es gibt keinen generischen `fallbackToDestructiveMigration()` mehr. Einzige Ausnahme:
  `fallbackToDestructiveMigrationFrom(1)`, weil das Schema von Version 1 nicht dokumentiert ist
- Nach jedem Build `database/schemas/<version>.json` einchecken

## Backup-Strategie (später)

- Room-DB-Datei + DataStore + Modellverzeichnis
- Verschlüsselung sensibler Teile über Android Keystore
