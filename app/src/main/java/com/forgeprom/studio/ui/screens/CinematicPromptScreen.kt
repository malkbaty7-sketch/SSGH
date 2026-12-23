package com.forgeprom.studio.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.ViewTimeline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.withTransaction
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.data.ProjectEntity
import com.forgeprom.studio.core.data.PromptEntity
import com.forgeprom.studio.core.util.Exporter
import com.forgeprom.studio.domain.AspectRatio
import com.forgeprom.studio.domain.CharacterCard
import com.forgeprom.studio.domain.CinematicGlossary
import com.forgeprom.studio.domain.CinematicPromptPack
import com.forgeprom.studio.domain.CinematicPromptRequest
import com.forgeprom.studio.domain.CinematicPromptStudio
import com.forgeprom.studio.domain.CinematicTemplates
import com.forgeprom.studio.ui.components.ActionGroup
import com.forgeprom.studio.ui.components.PhaseNote
import com.forgeprom.studio.ui.components.PrimaryActionButton
import com.forgeprom.studio.ui.components.ScreenHeading
import com.forgeprom.studio.ui.components.SectionCard
import com.forgeprom.studio.ui.components.showAppNotice
import com.forgeprom.studio.ui.i18n.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * صانع برومبتات سينمائي محلي كامل: قوالب محمد التاريخية، شخصية ثابتة،
 * قاموس مصطلحات يقترح وصفًا إنجليزيًا قابلًا للتحرير، وناتج صورة+حركة+
 * سلبي+مراجعة عربية. صفر شبكة في هذا المسار؛ لا ترجمة آلية للجمل الحرة.
 */
