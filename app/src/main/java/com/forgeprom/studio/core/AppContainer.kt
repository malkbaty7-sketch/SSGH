package com.forgeprom.studio.core

import android.content.Context
import com.forgeprom.studio.cloud.AuthProvider
import com.forgeprom.studio.cloud.DisabledQuotaGateway
import com.forgeprom.studio.cloud.EntitlementProvider
import com.forgeprom.studio.cloud.LocalOnlyAuthProvider
import com.forgeprom.studio.cloud.LocalOnlyEntitlementProvider
import com.forgeprom.studio.cloud.NoRemoteSyncTransport
import com.forgeprom.studio.cloud.QuotaGateway
import com.forgeprom.studio.cloud.SyncTransport
import com.forgeprom.studio.core.ai.AiEngineManager
import com.forgeprom.studio.core.ai.AnthropicEngine
import com.forgeprom.studio.core.ai.AutoAssistantOrchestrator
import com.forgeprom.studio.core.ai.ContinuityStore
import com.forgeprom.studio.core.ai.DailyUsageTracker
import com.forgeprom.studio.core.ai.GeminiEngine
import com.forgeprom.studio.core.ai.LocalNeuralEngine
import com.forgeprom.studio.core.ai.LocalRulesEngine
import com.forgeprom.studio.core.ai.OpenAiCompatEngine
import com.forgeprom.studio.core.ai.ProviderConnectionStore
import com.forgeprom.studio.core.ai.ProviderConnector
import com.forgeprom.studio.core.ai.ProviderMetricsStore
import com.forgeprom.studio.core.backup.BackupRepository
import com.forgeprom.studio.core.cinematic.EpisodeBoardRepository
import com.forgeprom.studio.core.data.ForgepromDatabase
import com.forgeprom.studio.core.editor.DraftStore
import com.forgeprom.studio.core.jobs.PendingSceneStore
import com.forgeprom.studio.core.security.ApiKeyStore
import com.forgeprom.studio.core.security.AppLockStore
import com.forgeprom.studio.core.security.LocalAuthStore
import com.forgeprom.studio.core.story.StoryBibleStore
import com.forgeprom.studio.core.story.StoryBookRepository
import com.forgeprom.studio.core.settings.CustomTemplateStore
import com.forgeprom.studio.core.settings.LocalUsageCounters
import com.forgeprom.studio.core.settings.SettingsStore
import com.forgeprom.studio.domain.AnalysisDraft
import com.forgeprom.studio.domain.CritiqueData
import com.forgeprom.studio.domain.QualityReportData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** جلسة التوليد الحالية بين الشاشات (analysis → result) */
class SessionHolder {
    var draft: AnalysisDraft? = null
    var promptText: String = ""
    var report: QualityReportData? = null
    var critique: CritiqueData? = null
    var imageAnalysis: com.forgeprom.studio.core.ai.ImageAnalysisResult? = null
    var sourceInstruction: String = ""
    var goal: String = ""
    var tech: String = ""
    var isImageInspired: Boolean = false

    fun clear() {
        draft = null; promptText = ""; report = null; critique = null
        imageAnalysis = null; sourceInstruction = ""; goal = ""; tech = ""
        isImageInspired = false
    }
}

/**
 * R4 — الحاوية المركزية: حقن يدوي لكل الطبقات.
 */
class AppContainer(context: Context) {
    val db: ForgepromDatabase = ForgepromDatabase.build(context)

    val settings: SettingsStore = SettingsStore(context)
    val apiKeys: ApiKeyStore = ApiKeyStore(context)
    val providerConnections: ProviderConnectionStore = ProviderConnectionStore(context, apiKeys)
    /** عدّادات استعمال محلية فقط؛ تُعرض في «بياناتي» ولا تُرسل أبدًا. */
    val usageCounters: LocalUsageCounters by lazy { LocalUsageCounters(context) }
    val providerConnector: ProviderConnector = ProviderConnector(
        cloudConsent = { settings.settings.first().cloudConsent },
        usageCounters = usageCounters
    )
    val providerMetrics: ProviderMetricsStore by lazy { ProviderMetricsStore(context) }
    val dailyUsage: DailyUsageTracker by lazy { DailyUsageTracker(context) }
    val continuityStore: ContinuityStore by lazy { ContinuityStore(context) }
    val customTemplates: CustomTemplateStore by lazy { CustomTemplateStore(context) }
    val storyBibles: StoryBibleStore by lazy { StoryBibleStore(context) }
    val autoAssistant: AutoAssistantOrchestrator by lazy {
        AutoAssistantOrchestrator(
            connectionStore = providerConnections,
            apiKeyStore = apiKeys,
            transport = providerConnector,
            metricsStore = providerMetrics,
            usageTracker = dailyUsage
        )
    }
    val auth: LocalAuthStore = LocalAuthStore(context)
    val drafts: DraftStore by lazy { DraftStore(context) }
    val backups: BackupRepository by lazy { BackupRepository(db) }
    val episodeBoards: EpisodeBoardRepository by lazy { EpisodeBoardRepository(db) }
    val appLock: AppLockStore by lazy { AppLockStore(context) }
    val pendingScenes: PendingSceneStore by lazy { PendingSceneStore(context) }
    val storyBooks: StoryBookRepository by lazy { StoryBookRepository(db) }
    val neuralEngine: LocalNeuralEngine by lazy { LocalNeuralEngine(context, usageCounters) }
    val engines: AiEngineManager by lazy {
        AiEngineManager(
            settingsStore = settings,
            apiKeyStore = apiKeys,
            localEngine = LocalRulesEngine(usageCounters),
            neuralEngine = neuralEngine,
            geminiEngine = GeminiEngine(apiKeys, usageCounters),
            openAiEngine = OpenAiCompatEngine(apiKeys, pendingScenes, usageCounters),
            anthropicEngine = AnthropicEngine(apiKeys, usageCounters)
        )
    }
    // Cloud capabilities are explicit local-first defaults. A provider can be
    // supplied later without changing screens or local data ownership.
    val authProvider: AuthProvider = LocalOnlyAuthProvider()
    val entitlementProvider: EntitlementProvider = LocalOnlyEntitlementProvider()
    val quotaGateway: QuotaGateway = DisabledQuotaGateway()
    val syncTransport: SyncTransport = NoRemoteSyncTransport()
    val session: SessionHolder = SessionHolder()

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** تسجيل نشاط دون تعطيل أي مسار عند الفشل */
    fun logActivity(type: String, detail: String) {
        appScope.launch {
            runCatching {
                db.activityDao().insert(
                    com.forgeprom.studio.core.data.ActivityEntity(type = type, detail = detail)
                )
            }
        }
    }
}
