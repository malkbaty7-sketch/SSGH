package com.forgeprom.studio.core.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** عدّاد استعمال خدمة واحدة: نجاح وفشل فقط، بلا أي محتوى. */
data class ServiceUsage(
    val serviceId: String,
    val label: String,
    val successCount: Int = 0,
    val failureCount: Int = 0,
    val lastUsedAt: Long = 0L
) {
    val totalCount: Int get() = successCount + failureCount
}

/** واجهة تسجيل ضيقة تحقن في المحركات؛ الافتراضي بلا تسجيل في الاختبارات. */
fun interface UsageCounterSink {
    fun record(serviceId: String, label: String, success: Boolean)
}

/**
 * عدّادات استعمال محلية فقط: تُحفظ على الجهاز، تُعرض في «بياناتي»،
 * وتُصدَّر أو تُمسح يدويًا بفعل المستخدم. صفر إرسال تلقائي، ولا
 * معرّفات جهاز، ولا نصوص طلبات أو نتائج.
 */
class LocalUsageCounters internal constructor(
    private val prefs: SharedPreferences
) : UsageCounterSink {

    constructor(context: Context) : this(
        context.getSharedPreferences("forgeprom_local_usage", Context.MODE_PRIVATE)
    )

    private val _usage = MutableStateFlow(loadAll())
    val usage: StateFlow<List<ServiceUsage>> = _usage.asStateFlow()

    @Synchronized
    override fun record(serviceId: String, label: String, success: Boolean) {
        val now = System.currentTimeMillis()
        val current = _usage.value.firstOrNull { it.serviceId == serviceId }
            ?: ServiceUsage(serviceId, label)
        val updated = current.copy(
            label = label.ifBlank { current.label },
            successCount = current.successCount + if (success) 1 else 0,
            failureCount = current.failureCount + if (success) 0 else 1,
            lastUsedAt = now
        )
        val obj = JSONObject()
            .put("label", updated.label)
            .put("successCount", updated.successCount)
            .put("failureCount", updated.failureCount)
            .put("lastUsedAt", updated.lastUsedAt)
        prefs.edit().putString("u_$serviceId", obj.toString()).apply()
        _usage.value = (_usage.value.filter { it.serviceId != serviceId } + updated)
            .sortedBy { it.label }
    }

    @Synchronized
    fun clear() {
        val editor = prefs.edit()
        prefs.all.keys.filter { it.startsWith("u_") }.forEach { editor.remove(it) }
        editor.apply()
        _usage.value = emptyList()
    }

    fun exportText(): String = formatExport(_usage.value)

    private fun loadAll(): List<ServiceUsage> {
        val out = mutableListOf<ServiceUsage>()
        prefs.all.forEach { (key, value) ->
            if (!key.startsWith("u_") || value !is String) return@forEach
            runCatching {
                val o = JSONObject(value)
                out += ServiceUsage(
                    serviceId = key.removePrefix("u_"),
                    label = o.optString("label", key.removePrefix("u_")),
                    successCount = o.optInt("successCount", 0),
                    failureCount = o.optInt("failureCount", 0),
                    lastUsedAt = o.optLong("lastUsedAt", 0L)
                )
            }
        }
        return out.sortedBy { it.label }
    }

    companion object {
        /** نص تصدير يدوي: أعداد فقط، بلا محتوى ولا مفاتيح. */
        fun formatExport(usage: List<ServiceUsage>): String = buildString {
            appendLine("Forgeprom — عدّادات استعمال محلية (تصدير يدوي)")
            appendLine("هذه الأعداد حُفظت على الجهاز فقط ولم تُرسل تلقائيًا إلى أي جهة.")
            if (usage.isEmpty()) {
                appendLine("لا استعمال مسجل بعد.")
            } else {
                usage.sortedBy { it.label }.forEach { item ->
                    appendLine(
                        "- ${item.label} (${item.serviceId}): " +
                            "نجاح ${item.successCount} · فشل ${item.failureCount} · " +
                            "المجموع ${item.totalCount}"
                    )
                }
            }
        }.trimEnd()
    }
}
