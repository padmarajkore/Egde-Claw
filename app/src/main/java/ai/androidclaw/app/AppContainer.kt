package ai.androidclaw.app

import ai.androidclaw.data.AndroidProviderSecretStore
import ai.androidclaw.data.AndroidSkillConfigStore
import ai.androidclaw.data.AndroidSkillSecretStore
import ai.androidclaw.data.OnboardingDataStore
import ai.androidclaw.data.ProviderType
import ai.androidclaw.data.SettingsDataStore
import ai.androidclaw.data.db.AndroidClawDatabase
import ai.androidclaw.data.model.MessageRole
import ai.androidclaw.data.repository.EventLogRepository
import ai.androidclaw.data.repository.MessageRepository
import ai.androidclaw.data.repository.SessionRepository
import ai.androidclaw.data.repository.SkillRepository
import ai.androidclaw.data.repository.TaskRepository
import ai.androidclaw.runtime.orchestrator.AgentRunner
import ai.androidclaw.runtime.orchestrator.AgentTurnEvent
import ai.androidclaw.runtime.orchestrator.AgentTurnRequest
import ai.androidclaw.runtime.orchestrator.PromptAssembler
import ai.androidclaw.runtime.orchestrator.SessionLaneCoordinator
import ai.androidclaw.runtime.orchestrator.SessionSummaryCoordinator
import ai.androidclaw.runtime.providers.AndroidNetworkStatusProvider
import ai.androidclaw.runtime.providers.AnthropicProvider
import ai.androidclaw.runtime.providers.FakeProvider
import ai.androidclaw.runtime.providers.HttpOpenAiCodexOAuthClient
import ai.androidclaw.runtime.providers.NetworkStatusProvider
import ai.androidclaw.runtime.providers.NvidiaNimProvider
import ai.androidclaw.runtime.providers.OpenAiCodexResponsesProvider
import ai.androidclaw.runtime.providers.OpenAiCompatibleProvider
import ai.androidclaw.runtime.providers.ProviderRegistry
import ai.androidclaw.runtime.providers.createProviderBaseHttpClient
import ai.androidclaw.runtime.scheduler.AndroidTaskNotifier
import ai.androidclaw.runtime.scheduler.SchedulerCoordinator
import ai.androidclaw.runtime.scheduler.TaskRuntimeExecutor
import ai.androidclaw.runtime.skills.BundledSkillLoader
import ai.androidclaw.runtime.skills.FileSkillLoader
import ai.androidclaw.runtime.skills.LocalSkillImporter
import ai.androidclaw.runtime.skills.SkillManager
import ai.androidclaw.runtime.skills.SkillParser
import ai.androidclaw.runtime.skills.SkillSourceScanner
import ai.androidclaw.runtime.skills.SkillStorage
import ai.androidclaw.runtime.tools.createBuiltInToolRegistry
import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.time.Clock

