package com.forgeprom.studio.ui.screens

import com.forgeprom.studio.ui.components.showAppNotice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddComment
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.common.UiState
import com.forgeprom.studio.core.data.ProjectConversationEntity
import com.forgeprom.studio.ui.components.EmptyState
import com.forgeprom.studio.ui.components.PrimaryActionButton
import com.forgeprom.studio.ui.components.ScreenHeading
import com.forgeprom.studio.ui.components.ScreenNotice
import com.forgeprom.studio.ui.i18n.Text as LocalizedText
import com.forgeprom.studio.ui.state.ConversationsViewModel
import com.forgeprom.studio.ui.state.ProjectChatViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ProjectConversationsScreen(
    container: AppContainer,
    viewModel: ConversationsViewModel,
    projectId: Long,
    onOpenConversation: (Long) -> Unit
) {
    val conversations by viewModel.conversations(projectId).collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<ProjectConversationEntity?>(null) }
    var projectMissing by remember(projectId) { mutableStateOf(false) }
    var projectName by remember(projectId) { mutableStateOf("") }

    LaunchedEffect(projectId) {
        val project = withContext(Dispatchers.IO) { container.db.projectDao().byId(projectId) }
        projectMissing = project == null
        projectName = project?.name.orEmpty()
    }
    LaunchedEffect(error) {
        if (error != null) creating = false
    }

    if (projectMissing) {
        ScreenNotice("المشروع غير موجود أو حُذف.")
        return
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                ScreenHeading("محادثات المشروع")
                Text(
                    projectName,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            PrimaryActionButton(
                enabled = !creating,
                onClick = {
                    creating = true
                    viewModel.createConversation(projectId) { id ->
                        creating = false
                        onOpenConversation(id)
                    }
                }
            ) {
                Icon(Icons.Outlined.AddComment, contentDescription = null)
                LocalizedText("جديدة", modifier = Modifier.padding(start = 6.dp))
            }
        }

        Text(
            "تتشارك المحادثات ذاكرة المشروع والموجّهات والتحليلات المحفوظة. تُحفظ الرسائل على الجهاز.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        error?.let { ScreenNotice(it) }

        when (val state = conversations) {
            is UiState.Loading -> ScreenNotice("جارٍ تحميل المحادثات…", loading = true)
            is UiState.Error -> ScreenNotice(
                "تعذّر تحميل المحادثات.",
                action = "إعادة المحاولة"
            ) { viewModel.retry() }
            is UiState.Empty -> EmptyState(
                text = "لا توجد محادثات في هذا المشروع بعد. ابدأ محادثة، وستحافظ على سياق المشروع.",
                icon = Icons.Outlined.AddComment,
                actionLabel = "إنشاء محادثة",
                onAction = {
                    if (!creating) {
                        creating = true
                        viewModel.createConversation(projectId) { id ->
                            creating = false
                            onOpenConversation(id)
                        }
                    }
                }
            )
            is UiState.Content -> LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(state.value, key = { it.id }) { conversation ->
                    Card(
                        onClick = { onOpenConversation(conversation.id) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(conversation.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "آخر نشاط: " + formatDate(conversation.updatedAt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { deleting = conversation }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "حذف ${conversation.title}")
                            }
                        }
                    }
                }
            }
        }
    }

    deleting?.let { conversation ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { LocalizedText("حذف المحادثة؟") },
            text = { LocalizedText("سيتم حذف هذه المحادثة ورسائلها من هذا المشروع. لا يمكن التراجع عن ذلك.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    viewModel.deleteConversation(conversation)
                }) {
                    LocalizedText("حذف", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { LocalizedText("إلغاء") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProjectChatScreen(
    container: AppContainer,
    viewModel: ProjectChatViewModel,
    conversationId: Long,
    onOpenModels: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val messagesState by viewModel.messages.collectAsStateWithLifecycle()
    val hubState by container.providerConnections.state.collectAsStateWithLifecycle()
    var draft by remember(conversationId) { mutableStateOf("") }
    var showCloudNotice by remember(conversationId) { mutableStateOf(false) }
    var showContinuityDialog by remember(conversationId) { mutableStateOf(false) }
    var showContextPreview by remember(conversationId) { mutableStateOf(false) }
    val lazyState = rememberLazyListState()

    LaunchedEffect(conversationId) { viewModel.load(conversationId) }

    val messages = when (val snapshot = messagesState) {
        is UiState.Content -> snapshot.value
        UiState.Empty -> emptyList()
        else -> null
    }
    LaunchedEffect(messages?.size) {
        val size = messages?.size ?: 0
        if (size > 0) lazyState.animateScrollToItem(size - 1)
    }

    when {
        state.loadError != null -> {
            ScreenNotice(state.loadError.orEmpty(), action = "إعادة المحاولة") { viewModel.retryLoad() }
            return
        }
        state.missing -> {
            ScreenNotice("المحادثة غير موجودة أو حُذفت.")
            return
        }
        state.conversation == null || state.project == null -> {
            ScreenNotice("جارٍ تحميل ذاكرة المشروع…", loading = true)
            return
        }
    }

    val sendingEnabled = !state.busy && messages != null && state.retryMessageId == null

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        ) {
            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                LocalizedText(
                    "سياق المشروع مفعّل",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                LocalizedText(
                    "يستند الرد إلى وصف المشروع وموجّهاته وتحليلاته المحفوظة، وإلى أحدث رسائل المحادثات الأخرى. لا يُرسل شيء قبل ضغط إرسال.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { showCloudNotice = true }) { LocalizedText("كيف تُستخدم بيانات المشروع؟") }
                    TextButton(onClick = { showContextPreview = true; viewModel.prepareContextPreview(draft) }) {
                        LocalizedText("معاينة السياق")
                    }
                    TextButton(onClick = { showContinuityDialog = true }) { Text("ذاكرة المتابعة") }
                    val chatContext = androidx.compose.ui.platform.LocalContext.current
                    TextButton(onClick = {
                        val md = com.forgeprom.studio.domain.MarkdownExporter.exportConversationMarkdown(
                            projectName = state.project?.name.orEmpty(),
                            conversationTitle = state.title,
                            continuity = state.continuity,
                            messages = messages.orEmpty()
                        )
                        com.forgeprom.studio.core.util.Exporter.copyToClipboard(chatContext, md)
                        chatContext.showAppNotice("تم نسخ المحادثة بصيغة Markdown")
                    }) { Text("نسخ Markdown") }
                }
            }
        }

        if (state.project?.description.isNullOrBlank()) {
            LocalizedText(
                "ذاكرة المشروع الأساسية فارغة. أضف وصفاً أو متطلبات من تفاصيل المشروع ليستخدمها المساعد في كل محادثة.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(bottom = 6.dp)
            )
        }

        when (val current = messagesState) {
            is UiState.Loading -> ScreenNotice("جارٍ تحميل الرسائل…", loading = true)
            is UiState.Error -> ScreenNotice(
                "تعذّر تحميل الرسائل.",
                action = "إعادة المحاولة"
            ) { viewModel.retryLoad() }
            is UiState.Empty -> EmptyState(
                text = "ابدأ بكتابة طلب أو معلومة عن المشروع. ستُحفظ المحادثة وتُستخدم رسائلها السابقة كسياق.",
                modifier = Modifier.weight(1f)
            )
            is UiState.Content -> LazyColumn(
                state = lazyState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(current.value, key = { it.id }) { message ->
                    val isUser = message.role == "user"
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.Start else Arrangement.End
                    ) {
                        Surface(
                            color = if (isUser) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.fillMaxWidth(0.92f)
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                LocalizedText(
                                    if (isUser) "أنت" else "مساعد المشروع",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    message.content,
                                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                                )
                                if (!isUser) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = { viewModel.pinDecision(message.content.take(200)) }) {
                                            Text("تثبيت كقرار", style = MaterialTheme.typography.labelSmall)
                                        }
                                        TextButton(onClick = { viewModel.saveReplyAsPrompt(message.content) }) {
                                            Text("حفظ كموجّه", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (hubState.connections.isNotEmpty()) {
            val enabledConns = hubState.connections.filter { it.enabled }
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                com.forgeprom.studio.core.ai.ChatSelectionMode.entries.forEach { mode ->
                    FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                        selected = hubState.chatSelectionMode == mode,
                        onClick = { container.providerConnections.setChatSelectionMode(mode) },
                        label = { Text(mode.labelAr) }
                    )
                }
                if (hubState.chatSelectionMode == com.forgeprom.studio.core.ai.ChatSelectionMode.MANUAL) {
                    enabledConns.forEach { conn ->
                        FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                            selected = hubState.selectedConnectionId == conn.id,
                            onClick = {
                                container.providerConnections.setSelectedConnection(conn.id, conn.defaultModel)
                            },
                            label = { Text("${conn.name} (${conn.defaultModel.take(18)})") }
                        )
                    }
                }
            }
        }

        if (state.activeModelLabel.isNotBlank()) {
            Text(
                "النموذج المستخدم: ${state.activeModelLabel}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        state.failoverNotice?.let { notice ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
            ) {
                Text(
                    notice,
                    modifier = Modifier.padding(10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
        }

        if (state.partialDraft.isNotBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
            ) {
                Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "نص جزئي محفوظ قبل الانقطاع:",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Text(
                        state.partialDraft,
                        style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content)
                    )
                    if (state.partialHasAlternative) {
                        OutlinedButton(
                            enabled = !state.busy,
                            onClick = viewModel::resumePartialWithAlternative
                        ) {
                            Text("المتابعة بنموذج بديل")
                        }
                    }
                }
            }
        }

        state.actionFeedback?.let { msg ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = viewModel::clearActionFeedback) { Text("حسناً") }
                }
            }
        }

        if (state.busy && state.streamingText.isNotBlank()) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
            ) {
                Text(
                    state.streamingText,
                    modifier = Modifier.padding(10.dp),
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
                )
            }
        }

        if (state.busy) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.height(18.dp), strokeWidth = 2.dp)
                    LocalizedText(
                        "جارٍ إعداد الرد مع سياق المشروع…",
                        modifier = Modifier.padding(start = 10.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                OutlinedButton(onClick = viewModel::stopGeneration) {
                    Text("إيقاف")
                }
            }
        }
        state.error?.let { message ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LocalizedText(message, color = MaterialTheme.colorScheme.onErrorContainer)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.retryMessageId != null) {
                            OutlinedButton(enabled = !state.busy, onClick = viewModel::retry) {
                                LocalizedText("إعادة المحاولة")
                            }
                        }
                        if (message.contains("موافقة السحابة")) {
                            OutlinedButton(onClick = onOpenSettings) { LocalizedText("فتح إعدادات الموافقة") }
                        }
                        if (message.contains("اختر نموذجاً") || message.contains("نموذجًا") ||
                            message.contains("مفتاح") || message.contains("غير مهيأ")) {
                            OutlinedButton(onClick = onOpenModels) { LocalizedText("اختيار محرك") }
                        }
                    }
                }
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it.take(MAX_MESSAGE_CHARS) },
                modifier = Modifier.weight(1f),
                enabled = sendingEnabled,
                label = { LocalizedText("اكتب طلباً أو معلومة عن المشروع") },
                supportingText = {
                    val estTokens = (draft.length / 4) + (messages.orEmpty().takeLast(6).sumOf { it.content.length } / 4)
                    Text("${draft.length}/$MAX_MESSAGE_CHARS · السياق التقديري: ~$estTokens توكن")
                },
                minLines = 1,
                maxLines = 5,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = {
                    if (draft.isNotBlank()) {
                        viewModel.send(draft)
                        draft = ""
                    }
                })
            )
            PrimaryActionButton(
                onClick = {
                    if (draft.isNotBlank()) {
                        viewModel.send(draft)
                        draft = ""
                    }
                },
                enabled = sendingEnabled && draft.isNotBlank(),
                modifier = Modifier.height(56.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "إرسال الرسالة")
            }
        }
    }

    if (showContextPreview) {
        AlertDialog(
            onDismissRequest = { showContextPreview = false },
            title = { LocalizedText("معاينة السياق قبل الإرسال") },
            text = {
                Column(
                    Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LocalizedText(
                        "هذه معاينة محلية فقط؛ لم يُرسل أي طلب. يمكنك استبعاد أي عنصر سياق أو تحرير نصه قبل الإرسال التالي؛ الأصل المحفوظ لا يتغير.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (state.contextPreviewLoading) CircularProgressIndicator()
                    else {
                        state.contextItems.forEach { item ->
                            val override = state.contextOverrides[item.id]
                            val included = override?.included ?: item.included
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                LocalizedText(
                                    item.labelAr,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f)
                                )
                                Switch(
                                    checked = included,
                                    onCheckedChange = { viewModel.setContextItemIncluded(item.id, it) }
                                )
                            }
                            if (included) {
                                OutlinedTextField(
                                    value = override?.editedText ?: item.text,
                                    onValueChange = { viewModel.editContextItem(item.id, it) },
                                    modifier = Modifier.fillMaxWidth(),
                                    maxLines = 6
                                )
                            }
                        }
                        if (state.contextOverrides.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { viewModel.resetContextOverrides() },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) { LocalizedText("إعادة كل عناصر السياق إلى الأصل") }
                        }
                        Text(state.contextPreview.ifBlank { "لا توجد معاينة جاهزة." })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showContextPreview = false }) { LocalizedText("إغلاق") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.prepareContextPreview(draft) }) { LocalizedText("تحديث المعاينة") }
            }
        )
    }

    if (showCloudNotice) {
        AlertDialog(
            onDismissRequest = { showCloudNotice = false },
            title = { LocalizedText("سياق المشروع والخصوصية") },
            text = {
                LocalizedText(
                    "يُحفظ سجل المحادثة على الجهاز. عند اختيار محرك سحابي وموافقة السحابة مفعّلة، يُرسل طلبك وسياق محدود من وصف المشروع والموجّهات والتحليلات ورسائل محادثات المشروع الأخرى إلى المزوّد المحدد. المحرك المحلي العصبي يبقي البيانات على الجهاز. المحرك المحلي القاعدي لا يدعم الحوار الحر."
                )
            },
            confirmButton = {
                TextButton(onClick = { showCloudNotice = false }) { LocalizedText("حسناً") }
            }
        )
    }
    if (showContinuityDialog) {
        val currentCont = state.continuity
        var goalText by remember(currentCont) { mutableStateOf(currentCont?.goal.orEmpty()) }
        var constraintsText by remember(currentCont) {
            mutableStateOf(currentCont?.constraints.orEmpty().joinToString("\n"))
        }
        var decisionsText by remember(currentCont) {
            mutableStateOf(currentCont?.decisions.orEmpty().joinToString("\n"))
        }
        AlertDialog(
            onDismissRequest = { showContinuityDialog = false },
            title = { Text("ذاكرة المتابعة والقرارات") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = goalText,
                        onValueChange = { goalText = it },
                        label = { Text("الهدف الحالي") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = constraintsText,
                        onValueChange = { constraintsText = it },
                        label = { Text("القيود (سطر لكل قيد)") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = decisionsText,
                        onValueChange = { decisionsText = it },
                        label = { Text("القرارات المعتمدة (سطر لكل قرار)") },
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.updateContinuity(
                        goal = goalText,
                        constraints = constraintsText.lines(),
                        decisions = decisionsText.lines()
                    )
                    showContinuityDialog = false
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { showContinuityDialog = false }) { Text("إلغاء") }
            }
        )
    }
}

private const val MAX_MESSAGE_CHARS = 8_000

private fun formatDate(timestamp: Long): String =
    SimpleDateFormat("d MMM yyyy، HH:mm", Locale.getDefault()).format(Date(timestamp))
