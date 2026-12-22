package com.forgeprom.studio.core.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

class ProviderErrorClassifierTest {

    @Test
    fun authErrorsAreNotFailoverEligible() {
        val kind401 = ProviderErrorClassifier.classifyHttp(401, "invalid_api_key")
        val kind403 = ProviderErrorClassifier.classifyHttp(403, "forbidden")
        assertEquals(ProviderFailureKind.AUTH_INVALID, kind401)
        assertEquals(ProviderFailureKind.AUTH_INVALID, kind403)
        assertFalse(kind401.failoverEligible)
        assertFalse(kind403.failoverEligible)
    }

    @Test
    fun quotaAndModelAndServerErrorsAreFailoverEligible() {
        assertTrue(ProviderErrorClassifier.classifyHttp(429, "rate_limit").failoverEligible)
        assertTrue(ProviderErrorClassifier.classifyHttp(402, "insufficient_quota").failoverEligible)
        assertTrue(ProviderErrorClassifier.classifyHttp(404, "model_not_found").failoverEligible)
        assertTrue(ProviderErrorClassifier.classifyHttp(503, "service unavailable").failoverEligible)
    }

    @Test
    fun safetyRefusalIsNotFailoverEligible() {
        val kind = ProviderErrorClassifier.classifyHttp(400, "blocked by safety content_policy")
        assertEquals(ProviderFailureKind.SAFETY_BLOCKED, kind)
        assertFalse(kind.failoverEligible)
    }

    @Test
    fun redirectsAreClassifiedAsProtocolIncompatible() {
        val kind = ProviderErrorClassifier.classifyHttp(302, "")
        assertEquals(ProviderFailureKind.PROTOCOL_INCOMPATIBLE, kind)
        assertFalse(kind.failoverEligible)
    }

    @Test
    fun retryAfterSecondsDateAndInvalidValues() {
        assertEquals(30L, ProviderErrorClassifier.parseRetryAfterSeconds("30"))
        assertEquals(30L, ProviderErrorClassifier.parseRetryAfterSeconds(" 30 "))
        assertEquals(null, ProviderErrorClassifier.parseRetryAfterSeconds(null))
        assertEquals(null, ProviderErrorClassifier.parseRetryAfterSeconds(""))
        assertEquals(null, ProviderErrorClassifier.parseRetryAfterSeconds("soon"))
        assertEquals(null, ProviderErrorClassifier.parseRetryAfterSeconds("0"))
        assertEquals(null, ProviderErrorClassifier.parseRetryAfterSeconds("-5"))
        // سقف يوم واحد ضد ترويسة عدائية
        assertEquals(
            ProviderErrorClassifier.MAX_RETRY_AFTER_SECONDS,
            ProviderErrorClassifier.parseRetryAfterSeconds("99999999")
        )
        val now = java.time.ZonedDateTime.parse(
            "Wed, 23 Dec 2026 00:00:00 GMT",
            java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
        ).toInstant().toEpochMilli()
        assertEquals(
            120L,
            ProviderErrorClassifier.parseRetryAfterSeconds(
                "Wed, 23 Dec 2026 00:02:00 GMT", nowMillis = now
            )
        )
        assertEquals(
            null,
            ProviderErrorClassifier.parseRetryAfterSeconds(
                "Tue, 22 Dec 2026 00:00:00 GMT", nowMillis = now
            )
        )
    }

    @Test
    fun requestIdIsSanitizedAndShownWithWaitHint() {
        assertEquals("req-123_abc", ProviderErrorClassifier.sanitizeRequestId(" req-123_abc "))
        assertEquals(null, ProviderErrorClassifier.sanitizeRequestId("bad id with spaces"))
        assertEquals(null, ProviderErrorClassifier.sanitizeRequestId("x".repeat(200)))
        assertEquals(null, ProviderErrorClassifier.sanitizeRequestId(null))

        val ex = ProviderErrorClassifier.exceptionForHttp(
            httpCode = 429, bodySnippet = "rate_limit",
            retryAfterHeader = "45", requestIdHeader = "req-9"
        )
        assertEquals(ProviderFailureKind.QUOTA_EXCEEDED, ex.kind)
        assertEquals(45L, ex.retryAfterSeconds)
        assertEquals("req-9", ex.requestId)
        assertTrue(ex.message.contains("HTTP 429"))
        assertTrue(ex.message.contains("45 ثانية"))
        assertTrue(ex.message.contains("req-9"))
        assertTrue(ex.message.contains("لن يُعاد الإرسال تلقائيًا"))
    }

    @Test
    fun timeoutsAreTransientAndRetryable() {
        val kind = ProviderErrorClassifier.classifyThrowable(SocketTimeoutException("timeout"))
        assertEquals(ProviderFailureKind.TRANSIENT_NETWORK, kind)
        assertTrue(kind.failoverEligible)
        assertTrue(ProviderErrorClassifier.isTransientRetryable(kind))
    }
}
