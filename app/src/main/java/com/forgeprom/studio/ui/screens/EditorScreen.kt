package com.forgeprom.studio.ui.screens

import com.forgeprom.studio.ui.components.showAppNotice

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.backup.PromptFile
import com.forgeprom.studio.core.backup.PromptFileData
import com.forgeprom.studio.core.common.UiState
import com.forgeprom.studio.core.data.PromptVersionEntity
import com.forgeprom.studio.core.util.Exporter
import com.forgeprom.studio.domain.CinematicEdit
import com.forgeprom.studio.ui.components.ActionGroup
import com.forgeprom.studio.ui.components.PrimaryActionButton
import com.forgeprom.studio.ui.components.ScreenNotice
import com.forgeprom.studio.ui.i18n.Text
import com.forgeprom.studio.ui.state.EditorViewModel

/**
 * R3/R21 — prompt editor. Load, autosave, version history and final save are
 * owned by [EditorViewModel]; this composable handles only text selection and
 * dialog visibility.
 */
@Composable
fun EditorScreen(
    container: AppContainer,
    viewModel: EditorViewModel,
    promptId: Long,
    onDone: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val versions by viewModel.versions.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(promptId) { viewModel.load(promptId) }

    when (val load = state.load) {
        is UiState.Loading -> {
            ScreenNotice("جارٍ التحميل…", loading = true)
            return
        }
        is UiState.Error -> {
            ScreenNotice("تعذّر تحميل الموجّه.", action = "إعادة المحاولة") { viewModel.load(promptId) }
            return
        }
        is UiState.Empty -> {
            ScreenNotice("الموجّه غير موجود أو حُذف.", action = "رجوع", onAction = onDone)
            return
        }
        is UiState.Content -> Unit
    }

    val prompt = state.prompt ?: return
    var field by remember(promptId) { mutableStateOf(TextFieldValue(prompt.content)) }
    var undo by remember(promptId) { mutableStateOf<TextFieldValue?>(null) }
    var showExitConfirm by remember(promptId) { mutableStateOf(false) }
    var showVersions by remember(promptId) { mutableStateOf(false) }
    var showLocalScript by remember(promptId) { mutableStateOf(false) }
    var showWebSearch by remember(promptId) { mutableStateOf(false) }
    var showScene by remember(promptId) { mutableStateOf(false) }
    var edit by remember(promptId) { mutableStateOf<CinematicEdit?>(null) }
    var pendingScene by remember(promptId) { mutableStateOf(container.pendingScenes.resultFor(promptId)) }
    var sceneJobs by remember(promptId) { mutableStateOf(container.pendingScenes.activeJobs(promptId)) }
    fun refreshSceneJobs() {
        pendingScene = container.pendingScenes.resultFor(promptId)
        sceneJobs = container.pendingScenes.activeJobs(promptId)
    }

    // Restore draft into the field when requested through the ViewModel.
    LaunchedEffect(state.content) {
        if (field.text != state.content) {
            field = TextFieldValue(state.content, TextRange(state.content.length))
        }
    }

    DisposableEffect(promptId) {
        onDispose { viewModel.persistOnLeave() }
    }

    val hasUnsavedChanges = state.content != prompt.content || state.title.trim() != prompt.title
    BackHandler(enabled = hasUnsavedChanges) { showExitConfirm = true }

    if (showLocalScript) LocalScriptDialog { showLocalScript = false }
    if (showWebSearch) WebSearchDialog(container) { showWebSearch = false }
    if (showScene) {
        SceneDraftDialog(container, promptId, state.title, onDismiss = { showScene = false }) { scene ->
            undo = field
            val updated = if (field.text.isBlank()) scene else field.text + "\n\n" + scene
            field = TextFieldValue(updated, TextRange(updated.length))
            viewModel.updateContent(updated)
            showScene = false
        }
    }
    edit?.let { snapshot ->
        SmartEditDialog(container, snapshot, onDismiss = { edit = null }) { replacement ->
            snapshot.apply(field.text, replacement)?.let { updated ->
                undo = TextFieldValue(snapshot.source, TextRange(snapshot.start, snapshot.end))
                field = TextFieldValue(updated, TextRange(snapshot.start + replacement.length))
                viewModel.updateContent(updated)
            }
            edit = null
        }
    }

    if (showVersions) {
        VersionsDialog(
            versions = versions,
            currentContent = field.text,
            onDismiss = { showVersions = false },
            onRestore = { version ->
                field = TextFieldValue(version.content)
                viewModel.updateTitle(version.title)
                viewModel.updateContent(version.content)
                undo = null
                showVersions = false
            }
        )
    }

    if (showExitConfirm) {
        ExitWithoutSaveDialog(
            onStay = { showExitConfirm = false },
            onLeave = { showExitConfirm = false; onDone() }
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        pendingScene?.let { ready ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("مشهد جاهز من مهمة سابقة", style = MaterialTheme.typography.titleSmall)
                    Text(
                        ready.content.replace('\n', ' ').take(180),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2
                    )
                    ActionGroup {
                        PrimaryActionButton(onClick = {
                            undo = field
                            val updated = if (field.text.isBlank()) ready.content else field.text + "\n\n" + ready.content
                            field = TextFieldValue(updated, TextRange(updated.length))
                            viewModel.updateContent(updated)
                            container.pendingScenes.clearResult(promptId)
                            refreshSceneJobs()
                        }) { Text("إدراج في المحرر") }
                        OutlinedButton(onClick = {
                            container.pendingScenes.clearResult(promptId)
                            refreshSceneJobs()
                        }) { Text("تجاهل") }
                    }
                }
            }
        }
        if (pendingScene == null && sceneJobs.isNotEmpty()) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("مهمة توليد مشهد قيد التنفيذ في الخلفية", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "ستُحفظ النتيجة محلياً عند اكتمالها. يمكنك متابعة التحرير أو إغلاق التطبيق.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = { refreshSceneJobs() }) { Text("تحديث الحالة") }
                }
            }
        }
        state.pendingDraft?.let { draft ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("مسودة محلية غير محفوظة", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "وُجدت مسودة من الساعة " + formatClock(draft.savedAt) +
                            " تختلف عن النسخة المحفوظة من هذا الموجّه.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    ActionGroup {
                        PrimaryActionButton(onClick = {
                            field = TextFieldValue(draft.content)
                            viewModel.restoreDraft()
                        }) { Text("استعادة المسودة") }
                        OutlinedButton(onClick = { viewModel.discardDraft() }) { Text("تجاهل المسودة") }
                    }
                }
            }
        }

        OutlinedTextField(
            value = state.title,
            enabled = true,
            onValueChange = viewModel::updateTitle,
            label = { Text("عنوان الموجه") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = field,
            onValueChange = {
                if (it.text != field.text) undo = null
                field = it
                viewModel.updateContent(it.text)
            },
            label = { Text("نص الموجه") },
            minLines = 6,
            maxLines = 12,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedButton(onClick = { showScene = true }) { Text("توليد مشهد وذاكرة القصة") }
        OutlinedButton(onClick = { showWebSearch = true }) { Text("البحث على الإنترنت") }
        OutlinedButton(onClick = { showLocalScript = true }) { Text("تشغيل سكربت حسابي محلي") }
        undo?.let { previous ->
            OutlinedButton(onClick = {
                field = previous
                viewModel.updateContent(previous.text)
                undo = null
            }) { Text("تراجع عن آخر تعديل سينمائي") }
        }
        val selection = field.selection
        if (!selection.collapsed && field.text.substring(selection.min, selection.max).isNotBlank()) {
            OutlinedButton(onClick = { edit = CinematicEdit(field.text, selection.min, selection.max) }) {
                Text("تعديل ذكي")
            }
        }
        Text(
            "الكلمات: " + field.text.trim().split(Regex("\\s+")).count { it.isNotBlank() } +
                " • الأحرف: " + field.text.length,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        state.autosavedAt?.let { savedAt ->
            Text(
                "مسودة محلية محفوظة تلقائياً · الساعة " + formatClock(savedAt),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (state.saveError) {
            ScreenNotice("تعذّر حفظ الموجّه. لم تُفقد تعديلاتك؛ اضغط حفظ لإعادة المحاولة.")
        }
        ActionGroup {
            PrimaryActionButton(
                enabled = state.title.isNotBlank() && field.text.isNotBlank(),
                onClick = {
                    viewModel.save {
                        context.showAppNotice("تم الحفظ")
                        onDone()
                    }
                }
            ) {
                Icon(Icons.Outlined.Save, contentDescription = null)
                Text("حفظ", modifier = Modifier.padding(start = 8.dp))
            }
            OutlinedButton(onClick = {
                if (Exporter.copyToClipboard(context, field.text))
                    context.showAppNotice("تم النسخ إلى الحافظة")
            }) { Text("نسخ") }
            if (versions.isNotEmpty()) {
                OutlinedButton(onClick = { showVersions = true }) {
                    Text("سجل الإصدارات (" + versions.size + ")")
                }
            }
            OutlinedButton(onClick = {
                val res = Exporter.export(context, state.title, field.text, "md")
                res.onSuccess { uri -> Exporter.share(context, uri, "text/markdown", "مشاركة الموجه") }
                    .onFailure { context.showAppNotice("فشل التصدير") }
            }) { Text("تصدير MD") }
            OutlinedButton(onClick = {
                val payload = PromptFile.encode(
                    PromptFileData(
                        title = state.title.trim().ifBlank { "موجّه Forgeprom" },
                        content = field.text,
                        language = prompt.language,
                        goal = prompt.goal,
                        tech = prompt.tech,
                        exportedAt = java.time.OffsetDateTime.now().toString()
                    )
                )
                Exporter.export(context, state.title, payload, "forgeprom")
                    .onSuccess { uri ->
                        Exporter.share(context, uri, "application/json", "مشاركة ملف الموجّه")
                    }
                    .onFailure { context.showAppNotice("فشل التصدير") }
            }) { Text("تصدير .forgeprom") }
        }
    }
}

@Composable
private fun VersionsDialog(
    versions: List<PromptVersionEntity>,
    currentContent: String = "",
    onDismiss: () -> Unit,
    onRestore: (PromptVersionEntity) -> Unit
) {
    var diffVersionId by remember { mutableStateOf<Long?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("سجل إصدارات الموجّه") },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "أحدث 20 حفظاً. الاستعادة تضع النص في المحرر فقط؛ لا يتغيّر الموجّه المحفوظ حتى تضغط حفظ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                versions.forEachIndexed { index, version ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "نسخة " + (versions.size - index) + " · " + formatDateTime(version.createdAt),
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                version.content.trim().split(Regex("\\s+")).count { it.isNotBlank() }
                                    .toString() + " كلمة · " + version.content.length + " حرفاً",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                version.content.replace('\n', ' ').take(140),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2
                            )
                            if (diffVersionId == version.id) {
                                val diffLines = com.forgeprom.studio.domain.TextDiff.diffLines(version.content, currentContent)
                                    .filter { it.kind != com.forgeprom.studio.domain.DiffLineKind.UNCHANGED }
                                    .take(20)
                                if (diffLines.isEmpty()) {
                                    Text("لا توجد فروقات عن النص الحالي.", style = MaterialTheme.typography.labelSmall)
                                } else {
                                    diffLines.forEach { dl ->
                                        val prefix = if (dl.kind == com.forgeprom.studio.domain.DiffLineKind.ADDED) "+ " else "- "
                                        val color = if (dl.kind == com.forgeprom.studio.domain.DiffLineKind.ADDED) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.error
                                        }
                                        Text(prefix + dl.text.take(120), style = MaterialTheme.typography.labelSmall, color = color)
                                    }
                                }
                            }
                            ActionGroup {
                                TextButton(onClick = {
                                    diffVersionId = if (diffVersionId == version.id) null else version.id
                                }) { Text(if (diffVersionId == version.id) "إخفاء الفروقات" else "مقارنة الفروقات") }
                                TextButton(onClick = { onRestore(version) }) { Text("استعادة إلى المحرر") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } }
    )
}

