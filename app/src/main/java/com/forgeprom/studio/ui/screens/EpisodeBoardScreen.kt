package com.forgeprom.studio.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Card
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
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.cinematic.EpisodeCodec
import com.forgeprom.studio.core.util.Exporter
import com.forgeprom.studio.core.util.UriText
import com.forgeprom.studio.domain.AspectRatio
import com.forgeprom.studio.domain.EpisodeBoard
import com.forgeprom.studio.domain.EpisodeShot
import com.forgeprom.studio.domain.ShotStatus
import com.forgeprom.studio.ui.components.ActionGroup
import com.forgeprom.studio.ui.components.PhaseNote
import com.forgeprom.studio.ui.components.PrimaryActionButton
import com.forgeprom.studio.ui.components.ScreenHeading
import com.forgeprom.studio.ui.components.SectionCard
import com.forgeprom.studio.ui.components.StatusChip
import com.forgeprom.studio.ui.components.showAppNotice
import com.forgeprom.studio.ui.i18n.Text
import com.forgeprom.studio.ui.i18n.translate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import androidx.compose.material.icons.outlined.Backup

/**
 * لوحة لقطات حلقة SH01..SH20 بمجموع مستهدف 200 ثانية: لكل لقطة
 * صورة/حركة/سلبي/تعليق صوتي/حالة، بطاقات شخصيات تُدرج حرفيًا،
 * تصدير/استيراد حزمة حلقة Markdown+JSON ونسخ لقطة مستقل. محلي بالكامل.
 */
