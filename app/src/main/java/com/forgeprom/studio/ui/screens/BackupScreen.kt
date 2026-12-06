package com.forgeprom.studio.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.forgeprom.studio.ui.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.backup.BackupDocument
import com.forgeprom.studio.core.backup.BackupRules
import com.forgeprom.studio.core.backup.JsonSizeLimitException
import com.forgeprom.studio.core.backup.SimpleJson
import com.forgeprom.studio.core.util.UriText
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Download

/**
 * نسخ احتياطي محلي لمشاريع المستخدم وموجّاته إلى ملف JSON، واستعادتها دمجاً.
 *
 * التصدير يمر عبر منتقي ملفات النظام (SAF) — لا يحتاج أي إذن تخزين،
 * والاستعادة لا تحذف بيانات حالية أبداً.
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

    fun fail(text: String) {
        error = text
        message = null
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        error = null
        message = null
        scope.launch {
            try {
                val json = repository.exportJson()
                if (SimpleJson.utf8Length(json) > BackupRules.MAX_FILE_BYTES) {
                    fail(
                        "حجم بياناتك يتجاوز حد ملف النسخة الاحتياطية (٨ ميغابايت). " +
                            "أرشِف بعض المشاريع أو احذف ما لا تحتاجه ثم أعد المحاولة."
                    )
                    return@launch
                }
                val written = withContext(Dispatchers.IO) { UriText.write(context, uri, json) }
                if (written) {
                    message = "تم إنشاء النسخة الاحتياطية. احفظ الملف في مكان آمن."
                } else {
                    fail("تعذّر الكتابة إلى الملف المختار. جرّب موقعاً آخر.")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: JsonSizeLimitException) {
                fail(
                    "حجم بياناتك يتجاوز حد ملف النسخة الاحتياطية (٨ ميغابايت). " +
                        "احذف بعض الكتب أو المشاريع ثم أعد المحاولة؛ لم يُكتب أي ملف."
                )
            } catch (_: Exception) {
                fail("تعذّر إنشاء النسخة الاحتياطية. أعد المحاولة.")
            } finally {
                busy = false
            }
        }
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
                    UriText.readLimitedBytes(context, uri, BackupRules.MAX_FILE_BYTES)
                }
                if (text == null) {
                    fail("تعذّر قراءة الملف، أو أنه يتجاوز الحد الأقصى (٨ ميغابايت).")
                } else {
                    val document = BackupDocument.fromJson(text)
                    pendingPreview = repository.previewRestore(document, text)
                    pending = document
                    pendingJson = text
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
                "ملف JSON واحد يحتوي المشاريع وموجّهاتها وسجل نسخها ومحادثاتها ورسائلها وتحليلاتها وملفات المحرر والكتب المحلية. " +
                    "لا يحتوي مفاتيح API ولا إعدادات الجهاز ولا المسودات غير المحفوظة.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            PrimaryActionButton(
                enabled = !busy,
                onClick = { exportLauncher.launch("forgeprom-backup-" + LocalDate.now() + ".json") },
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
                    "الكتب المستقلة الموجودة تُتجاهل مع أجزائها، وتُضاف الكتب المستقلة الجديدة.",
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
                modifier = Modifier.fillMaxWidth()
            ) { Text("اختيار ملف استعادة") }
        }

        PhaseNote(
            "الملف يُقرأ ويُكتب عبر منتقي ملفات النظام، فلا يحتاج التطبيق إذن تخزين. " +
                "احتفظ بالنسخة في مكان تثق به؛ فهي تحتوي نصوص مشاريعك."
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
                        append(preview.attachmentsToAdd).append(" ملحق، و")
                        append(preview.booksToAdd).append(" كتاب.")
                        append("\nسيُتخطّى: ").append(preview.projectsSkipped).append(" مشروعاً موجوداً")
                        append(" و").append(preview.booksSkipped).append(" كتاباً موجوداً.")
                        append("\nأسماء مشاريع متشابهة بتواريخ إنشاء مختلفة: ").append(preview.projectNameConflicts).append("؛ ستبقى العناصر منفصلة.")
                        append("\nستُعاد مواءمة ").append(preview.rowIdsRemapped).append(" معرّفاً داخلياً متعارضاً دون الكتابة فوق البيانات الحالية.")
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
                                val skippedProjects = if (report.projectsSkipped > 0) {
                                    " تُجوهل " + report.projectsSkipped + " مشروعاً موجوداً مسبقاً."
                                } else ""
                                val skippedBooks = if (report.booksSkipped > 0) {
                                    " تُجوهل " + report.booksSkipped + " كتاباً موجوداً مسبقاً."
                                } else ""
                                message = "اكتملت الاستعادة: " + report.projectsRestored + " مشروعاً، " +
                                    report.promptsRestored + " موجّهاً، " + report.promptVersionsRestored + " نسخة للموجّهات، " +
                                    report.attachmentsRestored + " عنصراً ملحقاً، " +
                                    report.booksRestored + " كتاباً." + skippedProjects + skippedBooks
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