package com.nexus.app

import android.app.Application
import com.nexus.core.logging.NexusLogger
import com.nexus.database.NexusDatabase
import com.nexus.device.DeviceInfoProvider
import com.nexus.intelligence.agent.AgentCore
import com.nexus.intelligence.agent.CompositeIntentRecognizer
import com.nexus.intelligence.agent.ExecutionEngine
import com.nexus.intelligence.agent.PersistentAgentMemory
import com.nexus.intelligence.agent.RuleBasedIntentRecognizer
import com.nexus.intelligence.agent.RuleBasedPlanner
import com.nexus.intelligence.agent.ToolRegistry
import com.nexus.intelligence.agent.ToolRouter
import com.nexus.intelligence.persistence.RoomExecutionRecorder
import com.nexus.intelligence.tools.DeviceTool
import com.nexus.intelligence.tools.HelpTool
import com.nexus.intelligence.tools.NotesTool
import com.nexus.intelligence.tools.ProjectsTool
import com.nexus.knowledge.NoteRepository
import com.nexus.localai.NoOpLocalAiEngine
import com.nexus.projects.ProjectRepository
import timber.log.Timber

class NexusApplication : Application() {

    lateinit var database: NexusDatabase
        private set

    /** Agent Core (UI-unabhängig). Die Oberfläche benutzt nur [AgentCore.handle]. */
    lateinit var agent: AgentCore
        private set

    /** Registrierte Tools, z. B. für die Anzeige im Assistant. */
    lateinit var toolRegistry: ToolRegistry
        private set

    override fun onCreate() {
        super.onCreate()

        // Logger initialisieren (BuildConfig.DEBUG wird vom AGP generiert)
        val isDebug = try {
            Class.forName("com.nexus.app.BuildConfig")
                .getField("DEBUG")
                .getBoolean(null)
        } catch (e: Exception) {
            true
        }
        NexusLogger.init(debug = isDebug)
        NexusLogger.i("NEXUS Application starting – Phase 1 Foundation")

        // Database
        database = NexusDatabase.getInstance(this)
        NexusLogger.d("Database initialized")

        agent = buildAgent()
        NexusLogger.d("Agent Core initialized")
    }

    private fun buildAgent(): AgentCore {
        val registry = ToolRegistry()
        registry.register(DeviceTool(DeviceInfoProvider(this)))
        registry.register(NotesTool(NoteRepository(database.noteDao())))
        registry.register(ProjectsTool(ProjectRepository(database.projectDao())))
        registry.register(HelpTool(registry))
        toolRegistry = registry

        val taskDao = database.agentTaskDao()
        return AgentCore(
            recognizer = CompositeIntentRecognizer(listOf(RuleBasedIntentRecognizer())),
            planner = RuleBasedPlanner(registry),
            engine = ExecutionEngine(ToolRouter(registry)),
            registry = registry,
            memory = PersistentAgentMemory(database.conversationDao()),
            // Ehrlich: NoOp-Engine meldet "kein Backend". Echte lokale KI folgt separat.
            localAi = NoOpLocalAiEngine(),
            recorderFactory = { RoomExecutionRecorder(taskDao) }
        )
    }
}
