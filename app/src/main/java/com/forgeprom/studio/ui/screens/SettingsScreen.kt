package com.forgeprom.studio.ui.screens

import com.forgeprom.studio.ui.components.ActionGroup
import com.forgeprom.studio.ui.components.PrimaryActionButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import com.forgeprom.studio.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.registry.FeatureRegistry
import com.forgeprom.studio.domain.BugReportTemplate
import com.forgeprom.studio.R
import com.forgeprom.studio.core.settings.AppSettings
import com.forgeprom.studio.core.settings.LanguageStore
import com.forgeprom.studio.core.settings.PromptLanguage
import com.forgeprom.studio.core.settings.ThemeMode
import com.forgeprom.studio.ui.components.PhaseNote
import com.forgeprom.studio.ui.components.SectionCard
import com.forgeprom.studio.ui.components.StatusChip
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Verified

/**
 * R11 — الإعدادات: الثيم، لغة الموجه، بوابة الموافقة، المفاتيح المشفرة، تشخيص الميزات.
 */
@Composable
fun SettingsScreen(
    container: AppContainer,
    onBackup: () -> Unit,
    onAbout: () -> Unit,
    onSignOut: () -> Unit = {},
    onOpenModels: () -> Unit = {}
) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings(), lifecycle = LocalLifecycleOwner.current.lifecycle)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var showSignOutConfirmation by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        key(settings.cloudConsent) {
            GatewayInvoices(container, settings.cloudConsent)
            GatewayUsage(container, settings.cloudConsent)
        }

        SectionCard("المظهر", icon = Icons.Outlined.Palette) {
            ActionGroup {
                listOf(
                    ThemeMode.SYSTEM to "تلقائي",
                    ThemeMode.LIGHT to "فاتح",
                    ThemeMode.DARK to "داكن"
                ).forEach { (m, label) ->
                    FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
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
                    FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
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
                    onCheckedChange = { granted ->
                        if (!granted) container.pendingScenes.cancelAllJobs()
                        scope.launch { container.settings.setCloudConsent(granted) }
                    }
                )
            }
        }

        SectionCard("المحركات والمزودون والمفاتيح", icon = Icons.Outlined.Key) {
            Text(
                "مفاتيح API وعناوين المزودين والنماذج تُدار الآن من وجهة واحدة: مركز المحركات والمزودين والمفاتيح.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = onOpenModels, modifier = Modifier.fillMaxWidth()) {
                Text("فتح مركز المحركات والمزودين والمفاتيح")
            }
        }

        AppLockSection(container)

        MyDataSection(container, settings.cloudConsent)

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
}

/**
 * «بياناتي»: عدّادات استعمال محلية فقط (نجاح/فشل كل خدمة) تُصدَّر
 * وتُمسح يدويًا، وقالب بلاغ عطل بلا محتوى. صفر إرسال تلقائي.
 */
