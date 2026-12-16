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
import com.nexus.intelligence.agent.LocalModelIntentRecognizer
import com.nexus.intelligence.agent.PersistentAgentMemory
import com.nexus.intelligence.agent.RuleBasedIntentRecognizer
import com.nexus.intelligence.agent.RuleBasedPlanner
import com.nexus.intelligence.agent.ToolRegistry
import com.nexus.intelligence.agent.ToolRouter
import com.nexus.intelligence.persistence.RoomExecutionRecorder
import com.nexus.intelligence.tools.DeviceTool
import com.nexus.app.background.ReminderScheduler
import com.nexus.intelligence.contacts.AndroidContactDirectory
import com.nexus.intelligence.context.PersonalContextEngine
import com.nexus.intelligence.gmail.UnavailableGmailClient
import com.nexus.intelligence.tools.CalendarTool
import com.nexus.intelligence.tools.DailyBriefingTool
import com.nexus.intelligence.tools.GmailTool
import com.nexus.app.notifications.hasNotificationAccess
import com.nexus.intelligence.tools.MusicTool
import com.nexus.intelligence.tools.ReminderTool
import com.nexus.intelligence.tools.TasksTool
import com.nexus.intelligence.tools.WhatsAppTool
import com.nexus.intelligence.tools.HelpTool
import com.nexus.intelligence.tools.NotesTool
import com.nexus.intelligence.tools.ProjectsTool
import com.nexus.knowledge.NoteRepository
import com.nexus.localai.model.AppStorageModelFileProvider
import com.nexus.localai.model.ModelRegistry
import com.nexus.localai.model.SafModelSource
import com.nexus.localai.model.SharedPrefsStore
import com.nexus.localai.runtime.ActivityManagerMemoryProbe
import com.nexus.localai.runtime.EngineSettings
import com.nexus.localai.runtime.JniLlama
import com.nexus.localai.runtime.LlamaCppEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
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

    /** Modellordner (SAF), gefundene GGUF-Modelle, aktives Modell. */
    lateinit var modelRegistry: ModelRegistry
        private set

    /** Lokale KI (llama.cpp via JNI). Meldet ehrlich „kein Backend“, wenn die Runtime nicht gebaut wurde. */
    lateinit var localAi: LlamaCppEngine
        private set

    private lateinit var aiStore: SharedPrefsStore
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    fun engineSettings(): EngineSettings = EngineSettings(
        contextTokens = aiStore.getString("engine_ctx")?.toIntOrNull() ?: EngineSettings.DEFAULT_CONTEXT,
        threads = aiStore.getString("engine_threads")?.toIntOrNull()
            ?: minOf(EngineSettings.DEFAULT_THREADS, Runtime.getRuntime().availableProcessors())
    ).clamped()

    fun setContextTokens(value: Int) = aiStore.putString("engine_ctx", value.coerceIn(512, 8192).toString())
    fun setThreads(value: Int) = aiStore.putString("engine_threads", value.coerceIn(1, 8).toString())

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // Bei echtem Speichermangel das Modell freigeben (die Auswahl bleibt erhalten).
        if (level >= TRIM_MEMORY_RUNNING_CRITICAL && ::localAi.isInitialized) {
            appScope.launch { localAi.unloadForMemoryPressure() }
        }
    }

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
        aiStore = SharedPrefsStore(this)
        modelRegistry = ModelRegistry(aiStore, { SafModelSource.create(this, it) })
        localAi = LlamaCppEngine(
            native = JniLlama,
            registry = modelRegistry,
            files = AppStorageModelFileProvider(
                dir = java.io.File(filesDir, "models"),
                open = { uri -> contentResolver.openInputStream(android.net.Uri.parse(uri)) },
                freeBytes = { filesDir.usableSpace }
            ),
            memory = ActivityManagerMemoryProbe(this),
            settings = { engineSettings() }
        )
        // Optional: aktives Modell beim Start laden (standardmäßig aus).
        modelRegistry.state.value.let { st ->
            val id = st.activeModelId
            if (st.autoload && id != null) appScope.launch { localAi.loadModel(id) }
        }
        val launcher = BraveLauncher(this)
        registry.register(
            BrowserTool(
                launcher,
                ResearchController(launcher, AccessibilityBrowserDriver(), database.researchDao(), liveActions),
                localAi
            )
        )
        val personalContext = PersonalContextEngine(database.personalContextDao())
        val projectRepo = ProjectRepository(database.projectDao())
        val reminderScheduler = ReminderScheduler(this)
        reminderScheduler.scheduleDueTaskScan()
        appScope.launch {
            val hour = personalContext.getPreference(PersonalContextEngine.PREF_DAILY_BRIEFING_HOUR)?.toIntOrNull() ?: 8
            if (personalContext.getPreference(PersonalContextEngine.PREF_DAILY_BRIEFING_ENABLED) != "false") {
                reminderScheduler.scheduleDailyBriefingAtHour(hour)
            }
        }
        registry.register(TasksTool(projectRepo, personalContext))
        registry.register(CalendarTool(this))
        registry.register(GmailTool(UnavailableGmailClient()))
        registry.register(ReminderTool(personalContext, reminderScheduler))
        registry.register(WhatsAppTool(this, AndroidContactDirectory(this), personalContext))
        registry.register(MusicTool(this))
        registry.register(DailyBriefingTool(projectRepo, personalContext,
            calendarToday = {
                when (val r = CalendarTool(this@NexusApplication).execute(com.nexus.intelligence.agent.ToolCall("calendar", "today", emptyMap()))) {
                    is com.nexus.intelligence.agent.ToolResult.Success -> r.message
                    is com.nexus.intelligence.agent.ToolResult.Failure -> r.message
                }
            },
            hasNotificationAccess = { hasNotificationAccess(this@NexusApplication) }
        ))
        registry.register(HelpTool(registry))
        toolRegistry = registry

        val taskDao = database.agentTaskDao()
        return AgentCore(
            // Regeln zuerst; das lokale Modell wird nur gefragt, wenn die Regeln nichts erkennen und ein Modell wirklich bereit ist.
            recognizer = CompositeIntentRecognizer(listOf(RuleBasedIntentRecognizer(), LocalModelIntentRecognizer(localAi))),
            planner = RuleBasedPlanner(registry),
            engine = ExecutionEngine(ToolRouter(registry)),
            registry = registry,
            memory = PersistentAgentMemory(database.conversationDao()),
            localAi = localAi,
            recorderFactory = { RoomExecutionRecorder(taskDao) }
        )
    }
}
