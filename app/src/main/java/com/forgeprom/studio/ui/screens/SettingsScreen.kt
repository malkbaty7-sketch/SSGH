package com.forgeprom.studio.ui.screens

import com.forgeprom.studio.ui.components.ActionGroup
import com.forgeprom.studio.ui.components.PrimaryActionButton
import com.forgeprom.studio.ui.components.ScreenHeading
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import com.forgeprom.studio.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.registry.FeatureRegistry
import com.forgeprom.studio.core.data.LocalDataRepository
import com.forgeprom.studio.R
import com.forgeprom.studio.core.settings.AppSettings
import com.forgeprom.studio.core.settings.LanguageStore
import com.forgeprom.studio.core.settings.PromptLanguage
import com.forgeprom.studio.core.settings.ThemeMode
import com.forgeprom.studio.domain.EndpointPolicy
import com.forgeprom.studio.ui.components.PhaseNote
import com.forgeprom.studio.ui.components.SectionCard
import com.forgeprom.studio.ui.components.StatusChip
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Tune

/**
 * R11 — الإعدادات: الثيم، لغة الموجه، بوابة الموافقة، المفاتيح المشفرة، تشخيص الميزات.
 */
@Composable
fun SettingsScreen(
    container: AppContainer,
    onBackup: () -> Unit,
    onAbout: () -> Unit,
    onOpenEditor: (Long) -> Unit,
    onSignOut: () -> Unit = {}
) {
    val settings by container.settings.settings.collectAsState(initial = AppSettings())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var geminiKey by remember { mutableStateOf("") }
    var openAiKey by remember { mutableStateOf("") }
    var anthropicKey by remember { mutableStateOf("") }
    var baseUrl by remember { mutableStateOf(container.apiKeys.openAiBaseUrl()) }
    var anthropicBaseUrl by remember { mutableStateOf(container.apiKeys.anthropicBaseUrl()) }
    var anthropicBaseUrlError by remember { mutableStateOf<String?>(null) }
    var baseUrlError by remember { mutableStateOf<String?>(null) }
    var billingRevision by remember { mutableStateOf(0) }
    var model by remember { mutableStateOf(container.apiKeys.openAiModel()) }
    var anthropicModel by remember { mutableStateOf(container.apiKeys.anthropicModel()) }
    var showSignOutConfirmation by remember { mutableStateOf(false) }
    var localDataSummary by remember { mutableStateOf<String?>(null) }
    var localDataError by remember { mutableStateOf(false) }
    var showLocalDeleteConfirmation by remember { mutableStateOf(false) }
    var localDeleteText by remember { mutableStateOf("") }
    var localDeleteBusy by remember { mutableStateOf(false) }
    var localDeleteError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        baseUrl = container.apiKeys.openAiBaseUrl()
        model = container.apiKeys.openAiModel()
        anthropicBaseUrl = container.apiKeys.anthropicBaseUrl()
        anthropicModel = container.apiKeys.anthropicModel()
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ScreenHeading("الإعدادات", icon = Icons.Outlined.Tune)

        key(settings.cloudConsent, billingRevision) {
            GatewayInvoices(container, settings.cloudConsent)
            GatewayUsage(container, settings.cloudConsent, onOpenEditor)
        }

        LaunchedEffect(Unit) {
            localDataError = false
            try {
                localDataSummary = withContext(Dispatchers.IO) {
                    val projects = container.db.projectDao().count()
                    val prompts = container.db.promptDao().count()
                    val versions = container.db.promptVersionDao().countAll()
                    val analyses = container.db.analysisDao().count()
                    val files = container.db.editorFileDao().count()
                    val imageAnalyses = container.db.imageAnalysisDao().count()
                    val conversations = container.db.projectConversationDao().count()
                    val messages = container.db.projectMessageDao().count()
                    val books = container.db.storyBookDao().bookCount()
                    val parts = container.db.storyBookDao().partCount()
                    "المشاريع: $projects · الموجّهات/نسخها: $prompts/$versions · التحليلات: $analyses · الملفات والمحفوظات: $files · تحليلات الصور: $imageAnalyses · المحادثات/الرسائل: $conversations/$messages · الكتب/الأجزاء: $books/$parts"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                localDataError = true
                localDataSummary = null
            }
        }
        SectionCard("بياناتي وخصوصيتي", icon = Icons.Outlined.Verified) {
            Text("المشاريع والموجّهات والمحادثات والكتب محفوظة محلياً. لا تُرسل إلى البوابة إلا عبر إجراء منفصل وموافقة مناسبة.")
            Text(
                localDataSummary ?: if (localDataError) "تعذّر قراءة ملخص البيانات المحلية." else "جارٍ قراءة ملخص البيانات…",
                style = MaterialTheme.typography.bodySmall,
                color = if (localDataError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("المفاتيح والأسرار لا تدخل في النسخ الاحتياطي. استخدم النسخ الاحتياطي لمراجعة البيانات أو نقلها؛ لا توجد مزامنة حسابية مفعّلة.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = onBackup, modifier = Modifier.fillMaxWidth()) {
                Text("إدارة النسخ الاحتياطي والاستعادة")
            }
            OutlinedButton(
                onClick = { localDeleteText = ""; localDeleteError = null; showLocalDeleteConfirmation = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.Delete, contentDescription = null)
                Text("حذف المحتوى المحلي…")
            }
            localDeleteError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }

        SectionCard("المظهر", icon = Icons.Outlined.Palette) {
            ActionGroup {
                listOf(
                    ThemeMode.SYSTEM to "تلقائي",
                    ThemeMode.LIGHT to "فاتح",
                    ThemeMode.DARK to "داكن"
                ).forEach { (m, label) ->
                    FilterChip(
                        selected = settings.themeMode == m,
                        onClick = { scope.launch { container.settings.setThemeMode(m) } },
                        label = { Text(label) }
                    )
                }
            }
        }

        LanguageSection()

        SectionCard("لغة البرومبت الناتج", icon = Icons.Outlined.Code) {
            ActionGroup {
                listOf(
                    PromptLanguage.AR to "عربي",
                    PromptLanguage.EN to "English",
                    PromptLanguage.DUAL to "ثنائي"
                ).forEach { (l, label) ->
                    FilterChip(
                        selected = settings.promptLanguage == l,
                        onClick = { scope.launch { container.settings.setPromptLanguage(l) } },
                        label = { Text(label) }
                    )
                }
            }
        }

        SectionCard("موافقة السحابة", icon = Icons.Outlined.Cloud) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("السماح بإرسال المحتوى إلى محركات سحابية")
                    Text(
                        "مرفوضة افتراضياً — لا يغادر أي محتوى جهازك دون موافقتك الصريحة هنا.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.cloudConsent,
                    modifier = Modifier.semantics { contentDescription = "السماح بإرسال المحتوى إلى الخدمات السحابية" },
                    onCheckedChange = { scope.launch { container.settings.setCloudConsent(it) } }
                )
            }
        }

        SectionCard("مفاتيح API (تُحفظ مشفّرة على الجهاز)", icon = Icons.Outlined.Key) {
            OutlinedTextField(
                value = geminiKey,
                onValueChange = { geminiKey = it },
                label = { Text("مفتاح Gemini") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = openAiKey,
                onValueChange = { openAiKey = it },
                label = { Text("مفتاح OpenAI أو مزود متوافق") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = anthropicKey,
                onValueChange = { anthropicKey = it },
                label = { Text("مفتاح Anthropic Claude") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = anthropicBaseUrl,
                onValueChange = { anthropicBaseUrl = it; anthropicBaseUrlError = null },
                label = { Text("عنوان Anthropic الأساسي") },
                isError = anthropicBaseUrlError != null,
                supportingText = {
                    Text(anthropicBaseUrlError ?: "HTTPS إلزامي. HTTP مسموح فقط للتطوير المحلي.")
                },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = anthropicModel,
                onValueChange = { anthropicModel = it },
                label = { Text("اسم نموذج Anthropic") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = baseUrl,
                onValueChange = { baseUrl = it; baseUrlError = null },
                label = { Text("عنوان المزود الأساسي") },
                isError = baseUrlError != null,
                supportingText = {
                    Text(baseUrlError ?: "HTTPS إلزامي. HTTP مسموح فقط للتطوير المحلي.")
                },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = model,
                onValueChange = { model = it },
                label = { Text("اسم النموذج") },
                modifier = Modifier.fillMaxWidth()
            )
            PrimaryActionButton(onClick = {
                val policyError = EndpointPolicy.validateBaseUrl(baseUrl)
                val anthropicPolicyError = EndpointPolicy.validateBaseUrl(anthropicBaseUrl)
                if (policyError != null) {
                    baseUrlError = policyError
                    return@PrimaryActionButton
                }
                if (anthropicPolicyError != null) {
                    anthropicBaseUrlError = anthropicPolicyError
                    return@PrimaryActionButton
                }
                baseUrlError = null
                anthropicBaseUrlError = null
                if (geminiKey.isNotBlank()) container.apiKeys.setGeminiKey(geminiKey.trim())
                if (openAiKey.isNotBlank()) container.apiKeys.setOpenAiKey(openAiKey.trim())
                if (anthropicKey.isNotBlank()) container.apiKeys.setAnthropicKey(anthropicKey.trim())
                container.apiKeys.setOpenAiBaseUrl(baseUrl.trim())
                container.apiKeys.setOpenAiModel(model.trim())
                container.apiKeys.setAnthropicBaseUrl(anthropicBaseUrl.trim())
                container.apiKeys.setAnthropicModel(anthropicModel.trim())
                geminiKey = ""
                openAiKey = ""
                anthropicKey = ""
                billingRevision++
                Toast.makeText(context, "تم الحفظ المشفر", Toast.LENGTH_SHORT).show()
            }) {
                Icon(Icons.Outlined.Save, contentDescription = null)
                Text("حفظ", modifier = Modifier.padding(start = 8.dp))
            }
            Text(
                "لا تُعرض المفاتيح المحفوظة — الحقول فارغة افتراضياً. اتركها فارغة للاحتفاظ بالقيم الحالية.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SectionCard("تشخيص الميزات (سجل صادق)", icon = Icons.Outlined.Verified) {
            Text(
                "جاهز: " + FeatureRegistry.readyCount() + " من " + FeatureRegistry.plannedCount(),
                style = MaterialTheme.typography.titleSmall
            )
            FeatureRegistry.features.filter { !it.isReady }.forEach { f ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(f.name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    StatusChip(label = f.phase, ready = false)
                }
                Text(
                    f.statusNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        OutlinedButton(onClick = { showSignOutConfirmation = true }, modifier = Modifier.fillMaxWidth()) {
            Text("تسجيل الخروج")
        }
        if (showSignOutConfirmation) {
            AlertDialog(
                onDismissRequest = { showSignOutConfirmation = false },
                title = { Text("تسجيل الخروج؟") },
                text = { Text("سيظل حسابك محفوظاً على هذا الجهاز، ويمكنك تسجيل الدخول مجدداً بكلمة المرور.") },
                confirmButton = {
                    PrimaryActionButton(onClick = { showSignOutConfirmation = false; onSignOut() }) { Text("تسجيل الخروج") }
                },
                dismissButton = {
                    OutlinedButton(onClick = { showSignOutConfirmation = false }) { Text("إلغاء") }
                }
            )
        }
        OutlinedButton(onClick = onBackup, modifier = Modifier.fillMaxWidth()) {
            Text("النسخ الاحتياطي والاستعادة")
        }
        OutlinedButton(onClick = onAbout, modifier = Modifier.fillMaxWidth()) { Text("حول التطبيق") }
        PhaseNote("التشفير عبر EncryptedSharedPreferences من AndroidX Security. يمكن إدارة النموذج العصبي المحلي الاختياري من شاشة المحركات.")
    }
    if (showLocalDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { if (!localDeleteBusy) showLocalDeleteConfirmation = false },
            title = { Text("حذف المحتوى المحلي نهائياً؟") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("سيحذف المشاريع والموجّهات والمحادثات والكتب والمحفوظات والمسودات ونتائج المهام والقوالب والذاكرة المحلية. لا يمكن التراجع عن الحذف.")
                    Text("لن يحذف هذا مفاتيح API أو إعدادات الاتصال، ولا يحذف بيانات البوابة أو الملفات التي صدّرتها خارج التطبيق.")
                    OutlinedTextField(
                        value = localDeleteText,
                        onValueChange = { localDeleteText = it.take(20) },
                        label = { Text("اكتب حذف للتأكيد") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    localDeleteError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !localDeleteBusy && localDeleteText.trim() == "حذف",
                    onClick = {
                        localDeleteBusy = true
                        localDeleteError = null
                        scope.launch {
                            try {
                                LocalDataRepository.deleteLocalContent(context, container.db, container.pendingScenes)
                                localDataSummary = "تم حذف المحتوى المحلي."
                                localDataError = false
                                showLocalDeleteConfirmation = false
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                localDeleteError = "تعذّر إكمال حذف المحتوى المحلي؛ قد تكون بعض البيانات قد حُذفت. أعد المحاولة."
                            } finally {
                                localDeleteBusy = false
                            }
                        }
                    }
                ) { Text(if (localDeleteBusy) "جارٍ الحذف…" else "حذف نهائي") }
            },
            dismissButton = {
                TextButton(enabled = !localDeleteBusy, onClick = { showLocalDeleteConfirmation = false }) {
                    Text("إلغاء")
                }
            }
        )
    }
}

@Composable
private fun LanguageSection() {
    val context = LocalContext.current
    val store = remember { LanguageStore(context) }
    var current by remember { mutableStateOf(store.current()) }
    SectionCard(stringResource(R.string.ui_language), icon = Icons.Outlined.Translate) {
        ActionGroup {
            listOf(
                LanguageStore.AR to stringResource(R.string.language_arabic),
                LanguageStore.EN to stringResource(R.string.language_english)
            ).forEach { (code, label) ->
                FilterChip(
                    selected = current == code,
                    onClick = {
                        if (current != code) {
                            store.set(code)
                            current = code
                            context.findActivity()?.recreate()
                        }
                    },
                    label = { Text(label) }
                )
            }
        }
        Text(
            stringResource(R.string.language_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Compose يمرّر سياقاً ملفوفاً؛ نفكّ الغلاف للوصول إلى النشاط. */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}