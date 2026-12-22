package com.forgeprom.studio.core.ai

import com.forgeprom.studio.core.security.ApiKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect

/** Outcome of an orchestrated generation call. */
sealed interface OrchestratorResult {
    data class Success(
        val text: String,
        val connectionId: String,
        val connectionName: String,
        val model: String,
        val switchedFromModel: String? = null,
        val failoverNoticeAr: String? = null
    ) : OrchestratorResult

    /**
     * Generation failed AFTER partial text was already emitted.
     * Partial text is preserved so the user can tap "المتابعة بنموذج بديل"
     * without duplicating or garbling the response.
     */
    data class PartialInterrupted(
        val partialText: String,
        val failedConnectionId: String,
        val failedModelLabel: String,
        val errorMessageAr: String,
        val hasAlternative: Boolean
    ) : OrchestratorResult

    data class Failure(
        val kind: ProviderFailureKind,
        val messageAr: String
    ) : OrchestratorResult
}

/**
 * Coordinates manual selection and safe Auto-Assistant failover with:
 * - Strict Free-Only policy enforcement (UNKNOWN and PAID excluded).
 * - Bounded transient retries and loop prevention.
 * - Continuity handoff packet injection when switching models.
 * - Partial-response preservation on mid-stream interruption.
 */
class AutoAssistantOrchestrator(
    private val connectionStore: ProviderConnectionStore,
    private val apiKeyStore: ApiKeyStore,
    private val transport: ProviderExecutionTransport,
    private val metricsStore: ProviderMetricsStore? = null,
    private val usageTracker: DailyUsageTracker? = null,
    private val maxTransientRetries: Int = 1,
    private val maxFailoverHops: Int = 5
) {
    companion object {
        const val FAILOVER_NOTICE_AR =
            "تعذّر الاستمرار مع النموذج الحالي. جارٍ المتابعة باستخدام البديل المسموح مع نقل سياق المحادثة."
    }

    /**
     * Returns eligible connections for Auto-Assistant mode in strict user priority order.
     */
    fun eligibleAutoCandidates(
        policy: ProviderRoutingPolicy = connectionStore.state.value.routingPolicy,
        excludeConnectionIds: Set<String> = emptySet()
    ): List<ProviderConnection> {
        return connectionStore.listConnections()
            .asSequence()
            .filter { it.enabled }
            .filter { it.allowAutoFailover }
            .filter { it.id !in excludeConnectionIds }
            .filter { it.isEligibleForPolicy(policy) }
            .filter { !it.requiresKey || apiKeyStore.hasConnectionKey(it.id) }
            .filter { usageTracker == null || !usageTracker.isOverBudget(it.id) }
            .sortedWith(compareBy<ProviderConnection> { it.priority }.thenBy { it.createdAt })
            .take(maxFailoverHops)
            .toList()
    }

    /**
     * Executes a request according to current chat mode (MANUAL or AUTO).
     */
    suspend fun execute(
        request: GenerationRequest,
        continuity: ContinuitySnapshot? = null,
        modeOverride: ChatSelectionMode? = null,
        manualConnectionIdOverride: String? = null,
        manualModelOverride: String? = null,
        excludeConnectionIds: Set<String> = emptySet(),
        onProgressDelta: ((String) -> Unit)? = null,
        onFailoverNotice: ((String) -> Unit)? = null
    ): OrchestratorResult {
        val hubState = connectionStore.state.value
        val mode = modeOverride ?: hubState.chatSelectionMode

        return when (mode) {
            ChatSelectionMode.MANUAL -> executeManual(
                request = request,
                connectionId = manualConnectionIdOverride ?: hubState.selectedConnectionId,
                modelOverride = manualModelOverride ?: hubState.selectedModelId,
                onProgressDelta = onProgressDelta
            )
            ChatSelectionMode.AUTO -> executeAuto(
                request = request,
                continuity = continuity,
                policy = hubState.routingPolicy,
                excludeConnectionIds = excludeConnectionIds,
                onProgressDelta = onProgressDelta,
                onFailoverNotice = onFailoverNotice
            )
        }
    }

    /**
     * Resumes an interrupted partial response using the next eligible alternative model,
     * attaching the continuity handoff packet with the preserved partial draft.
     */
    suspend fun resumeWithAlternative(
        originalRequest: GenerationRequest,
        continuity: ContinuitySnapshot,
        failedConnectionId: String,
        onProgressDelta: ((String) -> Unit)? = null,
        onFailoverNotice: ((String) -> Unit)? = null
    ): OrchestratorResult {
        val handoffRequest = attachHandoff(originalRequest, continuity)
        return executeAuto(
            request = handoffRequest,
            continuity = continuity,
            policy = connectionStore.state.value.routingPolicy,
            excludeConnectionIds = setOf(failedConnectionId),
            onProgressDelta = onProgressDelta,
            onFailoverNotice = onFailoverNotice,
            alreadySwitchedFrom = continuity.lastModelLabel.ifBlank { failedConnectionId }
        )
    }

    private suspend fun executeManual(
        request: GenerationRequest,
        connectionId: String,
        modelOverride: String,
        onProgressDelta: ((String) -> Unit)?
    ): OrchestratorResult {
        val conn = connectionStore.getConnection(connectionId)
            ?: return OrchestratorResult.Failure(
                ProviderFailureKind.MODEL_UNAVAILABLE,
                "لم يُحدَّد اتصال صالح. اختر اتصالاً من مركز المزوّدين."
            )
        if (!conn.enabled) {
            return OrchestratorResult.Failure(
                ProviderFailureKind.DISABLED_CONNECTION,
                ProviderFailureKind.DISABLED_CONNECTION.defaultMessageAr
            )
        }
        val key = apiKeyStore.connectionKey(conn.id)
        if (conn.requiresKey && key.isBlank()) {
            return OrchestratorResult.Failure(
                ProviderFailureKind.AUTH_INVALID,
                "مفتاح API غير مضبوط للاتصال «${conn.name}»."
            )
        }
        val model = modelOverride.ifBlank { conn.defaultModel }
        val attempt = runSingleConnection(conn, key, model, request, onProgressDelta)
        return when (attempt) {
            is AttemptOutcome.Succeeded -> {
                connectionStore.updateHealth(conn.id, ConnectionHealth.HEALTHY)
                OrchestratorResult.Success(
                    text = attempt.text,
                    connectionId = conn.id,
                    connectionName = conn.name,
                    model = model
                )
            }
            is AttemptOutcome.PartialFailed -> {
                connectionStore.updateHealth(conn.id, attempt.kind.health, attempt.messageAr)
                val hasAlt = eligibleAutoCandidates(excludeConnectionIds = setOf(conn.id)).isNotEmpty()
                OrchestratorResult.PartialInterrupted(
                    partialText = attempt.partialText,
                    failedConnectionId = conn.id,
                    failedModelLabel = "${conn.name} ($model)",
                    errorMessageAr = attempt.messageAr,
                    hasAlternative = hasAlt
                )
            }
            is AttemptOutcome.Failed -> {
                connectionStore.updateHealth(conn.id, attempt.kind.health, attempt.messageAr)
                OrchestratorResult.Failure(attempt.kind, attempt.messageAr)
            }
        }
    }

    private suspend fun executeAuto(
        request: GenerationRequest,
        continuity: ContinuitySnapshot?,
        policy: ProviderRoutingPolicy,
        excludeConnectionIds: Set<String>,
        onProgressDelta: ((String) -> Unit)?,
        onFailoverNotice: ((String) -> Unit)?,
        alreadySwitchedFrom: String? = null
    ): OrchestratorResult {
        val candidates = eligibleAutoCandidates(policy, excludeConnectionIds)
        if (candidates.isEmpty()) {
            val reason = if (policy == ProviderRoutingPolicy.FREE_ONLY) {
                "لا يوجد بديل مجاني مفعّل ومسموح به للتوجيه التلقائي. فعّل اتصالاً مجانياً أو عدّل سياسة التوجيه من مركز المزوّدين."
            } else {
                "لا يوجد اتصال مفعّل ومسموح به للتوجيه التلقائي. أضف اتصالاً وفعّل خيار «السماح كبديل تلقائي»."
            }
            return OrchestratorResult.Failure(ProviderFailureKind.MODEL_UNAVAILABLE, reason)
        }

        val attemptedIds = mutableSetOf<String>()
        var switchedFrom: String? = alreadySwitchedFrom
        var lastFailure: AttemptOutcome.Failed? = null
        // بعد فشل محاولة مدفوعة/مجهولة التكلفة لا يُرسل تلقائيًا إلى
        // بديل مدفوع آخر حتى لا يُحتسب الطلب مرتين؛ البديل المجاني
        // المسموح به يبقى ممكنًا، والإعادة المدفوعة يدوية بقرار المستخدم.
        var paidAttemptFailed = false

        for ((index, conn) in candidates.withIndex()) {
            if (!attemptedIds.add(conn.id)) continue
            if (paidAttemptFailed && conn.costTier != CostTier.FREE) continue
            val key = apiKeyStore.connectionKey(conn.id)
            val model = conn.defaultModel

            val effectiveRequest = if (index > 0 && continuity != null) {
                attachHandoff(request, continuity)
            } else {
                request
            }

            if (index > 0) {
                onFailoverNotice?.invoke(FAILOVER_NOTICE_AR)
            }

            val attempt = runWithBoundedRetries(conn, key, model, effectiveRequest, onProgressDelta)
            when (attempt) {
                is AttemptOutcome.Succeeded -> {
                    connectionStore.updateHealth(conn.id, ConnectionHealth.HEALTHY)
                    return OrchestratorResult.Success(
                        text = attempt.text,
                        connectionId = conn.id,
                        connectionName = conn.name,
                        model = model,
                        switchedFromModel = switchedFrom,
                        failoverNoticeAr = if (switchedFrom != null) FAILOVER_NOTICE_AR else null
                    )
                }
                is AttemptOutcome.PartialFailed -> {
                    connectionStore.updateHealth(conn.id, attempt.kind.health, attempt.messageAr)
                    val remainingAlts = candidates.drop(index + 1).isNotEmpty()
                    return OrchestratorResult.PartialInterrupted(
                        partialText = attempt.partialText,
                        failedConnectionId = conn.id,
                        failedModelLabel = "${conn.name} ($model)",
                        errorMessageAr = attempt.messageAr,
                        hasAlternative = remainingAlts
                    )
                }
                is AttemptOutcome.Failed -> {
                    connectionStore.updateHealth(conn.id, attempt.kind.health, attempt.messageAr)
                    lastFailure = attempt
                    if (conn.costTier != CostTier.FREE) paidAttemptFailed = true
                    // Never hide config/auth/safety/protocol errors by silently failing over.
                    if (!attempt.kind.failoverEligible) {
                        return OrchestratorResult.Failure(attempt.kind, attempt.messageAr)
                    }
                    if (switchedFrom == null) {
                        switchedFrom = "${conn.name} ($model)"
                    }
                }
            }
        }

        val finalError = lastFailure
        val paidNote = if (paidAttemptFailed) {
            " لم يُعاد إرسال الطلب تلقائيًا إلى بديل مدفوع حتى لا يُحتسب مرتين؛ أعد المحاولة يدويًا إن رغبت."
        } else ""
        return OrchestratorResult.Failure(
            kind = finalError?.kind ?: ProviderFailureKind.SERVICE_UNAVAILABLE,
            messageAr = ("تعذّر الاستمرار مع جميع البدائل المسموح بها. " +
                finalError?.messageAr.orEmpty() + paidNote).trim()
        )
    }

    /**
     * إعادة محاولة عابرة محدودة للاتصالات المجانية فقط: طلب مدفوع أو
     * مجهول التكلفة لا يُعاد إرساله تلقائيًا أبدًا (قد يكون وصل
     * المزوّد واحتُسب)، ولا إعادة قبل مهلة Retry-After التي طلبها
     * المزوّد. الإعادة اليدوية قرار المستخدم وحده.
     */
    private suspend fun runWithBoundedRetries(
        conn: ProviderConnection,
        key: String,
        model: String,
        request: GenerationRequest,
        onProgressDelta: ((String) -> Unit)?
    ): AttemptOutcome {
        var retries = 0
        while (true) {
            val outcome = runSingleConnection(conn, key, model, request, onProgressDelta)
            if (outcome is AttemptOutcome.Failed &&
                conn.costTier == CostTier.FREE &&
                outcome.retryAfterSeconds == null &&
                ProviderErrorClassifier.isTransientRetryable(outcome.kind) &&
                retries < maxTransientRetries
            ) {
                retries++
                continue
            }
            return outcome
        }
    }

    private suspend fun runSingleConnection(
        conn: ProviderConnection,
        key: String,
        model: String,
        request: GenerationRequest,
        onProgressDelta: ((String) -> Unit)?
    ): AttemptOutcome {
        val partial = StringBuilder()
        var completedText: String? = null
        val startedAt = System.currentTimeMillis()
        return try {
            transport.stream(conn, key, model, request).collect { event ->
                when (event) {
                    is GenerationEvent.TextDelta -> {
                        partial.appendBounded(event.text)
                        onProgressDelta?.invoke(event.text)
                    }
                    is GenerationEvent.Completed -> {
                        completedText = event.text
                    }
                }
            }
            val finalText = (completedText ?: partial.toString()).trim()
            if (finalText.isBlank()) {
                metricsStore?.recordFailure(conn.id)
                AttemptOutcome.Failed(ProviderFailureKind.PROTOCOL_INCOMPATIBLE, "لم يُرجع المزوّد نصاً.")
            } else {
                metricsStore?.recordSuccess(conn.id, System.currentTimeMillis() - startedAt)
                val estTokens = ((request.instruction.length + finalText.length) / 4L).coerceAtLeast(1L)
                usageTracker?.recordUsage(conn.id, estTokens)
                AttemptOutcome.Succeeded(finalText)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            metricsStore?.recordFailure(conn.id)
            val kind = ProviderErrorClassifier.classifyThrowable(e)
            val msg = e.message?.takeIf { it.isNotBlank() } ?: kind.defaultMessageAr
            if (partial.isNotEmpty()) {
                AttemptOutcome.PartialFailed(partial.toString(), kind, msg)
            } else {
                AttemptOutcome.Failed(
                    kind, msg,
                    retryAfterSeconds = (e as? ProviderCallException)?.retryAfterSeconds
                )
            }
        }
    }

    private fun attachHandoff(
        request: GenerationRequest,
        continuity: ContinuitySnapshot
    ): GenerationRequest {
        val handoff = ContinuityPacketBuilder.buildHandoffPrompt(
            snapshot = continuity,
            currentRequest = request.instruction,
            recentTurns = request.conversationHistory
        )
        val mergedSystem = buildString {
            if (!request.assistantSystemInstruction.isNullOrBlank()) {
                appendLine(request.assistantSystemInstruction)
                appendLine()
            }
            append(handoff)
        }
        return request.copy(assistantSystemInstruction = mergedSystem)
    }

    private sealed interface AttemptOutcome {
        data class Succeeded(val text: String) : AttemptOutcome
        data class PartialFailed(
            val partialText: String,
            val kind: ProviderFailureKind,
            val messageAr: String
        ) : AttemptOutcome
        data class Failed(
            val kind: ProviderFailureKind,
            val messageAr: String,
            val retryAfterSeconds: Long? = null
        ) : AttemptOutcome
    }
}
