package com.forgeprom.studio.domain

/**
 * قالب بلاغ عطل يجمع إصدارًا ونظامًا وجهازًا فقط — دون أي محتوى من
 * مشاريع المستخدم أو مفاتيحه أو طلباته. المستخدم ينسخه ويرسله بنفسه؛
 * لا إرسال تلقائي من التطبيق.
 */
object BugReportTemplate {

    fun build(
        versionName: String,
        versionCode: Int,
        androidRelease: String,
        sdkInt: Int,
        manufacturer: String,
        model: String,
        localeTag: String,
        lastRequestId: String? = null
    ): String = buildString {
        appendLine("بلاغ عطل — Forgeprom Code Studio")
        appendLine("الإصدار: ${clean(versionName)} ($versionCode)")
        appendLine("النظام: Android ${clean(androidRelease)} (SDK $sdkInt)")
        appendLine("الجهاز: ${clean(manufacturer)} ${clean(model)}".trimEnd())
        appendLine("لغة الواجهة: ${clean(localeTag)}")
        if (!lastRequestId.isNullOrBlank()) {
            appendLine("معرّف طلب المزوّد (إن وجد): ${clean(lastRequestId)}")
        }
        appendLine()
        appendLine("وصف المشكلة:")
        appendLine("خطوات إعادة الإنتاج:")
        appendLine("النتيجة المتوقعة:")
        appendLine("النتيجة الفعلية:")
        appendLine()
        append("ملاحظة: هذا القالب لا يحتوي أي محتوى من مشاريعك أو مفاتيحك؛ راجعه قبل الإرسال.")
    }

    /** سطر واحد محدود الطول حتى لا تتسرب نصوص طويلة أو أسطر مزروعة. */
    private fun clean(value: String): String =
        value.replace(Regex("\\s+"), " ").trim().take(80)
}
