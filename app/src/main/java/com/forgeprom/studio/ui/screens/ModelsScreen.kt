package com.forgeprom.studio.ui.screens

import com.forgeprom.studio.ui.components.ActionGroup
import com.forgeprom.studio.ui.components.ScreenNotice
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import com.forgeprom.studio.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.ai.EngineStatus
import com.forgeprom.studio.core.ai.ServiceState
import com.forgeprom.studio.core.ai.NeuralModelCatalog
import com.forgeprom.studio.core.ai.ServiceStatusBuilder
import com.forgeprom.studio.core.settings.AppSettings
import com.forgeprom.studio.ui.components.PhaseNote
import com.forgeprom.studio.ui.components.SectionCard
import com.forgeprom.studio.ui.components.StatusChip
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * R5 — مركز المحركات: الحالة الصادقة + المحرك الافتراضي لكل مهمة.
 */
@Composable
fun ModelsScreen(container: AppContainer, onOpenProviders: () -> Unit = {}) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings(), lifecycle = LocalLifecycleOwner.current.lifecycle)
    val hubState by container.providerConnections.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var statuses by remember { mutableStateOf<List<EngineStatus>?>(null) }
    var statusError by remember { mutableStateOf(false) }

    var modelBusy by remember { mutableStateOf(false) }
    var modelMessage by remember { mutableStateOf("") }
    var modelRevision by remember { mutableStateOf(0) }
    fun changeModel(success: String, action: suspend () -> Unit) {
        modelBusy = true
        modelMessage = ""
        scope.launch {
            try {
                action()
                modelMessage = success
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                modelMessage = "تعذّر تغيير النموذج. تحقّق من توافق الحزمة والمساحة المتاحة."
            } catch (_: LinkageError) {
                modelMessage = "مكتبة الاستدلال غير متاحة على هذا الجهاز."
            } finally {
                modelBusy = false
                modelRevision++
            }
        }
    }
    var declaredFingerprint by remember { mutableStateOf("") }
    val modelPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val declared = declaredFingerprint.trim().ifBlank { null }
            changeModel(
                if (declared == null) {
                    "ثُبّت النموذج محليًا دون بصمة معلنة للتحقق؛ سُجلت بصمته الفعلية."
                } else {
                    "ثُبّت النموذج محليًا بعد مطابقة بصمة SHA-256 المعلنة."
                }
            ) { container.neuralEngine.install(uri, declared) }
        }
    }
    val neuralReady = statuses.orEmpty().any { it.id == container.neuralEngine.id && it.isReady }

    LaunchedEffect(settings.cloudConsent, modelRevision) {
        statuses = null
        statusError = false
        try {
            statuses = container.engines.allEngines().map { it.status(settings) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            statusError = true
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {

        SectionCard("مزوّدو الذكاء الاصطناعي والمساعد التلقائي") {
            val enabledCount = hubState.connections.count { it.enabled }
            Text(
                "اربط عدة مزوّدين (OpenRouter، Gemini، Groq، Anthropic، أو نقاط نهاية مخصّصة)، احفظ مفاتيحك مشفّرة، وحدّد أولويات التبديل التلقائي.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "الاتصالات المحفوظة: ${hubState.connections.size} (مفعّل: $enabledCount) · السياسة: ${hubState.routingPolicy.labelAr}",
                style = MaterialTheme.typography.labelMedium
            )
            OutlinedButton(
                onClick = onOpenProviders,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text("إدارة مزوّدي الذكاء الاصطناعي")
            }
        }

        ApiKeysSection(container)

        if (statusError) ScreenNotice("تعذّر قراءة حالة المحركات.", action = "إعادة المحاولة") { modelRevision++ }
        else if (statuses == null) ScreenNotice("جارٍ قراءة حالة المحركات…", loading = true)
        if (statuses != null) {
            SectionCard("حالة الخدمات والمحركات") {
                Text(
                    "بطاقة لكل محرك واتصال من حالته الفعلية: متاحة، أو تحتاج إعدادًا، أو فشلت، مع السبب والإجراء التالي. المحركات السحابية لم تُختبر بمفاتيح حقيقية بعد.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ServiceStatusBuilder.build(
                    cloudConsent = settings.cloudConsent,
                    engines = statuses.orEmpty(),
                    connections = hubState.connections,
                    hasConnectionKey = { container.apiKeys.hasConnectionKey(it) }
                ).forEach { card ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(
                            Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            ActionGroup {
                                Text(card.name, style = MaterialTheme.typography.titleSmall)
                                StatusChip(
                                    label = card.state.labelAr,
                                    ready = card.state == ServiceState.AVAILABLE
                                )
                            }
                            Text(
                                card.reasonAr,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (card.state == ServiceState.FAILED) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            ActionGroup {
                                Text(
                                    "الإجراء التالي:",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    card.nextActionAr,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }

        SectionCard("النموذج العصبي على الجهاز") {
            Text("استورد حزمة MediaPipe LLM بصيغة .task من مصدر موثوق (حتى 4 جيبيبايت). لا تُرفق حزمة مع التطبيق، ولا يُرسل النص إلى الشبكة عند استخدام النموذج المحلي.")
            NeuralModelCatalog.entries.forEach { entry ->
                Text(
                    "${entry.nameAr}: ${entry.sourceNoteAr}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                "لا بصمة معلنة مضمنة في التطبيق لأي حزمة؛ الصق بصمة SHA-256 من مصدر النموذج وسيُرفض أي ملف لا يطابقها قبل التثبيت.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedTextField(
                value = declaredFingerprint,
                onValueChange = { declaredFingerprint = it.filter { ch -> ch.isLetterOrDigit() }.take(64) },
                label = { Text("بصمة SHA-256 المعلنة (اختيارية، ٦٤ خانة)") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            if (declaredFingerprint.isNotBlank() &&
                !NeuralModelCatalog.isValidSha256(declaredFingerprint)
            ) {
                Text(
                    "البصمة المدخلة ليست SHA-256 صالحة بعد.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            val installedFingerprint = remember(modelRevision) {
                container.neuralEngine.installedFingerprint()
            }
            if (installedFingerprint != null) {
                Text(
                    "بصمة الحزمة المثبّتة SHA-256: $installedFingerprint",
                    style = MaterialTheme.typography.bodySmall
                )
            }
            OutlinedButton(
                enabled = !modelBusy && container.neuralEngine.supportedDevice &&
                    (declaredFingerprint.isBlank() ||
                        NeuralModelCatalog.isValidSha256(declaredFingerprint)),
                modifier = Modifier.heightIn(min = 48.dp),
                onClick = {
                modelPicker.launch(arrayOf("*/*"))
            }) { Text(if (modelBusy) "جارٍ تجهيز النموذج…" else "استيراد نموذج محلي") }
            if (neuralReady) OutlinedButton(
                enabled = !modelBusy,
                modifier = Modifier.heightIn(min = 48.dp),
                onClick = {
                changeModel("حُذف النموذج من الجهاز.") { container.neuralEngine.remove() }
            }) { Text("إزالة النموذج") }
            if (modelMessage.isNotEmpty()) Text(modelMessage)
        }

        SectionCard("المحرك الافتراضي لكل مهمة") {
            listOf(
                "general" to "التوليد العام",
                "code" to "توليد الكود",
                "analysis" to "التحليل"
            ).forEach { (task, label) ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(label, style = MaterialTheme.typography.titleSmall)
                    val current = when (task) {
                        "general" -> settings.engineGeneral
                        "code" -> settings.engineCode
                        else -> settings.engineAnalysis
                    }
                    val options = buildList {
                        add("local.rules" to "محلي قاعدي")
                        if (task == "general") add(container.neuralEngine.id to "محلي عصبي")
                        add("cloud.gemini" to "Gemini")
                        add("cloud.openai_compat" to "متوافق OpenAI")
                        add("cloud.anthropic" to "Anthropic Claude")
                    }
                    options.chunked(2).forEach { group ->
                        ActionGroup {
                            group.forEach { (id, name) ->
                                FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                                    selected = current == id,
                                    enabled = id != container.neuralEngine.id || (neuralReady && !modelBusy),
                                    onClick = { scope.launch { container.settings.setEngineForTask(task, id) } },
                                    label = { Text(name) }
                                )
                            }
                        }
                    }
                }
            }
        }

        PhaseNote(
            "المحرك القاعدي والنموذج العصبي المثبّت يعملان دون إنترنت. المحركات السحابية لا تُستخدم إلا بعد موافقتك الصريحة وإدخال مفتاحك."
        )
    }
}
