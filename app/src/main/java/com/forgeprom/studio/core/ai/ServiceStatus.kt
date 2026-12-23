package com.forgeprom.studio.core.ai

/** حالة خدمة/محرك كما تُعرض للمستخدم: متاحة، تحتاج إعدادًا، أو فشلت. */
enum class ServiceState(val labelAr: String) {
    AVAILABLE("متاحة"),
    NEEDS_SETUP("تحتاج إعدادًا"),
    FAILED("فشلت")
}

/** بطاقة حالة صادقة: الحالة وسببها المبني على الواقع والإجراء التالي. */
data class ServiceStatusCard(
    val id: String,
    val name: String,
    val state: ServiceState,
    val reasonAr: String,
    val nextActionAr: String
)

/**
 * يبني بطاقات حالة لكل محرك واتصال مزوّد من الحالة الفعلية فقط:
 * موافقة السحابة، وجود مفتاح، تفعيل الاتصال، وآخر فحص مسجل.
 * لا يدّعي نجاحًا لم يُفحص، ويصرّح أن المحركات السحابية لم تُختبر
 * بمفاتيح حقيقية بعد.
 */
object ServiceStatusBuilder {

    fun build(
        cloudConsent: Boolean,
        engines: List<EngineStatus>,
        connections: List<ProviderConnection>,
        hasConnectionKey: (String) -> Boolean
    ): List<ServiceStatusCard> =
        engines.map { engineCard(it, cloudConsent) } +
            connections.map { connectionCard(it, cloudConsent, hasConnectionKey(it.id)) }

    private fun engineCard(status: EngineStatus, cloudConsent: Boolean): ServiceStatusCard =
        when {
            status.id == "local.rules" -> ServiceStatusCard(
                id = status.id,
                name = status.label,
                state = ServiceState.AVAILABLE,
                reasonAr = "يعمل على الجهاز دون إنترنت ودون مفتاح.",
                nextActionAr = "لا إجراء لازم؛ هو المسار المحلي الافتراضي."
            )
            status.id == "local.neural" && status.isReady -> ServiceStatusCard(
                id = status.id,
                name = status.label,
                state = ServiceState.AVAILABLE,
                reasonAr = status.statusLabel,
                nextActionAr = "لا إجراء لازم؛ الاستدلال على الجهاز دون اتصال."
            )
            status.id == "local.neural" -> ServiceStatusCard(
                id = status.id,
                name = status.label,
                state = ServiceState.NEEDS_SETUP,
                reasonAr = status.statusLabel,
                nextActionAr = "استورد حزمة نموذج متوافقة من قسم النموذج العصبي في هذه الشاشة."
            )
            !status.isReady -> ServiceStatusCard(
                id = status.id,
                name = status.label,
                state = ServiceState.NEEDS_SETUP,
                reasonAr = status.statusLabel,
                nextActionAr = "أضف مفتاح API من قسم المفاتيح أو من إدارة المزوّدين."
            )
            !cloudConsent -> ServiceStatusCard(
                id = status.id,
                name = status.label,
                state = ServiceState.NEEDS_SETUP,
                reasonAr = "مفتاح مضبوط لكن موافقة السحابة غير ممنوحة، فلن يُرسل شيء.",
                nextActionAr = "فعّل موافقة السحابة من الإعدادات عند الحاجة فقط."
            )
            else -> ServiceStatusCard(
                id = status.id,
                name = status.label,
                state = ServiceState.AVAILABLE,
                reasonAr = "مفتاح مضبوط وموافقة ممنوحة — لم يُختبر بمفتاح حقيقي بعد.",
                nextActionAr = "جرّب طلبًا قصيرًا بوعي بكلفة المزوّد وحدوده."
            )
        }

    private fun connectionCard(
        connection: ProviderConnection,
        cloudConsent: Boolean,
        hasKey: Boolean
    ): ServiceStatusCard {
        val id = "connection:${connection.id}"
        return when {
            !connection.enabled -> ServiceStatusCard(
                id, connection.name, ServiceState.NEEDS_SETUP,
                reasonAr = "الاتصال معطّل حاليًا.",
                nextActionAr = "فعّله من بطاقته في إدارة المزوّدين."
            )
            connection.requiresKey && !hasKey -> ServiceStatusCard(
                id, connection.name, ServiceState.NEEDS_SETUP,
                reasonAr = "لا مفتاح محفوظ لهذا الاتصال.",
                nextActionAr = "أضف مفتاح API من إدارة المزوّدين."
            )
            !cloudConsent -> ServiceStatusCard(
                id, connection.name, ServiceState.NEEDS_SETUP,
                reasonAr = "موافقة السحابة غير ممنوحة، فلن يُرسل شيء.",
                nextActionAr = "فعّل موافقة السحابة من الإعدادات عند الحاجة فقط."
            )
            connection.health == ConnectionHealth.HEALTHY -> ServiceStatusCard(
                id, connection.name, ServiceState.AVAILABLE,
                reasonAr = "آخر فحص مسجل ناجح.",
                nextActionAr = "لا إجراء لازم؛ راقب الحصة لدى المزوّد."
            )
            connection.health == ConnectionHealth.UNTESTED -> ServiceStatusCard(
                id, connection.name, ServiceState.NEEDS_SETUP,
                reasonAr = "لم يُفحص هذا الاتصال بعد.",
                nextActionAr = "شغّل فحص المصادقة من إدارة المزوّدين؛ لا يستهلك رصيد توليد."
            )
            else -> ServiceStatusCard(
                id, connection.name, ServiceState.FAILED,
                reasonAr = connection.lastError.ifBlank { connection.health.labelAr },
                nextActionAr = when (connection.health) {
                    ConnectionHealth.AUTH_ERROR -> "تحقّق من المفتاح ثم أعد فحص المصادقة."
                    ConnectionHealth.QUOTA_EXCEEDED -> "انتظر تجدد الحصة أو بدّل إلى اتصال آخر."
                    ConnectionHealth.MODEL_UNAVAILABLE -> "اختر نموذجًا متاحًا من إدارة المزوّدين."
                    ConnectionHealth.NETWORK_ERROR -> "تحقّق من الشبكة ثم أعد الفحص يدويًا."
                    else -> "تحقّق من العنوان والبروتوكول في إعدادات الاتصال."
                }
            )
        }
    }
}
