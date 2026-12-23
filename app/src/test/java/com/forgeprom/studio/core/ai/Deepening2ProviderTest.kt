package com.forgeprom.studio.core.ai

import com.forgeprom.studio.domain.TokenEstimate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** تعميق 2: تصنيف أدق، سياسة إعادة، كلفة قبل الإرسال، بصمة نموذج. */
class Deepening2ProviderTest {

    @Test
    fun `finer http classification`() {
        assertEquals(
            ProviderFailureKind.TRANSIENT_NETWORK,
            ProviderErrorClassifier.classifyHttp(408)
        )
        assertEquals(
            ProviderFailureKind.REQUEST_TOO_LARGE,
            ProviderErrorClassifier.classifyHttp(413)
        )
        assertEquals(
            ProviderFailureKind.REQUEST_TOO_LARGE,
            ProviderErrorClassifier.classifyHttp(400, "context_length_exceeded")
        )
        assertEquals(
            ProviderFailureKind.AUTH_INVALID,
            ProviderErrorClassifier.classifyHttp(400, "API key not valid")
        )
        assertFalse(ProviderFailureKind.REQUEST_TOO_LARGE.failoverEligible)
    }

    @Test
    fun `paid or unknown cost never auto resends`() {
        val plan = ProviderRetryPolicy.plan(
            ProviderFailureKind.TRANSIENT_NETWORK, attempt = 1, paidOrUnknownCost = true
        )
        assertEquals(RetryDecision.MANUAL_ONLY, plan.decision)
    }

    @Test
    fun `free transient retries once respecting retry-after`() {
        val plan = ProviderRetryPolicy.plan(
            ProviderFailureKind.SERVICE_UNAVAILABLE, attempt = 1,
            paidOrUnknownCost = false, retryAfterSeconds = 30
        )
        assertEquals(RetryDecision.AUTO_RETRY_AFTER_WAIT, plan.decision)
        assertEquals(30L, plan.waitSeconds)
        val exhausted = ProviderRetryPolicy.plan(
            ProviderFailureKind.TRANSIENT_NETWORK, attempt = 2, paidOrUnknownCost = false
        )
        assertEquals(RetryDecision.MANUAL_ONLY, exhausted.decision)
    }

    @Test
    fun `auth safety consent and too large never retry`() {
        for (kind in listOf(
            ProviderFailureKind.AUTH_INVALID,
            ProviderFailureKind.SAFETY_BLOCKED,
            ProviderFailureKind.CONSENT_REQUIRED,
            ProviderFailureKind.REQUEST_TOO_LARGE
        )) {
            assertEquals(
                RetryDecision.DO_NOT_RETRY,
                ProviderRetryPolicy.plan(kind, 1, paidOrUnknownCost = false).decision
            )
        }
        assertEquals(2L, ProviderRetryPolicy.backoffSeconds(1))
        assertEquals(60L, ProviderRetryPolicy.backoffSeconds(10))
    }

    @Test
    fun `cost estimate unknown without user prices and budget check`() {
        val tokens = TokenEstimate(inputTokens = 2000, maxOutputTokens = 1000)
        val unknown = CostEstimator.estimate(tokens, null, null)
        assertFalse(unknown.known)
        assertTrue(unknown.labelAr().contains("مجهولة"))
        val known = CostEstimator.estimate(tokens, 1.0, 2.0, budget = 3.0)
        assertTrue(known.known)
        assertEquals(2.0, known.minCost, 0.0001)
        assertEquals(4.0, known.maxCost, 0.0001)
        assertTrue(known.overBudget)
    }

    @Test
    fun `fingerprint accepts pasted formats and model file sanity`() {
        val hash = "ab".repeat(32)
        assertTrue(NeuralModelCatalog.isValidSha256("sha256:$hash"))
        assertTrue(NeuralModelCatalog.isValidSha256(hash.chunked(8).joinToString(" ")))
        assertEquals(
            NeuralModelCatalog.Verification.AcceptedVerified,
            NeuralModelCatalog.verify(hash, hash.uppercase().chunked(4).joinToString(":"))
        )
        assertTrue(NeuralModelCatalog.modelFileProblems("model.bin", 100_000_000).isNotEmpty())
        assertTrue(NeuralModelCatalog.modelFileProblems("model.task", 1000).isNotEmpty())
        assertTrue(NeuralModelCatalog.modelFileProblems("model.task", 500_000_000).isEmpty())
    }
}