@Composable
fun CinematicPromptScreen(
    container: AppContainer,
    onOpenBoard: () -> Unit = {},
    onOpenStudio: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val characters by container.episodeBoards.characters()
        .collectAsStateWithLifecycle(
            initialValue = emptyList(),
            lifecycle = LocalLifecycleOwner.current.lifecycle
        )

    var templateId by remember { mutableStateOf<String?>(CinematicTemplates.all.first().id) }
    var sceneAr by remember { mutableStateOf(CinematicTemplates.all.first().sceneAr) }
    var english by remember { mutableStateOf(CinematicTemplates.all.first().imageEn) }
    var cameraMove by remember { mutableStateOf(CinematicTemplates.all.first().motionEn) }
    var aspect by remember { mutableStateOf(CinematicTemplates.all.first().defaultAspect) }
    var duration by remember { mutableIntStateOf(10) }
    var characterId by remember { mutableStateOf<String?>(null) }
    var pack by remember { mutableStateOf<CinematicPromptPack?>(null) }
    var busy by remember { mutableStateOf(false) }

    var newName by remember { mutableStateOf("") }
    var newIdentity by remember { mutableStateOf("") }
    var newWardrobe by remember { mutableStateOf("") }

    val suggestions = remember(sceneAr) { CinematicGlossary.suggest(sceneAr) }
    val selectedCharacter = characters.firstOrNull { it.id == characterId }

    fun generate() {
        pack = CinematicPromptStudio.generate(
            CinematicPromptRequest(
                templateId = templateId,
                sceneAr = sceneAr,
                englishDescription = english,
                character = selectedCharacter,
                aspect = aspect,
                durationSeconds = duration,
                cameraMoveEn = cameraMove
            )
        )
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ScreenHeading(
            "صانع البرومبتات السينمائي",
            subtitle = "محلي بالكامل دون إنترنت: صورة وحركة وسلبي ومراجعة عربية.",
            icon = Icons.Outlined.AutoAwesome
        )
        com.forgeprom.studio.ui.components.NavShortcut(
            androidx.compose.material.icons.Icons.Outlined.ViewTimeline,
            "لوحة لقطات الحلقة",
            "رتّب لقطاتك SH01..SH20 وصدّر حزمة الحلقة",
            onOpenBoard
        )
        com.forgeprom.studio.ui.components.NavShortcut(
            androidx.compose.material.icons.Icons.Outlined.Movie,
            "استوديو الإنتاج السينمائي",
            "مشاهد وقصة وإنتاج متكامل",
            onOpenStudio
        )

        SectionCard("قوالب تاريخية جاهزة") {
            ActionGroup {
                CinematicTemplates.all.forEach { template ->
                    FilterChip(
                        modifier = Modifier.minimumInteractiveComponentSize(),
                        selected = templateId == template.id,
                        onClick = {
                            templateId = template.id
                            sceneAr = template.sceneAr
                            english = template.imageEn
                            cameraMove = template.motionEn
                            aspect = template.defaultAspect
                            pack = null
                        },
                        label = { Text(template.titleAr) }
                    )
                }
            }
            OutlinedTextField(
                value = sceneAr,
                onValueChange = { sceneAr = it.take(2_000) },
                label = { Text("وصف المشهد بالعربية") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3
            )
            if (suggestions.isNotEmpty()) {
                Text(
                    "اقتراحات قاموس المصطلحات (اضغط للإضافة إلى الوصف الإنجليزي ثم حرّرها):",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ActionGroup {
                    suggestions.forEach { (ar, en) ->
                        FilterChip(
                            modifier = Modifier.minimumInteractiveComponentSize(),
                            selected = english.contains(en),
                            onClick = {
                                if (!english.contains(en)) {
                                    english = (english.trim().trimEnd('.') + ", " + en).trim()
                                }
                            },
                            label = { Text(ar) }
                        )
                    }
                }
            }
            OutlinedTextField(
                value = english,
                onValueChange = { english = it.take(4_000) },
                label = { Text("الوصف الإنجليزي القابل للتحرير") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3
            )
            OutlinedTextField(
                value = cameraMove,
                onValueChange = { cameraMove = it.take(2_000) },
                label = { Text("حركة الكاميرا بالإنجليزية") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
            Text("نسبة العرض", style = MaterialTheme.typography.titleSmall)
            ActionGroup {
                AspectRatio.entries.forEach { ratio ->
                    FilterChip(
                        modifier = Modifier.minimumInteractiveComponentSize(),
                        selected = aspect == ratio,
                        onClick = { aspect = ratio },
                        label = { Text(ratio.label) }
                    )
                }
            }
            Text("مدة اللقطة بالثواني", style = MaterialTheme.typography.titleSmall)
            ActionGroup {
                listOf(5, 10, 12, 15).forEach { seconds ->
                    FilterChip(
                        modifier = Modifier.minimumInteractiveComponentSize(),
                        selected = duration == seconds,
                        onClick = { duration = seconds },
                        label = { Text(seconds.toString()) }
                    )
                }
            }
        }

        SectionCard("شخصية ثابتة (تُدرج حرفيًا)") {
            if (characters.isEmpty()) {
                Text(
                    "لا بطاقات شخصيات محفوظة بعد. أنشئ بطاقة وستُدرج حرفيًا في كل برومبت لثبات الهوية.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                ActionGroup {
                    FilterChip(
                        modifier = Modifier.minimumInteractiveComponentSize(),
                        selected = characterId == null,
                        onClick = { characterId = null },
                        label = { Text("بدون شخصية") }
                    )
                    characters.forEach { card ->
                        FilterChip(
                            modifier = Modifier.minimumInteractiveComponentSize(),
                            selected = characterId == card.id,
                            onClick = { characterId = card.id },
                            label = { Text(card.name) }
                        )
                    }
                }
                selectedCharacter?.let { card ->
                    Text(card.verbatim(), style = MaterialTheme.typography.bodySmall)
                }
            }
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it.take(120) },
                label = { Text("اسم شخصية جديدة") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = newIdentity,
                onValueChange = { newIdentity = it.take(2_000) },
                label = { Text("وصف الهوية الثابت بالإنجليزية") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
            OutlinedTextField(
                value = newWardrobe,
                onValueChange = { newWardrobe = it.take(1_000) },
                label = { Text("الزي الثابت بالإنجليزية (اختياري)") },
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(
                enabled = !busy && newName.isNotBlank() && newIdentity.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            val card = CharacterCard(
                                id = UUID.randomUUID().toString(),
                                name = newName.trim(),
                                identityPrompt = newIdentity.trim(),
                                wardrobe = newWardrobe.trim()
                            )
                            withContext(Dispatchers.IO) { container.episodeBoards.saveCharacter(card) }
                            characterId = card.id
                            newName = ""
                            newIdentity = ""
                            newWardrobe = ""
                            context.showAppNotice("حُفظت بطاقة الشخصية محليًا")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            context.showAppNotice("تعذّر حفظ بطاقة الشخصية")
                        } finally {
                            busy = false
                        }
                    }
                }
            ) { Text("حفظ بطاقة شخصية") }
        }

        PrimaryActionButton(onClick = { generate() }, modifier = Modifier.fillMaxWidth()) {
            Text("توليد حزمة البرومبتات محليًا")
        }

        pack?.let { result ->
            SectionCard("الناتج") {
                PromptBlock("برومبت الصورة", result.imagePrompt) {
                    if (Exporter.copyToClipboard(context, result.imagePrompt)) {
                        context.showAppNotice("تم النسخ إلى الحافظة")
                    }
                }
                PromptBlock("برومبت الحركة", result.motionPrompt) {
                    if (Exporter.copyToClipboard(context, result.motionPrompt)) {
                        context.showAppNotice("تم النسخ إلى الحافظة")
                    }
                }
                PromptBlock("البرومبت السلبي", result.negativePrompt) {
                    if (Exporter.copyToClipboard(context, result.negativePrompt)) {
                        context.showAppNotice("تم النسخ إلى الحافظة")
                    }
                }
                PromptBlock("المراجعة العربية", result.reviewAr) {
                    if (Exporter.copyToClipboard(context, result.reviewAr)) {
                        context.showAppNotice("تم النسخ إلى الحافظة")
                    }
                }
                OutlinedButton(
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    container.db.withTransaction {
                                        val projectId = container.db.projectDao().insert(
                                            ProjectEntity(
                                                name = "سينمائي — " + result.titleAr,
                                                description = sceneAr.take(500),
                                                kind = "cinematic"
                                            )
                                        )
                                        container.db.promptDao().insert(
                                            PromptEntity(
                                                projectId = projectId,
                                                title = result.titleAr,
                                                content = result.toMarkdown()
                                            )
                                        )
                                    }
                                }
                                context.showAppNotice("حُفظت الحزمة مشروعًا محليًا")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                context.showAppNotice("تعذّر الحفظ كمشروع")
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) { Text("حفظ كمشروع") }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    onClick = {
                        Exporter.export(context, result.titleAr, result.toMarkdown(), "md")
                            .onSuccess { Exporter.share(context, it, "text/markdown", "مشاركة حزمة البرومبتات") }
                            .onFailure { context.showAppNotice("فشل التصدير") }
                    }
                ) { Text("تصدير حزمة Markdown") }
            }
        }

        PhaseNote(
            "هذا المسار محلي بالكامل وصفر شبكة. الوصف الإنجليزي من القالب وقاموس المصطلحات وتحريرك فقط؛ " +
                "لا ترجمة آلية مدعاة للجمل الحرة، ولا توليد صورة أو فيديو داخل التطبيق."
        )
    }
}

@Composable
private fun PromptBlock(title: String, body: String, onCopy: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(body, style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(
            onClick = onCopy,
            modifier = Modifier.heightIn(min = 48.dp)
        ) { Text("نسخ") }
    }
}