@Composable
fun EpisodeBoardScreen(
    container: AppContainer,
    onOpenPrompt: () -> Unit = {},
    onOpenStudio: () -> Unit = {},
    onOpenBackup: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val episodes by container.episodeBoards.episodes()
        .collectAsStateWithLifecycle(initialValue = emptyList(), lifecycle = lifecycle)
    val characters by container.episodeBoards.characters()
        .collectAsStateWithLifecycle(initialValue = emptyList(), lifecycle = lifecycle)

    var board by remember { mutableStateOf<EpisodeBoard?>(null) }
    var newTitle by remember { mutableStateOf("") }
    var selectedShot by remember { mutableIntStateOf(1) }
    var busy by remember { mutableStateOf(false) }

    fun save(current: EpisodeBoard) {
        busy = true
        scope.launch {
            try {
                val used = characters.filter { it.id in current.characterIds }
                withContext(Dispatchers.IO) { container.episodeBoards.save(current, used) }
                context.showAppNotice("حُفظت لوحة الحلقة محليًا")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                context.showAppNotice("تعذّر حفظ لوحة الحلقة")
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
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    UriText.readLimitedBytes(context, uri, EpisodeCodec.MAX_JSON_BYTES)
                } ?: throw IllegalArgumentException("unreadable")
                val imported = EpisodeCodec.fromJson(text)
                withContext(Dispatchers.IO) {
                    imported.characters.forEach { container.episodeBoards.saveCharacter(it) }
                    container.episodeBoards.save(imported.board, imported.characters)
                }
                board = imported.board
                selectedShot = imported.board.shots.firstOrNull()?.number ?: 1
                context.showAppNotice("استُوردت حزمة الحلقة وحُفظت محليًا")
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                context.showAppNotice("الملف ليس حزمة حلقة صالحة من Forgeprom")
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ScreenHeading(
            "لوحة لقطات الحلقة",
            subtitle = "SH01..SH20 بمجموع مستهدف 200 ثانية، جاهزة للتنفيذ الخارجي.",
            icon = Icons.Outlined.Movie
        )
        com.forgeprom.studio.ui.components.NavShortcut(
            androidx.compose.material.icons.Icons.Outlined.Videocam,
            "صانع البرومبتات السينمائي",
            "اصنع برومبت صورة وحركة لكل لقطة",
            onOpenPrompt
        )
        com.forgeprom.studio.ui.components.NavShortcut(
            androidx.compose.material.icons.Icons.Outlined.Backup,
            "النسخ الاحتياطي",
            "احفظ نسخة من لوحاتك ومشاريعك",
            onOpenBackup
        )

        SectionCard("حلقات محفوظة") {
            if (episodes.isEmpty()) {
                Text(
                    "لا لوحات حلقات محفوظة بعد. أنشئ حلقة جديدة أو استورد حزمة JSON.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            episodes.forEach { episode ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(episode.title, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${episode.shots.size} لقطة · ${episode.totalSeconds} ثانية · ${episode.aspect.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        enabled = !busy,
                        modifier = Modifier.heightIn(min = 48.dp),
                        onClick = {
                            board = episode
                            selectedShot = episode.shots.firstOrNull()?.number ?: 1
                        }
                    ) { Text("فتح") }
                }
            }
            OutlinedTextField(
                value = newTitle,
                onValueChange = { newTitle = it.take(160) },
                label = { Text("عنوان حلقة جديدة") },
                modifier = Modifier.fillMaxWidth()
            )
            PrimaryActionButton(
                enabled = !busy && newTitle.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    val created = EpisodeBoard.new(
                        id = UUID.randomUUID().toString(),
                        title = newTitle.trim()
                    )
                    board = created
                    selectedShot = 1
                    newTitle = ""
                    save(created)
                }
            ) { Text("إنشاء حلقة 20 لقطة × 10 ثوانٍ") }
            OutlinedButton(
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                onClick = {
                    importLauncher.launch(arrayOf("application/json", "text/plain"))
                }
            ) { Text("استيراد حزمة حلقة JSON") }
        }

        board?.let { current ->
            SectionCard(current.title) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusChip(
                        label = "المجموع ${current.totalSeconds} من ${current.targetSeconds} ثانية",
                        ready = current.isExactTarget
                    )
                    if (!current.isExactTarget) {
                        StatusChip(
                            label = if (current.remainingSeconds > 0) {
                                "ينقص ${current.remainingSeconds} ثانية"
                            } else {
                                "يزيد ${-current.remainingSeconds} ثانية"
                            },
                            ready = false
                        )
                    }
                }
                // فحص حزمة محلي (تعميق 2): أخطاء/تحذيرات قبل التصدير.
                val validation = com.forgeprom.studio.domain.EpisodeValidator
                    .validate(current, characters)
                Text("فحص الحزمة محليًا", style = MaterialTheme.typography.titleSmall)
                if (validation.issues.isEmpty()) {
                    Text(
                        "الحزمة جاهزة للتصدير: لا أخطاء ولا تحذيرات.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    validation.issues.take(6).forEach { issue ->
                        Text(
                            "• " + issue.messageAr,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (validation.issues.size > 6) {
                        Text(
                            translate("وملاحظات أخرى: ") + (validation.issues.size - 6),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!current.isExactTarget) {
                    OutlinedButton(
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        onClick = {
                            val rebalanced = com.forgeprom.studio.domain.EpisodeValidator
                                .rebalanceDurations(current)
                            board = rebalanced
                            save(rebalanced)
                        }
                    ) { Text("إعادة توازن المدد إلى المستهدف") }
                }
                Text("نسبة العرض", style = MaterialTheme.typography.titleSmall)
                ActionGroup {
                    AspectRatio.entries.forEach { ratio ->
                        FilterChip(
                            modifier = Modifier.minimumInteractiveComponentSize(),
                            selected = current.aspect == ratio,
                            onClick = { board = current.copy(aspect = ratio) },
                            label = { Text(ratio.label) }
                        )
                    }
                }
                Text("اللقطات", style = MaterialTheme.typography.titleSmall)
                ActionGroup {
                    current.shots.forEach { shot ->
                        FilterChip(
                            modifier = Modifier.minimumInteractiveComponentSize(),
                            selected = selectedShot == shot.number,
                            onClick = { selectedShot = shot.number },
                            label = { Text("${shot.code} · ${shot.durationSeconds}ث") }
                        )
                    }
                }

                val shot = current.shots.firstOrNull { it.number == selectedShot }
                if (shot != null) {
                    ShotEditor(
                        shot = shot,
                        onChange = { updated -> board = current.withShot(updated) },
                        onCopy = {
                            if (Exporter.copyToClipboard(context, shot.copyText(current.aspect))) {
                                context.showAppNotice("نُسخت اللقطة ${shot.code} مستقلة")
                            }
                        }
                    )
                    if (characters.isNotEmpty()) {
                        Text(
                            "إدراج بطاقة شخصية حرفيًا في هذه اللقطة:",
                            style = MaterialTheme.typography.titleSmall
                        )
                        ActionGroup {
                            characters.forEach { card ->
                                FilterChip(
                                    modifier = Modifier.minimumInteractiveComponentSize(),
                                    selected = card.id in current.characterIds,
                                    onClick = {
                                        board = current.insertCharacterVerbatim(shot.number, card)
                                        context.showAppNotice("أُدرجت بطاقة ${card.name} حرفيًا")
                                    },
                                    label = { Text(card.name) }
                                )
                            }
                        }
                    }
                }

                PrimaryActionButton(
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { save(current) }
                ) { Text("حفظ لوحة الحلقة") }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    onClick = {
                        val used = characters.filter { it.id in current.characterIds }
                        Exporter.export(context, current.title, current.toMarkdown(used), "md")
                            .onSuccess { Exporter.share(context, it, "text/markdown", "مشاركة حزمة الحلقة") }
                            .onFailure { context.showAppNotice("فشل التصدير") }
                    }
                ) { Text("تصدير حزمة الحلقة Markdown") }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    onClick = {
                        val used = characters.filter { it.id in current.characterIds }
                        runCatching { EpisodeCodec.toJson(current, used) }
                            .onSuccess { json ->
                                Exporter.export(context, current.title, json, "json")
                                    .onSuccess {
                                        Exporter.share(context, it, "application/json", "مشاركة حزمة الحلقة JSON")
                                    }
                                    .onFailure { context.showAppNotice("فشل التصدير") }
                            }
                            .onFailure { context.showAppNotice("حزمة الحلقة أكبر من حد التصدير") }
                    }
                ) { Text("تصدير حزمة الحلقة JSON") }
                OutlinedButton(
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    container.episodeBoards.deleteEpisode(current.id)
                                }
                                board = null
                                context.showAppNotice("حُذفت لوحة الحلقة المحلية")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                context.showAppNotice("تعذّر حذف لوحة الحلقة")
                            } finally {
                                busy = false
                            }
                        }
                    }
                ) { Text("حذف لوحة الحلقة") }
            }
        }

        PhaseNote(
            "اللوحات وبطاقات الشخصيات محفوظة محليًا وتدخل النسخ الاحتياطي. " +
                "التوليد يبقى خارجيًا؛ الحالة هنا تتبع يدوي صادق لا ادعاء توليد داخل التطبيق."
        )
    }
}

