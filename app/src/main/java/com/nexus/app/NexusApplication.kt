package com.nexus.app

import android.app.Application
import com.nexus.browser.AccessibilityBrowserDriver
import com.nexus.browser.BraveLauncher
import com.nexus.browser.LiveActionTracker
import com.nexus.browser.ResearchController
import com.nexus.core.logging.NexusLogger
import com.nexus.intelligence.tools.BrowserTool
import com.nexus.intelligence.tools.ClothingTool
import com.nexus.intelligence.tools.VisionTool
import com.nexus.intelligence.tools.WeatherTool
import com.nexus.lifecontext.clothing.ClothingRepository
import com.nexus.lifecontext.location.DeviceLocationProvider
import com.nexus.lifecontext.vision.ImageStore
import com.nexus.lifecontext.vision.LocalImageAnalyzer
import com.nexus.lifecontext.vision.MlKitImageLabeler
import com.nexus.lifecontext.weather.OpenMeteoClient
import com.nexus.lifecontext.weather.WeatherBriefing
import com.nexus.lifecontext.weather.WeatherRepository
import com.nexus.security.PermissionOverview
import com.nexus.settings.SettingsRepository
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

    lateinit var imageStore: ImageStore
        private set
    lateinit var clothingRepository: ClothingRepository
        private set
    lateinit var imageAnalyzer: LocalImageAnalyzer
        private set
    lateinit var weatherBriefing: WeatherBriefing
        private set
    lateinit var liveActions: LiveActionTracker
        private set
    lateinit var permissions: PermissionOverview
        private set
    lateinit var settings: SettingsRepository
        private set

    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)

        // Logger initialisieren (BuildConfig.DEBUG wird vom AGP generiert)
        val isDebug = try {
            Class.forName("com.nexus.app.BuildConfig")
                .getField("DEBUG")
                .getBoolean(null)
        } catch (e: Exception) {
            true
        }
        NexusLogger.init(debug = isDebug)
        NexusLogger.i("NEXUS Application starting")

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

        // LifeContext, Bildanalyse, Kleiderschrank (alles lokal; Wetter über Open-Meteo, nur auf Anfrage)
        settings = SettingsRepository(this)
        imageStore = ImageStore(this)
        imageAnalyzer = LocalImageAnalyzer(imageStore, MlKitImageLabeler(imageStore))
        clothingRepository = ClothingRepository(database.clothingDao(), imageStore)
        val weatherRepository = WeatherRepository(
            OpenMeteoClient(), database.savedLocationDao(), database.weatherSnapshotDao()
        )
        weatherBriefing = WeatherBriefing(settings, weatherRepository)
        permissions = PermissionOverview(this)
        registry.register(WeatherTool(weatherRepository, DeviceLocationProvider(this)))
        registry.register(ClothingTool(clothingRepository, imageAnalyzer, imageStore))
        registry.register(VisionTool(imageAnalyzer, imageStore))

        // Browser-Agent (Brave, sichtbar). Lesen der Seiten nur mit aktivierter Bedienungshilfe.
        liveActions = LiveActionTracker()
        val localAi = NoOpLocalAiEngine()
        val launcher = BraveLauncher(this)
        registry.register(
            BrowserTool(
                launcher,
                ResearchController(launcher, AccessibilityBrowserDriver(), database.researchDao(), liveActions),
                localAi
            )
        )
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
