package com.forgeprom.studio.core.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.forgeprom.studio.core.security.ApiKeyStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class AutoAssistantOrchestratorTest {

    private fun setupStore(): Pair<ProviderConnectionStore, ApiKeyStore> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteSharedPreferences("forgeprom_secure_keys")
        context.deleteSharedPreferences("forgeprom_provider_hub")
        val apiKeys = ApiKeyStore(context)
        val store = ProviderConnectionStore(context, apiKeys)
        return store to apiKeys
    }

    private val sampleRequest = GenerationRequest(
        instruction = "أكمل خطة التطبيق",
        goal = "تطوير ميزة",
        tech = "Kotlin",
        assistantSystemInstruction = "أنت مساعد"
    )

    @Test
    fun manualModeBlocksDisabledConnection() = runTest {
        val (store, apiKeys) = setupStore()
        store.upsert(
            ProviderConnection(
                id = "c1",
                name = "Disabled Conn",
                baseUrl = "https://api.groq.com/openai/v1",
                defaultModel = "llama-3.3-70b-versatile",
                enabled = false,
                costTier = CostTier.FREE
            ),
            newApiKey = "key-1"
        )
        store.setChatSelectionMode(ChatSelectionMode.MANUAL)
        store.setSelectedConnection("c1")

        val orchestrator = AutoAssistantOrchestrator(store, apiKeys, object : ProviderExecutionTransport {
            override suspend fun generate(c: ProviderConnection, k: String, m: String, r: GenerationRequest): String = "ok"
        })

        val result = orchestrator.execute(sampleRequest)
        assertTrue(result is OrchestratorResult.Failure)
        assertEquals(ProviderFailureKind.DISABLED_CONNECTION, (result as OrchestratorResult.Failure).kind)
    }

    @Test
    fun freeOnlyPolicyExcludesPaidAndUnknownConnections() = runTest {
        val (store, apiKeys) = setupStore()
        store.setRoutingPolicy(ProviderRoutingPolicy.FREE_ONLY)
        store.upsert(
            ProviderConnection(
                id = "paid-1",
                name = "Paid",
                baseUrl = "https://api.openai.com/v1",
                defaultModel = "gpt-4o-mini",
                enabled = true,
                allowAutoFailover = true,
                priority = 10,
                costTier = CostTier.PAID
            ),
            newApiKey = "key-paid"
        )
        store.upsert(
            ProviderConnection(
                id = "unknown-1",
                name = "Unknown",
                baseUrl = "https://custom.example/v1",
                defaultModel = "m1",
                enabled = true,
                allowAutoFailover = true,
                priority = 20,
                costTier = CostTier.UNKNOWN
            ),
            newApiKey = "key-unk"
        )
        store.upsert(
            ProviderConnection(
                id = "free-1",
                name = "Free",
                baseUrl = "https://openrouter.ai/api/v1",
                defaultModel = "deepseek/deepseek-chat-v3-0324:free",
                enabled = true,
                allowAutoFailover = true,
                priority = 30,
                costTier = CostTier.FREE
            ),
            newApiKey = "key-free"
        )

        val orchestrator = AutoAssistantOrchestrator(store, apiKeys, object : ProviderExecutionTransport {
            override suspend fun generate(c: ProviderConnection, k: String, m: String, r: GenerationRequest): String = "ok"
        })
        val candidates = orchestrator.eligibleAutoCandidates()
        assertEquals(listOf("free-1"), candidates.map { it.id })
    }

    @Test
    fun autoModeFailsOverOnQuotaExceededAndInjectsContinuityHandoff() = runTest {
        val (store, apiKeys) = setupStore()
        store.setChatSelectionMode(ChatSelectionMode.AUTO)
        store.setRoutingPolicy(ProviderRoutingPolicy.FREE_ONLY)

        store.upsert(
            ProviderConnection(
                id = "primary",
                name = "Primary Free",
                baseUrl = "https://api.groq.com/openai/v1",
                defaultModel = "llama-3.3-70b-versatile",
                enabled = true,
                allowAutoFailover = true,
                priority = 10,
                costTier = CostTier.FREE
            ),
            newApiKey = "k1"
        )
        store.upsert(
            ProviderConnection(
                id = "backup",
                name = "Backup Free",
                baseUrl = "https://openrouter.ai/api/v1",
                defaultModel = "deepseek/deepseek-chat-v3-0324:free",
                enabled = true,
                allowAutoFailover = true,
                priority = 20,
                costTier = CostTier.FREE
            ),
            newApiKey = "k2"
        )

        var receivedSystemOnBackup = ""
        val transport = object : ProviderExecutionTransport {
            override suspend fun generate(c: ProviderConnection, k: String, m: String, r: GenerationRequest): String {
                if (c.id == "primary") throw ProviderCallException(ProviderFailureKind.QUOTA_EXCEEDED, 429)
                receivedSystemOnBackup = r.assistantSystemInstruction.orEmpty()
                return "تم الاستكمال من البديل"
            }
        }

        val snapshot = ContinuitySnapshot(
            conversationId = 1L,
            goal = "بناء مركز المزوّدين",
            decisions = listOf("استخدام EncryptedSharedPreferences للمفاتيح")
        )
        val orchestrator = AutoAssistantOrchestrator(store, apiKeys, transport)
        val result = orchestrator.execute(sampleRequest, continuity = snapshot)

        assertTrue(result is OrchestratorResult.Success)
        val ok = result as OrchestratorResult.Success
        assertEquals("backup", ok.connectionId)
        assertEquals("تم الاستكمال من البديل", ok.text)
        assertEquals(AutoAssistantOrchestrator.FAILOVER_NOTICE_AR, ok.failoverNoticeAr)
        assertTrue(receivedSystemOnBackup.contains("بناء مركز المزوّدين"))
        assertTrue(receivedSystemOnBackup.contains("EncryptedSharedPreferences"))
    }

    @Test
    fun autoModeDoesNotFailOverOnAuthError() = runTest {
        val (store, apiKeys) = setupStore()
        store.setChatSelectionMode(ChatSelectionMode.AUTO)
        store.upsert(
            ProviderConnection(
                id = "p1", name = "P1", baseUrl = "https://a.example/v1", defaultModel = "m1",
                enabled = true, allowAutoFailover = true, priority = 10, costTier = CostTier.FREE
            ),
            newApiKey = "bad-key"
        )
        store.upsert(
            ProviderConnection(
                id = "p2", name = "P2", baseUrl = "https://b.example/v1", defaultModel = "m2",
                enabled = true, allowAutoFailover = true, priority = 20, costTier = CostTier.FREE
            ),
            newApiKey = "good-key"
        )

        val called = mutableListOf<String>()
        val orchestrator = AutoAssistantOrchestrator(store, apiKeys, object : ProviderExecutionTransport {
            override suspend fun generate(c: ProviderConnection, k: String, m: String, r: GenerationRequest): String {
                called.add(c.id)
                throw ProviderCallException(ProviderFailureKind.AUTH_INVALID, 401)
            }
        })

        val res = orchestrator.execute(sampleRequest)
        assertTrue(res is OrchestratorResult.Failure)
        assertEquals(ProviderFailureKind.AUTH_INVALID, (res as OrchestratorResult.Failure).kind)
        assertEquals(listOf("p1"), called)
    }

    @Test
    fun partialInterruptionPreservesTextAndResumesWithAlternative() = runTest {
        val (store, apiKeys) = setupStore()
        store.setChatSelectionMode(ChatSelectionMode.AUTO)
        store.upsert(
            ProviderConnection(
                id = "p1", name = "P1", baseUrl = "https://a.example/v1", defaultModel = "m1",
                enabled = true, allowAutoFailover = true, priority = 10, costTier = CostTier.FREE
            ),
            newApiKey = "k1"
        )
        store.upsert(
            ProviderConnection(
                id = "p2", name = "P2", baseUrl = "https://b.example/v1", defaultModel = "m2",
                enabled = true, allowAutoFailover = true, priority = 20, costTier = CostTier.FREE
            ),
            newApiKey = "k2"
        )

        val transport = object : ProviderExecutionTransport {
            override suspend fun generate(c: ProviderConnection, k: String, m: String, r: GenerationRequest): String =
                "الجزء المكمل من البديل"

            override fun stream(c: ProviderConnection, k: String, m: String, r: GenerationRequest): Flow<GenerationEvent> = flow {
                if (c.id == "p1") {
                    emit(GenerationEvent.TextDelta("بداية الإجابة الجزئية"))
                    throw ProviderCallException(ProviderFailureKind.SERVICE_UNAVAILABLE, 503)
                } else {
                    emit(GenerationEvent.Completed("تكملة الإجابة دون تكرار"))
                }
            }
        }

        val orchestrator = AutoAssistantOrchestrator(store, apiKeys, transport)
        val interrupted = orchestrator.execute(sampleRequest)
        assertTrue(interrupted is OrchestratorResult.PartialInterrupted)
        val part = interrupted as OrchestratorResult.PartialInterrupted
        assertEquals("بداية الإجابة الجزئية", part.partialText)
        assertTrue(part.hasAlternative)

        val resumed = orchestrator.resumeWithAlternative(
            originalRequest = sampleRequest,
            continuity = ContinuitySnapshot(conversationId = 1L, partialDraft = part.partialText),
            failedConnectionId = part.failedConnectionId
        )
        assertTrue(resumed is OrchestratorResult.Success)
        assertEquals("p2", (resumed as OrchestratorResult.Success).connectionId)
        assertEquals("تكملة الإجابة دون تكرار", resumed.text)
    }

    @Test
    fun paidRequestIsNeverAutoResentToAnotherPaidConnection() = runTest {
        val (store, apiKeys) = setupStore()
        store.setChatSelectionMode(ChatSelectionMode.AUTO)
        store.setRoutingPolicy(ProviderRoutingPolicy.SELECTED_INCLUDING_PAID)
        store.upsert(
            ProviderConnection(
                id = "paid-1", name = "Paid 1", baseUrl = "https://a.example/v1",
                defaultModel = "m1", enabled = true, allowAutoFailover = true,
                priority = 10, costTier = CostTier.PAID
            ),
            newApiKey = "k1"
        )
        store.upsert(
            ProviderConnection(
                id = "paid-2", name = "Paid 2", baseUrl = "https://b.example/v1",
                defaultModel = "m2", enabled = true, allowAutoFailover = true,
                priority = 20, costTier = CostTier.PAID
            ),
            newApiKey = "k2"
        )
        val called = mutableListOf<String>()
        val orchestrator = AutoAssistantOrchestrator(store, apiKeys, object : ProviderExecutionTransport {
            override suspend fun generate(c: ProviderConnection, k: String, m: String, r: GenerationRequest): String {
                called.add(c.id)
                if (c.id == "paid-1") {
                    throw ProviderCallException(ProviderFailureKind.SERVICE_UNAVAILABLE, 503)
                }
                return "من البديل المدفوع"
            }
        })
        val res = orchestrator.execute(sampleRequest)
        assertTrue(res is OrchestratorResult.Failure)
        // لا إعادة محاولة على نفس الاتصال ولا تبديل لبديل مدفوع
        assertEquals(listOf("paid-1"), called)
        assertTrue((res as OrchestratorResult.Failure).messageAr.contains("لا يُحتسب مرتين"))
    }

    @Test
    fun retryAfterBlocksImmediateRetryButFreeFailoverStillWorks() = runTest {
        val (store, apiKeys) = setupStore()
        store.setChatSelectionMode(ChatSelectionMode.AUTO)
        store.setRoutingPolicy(ProviderRoutingPolicy.FREE_ONLY)
        store.upsert(
            ProviderConnection(
                id = "free-1", name = "Free 1", baseUrl = "https://a.example/v1",
                defaultModel = "m1", enabled = true, allowAutoFailover = true,
                priority = 10, costTier = CostTier.FREE
            ),
            newApiKey = "k1"
        )
        store.upsert(
            ProviderConnection(
                id = "free-2", name = "Free 2", baseUrl = "https://b.example/v1",
                defaultModel = "m2", enabled = true, allowAutoFailover = true,
                priority = 20, costTier = CostTier.FREE
            ),
            newApiKey = "k2"
        )
        val called = mutableListOf<String>()
        val orchestrator = AutoAssistantOrchestrator(store, apiKeys, object : ProviderExecutionTransport {
            override suspend fun generate(c: ProviderConnection, k: String, m: String, r: GenerationRequest): String {
                called.add(c.id)
                if (c.id == "free-1") {
                    throw ProviderCallException(
                        ProviderFailureKind.SERVICE_UNAVAILABLE, 503,
                        retryAfterSeconds = 30L, requestId = "req-7"
                    )
                }
                return "من البديل المجاني"
            }
        })
        val res = orchestrator.execute(sampleRequest)
        assertTrue(res is OrchestratorResult.Success)
        // free-1 مرة واحدة فقط: احترام Retry-After بلا إعادة فورية
        assertEquals(listOf("free-1", "free-2"), called)
    }

    @Test
    fun freeTransientFailureRetriesOnceOnSameConnection() = runTest {
        val (store, apiKeys) = setupStore()
        store.setChatSelectionMode(ChatSelectionMode.AUTO)
        store.setRoutingPolicy(ProviderRoutingPolicy.FREE_ONLY)
        store.upsert(
            ProviderConnection(
                id = "free-1", name = "Free 1", baseUrl = "https://a.example/v1",
                defaultModel = "m1", enabled = true, allowAutoFailover = true,
                priority = 10, costTier = CostTier.FREE
            ),
            newApiKey = "k1"
        )
        var attempts = 0
        val orchestrator = AutoAssistantOrchestrator(store, apiKeys, object : ProviderExecutionTransport {
            override suspend fun generate(c: ProviderConnection, k: String, m: String, r: GenerationRequest): String {
                attempts++
                if (attempts == 1) {
                    throw ProviderCallException(ProviderFailureKind.TRANSIENT_NETWORK)
                }
                return "نجح في الإعادة"
            }
        })
        val res = orchestrator.execute(sampleRequest)
        assertTrue(res is OrchestratorResult.Success)
        assertEquals(2, attempts)
    }
}
