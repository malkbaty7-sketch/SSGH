package com.forgeprom.studio.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.forgeprom.studio.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.ai.OpenAiCompatEngine
import com.forgeprom.studio.core.ai.UsageHttpException
import com.forgeprom.studio.domain.UsageDay
import com.forgeprom.studio.domain.UsageSummary
import com.forgeprom.studio.ui.components.SectionCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.text.NumberFormat
import java.util.Locale

private data class GatewayJobItem(val id: String, val status: String, val createdAt: String, val result: String)

private fun rateLimitMessage(error: UsageHttpException): String = error.retryAfterSeconds?.let {
    "بلغت حد الطلبات. أعد المحاولة بعد $it ثانية."
} ?: "بلغت حد الطلبات؛ انتظر قليلاً ثم أعد المحاولة."

private fun jobStatusLabel(status: String): String = when (status) {
    "queued" -> "بانتظار التنفيذ"
    "running" -> "قيد التنفيذ"
    "done" -> "مكتملة"
    "failed" -> "فشلت"
    else -> "حالة غير معروفة"
}

private sealed interface JobsState {
    data object Idle : JobsState
    data object Loading : JobsState
    data class Failed(val message: String) : JobsState
    data class Loaded(val jobs: List<GatewayJobItem>) : JobsState
}

private sealed interface AccountState {
    data object Idle : AccountState
    data object Loading : AccountState
    data class Failed(val message: String) : AccountState
    data class Loaded(val plan: String, val limit: Int, val services: List<String>) : AccountState
}

private sealed interface UsageState {
    data object Idle : UsageState
    data object Loading : UsageState
    data class Failed(val message: String) : UsageState
    data class Loaded(val days: List<UsageDay>) : UsageState
}

/**
 * بطاقة استهلاك البوابة (آخر 30 يوماً) للحساب المهيّأ نفسه.
 * سجل مراقبة لا فوترة، ويُقرأ فقط بعد الموافقة السحابية.
 */
