package com.forgeprom.studio.core.ai

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Structured failure classification for provider requests. */
enum class ProviderFailureKind(
    val failoverEligible: Boolean,
    val health: ConnectionHealth,
    val defaultMessageAr: String
) {
    AUTH_INVALID(
        failoverEligible = false,
        health = ConnectionHealth.AUTH_ERROR,
        defaultMessageAr = "مفتاح API مرفوض أو غير صالح. تحقّق من المفتاح في مركز المزوّدين."
    ),
    QUOTA_EXCEEDED(
        failoverEligible = true,
        health = ConnectionHealth.QUOTA_EXCEEDED,
        defaultMessageAr = "نفدت الحصة أو الرصيد لدى هذا المزوّد."
    ),
    MODEL_UNAVAILABLE(
        failoverEligible = true,
        health = ConnectionHealth.MODEL_UNAVAILABLE,
        defaultMessageAr = "النموذج المحدّد غير متاح حالياً لدى هذا المزوّد."
    ),
    SERVICE_UNAVAILABLE(
        failoverEligible = true,
        health = ConnectionHealth.NETWORK_ERROR,
        defaultMessageAr = "خدمة المزوّد متوقفة مؤقتاً أو تعذّر الاستمرار."
    ),
    TRANSIENT_NETWORK(
        failoverEligible = true,
        health = ConnectionHealth.NETWORK_ERROR,
        defaultMessageAr = "تعذّر الاتصال بالشبكة أو انتهت مهلة الانتظار."
    ),
    SAFETY_BLOCKED(
        failoverEligible = false,
        health = ConnectionHealth.HEALTHY,
        defaultMessageAr = "تم رفض الطلب وفق قيود السلامة لدى المزوّد."
    ),
    PROTOCOL_INCOMPATIBLE(
        failoverEligible = false,
        health = ConnectionHealth.PROTOCOL_ERROR,
        defaultMessageAr = "استجابة المزوّد غير متوافقة مع البروتوكول المحدّد."
    ),
    DISABLED_CONNECTION(
        failoverEligible = false,
        health = ConnectionHealth.UNTESTED,
        defaultMessageAr = "هذا الاتصال معطّل حالياً. فعّله من مركز المزوّدين لاستخدامه."
    ),
    CONSENT_REQUIRED(
        failoverEligible = false,
        health = ConnectionHealth.UNTESTED,
        defaultMessageAr = "موافقة السحابة غير ممنوحة — لا يُرسل أي محتوى دون موافقة صريحة."
    ),
    // تعميق 2: طلب أكبر من حد المزوّد/النموذج — تقصير السياق هو الإصلاح،
    // لا تبديل المزوّد ولا إعادة الإرسال كما هو.
    REQUEST_TOO_LARGE(
        failoverEligible = false,
        health = ConnectionHealth.PROTOCOL_ERROR,
        defaultMessageAr = "الطلب أكبر من حد المزوّد أو النموذج. قصّر السياق أو قسّم الطلب ثم أعد يدويًا."
    )
}

/**
 * Exception carrying structured failure metadata for failover orchestration.
 * [retryAfterSeconds] is the provider's own Retry-After instruction when it
 * sent one; callers must not auto-retry before it. [requestId] is the
 * provider's X-Request-Id (sanitized) for support reports, never a key.
 */
class ProviderCallException(
    val kind: ProviderFailureKind,
    val httpCode: Int? = null,
    override val message: String = kind.defaultMessageAr,
    cause: Throwable? = null,
    val retryAfterSeconds: Long? = null,
    val requestId: String? = null
) : RuntimeException(message, cause)

object ProviderErrorClassifier {

    fun classifyHttp(code: Int, bodySnippet: String = ""): ProviderFailureKind {
        val lower = bodySnippet.lowercase()
        return when (code) {
            401, 403 -> ProviderFailureKind.AUTH_INVALID
            402, 429 -> ProviderFailureKind.QUOTA_EXCEEDED
            404, 410 -> ProviderFailureKind.MODEL_UNAVAILABLE
            408 -> ProviderFailureKind.TRANSIENT_NETWORK
            413, 414, 431 -> ProviderFailureKind.REQUEST_TOO_LARGE
            301, 302, 303, 307, 308 -> ProviderFailureKind.PROTOCOL_INCOMPATIBLE
            400, 409, 422 -> when {
                containsSafetySignal(lower) -> ProviderFailureKind.SAFETY_BLOCKED
                containsTooLargeSignal(lower) -> ProviderFailureKind.REQUEST_TOO_LARGE
                containsQuotaSignal(lower) -> ProviderFailureKind.QUOTA_EXCEEDED
                containsModelSignal(lower) -> ProviderFailureKind.MODEL_UNAVAILABLE
                containsAuthSignal(lower) -> ProviderFailureKind.AUTH_INVALID
                else -> ProviderFailureKind.PROTOCOL_INCOMPATIBLE
            }
            in 500..599 -> ProviderFailureKind.SERVICE_UNAVAILABLE
            else -> ProviderFailureKind.PROTOCOL_INCOMPATIBLE
        }
    }

