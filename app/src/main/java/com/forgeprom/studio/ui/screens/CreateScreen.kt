package com.forgeprom.studio.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.domain.PromptTemplates
import com.forgeprom.studio.ui.components.ActionGroup
import com.forgeprom.studio.ui.components.PrimaryActionButton
import com.forgeprom.studio.ui.components.ScreenHeading
import com.forgeprom.studio.ui.components.SectionCard
import com.forgeprom.studio.ui.i18n.Text
import com.forgeprom.studio.ui.state.GenerationViewModel

private val GOALS = listOf(
    "تطبيق كامل", "ميزة لتطبيق موجود", "واجهة فقط",
    "تحسين واجهة", "إصلاح خطأ", "إعادة هيكلة", "غير متأكد"
)

private val TECHS = listOf(
    "اقترح لي", "React", "Next.js", "Flutter", "React Native",
    "SwiftUI", "Kotlin Compose", "HTML/CSS/Tailwind"
)

/**
 * R6/R21 — شاشة الإنشاء: وصف حر + هدف + تقنية → تحليل محلي ثم مراجعة.
 * State and the analyze action live in [GenerationViewModel].
 */
@Composable
fun CreateScreen(
    container: AppContainer,
    viewModel: GenerationViewModel,
    onAnalyzed: () -> Unit
) {
    var idea by remember { mutableStateOf("") }
    var goal by remember { mutableStateOf("غير متأكد") }
    var tech by remember { mutableStateOf("اقترح لي") }
    val customTemplates by container.customTemplates.templates.collectAsStateWithLifecycle()
    var showSaveTemplate by remember { mutableStateOf(false) }
    var templateTitle by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ScreenHeading("إنشاء موجه جديد", icon = Icons.Outlined.AutoAwesome)

        OutlinedTextField(
            value = idea,
            onValueChange = { idea = it },
            label = { Text("اشرح ما تريد بناءه — بالعربية بحرية وبدون مصطلحات") },
            minLines = 5,
            modifier = Modifier.fillMaxWidth()
        )

        SectionCard("قوالب بداية (اختياري)", icon = Icons.Outlined.AutoAwesome) {
            Text(
                "اختر قالباً لتعبئة الفكرة والهدف والتقنية، ثم عدّل النص بحرية. التحليل يبقى محلياً.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ActionGroup {
                PromptTemplates.all.forEach { template ->
                    FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                        selected = idea == template.idea,
                        onClick = {
                            idea = template.idea
                            goal = template.goal
                            tech = template.tech
                        },
                        label = { Text(template.title) }
                    )
                }
            }
        }

        SectionCard("قوالبي المخصّصة", icon = Icons.Outlined.AutoAwesome) {
            if (customTemplates.isEmpty()) {
                Text(
                    "احفظ أفكارك المتكررة كقوالب مخصّصة تدعم متغيرات مثل {{التقنية}}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                ActionGroup {
                    customTemplates.forEach { tpl ->
                        FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                            selected = idea == tpl.body,
                            onClick = {
                                idea = com.forgeprom.studio.core.settings.CustomTemplateStore.render(
                                    tpl.body,
                                    mapOf("التقنية" to tech, "الهدف" to goal)
                                )
                            },
                            label = { Text(tpl.title) }
                        )
                    }
                }
            }
            OutlinedButton(
                enabled = idea.isNotBlank(),
                onClick = {
                    templateTitle = idea.lineSequence().firstOrNull()?.trim()?.take(30).orEmpty()
                    showSaveTemplate = true
                }
            ) { Text("حفظ النص الحالي كقالب") }
        }

        if (showSaveTemplate) {
            AlertDialog(
                onDismissRequest = { showSaveTemplate = false },
                title = { Text("حفظ قالب مخصّص") },
                text = {
                    OutlinedTextField(
                        value = templateTitle,
                        onValueChange = { templateTitle = it },
                        label = { Text("عنوان القالب") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (templateTitle.isNotBlank() && idea.isNotBlank()) {
                            container.customTemplates.upsert(
                                com.forgeprom.studio.core.settings.CustomPromptTemplate(
                                    title = templateTitle.trim(),
                                    body = idea.trim()
                                )
                            )
                            showSaveTemplate = false
                        }
                    }) { Text("حفظ") }
                },
                dismissButton = {
                    TextButton(onClick = { showSaveTemplate = false }) { Text("إلغاء") }
                }
            )
        }

        SectionCard("نوع الطلب", icon = Icons.Outlined.Category) {
            Column {
                GOALS.chunked(3).forEach { rowGoals ->
                    ActionGroup {
                        rowGoals.forEach { g ->
                            FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), selected = goal == g, onClick = { goal = g }, label = { Text(g) })
                        }
                    }
                }
            }
        }

        SectionCard("التقنية المستهدفة", icon = Icons.Outlined.Code) {
            Column {
                TECHS.chunked(3).forEach { rowTechs ->
                    ActionGroup {
                        rowTechs.forEach { t ->
                            FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), selected = tech == t, onClick = { tech = t }, label = { Text(t) })
                        }
                    }
                }
            }
        }

        PrimaryActionButton(
            onClick = {
                if (idea.isBlank()) return@PrimaryActionButton
                viewModel.analyze(idea, goal, tech, onAnalyzed)
            },
            enabled = idea.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Outlined.AutoAwesome, contentDescription = null)
            Text("تحليل وتوليد البرومبت", modifier = Modifier.padding(start = 8.dp))
        }

        Text(
            "التحليل يتم محلياً على جهازك دون إنترنت. الافتراضات والأسئلة ستُعرض عليك قبل التوليد — لا تخمين بصمت.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