@Composable
private fun ExitWithoutSaveDialog(onStay: () -> Unit, onLeave: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text("خروج بدون حفظ؟") },
        text = {
            Text(
                "تعديلاتك محفوظة كمسودة محلية على هذا الجهاز ويمكن استعادتها عند فتح الموجّه مجدداً، " +
                    "لكن النسخة المحفوظة في المشروع لم تتغيّر بعد."
            )
        },
        confirmButton = { TextButton(onClick = onLeave) { Text("خروج") } },
        dismissButton = { TextButton(onClick = onStay) { Text("متابعة التحرير") } }
    )
}

@Composable
internal fun SmartEditDialog(
    container: AppContainer,
    edit: CinematicEdit,
    onDismiss: () -> Unit,
    onApply: (String) -> Unit
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var direction by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var includeContext by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (preview == null) "المخرج التفاعلي" else "معاينة التعديل") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val replacement = preview
                if (replacement != null) {
                    ComparisonPassage("النص الأصلي", edit.selection)
                    HorizontalDivider()
                    ComparisonPassage("النص المعدّل", replacement)
                } else {
                    Text("يُرسل التحديد وتوجيهك إلى المزوّد السحابي المختار. لا يُرسل النص المحيط إلا إذا اخترت إرفاقه.")
                    Text(edit.selection.take(240) + if (edit.selection.length > 240) "…" else "")
                    com.forgeprom.studio.ui.components.TokenEstimateCard(
                        com.forgeprom.studio.domain.TokenEstimator.estimateRequest(
                            listOf(
                                edit.selection,
                                direction,
                                if (includeContext) edit.contextBefore + edit.contextAfter else ""
                            ),
                            800
                        )
                    )
                    Text("إجراءات سريعة")
                    com.forgeprom.studio.domain.CinematicAction.entries.forEach { action ->
                        androidx.compose.material3.FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                            selected = direction == action.direction,
                            enabled = !busy && edit.selection.length <= 8_000,
                            onClick = { direction = action.direction; error = null },
                            label = { Text(action.label) }
                        )
                    }
                    OutlinedTextField(
                        value = direction,
                        onValueChange = { direction = it.take(500); error = null },
                        enabled = !busy,
                        label = { Text("توجيه التعديل") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (edit.contextBefore.isNotBlank() || edit.contextAfter.isNotBlank()) {
                        androidx.compose.foundation.layout.Row {
                            androidx.compose.material3.Checkbox(
                                checked = includeContext,
                                onCheckedChange = { includeContext = it; error = null },
                                enabled = !busy
                            )
                            Text("إرفاق سياق المقطع (اختياري)", Modifier.padding(top = 12.dp))
                        }
                        if (includeContext) {
                            if (edit.contextBefore.isNotEmpty()) ComparisonPassage("السياق المرسل قبل التحديد", edit.contextBefore)
                            if (edit.contextAfter.isNotEmpty()) ComparisonPassage("السياق المرسل بعد التحديد", edit.contextAfter)
                        }
                    }
                    if (edit.selection.length > 8_000) Text("حدّد مقطعاً لا يتجاوز ٨٠٠٠ حرف.")
                    if (busy) Text("جارٍ إعداد الاقتراح…")
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            val replacement = preview
            if (replacement != null) PrimaryActionButton(onClick = { onApply(replacement) }) { Text("تطبيق") }
            else PrimaryActionButton(
                enabled = !busy && direction.isNotBlank() && edit.selection.length <= 8_000,
                onClick = {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            val settings = container.engines.cloudGate().getOrNull()
                            if (settings == null) {
                                error = "فعّل الموافقة السحابية من الإعدادات أولاً."
                                return@launch
                            }
                            val engine = container.engines.engineById(settings.engineGeneral)
                            if (engine.isLocal || !engine.status(settings).isReady) {
                                error = "اختر مزوّداً سحابياً جاهزاً للتوليد العام من شاشة النماذج."
                                return@launch
                            }
                            preview = engine.generate(edit.request(direction, includeContext)).getOrThrow().trim()
                                .takeIf { it.isNotBlank() } ?: kotlin.error("Empty rewrite")
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            error = "تعذّر إعداد الاقتراح. تحقّق من اتصالك وإعدادات المزوّد ثم أعد المحاولة."
                        } finally {
                            busy = false
                        }
                    }
                }
            ) { Text(if (error == null) "اقتراح تعديل" else "إعادة المحاولة") }
        },
        dismissButton = {
            if (preview != null) TextButton(onClick = { preview = null }) { Text("تعديل التوجيه") }
            else TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}

@Composable
private fun ComparisonPassage(label: String, passage: String) {
    Text(label, style = MaterialTheme.typography.titleSmall)
    Text(passage, style = MaterialTheme.typography.bodyMedium)
}

private fun formatClock(millis: Long): String =
    java.time.Instant.ofEpochMilli(millis)
        .atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))

private fun formatDateTime(millis: Long): String =
    java.time.Instant.ofEpochMilli(millis)
        .atZone(java.time.ZoneId.systemDefault())
        .format(java.time.format.DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm"))