@Composable
private fun ShotEditor(
    shot: EpisodeShot,
    onChange: (EpisodeShot) -> Unit,
    onCopy: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("${shot.code} — ${shot.status.labelAr}", style = MaterialTheme.typography.titleSmall)
            Text("المدة بالثواني", style = MaterialTheme.typography.bodySmall)
            ActionGroup {
                listOf(5, 8, 10, 12, 15, 20).forEach { seconds ->
                    FilterChip(
                        modifier = Modifier.minimumInteractiveComponentSize(),
                        selected = shot.durationSeconds == seconds,
                        onClick = { onChange(shot.copy(durationSeconds = seconds)) },
                        label = { Text(seconds.toString()) }
                    )
                }
            }
            Text("الحالة", style = MaterialTheme.typography.bodySmall)
            ActionGroup {
                ShotStatus.entries.forEach { status ->
                    FilterChip(
                        modifier = Modifier.minimumInteractiveComponentSize(),
                        selected = shot.status == status,
                        onClick = { onChange(shot.copy(status = status)) },
                        label = { Text(status.labelAr) }
                    )
                }
            }
            OutlinedTextField(
                value = shot.imagePrompt,
                onValueChange = { onChange(shot.copy(imagePrompt = it.take(4_000))) },
                label = { Text("برومبت الصورة") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
            OutlinedTextField(
                value = shot.motionPrompt,
                onValueChange = { onChange(shot.copy(motionPrompt = it.take(4_000))) },
                label = { Text("برومبت الحركة") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
            OutlinedTextField(
                value = shot.negativePrompt,
                onValueChange = { onChange(shot.copy(negativePrompt = it.take(2_000))) },
                label = { Text("البرومبت السلبي") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
            OutlinedTextField(
                value = shot.voiceoverAr,
                onValueChange = { onChange(shot.copy(voiceoverAr = it.take(2_000))) },
                label = { Text("سطر التعليق الصوتي بالعربية") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )
            OutlinedButton(
                onClick = onCopy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) { Text("نسخ هذه اللقطة مستقلة") }
        }
    }
}