@Composable
private fun MyDataSection(container: AppContainer, cloudConsent: Boolean) {
    val usage by container.usageCounters.usage.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    var showClearConfirmation by remember { mutableStateOf(false) }

    SectionCard("بياناتي", icon = Icons.Outlined.Assessment) {
        Text(
            "عدّادات استعمال محلية فقط: مرات نجاح وفشل كل خدمة، محفوظة على جهازك ولا تُرسل تلقائيًا إلى أي جهة. صدّرها أو امسحها بنفسك متى شئت.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val inventory by produceState<String?>(null, container) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val projects = container.db.projectDao().count()
                    val prompts = container.db.promptDao().count()
                    val books = container.db.storyBookDao().bookCount()
                    val episodes = container.db.cinematicBoardDao().allEpisodesOnce().size
                    val characters = container.db.cinematicBoardDao().allCharactersOnce().size
                    val preview = runCatching {
                        container.backups.previewExport(
                            com.forgeprom.studio.core.backup.BackupScope.FULL
                        )
                    }.getOrNull()
                    buildString {
                        append("المخزون المحلي: $projects مشروع · $prompts موجّه · $books كتاب · ")
                        append("$episodes لوحة حلقة · $characters بطاقة شخصية.")
                        if (preview != null) {
                            append("\nحجم نسخة كاملة الآن: ${preview.jsonBytes} بايت")
                            append(if (preview.fitsLimit) " (ضمن حد التصدير)." else " (يتجاوز الحد؛ قسّم الكتب).")
                        }
                    }
                }.getOrNull()
            }
        }
        inventory?.let {
            Text(it, style = MaterialTheme.typography.bodySmall)
        }
        Text(
            if (cloudConsent) {
                "موافقة السحابة مفعّلة: قد يغادر المحتوى جهازك إلى المزود الذي تختاره عند طلبك فقط."
            } else {
                "موافقة السحابة مرفوضة: لا يغادر أي محتوى جهازك إلى محركات سحابية."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            "ما يُخزن محليًا: المشاريع والموجّهات والمحادثات والكتب ولوحات الحلقات وبطاقات الشخصيات ومفاتيح API مشفرة وعدّادات الاستعمال. " +
                "ما قد يُرسل بموافقتك فقط: نص الطلب والسياق المعروض قبل الإرسال إلى المزود المختار، أو أجزاء كتاب إلى بوابة فهرسة مهيأة. " +
                "التنزيل والحذف بيدك: صدّر نسخة احتياطية من شاشة النسخ، واحذف المشاريع والكتب من شاشاتها.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val fingerprint = remember { container.neuralEngine.installedFingerprint() }
        Text(
            if (fingerprint != null) {
                "بصمة النموذج العصبي المثبّت SHA-256: $fingerprint"
            } else {
                "لا نموذج عصبي مثبّت ببصمة مسجلة."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (usage.isEmpty()) {
            Text(
                "لا استعمال مسجل بعد.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            usage.forEach { item ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        item.label,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        stringResource(
                            R.string.usage_counts,
                            item.successCount, item.failureCount, item.totalCount
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        OutlinedButton(
            onClick = {
                clipboard.setText(AnnotatedString(container.usageCounters.exportText()))
                message = "نُسخت عدّادات الاستعمال. راجعها قبل مشاركتها."
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) { Text("نسخ عدّادات الاستعمال (تصدير يدوي)") }
        OutlinedButton(
            onClick = {
                val info = runCatching {
                    @Suppress("DEPRECATION")
                    context.packageManager.getPackageInfo(context.packageName, 0)
                }.getOrNull()
                @Suppress("DEPRECATION")
                val code = info?.versionCode ?: 0
                val template = BugReportTemplate.build(
                    versionName = info?.versionName ?: "غير معروف",
                    versionCode = code,
                    androidRelease = android.os.Build.VERSION.RELEASE ?: "",
                    sdkInt = android.os.Build.VERSION.SDK_INT,
                    manufacturer = android.os.Build.MANUFACTURER ?: "",
                    model = android.os.Build.MODEL ?: "",
                    localeTag = java.util.Locale.getDefault().toLanguageTag()
                )
                clipboard.setText(AnnotatedString(template))
                message = "نُسخ قالب بلاغ العطل؛ املأ الوصف وراجعه قبل الإرسال."
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) { Text("نسخ قالب بلاغ عطل (دون محتوى)") }
        OutlinedButton(
            onClick = { showClearConfirmation = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) { Text("مسح عدّادات الاستعمال") }
        message?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    if (showClearConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearConfirmation = false },
            title = { Text("مسح عدّادات الاستعمال؟") },
            text = { Text("سيُحذف سجل النجاح والفشل المحلي فقط؛ لا تتأثر مشاريعك أو مفاتيحك.") },
            confirmButton = {
                PrimaryActionButton(onClick = {
                    container.usageCounters.clear()
                    showClearConfirmation = false
                    message = "مُسحت عدّادات الاستعمال المحلية."
                }) { Text("مسح") }
            },
            dismissButton = {
                OutlinedButton(onClick = { showClearConfirmation = false }) { Text("إلغاء") }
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
                FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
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

/**
 * قفل تطبيق PIN اختياري: تفعيل/تغيير/إيقاف يتطلب الرقم الحالي عند
 * الإيقاف. قفل واجهة محلي بتجزئة مملحة، وليس تشفير قاعدة بيانات.
 */
@Composable
private fun AppLockSection(container: AppContainer) {
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf<Boolean?>(null) }
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        enabled = withContext(Dispatchers.IO) {
            runCatching { container.appLock.isEnabled() }.getOrDefault(false)
        }
    }

    SectionCard("قفل التطبيق برقم PIN", icon = Icons.Outlined.Lock) {
        Text(
            "قفل محلي اختياري يمنع فتح التطبيق والمحادثات قبل إدخال رقم PIN من ٤ إلى ٨ أرقام عند كل إقلاع. " +
                "يُحفظ مشتق مملّح فقط ولا يُرسل الرقم إلى أي جهة. حد صادق: قفل واجهة، وليس تشفيرًا لقاعدة البيانات.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            when (enabled) {
                null -> "جارٍ قراءة حالة القفل…"
                true -> "القفل مفعّل حاليًا."
                false -> "القفل غير مفعّل."
            },
            style = MaterialTheme.typography.titleSmall
        )
        if (enabled == true) {
            OutlinedTextField(
                value = currentPin,
                onValueChange = { currentPin = it.filter { ch -> ch.isDigit() }.take(8) },
                label = { Text("رقم PIN الحالي") },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth()
            )
        }
        OutlinedTextField(
            value = newPin,
            onValueChange = { newPin = it.filter { ch -> ch.isDigit() }.take(8) },
            label = { Text(if (enabled == true) "رقم PIN جديد (للتغيير)" else "رقم PIN جديد") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = confirmPin,
            onValueChange = { confirmPin = it.filter { ch -> ch.isDigit() }.take(8) },
            label = { Text("تأكيد رقم PIN") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedButton(
            enabled = !busy && enabled != null && newPin.length in 4..8 && newPin == confirmPin &&
                (enabled == false || currentPin.length in 4..8),
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            onClick = {
                busy = true
                message = null
                val current = currentPin.toCharArray()
                val next = newPin.toCharArray()
                scope.launch {
                    try {
                        val ok = withContext(Dispatchers.IO) {
                            if (enabled == true && !container.appLock.verify(current.copyOf())) {
                                false
                            } else {
                                container.appLock.setPin(next.copyOf()).isSuccess
                            }
                        }
                        if (ok) {
                            enabled = true
                            currentPin = ""
                            newPin = ""
                            confirmPin = ""
                            message = "حُفظ قفل PIN محليًا وسيُطلب عند الإقلاع التالي."
                        } else {
                            message = "تعذّر حفظ القفل؛ تحقق من رقم PIN الحالي وتطابق الرقم الجديد."
                        }
                    } finally {
                        current.fill('\u0000')
                        next.fill('\u0000')
                        busy = false
                    }
                }
            }
        ) { Text(if (enabled == true) "تغيير رقم PIN" else "تفعيل قفل PIN") }
        if (enabled == true) {
            OutlinedButton(
                enabled = !busy && currentPin.length in 4..8,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                onClick = {
                    busy = true
                    message = null
                    val current = currentPin.toCharArray()
                    scope.launch {
                        try {
                            val ok = withContext(Dispatchers.IO) {
                                container.appLock.disable(current.copyOf())
                            }
                            if (ok) {
                                enabled = false
                                currentPin = ""
                                message = "أُوقف قفل PIN."
                            } else {
                                message = "رقم PIN الحالي غير صحيح؛ لم يُوقف القفل."
                            }
                        } finally {
                            current.fill('\u0000')
                            busy = false
                        }
                    }
                }
            ) { Text("إيقاف قفل PIN") }
        }
        message?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
