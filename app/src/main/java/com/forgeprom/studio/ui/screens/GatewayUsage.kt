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
import com.forgeprom.studio.core.ai.GatewayAccountProfile
import com.forgeprom.studio.core.ai.GatewayJobSnapshot
import com.forgeprom.studio.core.ai.OpenAiCompatEngine
import com.forgeprom.studio.core.jobs.GatewayJobResultImporter
import com.forgeprom.studio.core.ai.UsageHttpException
import com.forgeprom.studio.domain.UsageDay
import com.forgeprom.studio.domain.UsageSummary
import com.forgeprom.studio.ui.components.SectionCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.util.Locale

private fun requestReference(error: UsageHttpException): String = error.requestId
    ?.takeIf { it.matches(Regex("[A-Za-z0-9._-]{1,128}")) }
    ?.let { " مرجع الدعم: $it" }.orEmpty()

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
    data class Loaded(val jobs: List<GatewayJobSnapshot>) : JobsState
}

private sealed interface AccountState {
    data object Idle : AccountState
    data object Loading : AccountState
    data class Failed(val message: String) : AccountState
    data class Loaded(val profile: GatewayAccountProfile) : AccountState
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
internal fun GatewayUsage(container: AppContainer, cloudConsent: Boolean, onOpenEditor: (Long) -> Unit) {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UsageState>(UsageState.Idle) }
    var accountState by remember { mutableStateOf<AccountState>(AccountState.Idle) }
    var jobsState by remember { mutableStateOf<JobsState>(JobsState.Idle) }
    var importingJobId by remember { mutableStateOf<String?>(null) }
    var jobImportError by remember { mutableStateOf<String?>(null) }

    fun openJobResultInEditor(job: GatewayJobSnapshot) {
        if (job.resultContent.isBlank() || importingJobId != null) return
        importingJobId = job.id
        jobImportError = null
        scope.launch {
            try {
                val promptId = withContext(Dispatchers.IO) {
                    GatewayJobResultImporter.saveToEditor(container.db, job.id, job.resultContent)
                }
                onOpenEditor(promptId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                jobImportError = "تعذّر حفظ نتيجة المهمة محلياً. أعد المحاولة."
            } finally {
                importingJobId = null
            }
        }
    }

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
                jobsState = JobsState.Loaded(engine.gatewayJobHistory())
            } catch (e: CancellationException) {
                throw e
            } catch (e: UsageHttpException) {
                jobsState = JobsState.Failed(when (e.status) {
                    401, 403 -> "رمز الحساب غير مقبول. تحقّق منه ثم أعد المحاولة."
                    404 -> "سجل المهام غير مفعّل على هذه البوابة."
                    429 -> rateLimitMessage(e)
                    else -> "تعذّر جلب المهام الآن."
                } + requestReference(e))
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
                accountState = AccountState.Loaded(engine.gatewayAccountProfile())
            } catch (e: CancellationException) {
                throw e
            } catch (e: UsageHttpException) {
                accountState = AccountState.Failed(when (e.status) {
                    401, 403 -> "رمز الحساب غير مقبول. تحقّق منه ثم أعد المحاولة."
                    404 -> "هذه البوابة لا تدعم ملف الحساب بعد."
                    429 -> rateLimitMessage(e)
                    else -> "تعذّر جلب ملف الحساب الآن."
                } + requestReference(e))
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
                state = UsageState.Loaded(engine.gatewayUsageHistory().map { row ->
                    UsageDay(row.day, row.model, row.requests, row.promptTokens, row.completionTokens, row.incompleteRequests)
                })
            } catch (e: CancellationException) {
                throw e
            } catch (e: UsageHttpException) {
                state = UsageState.Failed(when (e.status) {
                    401, 403 -> "لم تقبل البوابة رمز الحساب. تحقّق منه ثم أعد المحاولة."
                    404 -> "سجل الاستهلاك غير مُفعّل على هذه البوابة. اطلب من مشغّلها تفعيل ENABLE_USAGE."
                    429 -> rateLimitMessage(e)
                    else -> "لم تتمكن البوابة من جلب الاستهلاك الآن. أعد المحاولة لاحقاً."
                } + requestReference(e))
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
                val labels = mapOf(
                    "generation" to "التوليد", "usage" to "الاستهلاك", "jobs" to "المهام",
                    "storyIndex" to "فهرسة القصة", "billing" to "الفواتير", "webSearch" to "البحث"
                )
                Text("الباقة: ${account.profile.plan} · الحد المعلن: ${account.profile.requestsPerMinute} طلباً/دقيقة")
                Text("الخدمات المفعّلة: ${account.profile.enabledServices.mapNotNull(labels::get).joinToString().ifBlank { "لا توجد خدمات اختيارية" }}")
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
                        if (job.resultContent.isNotBlank()) {
                            if (job.resultTruncated) Text(
                                "النتيجة أطول من المعاينة؛ سيُحفظ أول ٤٠٠٠ حرف فقط في المحرر.",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(job.resultContent, style = MaterialTheme.typography.bodySmall)
                            val clipboard = LocalClipboardManager.current
                            OutlinedButton(onClick = { clipboard.setText(AnnotatedString(job.resultContent)) }) {
                                Text("نسخ النتيجة")
                            }
                            OutlinedButton(enabled = importingJobId == null, onClick = { openJobResultInEditor(job) }) {
                                Text(if (importingJobId == job.id) "جارٍ الحفظ محلياً…" else "حفظ وفتح في المحرر")
                            }
                        } else if (job.status == "failed") {
                            Text("لم تُرجع المهمة نتيجة قابلة للاستعادة.", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
        jobImportError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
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
    if (totals.incompleteRequests > 0) {
        Text(
            "بيانات غير مكتملة: لا تتوفر أعداد الرموز لـ" + numbers.format(totals.incompleteRequests) + " طلباً.",
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodySmall
        )
    }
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
