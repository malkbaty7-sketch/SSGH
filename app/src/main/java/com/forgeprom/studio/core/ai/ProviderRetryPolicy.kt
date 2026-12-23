package com.forgeprom.studio.core.ai

import com.forgeprom.studio.domain.TokenEstimate

/**
 * سياسة إعادة محاولة وكلفة قبل الإرسال (تعميق 2) — منطق نقي مختبر.
 *
 * قواعد محمد الملزمة: لا إعادة إرسال تلقائية لطلب مدفوع أو مجهول الكلفة،
 * احترام Retry-After الذي أرسله المزوّد، والسحابة بموافقة صريحة فقط.
 * هذه السياسة تقرر ولا ترسل؛ التنفيذ يبقى عند المستدعي.
 */
enum class RetryDecision {
    /** إعادة تلقائية آمنة بعد الانتظار المحدد (طلب غير مدفوع وعابر). */
    AUTO_RETRY_AFTER_WAIT,
    /** لا إعادة تلقائية؛ يعرض على المستخدم زر إعادة يدوية. */
    MANUAL_ONLY,
    /** لا إعادة أصلًا حتى يتغير شيء (مفتاح/موافقة/سلامة/بروتوكول). */
    DO_NOT_RETRY
}

data class RetryPlan(
    val decision: RetryDecision,
    val waitSeconds: Long,
    val reasonAr: String
)

object ProviderRetryPolicy {

    const val MAX_AUTO_ATTEMPTS = 2
    const val BASE_BACKOFF_SECONDS = 2L
    const val MAX_BACKOFF_SECONDS = 60L

    /**
     * @param attempt رقم المحاولة التي فشلت للتو (1 = أول فشل).
     * @param paidOrUnknownCost طلب قد يكلّف مالًا أو كلفته مجهولة.
     * @param retryAfterSeconds تعليمة المزوّد إن أرسلها.
     */
    fun plan(
        kind: ProviderFailureKind,
        attempt: Int,
        paidOrUnknownCost: Boolean,
        retryAfterSeconds: Long? = null
    ): RetryPlan {
        val providerWait = retryAfterSeconds?.takeIf { it > 0 }
        return when (kind) {
            ProviderFailureKind.AUTH_INVALID,
            ProviderFailureKind.SAFETY_BLOCKED,
            ProviderFailureKind.PROTOCOL_INCOMPATIBLE,
            ProviderFailureKind.DISABLED_CONNECTION,
            ProviderFailureKind.REQUEST_TOO_LARGE,
            ProviderFailureKind.CONSENT_REQUIRED -> RetryPlan(
                RetryDecision.DO_NOT_RETRY, providerWait ?: 0,
                "لن تنجح الإعادة قبل تغيير الإعداد أو الموافقة أو نص الطلب."
            )
            ProviderFailureKind.QUOTA_EXCEEDED,
            ProviderFailureKind.MODEL_UNAVAILABLE -> RetryPlan(
                RetryDecision.MANUAL_ONLY, providerWait ?: 0,
                "الحصة أو النموذج غير متاحين؛ الإعادة يدوية فقط بعد الانتظار أو تبديل المزوّد بموافقتك."
            )
            ProviderFailureKind.TRANSIENT_NETWORK,
            ProviderFailureKind.SERVICE_UNAVAILABLE -> when {
                paidOrUnknownCost -> RetryPlan(
                    RetryDecision.MANUAL_ONLY, providerWait ?: backoffSeconds(attempt),
                    "طلب مدفوع أو مجهول الكلفة: لا إعادة إرسال تلقائية حتى لا تُحتسب مرتين."
                )
                attempt >= MAX_AUTO_ATTEMPTS -> RetryPlan(
                    RetryDecision.MANUAL_ONLY, providerWait ?: backoffSeconds(attempt),
                    "استُنفدت المحاولات التلقائية الآمنة؛ الإعادة التالية يدوية."
                )
                else -> RetryPlan(
                    RetryDecision.AUTO_RETRY_AFTER_WAIT,
                    maxOf(providerWait ?: 0, backoffSeconds(attempt)),
                    "فشل عابر غير مدفوع؛ إعادة واحدة آمنة بعد الانتظار مع احترام Retry-After."
                )
            }
        }
    }

    /** تراجع أسي محدود: 2، 4، 8… حتى 60 ثانية. */
    fun backoffSeconds(attempt: Int): Long {
        val safeAttempt = attempt.coerceIn(1, 10)
        var wait = BASE_BACKOFF_SECONDS
        repeat(safeAttempt - 1) { wait = (wait * 2).coerceAtMost(MAX_BACKOFF_SECONDS) }
        return wait.coerceAtMost(MAX_BACKOFF_SECONDS)
    }
}

/**
 * تقدير كلفة قبل الإرسال من أسعار يدخلها المستخدم بنفسه (لا أسعار مضمنة
 * مدعاة تتقادم). بلا سعر تكون الكلفة «مجهولة» صراحة لا صفرًا.
 */
data class CostEstimate(
    val known: Boolean,
    val minCost: Double,
    val maxCost: Double,
    val currency: String,
    val overBudget: Boolean
) {
    fun labelAr(): String = if (!known) {
        "الكلفة مجهولة: لم تُدخل سعر المزوّد، فلا إعادة إرسال تلقائية."
    } else {
        "كلفة تقديرية قبل الإرسال: بين ${format(minCost)} و${format(maxCost)} $currency" +
            if (overBudget) " — تتجاوز ميزانيتك المحددة." else "."
    }

    private fun format(value: Double): String =
        if (value < 0.01) "%.4f".format(value) else "%.2f".format(value)
}

object CostEstimator {

    /**
     * @param inputPricePer1k سعر ألف رمز إدخال بعملة المستخدم، null = مجهول.
     * @param outputPricePer1k سعر ألف رمز إخراج، null = مجهول.
     * @param budget سقف اختياري؛ التجاوز يُحسب على الحد الأقصى.
     */
    fun estimate(
        tokens: TokenEstimate,
        inputPricePer1k: Double?,
        outputPricePer1k: Double?,
        currency: String = "USD",
        budget: Double? = null
    ): CostEstimate {
        val validInput = inputPricePer1k?.takeIf { it.isFinite() && it >= 0 }
        val validOutput = outputPricePer1k?.takeIf { it.isFinite() && it >= 0 }
        if (validInput == null || validOutput == null) {
            return CostEstimate(false, 0.0, 0.0, currency, overBudget = false)
        }
        val inputCost = tokens.inputTokens / 1000.0 * validInput
        val maxOutputCost = tokens.maxOutputTokens / 1000.0 * validOutput
        val max = inputCost + maxOutputCost
        return CostEstimate(
            known = true,
            minCost = inputCost,
            maxCost = max,
            currency = currency.ifBlank { "USD" },
            overBudget = budget != null && budget.isFinite() && max > budget
        )
    }
}
