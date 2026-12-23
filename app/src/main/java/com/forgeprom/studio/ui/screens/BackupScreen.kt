package com.forgeprom.studio.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import com.forgeprom.studio.ui.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.backup.BackupCrypto
import com.forgeprom.studio.core.backup.BackupDocument
import com.forgeprom.studio.core.backup.BackupRules
import com.forgeprom.studio.core.backup.BackupScope
import com.forgeprom.studio.core.backup.ExportPreview
import com.forgeprom.studio.core.backup.JsonSizeLimitException
import com.forgeprom.studio.core.util.UriText
import com.forgeprom.studio.ui.components.ActionGroup
import com.forgeprom.studio.ui.components.PhaseNote
import com.forgeprom.studio.ui.components.PrimaryActionButton
import com.forgeprom.studio.ui.components.ScreenHeading
import com.forgeprom.studio.ui.components.ScreenNotice
import com.forgeprom.studio.ui.components.SectionCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/**
 * نسخ احتياطي محلي مع تقسيم الكتب ومعاينة حجم وتشفير اختياري بكلمة مرور
 * (AES-256-GCM). النسخ القديمة v1–v4 غير المشفرة تبقى قابلة للاستعادة،
 * والاستعادة دمج فقط لا تحذف بيانات حالية أبدًا.
 */