    fun classifyThrowable(error: Throwable): ProviderFailureKind = when (error) {
        is ProviderCallException -> error.kind
        is SecurityException -> ProviderFailureKind.CONSENT_REQUIRED
        is SocketTimeoutException, is UnknownHostException, is IOException -> ProviderFailureKind.TRANSIENT_NETWORK
        else -> {
            val msg = error.message.orEmpty().lowercase()
            when {
                containsSafetySignal(msg) -> ProviderFailureKind.SAFETY_BLOCKED
                containsQuotaSignal(msg) -> ProviderFailureKind.QUOTA_EXCEEDED
                containsAuthSignal(msg) -> ProviderFailureKind.AUTH_INVALID
                else -> ProviderFailureKind.PROTOCOL_INCOMPATIBLE
            }
        }
    }

    fun isTransientRetryable(kind: ProviderFailureKind): Boolean =
        kind == ProviderFailureKind.TRANSIENT_NETWORK || kind == ProviderFailureKind.SERVICE_UNAVAILABLE

    /**
     * Parses a Retry-After header: delta-seconds or an HTTP-date.
     * Returns null for missing/invalid/past values; capped at one day so a
     * hostile header cannot park the app forever.
     */
    fun parseRetryAfterSeconds(headerValue: String?, nowMillis: Long = System.currentTimeMillis()): Long? {
        val raw = headerValue?.trim().orEmpty()
        if (raw.isEmpty()) return null
        raw.toLongOrNull()?.let { seconds ->
            return seconds.takeIf { it > 0 }?.coerceAtMost(MAX_RETRY_AFTER_SECONDS)
        }
        val dateMillis = runCatching {
            java.time.ZonedDateTime.parse(
                raw, java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME
            ).toInstant().toEpochMilli()
        }.getOrNull() ?: return null
        val seconds = (dateMillis - nowMillis + 999) / 1000
        return seconds.takeIf { it > 0 }?.coerceAtMost(MAX_RETRY_AFTER_SECONDS)
    }

    /** Keeps only a short, safe request-id token for display/support. */
    fun sanitizeRequestId(headerValue: String?): String? {
        val raw = headerValue?.trim().orEmpty()
        if (raw.isEmpty() || raw.length > 128) return null
        return raw.takeIf { value -> value.all { it.isLetterOrDigit() || it in "-_." } }
    }

    /** Arabic user message for an HTTP failure, with wait + request id. */
    fun httpErrorMessage(
        kind: ProviderFailureKind,
        httpCode: Int,
        retryAfterSeconds: Long? = null,
        requestId: String? = null
    ): String = buildString {
        append(kind.defaultMessageAr)
        append(" (HTTP ").append(httpCode).append(')')
        if (retryAfterSeconds != null && retryAfterSeconds > 0) {
            append(" انتظر ").append(retryAfterSeconds)
                .append(" ثانية قبل إعادة المحاولة يدويًا؛ لن يُعاد الإرسال تلقائيًا قبلها.")
        }
        if (!requestId.isNullOrBlank()) {
            append(" معرّف الطلب: ").append(requestId)
        }
    }

    const val MAX_RETRY_AFTER_SECONDS: Long = 86_400L

    /** Builds the unified HTTP exception from raw response headers. */
    fun exceptionForHttp(
        httpCode: Int,
        bodySnippet: String = "",
        retryAfterHeader: String? = null,
        requestIdHeader: String? = null
    ): ProviderCallException {
        val kind = classifyHttp(httpCode, bodySnippet)
        val retryAfter = parseRetryAfterSeconds(retryAfterHeader)
        val requestId = sanitizeRequestId(requestIdHeader)
        return ProviderCallException(
            kind = kind,
            httpCode = httpCode,
            message = httpErrorMessage(kind, httpCode, retryAfter, requestId),
            retryAfterSeconds = retryAfter,
            requestId = requestId
        )
    }

    private fun containsSafetySignal(text: String): Boolean =
        text.contains("safety") || text.contains("content_policy") ||
            text.contains("moderation") || text.contains("blocked") ||
            text.contains("refusal")

    private fun containsQuotaSignal(text: String): Boolean =
        text.contains("quota") || text.contains("rate_limit") ||
            text.contains("rate limit") || text.contains("insufficient_quota") ||
            text.contains("billing") || text.contains("credit") ||
            text.contains("exhausted")

    private fun containsModelSignal(text: String): Boolean =
        text.contains("model_not_found") || text.contains("model not found") ||
            text.contains("does not exist") || text.contains("decommissioned") ||
            text.contains("unsupported model")

    private fun containsAuthSignal(text: String): Boolean =
        text.contains("unauthorized") || text.contains("invalid api key") ||
            text.contains("invalid_api_key") || text.contains("forbidden") ||
            text.contains("authentication") || text.contains("api key not valid") ||
            text.contains("permission denied") || text.contains("permission_denied")

    private fun containsTooLargeSignal(text: String): Boolean =
        text.contains("context_length") || text.contains("context length") ||
            text.contains("too large") || text.contains("too long") ||
            text.contains("max_tokens") && text.contains("exceed") ||
            text.contains("payload too large") || text.contains("request too large")
}
