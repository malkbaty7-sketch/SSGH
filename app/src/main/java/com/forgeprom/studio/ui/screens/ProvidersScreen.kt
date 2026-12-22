package com.forgeprom.studio.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.minimumInteractiveComponentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.ai.ConnectionHealth
import com.forgeprom.studio.core.ai.CostTier
import com.forgeprom.studio.core.ai.ProviderConnection
import com.forgeprom.studio.core.ai.ProviderPreset
import com.forgeprom.studio.core.ai.ProviderPresets
import com.forgeprom.studio.core.ai.ProviderProtocol
import com.forgeprom.studio.core.ai.ProviderRoutingPolicy
import com.forgeprom.studio.domain.EndpointPolicy
import com.forgeprom.studio.ui.components.EmptyState
import com.forgeprom.studio.ui.components.PrimaryActionButton
import com.forgeprom.studio.ui.components.SectionCard
import com.forgeprom.studio.ui.components.StatusChip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProvidersScreen(container: AppContainer) {
    val hubState by container.providerConnections.state.collectAsStateWithLifecycle()
    val metricsMap by container.providerMetrics.metrics.collectAsStateWithLifecycle()
    val dailyUsageMap by container.dailyUsage.usage.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var showAddDialog by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importInput by remember { mutableStateOf("") }
    var editingConnection by remember { mutableStateOf<ProviderConnection?>(null) }
    var deletingConnection by remember { mutableStateOf<ProviderConnection?>(null) }
    var testingId by remember { mutableStateOf<String?>(null) }
    var bannerMessage by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
      item {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            PrimaryActionButton(onClick = { showAddDialog = true }) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Text("إضافة مزوّد", modifier = Modifier.padding(start = 4.dp))
            }
        }

        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = null)
                Text(
                    "المفاتيح تُحفظ مشفّرة على جهازك بشكل منفصل عن إعدادات الاتصال، ولا تُرسل إلا إلى المزوّد المحدّد، ولا تُضمّن في النسخ الاحتياطي العادي.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = { showExportDialog = true }) {
                Text("تصدير (بدون مفاتيح)")
            }
            OutlinedButton(onClick = {
                importInput = ""
                showImportDialog = true
            }) {
                Text("استيراد إعدادات")
            }
        }

        bannerMessage?.let { msg ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Text(
                    msg,
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        SectionCard("سياسة المساعد التلقائي") {
            Text(
                "يستخدم الوضع التلقائي الاتصالات المفعّلة والمسموح بها كبديل تلقائي حسب ترتيب الأولوية أدناه.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProviderRoutingPolicy.entries.forEach { policy ->
                    FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                        selected = hubState.routingPolicy == policy,
                        onClick = { container.providerConnections.setRoutingPolicy(policy) },
                        label = { Text(policy.labelAr) }
                    )
                }
            }
            if (hubState.routingPolicy == ProviderRoutingPolicy.FREE_ONLY) {
                Text(
                    "في وضع «المجانية فقط» تُستبعد النماذج المدفوعة والنماذج مجهولة التكلفة تلقائياً.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (hubState.connections.any { it.enabled }) {
            SectionCard("تخصيص التوجيه حسب نوع المهمة (اختياري)") {
                val enabledConns = hubState.connections.filter { it.enabled }
                com.forgeprom.studio.core.ai.ProviderTaskType.entries.forEach { task ->
                    val assignedId = hubState.taskConnections[task.key].orEmpty()
                    Text(task.labelAr, style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                            selected = assignedId.isBlank(),
                            onClick = { container.providerConnections.setTaskConnection(task, "") },
                            label = { Text("تلقائي") }
                        )
                        enabledConns.forEach { conn ->
                            FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                                selected = assignedId == conn.id,
                                onClick = { container.providerConnections.setTaskConnection(task, conn.id) },
                                label = { Text(conn.name) }
                            )
                        }
                    }
                }
            }
        }

        }
      }
        if (hubState.connections.isEmpty()) {
          item {
            EmptyState(
                text = "لا توجد اتصالات محفوظة بعد. أضف مزوّداً معروفاً مثل OpenRouter أو Google AI Studio أو Groq، أو أضف نقطة نهاية مخصّصة متوافقة مع OpenAI أو Gemini أو Anthropic."
            )
          }
        } else {
            itemsIndexed(hubState.connections, key = { _, conn -> conn.id }) { idx, conn ->
                ProviderConnectionCard(
                    connection = conn,
                    metrics = metricsMap[conn.id],
                    dailyUsage = dailyUsageMap[conn.id],
                    onSetDailyLimit = { limit -> container.dailyUsage.setDailyTokenLimit(conn.id, limit) },
                    index = idx,
                    total = hubState.connections.size,
                    isTesting = testingId == conn.id,
                    onToggleEnabled = { container.providerConnections.setEnabled(conn.id, it) },
                    onToggleAutoFailover = { container.providerConnections.setAllowAutoFailover(conn.id, it) },
                    onMoveUp = { container.providerConnections.movePriority(conn.id, moveUp = true) },
                    onMoveDown = { container.providerConnections.movePriority(conn.id, moveUp = false) },
                    onTestAuth = {
                        testingId = conn.id
                        bannerMessage = null
                        scope.launch {
                            val key = withContext(Dispatchers.IO) { container.apiKeys.connectionKey(conn.id) }
                            val res = container.providerConnector.testAuthAndFetchModels(conn, key)
                            container.providerConnections.updateHealth(
                                connectionId = conn.id,
                                health = res.health,
                                error = if (res.ok) "" else res.messageAr,
                                models = res.models.takeIf { it.isNotEmpty() }
                            )
                            bannerMessage = "${conn.name}: ${res.messageAr}"
                            testingId = null
                        }
                    },
                    onTestGeneration = {
                        testingId = conn.id
                        bannerMessage = null
                        scope.launch {
                            val key = withContext(Dispatchers.IO) { container.apiKeys.connectionKey(conn.id) }
                            val res = container.providerConnector.testSmallGeneration(conn, key, conn.defaultModel)
                            container.providerConnections.updateHealth(
                                connectionId = conn.id,
                                health = res.health,
                                error = if (res.ok) "" else res.messageAr
                            )
                            bannerMessage = "${conn.name}: ${res.messageAr}"
                            testingId = null
                        }
                    },
                    onEdit = { editingConnection = conn },
                    onDelete = { deletingConnection = conn }
                )
            }
        }
    }

    if (showAddDialog) {
        ProviderEditorDialog(
            container = container,
            initial = null,
            onDismiss = { showAddDialog = false },
            onSaved = { saved ->
                showAddDialog = false
                bannerMessage = "تم حفظ الاتصال «${saved.name}»."
            }
        )
    }

    editingConnection?.let { conn ->
        ProviderEditorDialog(
            container = container,
            initial = conn,
            onDismiss = { editingConnection = null },
            onSaved = { saved ->
                editingConnection = null
                bannerMessage = "تم تحديث الاتصال «${saved.name}»."
            }
        )
    }

    if (showExportDialog) {
        val exported = remember(hubState) {
            container.providerConnections.exportConnectionsJsonWithoutKeys()
        }
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            title = { Text("تصدير إعدادات المزوّدين (بدون مفاتيح)") },
            text = {
                OutlinedTextField(
                    value = exported,
                    onValueChange = {},
                    readOnly = true,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = { showExportDialog = false }) { Text("إغلاق") }
            }
        )
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("استيراد إعدادات المزوّدين") },
            text = {
                OutlinedTextField(
                    value = importInput,
                    onValueChange = { importInput = it },
                    label = { Text("الصق JSON المصدّر هنا") },
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val res = container.providerConnections.importConnectionsJson(importInput)
                    bannerMessage = res.fold(
                        onSuccess = { count -> "تم استيراد $count اتصال بنجاح (أضف المفاتيح لكل اتصال عند الحاجة)." },
                        onFailure = { err -> err.message ?: "تعذّر الاستيراد." }
                    )
                    showImportDialog = false
                }) { Text("استيراد") }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text("إلغاء") }
            }
        )
    }

    deletingConnection?.let { conn ->
        AlertDialog(
            onDismissRequest = { deletingConnection = null },
            title = { Text("حذف الاتصال") },
            text = { Text("سيُحذف الاتصال «${conn.name}» ومفتاحه المشفّر من هذا الجهاز. لن تتأثر محادثاتك المحفوظة.") },
            confirmButton = {
                TextButton(onClick = {
                    container.providerConnections.delete(conn.id)
                    deletingConnection = null
                    bannerMessage = "تم حذف الاتصال «${conn.name}»."
                }) { Text("حذف") }
            },
            dismissButton = {
                TextButton(onClick = { deletingConnection = null }) { Text("إلغاء") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderConnectionCard(
    connection: ProviderConnection,
    metrics: com.forgeprom.studio.core.ai.ProviderMetrics?,
    dailyUsage: com.forgeprom.studio.core.ai.DailyProviderUsage?,
    onSetDailyLimit: (Long) -> Unit,
    index: Int,
    total: Int,
    isTesting: Boolean,
    onToggleEnabled: (Boolean) -> Unit,
    onToggleAutoFailover: (Boolean) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onTestAuth: () -> Unit,
    onTestGeneration: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val timeFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(connection.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${connection.protocol.labelAr} · ${connection.defaultModel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StatusChip(
                    label = connection.health.labelAr,
                    ready = connection.health == ConnectionHealth.HEALTHY
                )
            }

            val metaParts = buildList {
                add(connection.costTier.labelAr)
                if (connection.maskedKeyHint.isNotBlank()) add("المفتاح: ${connection.maskedKeyHint}")
                else if (!connection.requiresKey) add("بدون مفتاح")
                if (connection.lastCheckedAt > 0L) add("آخر فحص: ${timeFormat.format(Date(connection.lastCheckedAt))}")
                if (metrics != null && metrics.totalCalls > 0) {
                    add("الموثوقية: ${metrics.successRatePercent}% (${metrics.totalCalls} طلب)")
                    if (metrics.avgLatencyMs > 0L) add("متوسط الزمن: ${metrics.avgLatencyMs}ms")
                }
            }
            Text(
                metaParts.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val usedToday = dailyUsage?.estimatedTokensToday ?: 0L
            val reqsToday = dailyUsage?.requestsToday ?: 0
            val dailyLimit = dailyUsage?.dailyTokenLimit ?: 0L
            val overBudget = dailyUsage?.isOverBudget == true
            val limitLabel = when {
                dailyLimit <= 0L -> "بلا حد"
                dailyLimit >= 1000L -> "${dailyLimit / 1000L}K"
                else -> "$dailyLimit"
            }
            Text(
                "اليوم: $reqsToday طلب · ~$usedToday توكن · الحد اليومي: $limitLabel" +
                    if (overBudget) " (تجاوز الحد)" else "",
                style = MaterialTheme.typography.labelSmall,
                color = if (overBudget) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(0L to "بلا حد", 50_000L to "50K/يوم", 200_000L to "200K/يوم").forEach { (lim, lbl) ->
                    FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                        selected = dailyLimit == lim,
                        onClick = { onSetDailyLimit(lim) },
                        label = { Text(lbl) }
                    )
                }
            }

            if (connection.lastError.isNotBlank()) {
                Text(
                    connection.lastError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("تفعيل الاتصال", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = connection.enabled, onCheckedChange = onToggleEnabled)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("السماح باستخدامه بديلاً تلقائياً", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = connection.allowAutoFailover, onCheckedChange = onToggleAutoFailover)
            }

            HorizontalDivider()

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(enabled = !isTesting, onClick = onTestAuth) {
                    Icon(Icons.Outlined.VerifiedUser, contentDescription = null)
                    Text(
                        if (isTesting) "جارٍ الفحص…" else "فحص المصادقة",
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }
                OutlinedButton(enabled = !isTesting && connection.enabled, onClick = onTestGeneration) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                    Text("اختبار توليد", modifier = Modifier.padding(start = 4.dp))
                }
                IconButton(enabled = index > 0, onClick = onMoveUp) {
                    Icon(Icons.Outlined.ArrowUpward, contentDescription = "رفع الأولوية")
                }
                IconButton(enabled = index < total - 1, onClick = onMoveDown) {
                    Icon(Icons.Outlined.ArrowDownward, contentDescription = "خفض الأولوية")
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Outlined.Edit, contentDescription = "تعديل")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "حذف")
                }
            }
            Text(
                "ملاحظة: «فحص المصادقة» لا يستهلك رصيداً، بينما «اختبار توليد» يرسل طلباً قصيراً قد يستهلك حصة من المزوّد.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProviderEditorDialog(
    container: AppContainer,
    initial: ProviderConnection?,
    onDismiss: () -> Unit,
    onSaved: (ProviderConnection) -> Unit
) {
    val scope = rememberCoroutineScope()
    var isCustomTab by remember { mutableStateOf(initial?.presetId == ProviderPresets.CUSTOM_ID) }
    var selectedPreset by remember {
        mutableStateOf(
            initial?.presetId?.let { ProviderPresets.byId(it) } ?: ProviderPresets.all.first()
        )
    }
    var name by remember { mutableStateOf(initial?.name ?: selectedPreset.displayName) }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl ?: selectedPreset.baseUrl) }
    var protocol by remember { mutableStateOf(initial?.protocol ?: selectedPreset.protocol) }
    var defaultModel by remember { mutableStateOf(initial?.defaultModel ?: selectedPreset.defaultModel) }
    var costTier by remember { mutableStateOf(initial?.costTier ?: selectedPreset.defaultCostTier) }
    var requiresKey by remember { mutableStateOf(initial?.requiresKey ?: selectedPreset.requiresKey) }
    var allowAuto by remember { mutableStateOf(initial?.allowAutoFailover ?: (costTier == CostTier.FREE)) }
    var apiKeyInput by remember { mutableStateOf("") }
    var discoveredModels by remember { mutableStateOf(initial?.availableModels.orEmpty()) }
    var checking by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }

    fun applyPreset(preset: ProviderPreset) {
        selectedPreset = preset
        name = preset.displayName
        baseUrl = preset.baseUrl
        protocol = preset.protocol
        defaultModel = preset.defaultModel
        costTier = preset.defaultCostTier
        requiresKey = preset.requiresKey
        allowAuto = preset.defaultCostTier == CostTier.FREE
        discoveredModels = emptyList()
        feedback = null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "إضافة مزوّد" else "تعديل الاتصال") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (initial == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                            selected = !isCustomTab,
                            onClick = {
                                isCustomTab = false
                                applyPreset(selectedPreset)
                            },
                            label = { Text("مزوّد معروف") }
                        )
                        FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                            selected = isCustomTab,
                            onClick = {
                                isCustomTab = true
                                name = ""
                                baseUrl = ""
                                defaultModel = ""
                                costTier = CostTier.UNKNOWN
                                requiresKey = true
                            },
                            label = { Text("مزوّد مخصّص") }
                        )
                    }
                }

                if (!isCustomTab && initial == null) {
                    Text("اختر المزوّد:", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ProviderPresets.all.forEach { preset ->
                            FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                                selected = selectedPreset.id == preset.id,
                                onClick = { applyPreset(preset) },
                                label = { Text(preset.displayName) }
                            )
                        }
                    }
                    Text(
                        selectedPreset.subtitleAr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("الاسم التعريفي للاتصال") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isCustomTab || initial != null) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("عنوان API الأساسي (HTTPS أو محلي)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("البروتوكول:", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ProviderProtocol.entries.forEach { p ->
                            FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                                selected = protocol == p,
                                onClick = { protocol = p },
                                label = { Text(p.labelAr) }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = apiKeyInput,
                    onValueChange = { apiKeyInput = it },
                    label = {
                        Text(
                            when {
                                initial != null -> "مفتاح API (اتركه فارغاً للإبقاء على المفتاح الحالي)"
                                !requiresKey -> "مفتاح API (اختياري للخوادم المحلية)"
                                else -> "مفتاح API"
                            }
                        )
                    },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = defaultModel,
                    onValueChange = { defaultModel = it },
                    label = { Text("معرّف النموذج الافتراضي") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (discoveredModels.isNotEmpty()) {
                    Text("نماذج متاحة (اضغط للاختيار):", style = MaterialTheme.typography.labelMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        discoveredModels.take(12).forEach { m ->
                            FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                                selected = defaultModel == m,
                                onClick = { defaultModel = m },
                                label = { Text(m) }
                            )
                        }
                    }
                }

                Text("تصنيف التكلفة:", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CostTier.entries.forEach { tier ->
                        FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                            selected = costTier == tier,
                            onClick = { costTier = tier },
                            label = { Text(tier.labelAr) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("السماح كبديل تلقائي", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = allowAuto, onCheckedChange = { allowAuto = it })
                }

                OutlinedButton(
                    enabled = !checking,
                    onClick = {
                        val urlErr = EndpointPolicy.validateBaseUrl(baseUrl)
                        if (urlErr != null) {
                            feedback = urlErr
                            return@OutlinedButton
                        }
                        val typedKey = apiKeyInput.trim()
                        val probe = ProviderConnection(
                            id = initial?.id ?: "probe",
                            name = name.ifBlank { "فحص" },
                            presetId = if (isCustomTab) ProviderPresets.CUSTOM_ID else selectedPreset.id,
                            protocol = protocol,
                            baseUrl = baseUrl.trim(),
                            defaultModel = defaultModel.trim(),
                            requiresKey = requiresKey,
                            costTier = costTier
                        )
                        checking = true
                        feedback = null
                        scope.launch {
                            val effectiveKey = typedKey.ifBlank {
                                initial?.let {
                                    withContext(Dispatchers.IO) { container.apiKeys.connectionKey(it.id) }
                                }.orEmpty()
                            }
                            val res = container.providerConnector.testAuthAndFetchModels(probe, effectiveKey)
                            discoveredModels = res.models
                            if (defaultModel.isBlank() && res.models.isNotEmpty()) {
                                defaultModel = res.models.first()
                            }
                            feedback = res.messageAr
                            checking = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (checking) "جارٍ فحص الاتصال…" else "فحص الاتصال (مجاني)")
                }

                feedback?.let { msg ->
                    Text(
                        msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val urlErr = EndpointPolicy.validateBaseUrl(baseUrl)
                if (urlErr != null) {
                    feedback = urlErr
                    return@TextButton
                }
                if (name.isBlank()) {
                    feedback = "أدخل اسماً تعريفياً للاتصال."
                    return@TextButton
                }
                if (defaultModel.isBlank()) {
                    feedback = "أدخل معرّف النموذج الافتراضي."
                    return@TextButton
                }
                val newKeyParam: String? = when {
                    apiKeyInput.isNotBlank() -> apiKeyInput.trim()
                    initial == null && !requiresKey -> ""
                    else -> null
                }
                val conn = (initial ?: ProviderConnection(
                    name = name.trim(),
                    presetId = if (isCustomTab) ProviderPresets.CUSTOM_ID else selectedPreset.id,
                    protocol = protocol,
                    baseUrl = baseUrl.trim(),
                    defaultModel = defaultModel.trim()
                )).copy(
                    name = name.trim(),
                    presetId = if (isCustomTab) ProviderPresets.CUSTOM_ID else selectedPreset.id,
                    protocol = protocol,
                    baseUrl = baseUrl.trim(),
                    defaultModel = defaultModel.trim(),
                    costTier = costTier,
                    requiresKey = requiresKey,
                    allowAutoFailover = allowAuto,
                    availableModels = discoveredModels.ifEmpty { initial?.availableModels.orEmpty() }
                )
                val saved = container.providerConnections.upsert(conn, newKeyParam)
                onSaved(saved)
            }) { Text("حفظ") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("إلغاء") }
        }
    )
}