class AppContainer(
    private val application: Application,
) {
    private val clock: Clock = Clock.systemDefaultZone()
    private lateinit var skillManagerRef: SkillManager
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val json =
        Json {
            ignoreUnknownKeys = true
        }
    private val providerHttpClient = createProviderBaseHttpClient()
    private val openAiCodexOAuthClient =
        HttpOpenAiCodexOAuthClient(
            httpClient = providerHttpClient,
            json = json,
            clock = clock,
        )
    val database = AndroidClawDatabase.build(application)
    val crashMarkerStore = CrashMarkerStore(application)
    val settingsDataStore = SettingsDataStore(application)
    val onboardingDataStore = OnboardingDataStore(application)
    val providerSecretStore = AndroidProviderSecretStore(application)
    val skillConfigStore = AndroidSkillConfigStore(application)
    val skillSecretStore = AndroidSkillSecretStore(application)
    val networkStatusProvider: NetworkStatusProvider = AndroidNetworkStatusProvider(application)
    val sessionRepository = SessionRepository(database.sessionDao())
    val messageRepository = MessageRepository(database.messageDao())
    val taskRepository = TaskRepository(database.taskDao(), database.taskRunDao())
    val skillRepository = SkillRepository(database.skillRecordDao())
    val eventLogRepository = EventLogRepository(database.eventLogDao())
    val sessionLaneCoordinator = SessionLaneCoordinator()
    val promptAssembler = PromptAssembler()
    private val skillParser = SkillParser()
    private val skillStorage =
        SkillStorage(
            filesDir = application.filesDir,
            cacheDir = application.cacheDir,
        )

    val schedulerCoordinator =
        SchedulerCoordinator(
            application = application,
            clock = clock,
            taskRepository = taskRepository,
            eventLogRepository = eventLogRepository,
        )
    val taskNotifier = AndroidTaskNotifier(application)

    val toolRegistry =
        createBuiltInToolRegistry(
            application = application,
            settingsDataStore = settingsDataStore,
            sessionRepository = sessionRepository,
            taskRepository = taskRepository,
            schedulerCoordinator = schedulerCoordinator,
            bundledSkillsProvider = { skillManagerRef.refreshSkills() },
            eventLogRepository = eventLogRepository,
            clock = clock,
        )

    private val bundledSkillLoader =
        BundledSkillLoader(
            assetManager = application.assets,
            rootPath = "skills",
            parser = skillParser,
        )
    private val fileSkillLoader =
        FileSkillLoader(
            parser = skillParser,
        )
    private val skillSourceScanner =
        SkillSourceScanner(
            bundledSkillLoader = bundledSkillLoader,
            fileSkillLoader = fileSkillLoader,
            skillStorage = skillStorage,
        )
    private val localSkillImporter =
        LocalSkillImporter(
            contentResolver = application.contentResolver,
            skillStorage = skillStorage,
            parser = skillParser,
        )

    val skillManager =
        SkillManager(
            skillSourceScanner = skillSourceScanner,
            localSkillImporter = localSkillImporter,
            skillRepository = skillRepository,
            skillConfigStore = skillConfigStore,
            skillSecretStore = skillSecretStore,
            toolDescriptor = toolRegistry::findDescriptor,
        ).also { skillManagerRef = it }

    val localModelManager = ai.androidclaw.runtime.providers.LocalModelManager(application, eventLogRepository)
    val localModelProvider = ai.androidclaw.runtime.providers.LocalModelProvider(application, localModelManager, eventLogRepository)

    val providerRegistry =
        ProviderRegistry(
            providers =
                listOf(
                    ProviderRegistry.RegisteredProviderEntry(
                        type = ProviderType.Fake,
                        displayName = ProviderType.Fake.displayName,
                        provider = FakeProvider(clock = clock),
                    ),
                    ProviderRegistry.RegisteredProviderEntry(
                        type = ProviderType.LocalModel,
                        displayName = ProviderType.LocalModel.displayName,
                        provider = localModelProvider,
                    ),
                ) +
                    ProviderType.configurableProviders.map { providerType ->
                        ProviderRegistry.RegisteredProviderEntry(
                            type = providerType,
                            displayName = providerType.displayName,
                            provider =
                                when (providerType) {
                                    ProviderType.Anthropic ->
                                        AnthropicProvider(
                                            settingsDataStore = settingsDataStore,
                                            providerSecretStore = providerSecretStore,
                                            baseHttpClient = providerHttpClient,
                                            json = json,
                                        )

                                    ProviderType.OpenAiCodex ->
                                        OpenAiCodexResponsesProvider(
                                            settingsDataStore = settingsDataStore,
                                            providerSecretStore = providerSecretStore,
                                            oAuthClient = openAiCodexOAuthClient,
                                            baseHttpClient = providerHttpClient,
                                            json = json,
                                            clock = clock,
                                        )

                                    ProviderType.NvidiaNim ->
                                        NvidiaNimProvider(
                                            settingsDataStore = settingsDataStore,
                                            providerSecretStore = providerSecretStore,
                                            baseHttpClient = providerHttpClient,
                                            json = json,
                                        )

                                    else ->
                                        OpenAiCompatibleProvider(
                                            providerType = providerType,
                                            settingsDataStore = settingsDataStore,
                                            providerSecretStore = providerSecretStore,
                                            baseHttpClient = providerHttpClient,
                                            json = json,
                                        )
                                },
                        )
                    },
        )
    val sessionSummaryCoordinator by lazy(LazyThreadSafetyMode.NONE) {
        SessionSummaryCoordinator(
            applicationScope = applicationScope,
            providerRegistry = providerRegistry,
            settingsDataStore = settingsDataStore,
            sessionRepository = sessionRepository,
            messageRepository = messageRepository,
            sessionLaneCoordinator = sessionLaneCoordinator,
        )
    }

    val agentRunner =
        AgentRunner(
            providerRegistry = providerRegistry,
            settingsDataStore = settingsDataStore,
            messageRepository = messageRepository,
            skillManager = skillManager,
            toolRegistry = toolRegistry,
            sessionLaneCoordinator = sessionLaneCoordinator,
            promptAssembler = promptAssembler,
            sessionSummaryCoordinator = sessionSummaryCoordinator,
            loadSessionSummary = { sessionId -> sessionRepository.getSession(sessionId)?.summaryText },
            loadSessionCompactionBoundary = { sessionId -> sessionRepository.getSession(sessionId)?.compactedUntilMessageId },
            networkStatusProvider = networkStatusProvider,
        )

    val taskRuntimeExecutor =
        TaskRuntimeExecutor(
            sessionRepository = sessionRepository,
            messageRepository = messageRepository,
            agentRunner = agentRunner,
            sessionLaneCoordinator = sessionLaneCoordinator,
        )
    val startupMaintenance =
        StartupMaintenance(
            clock = clock,
            taskRepository = taskRepository,
            eventLogRepository = eventLogRepository,
            ensureMainSession = ::ensureMainSession,
            rescheduleAll = schedulerCoordinator::rescheduleAll,
        )
    val workerFactory = AppWorkerFactory { this }

    init {
        setupFloatingChatBridge()
    }

    private fun setupFloatingChatBridge() {
        ai.androidclaw.runtime.control.FloatingChatBridge.messageHandler = { message, onResponse ->
            onResponse("Running task...")
            applicationScope.launch {
                try {
                    val mainSession = sessionRepository.getOrCreateMainSession()
                    val sessionId = mainSession.id
                    
                    // Add user message to repository
                    messageRepository.addMessage(
                        sessionId = sessionId,
                        role = ai.androidclaw.data.model.MessageRole.User,
                        content = message,
                    )

                    val settings = settingsDataStore.settings.first()
                    val isMaiUi = settings.providerType == ProviderType.LmStudio || 
                                  settings.providerType == ProviderType.Ollama ||
                                  settings.providerType == ProviderType.LocalModel

                    if (isMaiUi) {
                        val endpointSettings = settings.endpointSettings(settings.providerType)
                        val defaultUrl = if (settings.providerType == ProviderType.Ollama) "http://10.110.0.116:11434/v1" else "http://10.110.0.116:1234/v1"
                        val maiUiUrl = endpointSettings.baseUrl.ifBlank { defaultUrl }
                        val modelId = endpointSettings.modelId.ifBlank { "mai-ui-2b" }

                        val localModelProvider = if (settings.providerType == ProviderType.LocalModel) {
                            localModelProvider
                        } else null

                        val runner = ai.androidclaw.runtime.maiui.MaiUiAgentRunner(
                            baseUrl = maiUiUrl,
                            modelName = modelId,
                            useOllamaOptions = settings.providerType == ProviderType.Ollama,
                            context = application,
                            localModelProvider = localModelProvider,
                        )

                        val progressBuffer = StringBuilder()
                        runner.runTask(message).collect { event ->
                            when (event) {
                                is ai.androidclaw.runtime.maiui.MaiUiTurnEvent.TextDelta -> {
                                    ai.androidclaw.runtime.control.FloatingChatBridge.updateStatus(event.text)
                                }
                                is ai.androidclaw.runtime.maiui.MaiUiTurnEvent.ActionDecided -> {
                                    val line = "▶ ${event.action}"
                                    progressBuffer.appendLine(line)
                                    ai.androidclaw.runtime.control.FloatingChatBridge.updateStatus(event.action)
                                }
                                is ai.androidclaw.runtime.maiui.MaiUiTurnEvent.ActionExecuted -> {
                                    progressBuffer.appendLine("  ✓ ${event.summary}")
                                }
                                is ai.androidclaw.runtime.maiui.MaiUiTurnEvent.Completed -> {
                                    val finalText = progressBuffer.toString().trim() + "\n\n${event.summary}"
                                    messageRepository.addMessage(
                                        sessionId = sessionId,
                                        role = ai.androidclaw.data.model.MessageRole.Assistant,
                                        content = finalText,
                                    )
                                    ai.androidclaw.runtime.control.FloatingChatBridge.updateStatus(null)
                                }
                                is ai.androidclaw.runtime.maiui.MaiUiTurnEvent.Failed -> {
                                    ai.androidclaw.runtime.control.FloatingChatBridge.updateStatus("Failed: ${event.reason}")
                                }
                            }
                        }
                    } else {
                        // Standard agent turn
                        agentRunner.runInteractiveTurnStream(
                            AgentTurnRequest(
                                sessionId = sessionId,
                                userMessage = message,
                                persistUserMessage = false,
                            )
                        ).collect { event ->
                            when (event) {
                                is AgentTurnEvent.AssistantTextDelta -> {
                                    ai.androidclaw.runtime.control.FloatingChatBridge.updateStatus(event.text)
                                }
                                is AgentTurnEvent.ToolStarted -> {
                                    ai.androidclaw.runtime.control.FloatingChatBridge.updateStatus("Running ${event.name}")
                                }
                                is AgentTurnEvent.ToolFinished -> {
                                    ai.androidclaw.runtime.control.FloatingChatBridge.updateStatus("Finished ${event.name}")
                                }
                                is AgentTurnEvent.TurnCompleted -> {
                                    ai.androidclaw.runtime.control.FloatingChatBridge.updateStatus(null)
                                }
                                is AgentTurnEvent.TurnFailed -> {
                                    ai.androidclaw.runtime.control.FloatingChatBridge.updateStatus("Failed: ${event.message}")
                                }
                                else -> {}
                            }
                        }
                    }
                } catch (e: Exception) {
                    ai.androidclaw.runtime.control.FloatingChatBridge.updateStatus("Error: ${e.message}")
                }
            }
        }
    }


    val chatDependencies: ChatDependencies
        get() =
            ChatDependencies(
                sessionRepository = sessionRepository,
                messageRepository = messageRepository,
                eventLogRepository = eventLogRepository,
                agentRunner = agentRunner,
                skillManager = skillManager,
                settingsDataStore = settingsDataStore,
                providerRegistry = providerRegistry,
                context = application,
            )

    val tasksDependencies: TasksDependencies
        get() =
            TasksDependencies(
                taskRepository = taskRepository,
                schedulerCoordinator = schedulerCoordinator,
                sessionRepository = sessionRepository,
                messageRepository = messageRepository,
            )

    val skillsDependencies: SkillsDependencies
        get() =
            SkillsDependencies(
                skillManager = skillManager,
            )

    val settingsDependencies: SettingsDependencies
        get() =
            SettingsDependencies(
                providerRegistry = providerRegistry,
                settingsDataStore = settingsDataStore,
                providerSecretStore = providerSecretStore,
                openAiCodexOAuthClient = openAiCodexOAuthClient,
                networkStatusProvider = networkStatusProvider,
                localModelManager = localModelManager,
            )

    val onboardingDependencies: OnboardingDependencies
        get() =
            OnboardingDependencies(
                onboardingDataStore = onboardingDataStore,
                settingsDataStore = settingsDataStore,
            )

    val healthDependencies: HealthDependencies
        get() =
            HealthDependencies(
                schedulerCoordinator = schedulerCoordinator,
                toolRegistry = toolRegistry,
                providerRegistry = providerRegistry,
                settingsDataStore = settingsDataStore,
                eventLogRepository = eventLogRepository,
                networkStatusProvider = networkStatusProvider,
                crashMarkerStore = crashMarkerStore,
            )

    suspend fun ensureMainSession() {
        suspend fun ensureReadyMessage(sessionId: String) {
            if (messageRepository.getRecentMessages(sessionId, limit = 1).isNotEmpty()) {
                return
            }
            messageRepository.addMessage(
                sessionId = sessionId,
                role = MessageRole.System,
                content = "AndroidClaw is ready.",
            )
        }

        val mainSession = sessionRepository.getOrCreateMainSession()
        val sessionId =
            sessionRepository.getSession(mainSession.id)?.id
                ?: sessionRepository.getOrCreateMainSession().id
        try {
            ensureReadyMessage(sessionId)
        } catch (_: Exception) {
            val recoveredSessionId = sessionRepository.getOrCreateMainSession().id
            ensureReadyMessage(recoveredSessionId)
        }
    }
}
