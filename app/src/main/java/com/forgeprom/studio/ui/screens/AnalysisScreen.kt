package com.forgeprom.studio.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.common.UiState
import com.forgeprom.studio.core.settings.AppSettings
import com.forgeprom.studio.ui.components.PrimaryActionButton
import com.forgeprom.studio.ui.components.ScreenNotice
import com.forgeprom.studio.ui.components.SectionCard
import com.forgeprom.studio.ui.i18n.Text
import com.forgeprom.studio.ui.state.GenerationViewModel

/**
 * R6/R21 — مراجعة التحليل قبل التوليد.
 * Generation is a streaming, observable UI state owned by [GenerationViewModel].
 */
@Composable
fun AnalysisScreen(
    container: AppContainer,
    viewModel: GenerationViewModel,
    onApproved: () -> Unit
) {
    val settings by container.settings.settings.collectAsStateWithLifecycle(initialValue = AppSettings(), lifecycle = LocalLifecycleOwner.current.lifecycle)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val draft = state.draft

    if (draft == null) {
        ScreenNotice("لا توجد فكرة للتحليل. ارجع إلى شاشة التوليد وأدخل فكرة جديدة.")
        return
    }

    var summary by remember(draft) { mutableStateOf(draft.summary) }

    LaunchedEffect(state.resultPending) {
        if (state.resultPending) {
            viewModel.consumeResultNavigation()
            onApproved()
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ScreenNotice("راجع الفهم والافتراضات وعدّلها قبل التوليد. لا يُرسل شيء للسحابة دون موافقتك.")
        Text(
            "النية المكتشفة: " + draft.intent,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 4.dp)
        )
        OutlinedTextField(
            value = summary,
            onValueChange = {
                summary = it
                viewModel.updateSummary(it)
            },
            label = { Text("ملخص الفكرة (قابل للتحرير)") },
            minLines = 2,
            modifier = Modifier.fillMaxWidth()
        )

        SectionCard("الأهداف") {
            draft.goals.forEach { Text("• $it") }
        }
        SectionCard("الميزات المكتشفة") {
            draft.features.forEach { Text("• $it") }
        }
        SectionCard("المتطلبات والقيود") {
            (draft.requirements + draft.constraints).forEach { Text("• $it") }
        }
        SectionCard("الافتراضات (معلنة — عدّلها بردّك أو تجاهلها)") {
            if (draft.assumptions.isEmpty()) Text("لا افتراضات — الوصف كافٍ")
            draft.assumptions.forEach { Text("• $it") }
        }
        SectionCard("أسئلة توضيحية (اختياري — أجب في الملخص لرفع الدقة)") {
            if (draft.questions.isEmpty()) Text("لا أسئلة — الوصف واضح")
            draft.questions.forEach { Text("• $it") }
        }

        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
        }

        val streaming = state.generation
        if (streaming is UiState.Content && streaming.refreshing) {
            Text(
                streaming.value.takeLast(500),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (state.generation is UiState.Loading) {
            CircularProgressIndicator()
        } else {
            PrimaryActionButton(
                onClick = {
                    viewModel.updateSummary(summary)
                    viewModel.generate(settings.promptLanguage)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.AutoAwesome, contentDescription = null)
                Text("اعتماد وتوليد البرومبت", modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}