@Composable
fun BackupScreen(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = container.backups

    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<BackupDocument?>(null) }
    var pendingJson by remember { mutableStateOf<String?>(null) }
    var pendingPreview by remember { mutableStateOf<com.forgeprom.studio.core.backup.RestorePreview?>(null) }

    var exportScope by remember { mutableStateOf(BackupScope.FULL) }
    var exportPreview by remember { mutableStateOf<ExportPreview?>(null) }
    var encryptExport by remember { mutableStateOf(false) }
    var exportPassword by remember { mutableStateOf("") }
    var exportPasswordConfirm by remember { mutableStateOf("") }

    var encryptedText by remember { mutableStateOf<String?>(null) }
    var importPassword by remember { mutableStateOf("") }

    fun fail(text: String) {
        error = text
        message = null
    }

    LaunchedEffect(exportScope) {
        exportPreview = null
        exportPreview = runCatching {
            withContext(Dispatchers.IO) { repository.previewExport(exportScope) }
        }.getOrNull()
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        error = null
        message = null
        val chosenScope = exportScope
        val password = if (encryptExport) exportPassword.toCharArray() else null
        scope.launch {
            try {
                val plain = repository.exportJson(scope = chosenScope)
                val output = if (password != null) {
                    withContext(Dispatchers.Default) { BackupCrypto.encrypt(plain, password) }
                } else {
                    plain
                }
                val written = withContext(Dispatchers.IO) { UriText.write(context, uri, output) }
                if (written) {
                    message = if (password != null) {
                        "تم إنشاء النسخة المشفرة. احفظ كلمة المرور منفصلة عن الملف؛ فقدها يعني فقد النسخة."
                    } else {
                        "تم إنشاء النسخة الاحتياطية. احفظ الملف في مكان آمن."
                    }
                } else {
                    fail("تعذّر الكتابة إلى الملف المختار. جرّب موقعاً آخر.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: JsonSizeLimitException) {
                fail(
                    "حجم هذا النطاق يتجاوز حد ملف النسخة الاحتياطية (٨ ميغابايت). " +
                        "جرّب تقسيم الكتب: صدّر «بلا كتب» ثم «كتب فقط»؛ لم يُكتب أي ملف."
                )
            } catch (_: Exception) {
                fail("تعذّر إنشاء النسخة الاحتياطية. أعد المحاولة.")
            } finally {
                password?.fill('\u0000')
                busy = false
            }
        }
    }

    suspend fun prepareRestore(text: String) {
        val document = BackupDocument.fromJson(text)
        pendingPreview = repository.previewRestore(document, text)
        pending = document
        pendingJson = text
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        error = null
        message = null
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    UriText.readLimitedBytes(context, uri, BackupRules.MAX_ENCRYPTED_FILE_BYTES)
                }
                when {
                    text == null ->
                        fail("تعذّر قراءة الملف، أو أنه يتجاوز الحد الأقصى (٨ ميغابايت).")
                    BackupCrypto.isEncrypted(text) -> {
                        encryptedText = text
                        importPassword = ""
                    }
                    else -> prepareRestore(text)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: IllegalArgumentException) {
                fail("الملف ليس نسخة احتياطية صالحة من Forgeprom، أو أن إصداره غير مدعوم.")
            } catch (_: Exception) {
                fail("تعذّر قراءة الملف. تحقّق من صلاحيته ثم أعد المحاولة.")
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ScreenHeading("النسخ الاحتياطي والاستعادة", icon = Icons.Outlined.UploadFile)

        if (busy) ScreenNotice("جارٍ تنفيذ العملية…", loading = true)
        message?.let { ScreenNotice(it) }
        error?.let { ScreenNotice(it) }

        SectionCard("تصدير نسخة احتياطية", icon = Icons.Outlined.UploadFile) {
            Text(
                "ملف JSON واحد يحتوي المشاريع وموجّهاتها وسجل نسخها ومحادثاتها ورسائلها وتحليلاتها وملفات المحرر والكتب المحلية ولوحات الحلقات وبطاقات الشخصيات. " +
                    "لا يحتوي مفاتيح API ولا إعدادات الجهاز ولا المسودات غير المحفوظة.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("نطاق التصدير (تقسيم الكتب)", style = MaterialTheme.typography.titleSmall)
            ActionGroup {
                listOf(
                    BackupScope.FULL to "كامل",
                    BackupScope.WITHOUT_BOOKS to "بلا كتب",
                    BackupScope.BOOKS_ONLY to "كتب فقط"
                ).forEach { (value, label) ->
                    FilterChip(
                        modifier = Modifier.minimumInteractiveComponentSize(),
                        selected = exportScope == value,
                        onClick = { exportScope = value },
                        label = { Text(label) }
                    )
                }
            }
            val preview = exportPreview
            if (preview == null) {
                Text(
                    "جارٍ حساب حجم النسخة قبل التصدير…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    "معاينة الحجم: ${preview.jsonBytes} بايت من حد ${BackupRules.MAX_FILE_BYTES} بايت · " +
                        "${preview.projects} مشروع · ${preview.prompts} موجّه · ${preview.books} كتاب " +
                        "(${preview.bookBytes} بايت) · ${preview.episodes} حلقة · ${preview.characters} شخصية" +
                        if (preview.fitsLimit) "" else " — يتجاوز الحد؛ قسّم الكتب قبل التصدير.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (preview.fitsLimit) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                )
            }
            ActionGroup {
                FilterChip(
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    selected = !encryptExport,
                    onClick = { encryptExport = false },
                    label = { Text("بدون تشفير") }
                )
                FilterChip(
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    selected = encryptExport,
                    onClick = { encryptExport = true },
                    label = { Text("تشفير بكلمة مرور") }
                )
            }
            if (encryptExport) {
                Text(
                    "تشفير AES-256-GCM بكلمة مرورك. تحذير صريح: لا استرداد لكلمة المرور؛ " +
                        "إن فقدتها فلن تُفتح النسخة المشفرة أبدًا. احفظها في مكان منفصل عن الملف.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                OutlinedTextField(
                    value = exportPassword,
                    onValueChange = { exportPassword = it.take(200) },
                    label = { Text("كلمة مرور النسخة (٨ أحرف على الأقل)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = exportPasswordConfirm,
                    onValueChange = { exportPasswordConfirm = it.take(200) },
                    label = { Text("تأكيد كلمة المرور") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            val passwordReady = !encryptExport ||
                (exportPassword.length >= BackupCrypto.MIN_PASSWORD_CHARS &&
                    exportPassword == exportPasswordConfirm)
            PrimaryActionButton(
                enabled = !busy && passwordReady && exportPreview?.fitsLimit == true,
                onClick = {
                    val suffix = when (exportScope) {
                        BackupScope.FULL -> ""
                        BackupScope.WITHOUT_BOOKS -> "-without-books"
                        BackupScope.BOOKS_ONLY -> "-books"
                    } + if (encryptExport) "-encrypted" else ""
                    exportLauncher.launch("forgeprom-backup-" + LocalDate.now() + suffix + ".json")
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.UploadFile, contentDescription = null)
                Text("تصدير نسخة احتياطية", modifier = Modifier.padding(start = 8.dp))
            }
        }

        SectionCard("استعادة من ملف", icon = Icons.Outlined.Download) {
            Text(
                "الاستعادة دمج فقط: تُضاف المشاريع غير الموجودة، ولا يُحذف أو يُستبدل أي شيء. " +
                    "المشروع الموجود مسبقاً (بالاسم وتاريخ الإنشاء نفسيهما) يُتجاهل مع ملحقاته وكتبه المرتبطة. " +
                    "الكتب المستقلة الموجودة تُتجاهل مع أجزائها، وتُضاف الكتب المستقلة الجديدة. " +
                    "النسخ القديمة غير المشفرة والنسخ المشفرة بكلمة مرور كلتاهما مدعومة.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                enabled = !busy,
                onClick = {
                    importLauncher.launch(
                        arrayOf("application/json", "text/plain", "application/octet-stream")
                    )
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) { Text("اختيار ملف استعادة") }
        }

        PhaseNote(
            "الملف يُقرأ ويُكتب عبر منتقي ملفات النظام، فلا يحتاج التطبيق إذن تخزين. " +
                "احتفظ بالنسخة في مكان تثق به؛ فهي تحتوي نصوص مشاريعك."
        )
    }

    encryptedText?.let { envelope ->
        AlertDialog(
            onDismissRequest = { if (!busy) { encryptedText = null; importPassword = "" } },
            title = { Text("نسخة مشفرة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("هذا الملف مشفر بكلمة مرور. أدخلها لفك التشفير محليًا ومعاينة الاستعادة؛ لا تُرسل كلمة المرور إلى أي جهة.")
                    OutlinedTextField(
                        value = importPassword,
                        onValueChange = { importPassword = it.take(200) },
                        label = { Text("كلمة مرور النسخة") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && importPassword.isNotEmpty(),
                    onClick = {
                        val password = importPassword.toCharArray()
                        busy = true
                        error = null
                        message = null
                        scope.launch {
                            try {
                                val plain = withContext(Dispatchers.Default) {
                                    BackupCrypto.decrypt(envelope, password)
                                }
                                encryptedText = null
                                importPassword = ""
                                prepareRestore(plain)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: BackupCrypto.WrongPasswordException) {
                                fail("كلمة المرور غير صحيحة، أو أن الملف المشفر تالف. لم تُستعد أي بيانات.")
                            } catch (_: IllegalArgumentException) {
                                fail("الملف ليس نسخة احتياطية صالحة من Forgeprom، أو أن إصداره غير مدعوم.")
                            } catch (_: Exception) {
                                fail("تعذّر قراءة الملف. تحقّق من صلاحيته ثم أعد المحاولة.")
                            } finally {
                                password.fill('\u0000')
                                busy = false
                            }
                        }
                    }
                ) { Text("فك التشفير ومعاينة") }
            },
            dismissButton = {
                TextButton(
                    enabled = !busy,
                    onClick = { encryptedText = null; importPassword = "" }
                ) { Text("إلغاء") }
            }
        )
    }

    pending?.let {
        AlertDialog(
            onDismissRequest = { if (!busy) { pending = null; pendingJson = null; pendingPreview = null } },
            title = { Text("تأكيد الاستعادة") },
            text = {
                val preview = pendingPreview
                Text(
                    if (preview == null) "تعذّر حساب معاينة الاستعادة. ألغِ العملية واختر الملف مجدداً."
                    else buildString {
                        append("إصدار الملف: v").append(preview.sourceVersion)
                        append(" · الحجم: ").append(preview.fileBytes).append(" بايت")
                        if (preview.exportedAt.isNotBlank()) append(" · تاريخ التصدير: ").append(preview.exportedAt)
                        append("\n\nسيُضاف: ").append(preview.projectsToAdd).append(" مشروع، ")
                        append(preview.promptsToAdd).append(" موجّه، ")
                        append(preview.promptVersionsToAdd).append(" نسخة موجّه، ")
                        append(preview.attachmentsToAdd).append(" ملحق، ")
                        append(preview.booksToAdd).append(" كتاب، ")
                        append(preview.episodesToAdd).append(" حلقة، و")
                        append(preview.charactersToAdd).append(" شخصية.")
                        append("\nسيُتخطّى: ").append(preview.projectsSkipped).append(" مشروعاً موجوداً")
                        append(" و").append(preview.booksSkipped).append(" كتاباً موجوداً")
                        append(" و").append(preview.episodesSkipped).append(" حلقة موجودة")
                        append(" و").append(preview.charactersSkipped).append(" شخصية موجودة.")
                        append("\nلن تُحذف أي بيانات حالية. هل تريد المتابعة؟")
                    }
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && pendingPreview != null,
                    onClick = {
                        val json = pendingJson ?: return@TextButton
                        busy = true
                        error = null
                        message = null
                        scope.launch {
                            try {
                                val report = repository.restoreJson(json)
                                message = "اكتملت الاستعادة: " + report.projectsRestored + " مشروعاً، " +
                                    report.promptsRestored + " موجّهاً، " + report.booksRestored + " كتاباً، " +
                                    report.episodesRestored + " حلقة، " + report.charactersRestored + " شخصية."
                                pending = null
                                pendingJson = null
                                pendingPreview = null
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                fail("تعذّرت الاستعادة. لم تُحفظ أي تغييرات؛ أعد المحاولة أو جرّب ملفاً آخر.")
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) { Text("استعادة") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { pending = null; pendingJson = null; pendingPreview = null }) {
                    Text("إلغاء")
                }
            }
        )
    }
}
