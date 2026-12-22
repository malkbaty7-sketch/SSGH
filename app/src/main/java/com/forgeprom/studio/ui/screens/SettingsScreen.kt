package com.forgeprom.studio.ui.screens

import com.forgeprom.studio.ui.components.ActionGroup
import com.forgeprom.studio.ui.components.PrimaryActionButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.minimumInteractiveComponentSize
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
import androidx.compose.material3.Switch
import com.forgeprom.studio.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Key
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