@Composable
internal fun GatewayUsage(container: AppContainer, cloudConsent: Boolean) {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UsageState>(UsageState.Idle) }
    var accountState by remember { mutableStateOf<AccountState>(AccountState.Idle) }
    var jobsState by remember { mutableStateOf<JobsState>(JobsState.Idle) }

    fun loadJobs() {
        jobsState = JobsState.Loading
        scope.launch {
            try {
                val settings = container.engines.cloudGate().getOrNull()
                if (settings == null) {
                    jobsState = JobsState.Failed("فعّل الموافقة السحابية قبل الاتصال بالبوابة.")
                    return@launch
                }
                val engine = container.engines.engineById("cloud.openai_compat") as OpenAiCompatEngine
                if (!engine.status(settings).isReady) {
                    jobsState = JobsState.Failed("اضبط عنوان البوابة ورمز الحساب أولاً.")
                    return@launch
                }
                val raw = engine.gatewayJobs()
                jobsState = JobsState.Loaded(buildList {
                    for (i in 0 until raw.length()) {
                        val row = raw.optJSONObject(i) ?: continue
                        val result = row.optJSONObject("result")
                            ?.optJSONArray("choices")?.optJSONObject(0)
                            ?.optJSONObject("message")?.optString("content").orEmpty()
                        add(GatewayJobItem(
                            row.optString("id"), row.optString("status"),
                            row.optString("created_at"), result.take(4000)
                        ))
                    }
                })
            } catch (e: CancellationException) {
                throw e
            } catch (e: UsageHttpException) {
                jobsState = JobsState.Failed(when (e.status) {
                    401, 403 -> "رمز الحساب غير مقبول. تحقّق منه ثم أعد المحاولة."
                    404 -> "سجل المهام غير مفعّل على هذه البوابة."
                    429 -> rateLimitMessage(e)
                    else -> "تعذّر جلب المهام الآن."
                })
            } catch (_: Exception) {
                jobsState = JobsState.Failed("تعذّر جلب المهام. تحقّق من إعداد البوابة والاتصال.")
            }
        }
    }

    fun loadAccount() {
        accountState = AccountState.Loading
        scope.launch {
            try {
                val settings = container.engines.cloudGate().getOrNull()
                if (settings == null) {
                    accountState = AccountState.Failed("فعّل الموافقة السحابية قبل الاتصال بالبوابة.")
                    return@launch
                }
                val engine = container.engines.engineById("cloud.openai_compat") as OpenAiCompatEngine
                if (!engine.status(settings).isReady) {
                    accountState = AccountState.Failed("اضبط عنوان البوابة ورمز الحساب أولاً.")
                    return@launch
                }
                val profile = engine.gatewayAccount()
                val services = profile.getJSONObject("services")
                val enabled = listOf(
                    "التوليد" to "generation", "الاستهلاك" to "usage", "المهام" to "jobs",
                    "فهرسة القصة" to "storyIndex", "الفواتير" to "billing", "البحث" to "webSearch"
                ).filter { (_, key) -> services.optBoolean(key) }.map { it.first }
                accountState = AccountState.Loaded(
                    profile.optString("plan", "غير معروف"),
                    profile.optInt("requestsPerMinute", 0), enabled
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: UsageHttpException) {
                accountState = AccountState.Failed(when (e.status) {
                    401, 403 -> "رمز الحساب غير مقبول. تحقّق منه ثم أعد المحاولة."
                    404 -> "هذه البوابة لا تدعم ملف الحساب بعد."
                    429 -> rateLimitMessage(e)
                    else -> "تعذّر جلب ملف الحساب الآن."
                })
            } catch (_: Exception) {
                accountState = AccountState.Failed("تعذّر قراءة ملف الحساب. تحقّق من إعداد البوابة والاتصال.")
            }
        }
    }

    fun load() {
        state = UsageState.Loading
        scope.launch {
            try {
                val settings = container.engines.cloudGate().getOrNull()
                if (settings == null) {
                    state = UsageState.Failed("فعّل الموافقة السحابية في هذه الصفحة، ثم أعد المحاولة.")
                    return@launch
                }
                val engine = container.engines.engineById("cloud.openai_compat") as OpenAiCompatEngine
                if (!engine.status(settings).isReady) {
                    state = UsageState.Failed("احفظ عنوان بوابة Forgeprom ورمز حسابك في قسم مفاتيح API، ثم أعد المحاولة.")
                    return@launch
                }
                state = UsageState.Loaded(parseDays(engine.usageDays()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: UsageHttpException) {
                state = UsageState.Failed(when (e.status) {
                    401, 403 -> "لم تقبل البوابة رمز الحساب. تحقّق منه ثم أعد المحاولة."
                    404 -> "سجل الاستهلاك غير مُفعّل على هذه البوابة. اطلب من مشغّلها تفعيل ENABLE_USAGE."
                    429 -> rateLimitMessage(e)
                    else -> "لم تتمكن البوابة من جلب الاستهلاك الآن. أعد المحاولة لاحقاً."
                })
            } catch (_: IllegalArgumentException) {
                state = UsageState.Failed("تحقّق من عنوان البوابة؛ يجب أن يبدأ بـ HTTPS، ومن وجود رمز حساب صالح.")
            } catch (_: Exception) {
                state = UsageState.Failed("تعذّر جلب الاستهلاك. تحقّق من الاتصال ثم أعد المحاولة.")
            }
        }
    }

    SectionCard("حالة خدمات البوابة") {
        Text(
            "قراءة معلومات الحساب والخدمات المفعّلة فقط؛ لا ترسل محتوى التوليد.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!cloudConsent) Text("يلزم تفعيل الموافقة السحابية قبل الاتصال بالبوابة.")
        when (val account = accountState) {
            AccountState.Idle -> Unit
            AccountState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            is AccountState.Failed -> Text(account.message, color = MaterialTheme.colorScheme.error)
            is AccountState.Loaded -> {
                Text("الباقة: ${account.plan} · الحد المعلن: ${account.limit} طلباً/دقيقة")
                Text("الخدمات المفعّلة: ${account.services.joinToString().ifBlank { "لا توجد خدمات اختيارية" }}")
            }
        }
        OutlinedButton(
            enabled = cloudConsent && accountState != AccountState.Loading,
            onClick = ::loadAccount
        ) {
            Text(if (accountState is AccountState.Loaded) "تحديث حالة الخدمات" else "عرض حالة الخدمات")
        }
    }

    SectionCard("المهام السابقة في البوابة") {
        Text(
            "استعادة قائمة آخر المهام لهذا الحساب فقط. لا تعيد هذه القائمة إرسال أي طلب؛ قد تنتهي النتائج حسب سياسة احتفاظ البوابة.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        when (val jobs = jobsState) {
            JobsState.Idle -> Unit
            JobsState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            is JobsState.Failed -> Text(jobs.message, color = MaterialTheme.colorScheme.error)
            is JobsState.Loaded -> {
                if (jobs.jobs.isEmpty()) Text("لا توجد مهام محفوظة حديثاً لهذا الحساب.")
                jobs.jobs.forEach { job ->
                    SectionCard("${jobStatusLabel(job.status)} · ${job.id.take(8)}") {
                        if (job.createdAt.isNotBlank()) Text("وقت الإنشاء: ${job.createdAt}", style = MaterialTheme.typography.bodySmall)
                        if (job.result.isNotBlank()) {
                            Text(job.result, style = MaterialTheme.typography.bodySmall)
                            val clipboard = LocalClipboardManager.current
                            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(job.result)) }) {
                                Text("نسخ النتيجة")
                            }
                        } else if (job.status == "failed") {
                            Text("لم تُرجع المهمة نتيجة قابلة للاستعادة.", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
        OutlinedButton(
            enabled = cloudConsent && jobsState != JobsState.Loading,
            onClick = ::loadJobs
        ) {
            Text(if (jobsState is JobsState.Loaded) "تحديث قائمة المهام" else "عرض المهام السابقة")
        }
    }

    SectionCard("استهلاك البوابة (آخر ٣٠ يوماً)") {
        Text(
            "عدادات الطلبات والرموز التي يعيدها المزوّد. هذه مراقبة استهلاك وليست فاتورة.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val current = state
        val live = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
        if (!cloudConsent) Text("يلزم تفعيل الموافقة السحابية قبل قراءة سجل الاستهلاك.", modifier = live)
        when (current) {
            UsageState.Idle -> Unit
            UsageState.Loading -> {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().semantics { contentDescription = "تحميل سجل الاستهلاك" }
                )
                Text("جارٍ جلب الاستهلاك…", modifier = live)
            }
            is UsageState.Failed -> Text(current.message, modifier = live, color = MaterialTheme.colorScheme.error)
            is UsageState.Loaded -> UsageBody(current.days)
        }
        OutlinedButton(
            enabled = cloudConsent && current != UsageState.Loading,
            onClick = { load() }
        ) {
            Text(when (current) {
                UsageState.Idle -> "عرض الاستهلاك"
                UsageState.Loading -> "جارٍ التحميل…"
                is UsageState.Failed -> "إعادة المحاولة"
                is UsageState.Loaded -> "تحديث الاستهلاك"
            })
        }
    }
}

@Composable
private fun UsageBody(days: List<UsageDay>) {
    val totals = UsageSummary.totals(days)
    val numbers = remember { NumberFormat.getIntegerInstance(Locale.forLanguageTag("ar")) }
    val live = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    if (totals.requests == 0L) {
        Text("لا يوجد استهلاك مسجل في آخر ٣٠ يوماً لهذا الحساب.", modifier = live)
        return
    }
    Text(
        "الطلبات: " + numbers.format(totals.requests) +
            " • رموز الإدخال: " + numbers.format(totals.promptTokens) +
            " • رموز الإخراج: " + numbers.format(totals.completionTokens),
        modifier = live,
        style = MaterialTheme.typography.bodyMedium
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        UsageSummary.byModel(days).take(4).forEach { (model, modelTotals) ->
            Text(
                model + ": " + numbers.format(modelTotals.requests) + " طلباً · " +
                    numbers.format(modelTotals.tokens) + " رمزاً",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun parseDays(raw: JSONArray): List<UsageDay> = buildList {
    for (i in 0 until raw.length()) {
        val row = raw.optJSONObject(i) ?: continue
        val day = row.optString("day").takeIf { it.isNotBlank() } ?: continue
        add(
            UsageDay(
                day = day,
                model = row.optString("model").ifBlank { "غير معروف" },
                requests = UsageSummary.count(row.opt("requests")),
                promptTokens = UsageSummary.count(row.opt("prompt_tokens")),
                completionTokens = UsageSummary.count(row.opt("completion_tokens"))
            )
        )
    }
}
