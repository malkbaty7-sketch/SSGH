package com.forgeprom.studio.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.ViewTimeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.util.EpubBook
import com.forgeprom.studio.core.util.PdfExcerpt
import com.forgeprom.studio.core.util.UriText
import com.forgeprom.studio.core.cinematic.CinematicDocumentCodec
import com.forgeprom.studio.core.cinematic.CinematicStudioViewModel
import com.forgeprom.studio.domain.CinematicCharacter
import com.forgeprom.studio.domain.CinematicContinuityChecker
import com.forgeprom.studio.domain.CinematicDocument
import com.forgeprom.studio.domain.CinematicEraCatalog
import com.forgeprom.studio.domain.CinematicLocation
import com.forgeprom.studio.domain.CinematicOptions
import com.forgeprom.studio.domain.CinematicScene
import com.forgeprom.studio.domain.CinematicStyleCatalog
import com.forgeprom.studio.domain.CinematicPromptComposer
import com.forgeprom.studio.domain.CinematicProviderTemplates
import com.forgeprom.studio.domain.TokenEstimator
import com.forgeprom.studio.ui.i18n.Text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun CinematicStudioScreen(
    container: AppContainer,
    viewModel: CinematicStudioViewModel,
    onOpenPrompt: () -> Unit = {},
    onOpenBoard: () -> Unit = {}
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selected = state.selected
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var title by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("") }
    var format by remember { mutableStateOf("film") }
    var language by remember { mutableStateOf("ar") }
    var era by remember { mutableStateOf("غير محددة") }
    var style by remember { mutableStateOf(CinematicStyleCatalog.styles.first()) }
    var tone by remember { mutableStateOf("درامي") }
    var ratio by remember { mutableStateOf("16:9") }
    var duration by remember { mutableStateOf("10") }
    var episodeCount by remember { mutableStateOf("1") }
    var scenesPerEpisode by remember { mutableStateOf("3") }
    var shotsPerScene by remember { mutableStateOf("2") }
    var videoProvider by remember { mutableStateOf(CinematicProviderTemplates.providers.first()) }
    var editRequest by remember { mutableStateOf<EditRequest?>(null) }
    var deleteConfirmation by remember { mutableStateOf(false) }
    var restoreVersionId by remember { mutableStateOf<Long?>(null) }
    var importingBook by remember { mutableStateOf(false) }
    var importMessage by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val bookPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            importingBook = true
            importMessage = ""
            try {
                val mime = context.contentResolver.getType(uri).orEmpty().lowercase()
                val fileName = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "story"
                val isPdf = mime == "application/pdf" || uri.toString().lowercase().endsWith(".pdf")
                val isEpub = mime == "application/epub+zip" || uri.toString().lowercase().endsWith(".epub")
                if (isPdf || isEpub) {
                    val parts = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { input -> if (isPdf) PdfExcerpt.readBook(context, input) else EpubBook.read(input) }
                            ?: error("تعذّر فتح الملف")
                    }
                    withContext(Dispatchers.IO) {
                        container.storyBooks.createFromParts(
                            title = fileName, parts = parts, sourceName = fileName,
                            sourceType = if (isPdf) "pdf" else "epub", projectId = selected?.project?.id ?: 0L
                        )
                    }
                } else {
                    val textValue = withContext(Dispatchers.IO) { UriText.readLimited(context, uri, 10_000_000) }
                        ?: error("تعذّر قراءة UTF-8 أو تجاوز الملف حد 10 ميغابايت.")
                    withContext(Dispatchers.IO) {
                        container.storyBooks.createFromText(
                            title = fileName, text = textValue, sourceName = fileName,
                            sourceType = "text", projectId = selected?.project?.id ?: 0L
                        )
                    }
                }
                importMessage = "أُضيف الملف إلى مكتبة القصة المحلية. اختر جزءاً لإدراجه، ثم أنشئ أو استكمل المشروع." 
            } catch (e: Exception) {
                importMessage = "تعذّر استيراد الكتاب: ${e.message.orEmpty()}"
            } finally { importingBook = false }
        }
    }
    LaunchedEffect(state.inputDraft) {
        state.inputDraft?.let { part ->
            source = (if (source.isBlank()) part else "$source\n\n$part").take(30_000)
            viewModel.consumeInputDraft()
        }
    }
    fun currentOptions() = CinematicOptions(
        format = format, language = language, era = era, style = style, tone = tone, aspectRatio = ratio,
        targetMinutes = duration.toIntOrNull() ?: 10, episodes = episodeCount.toIntOrNull() ?: 1,
        scenesPerEpisode = scenesPerEpisode.toIntOrNull() ?: 3, shotsPerScene = shotsPerScene.toIntOrNull() ?: 2
    ).bounded()
    var editedDocument by remember(selected?.document?.projectId, selected?.document?.updatedAt) {
        mutableStateOf(selected?.document)
    }

    LazyColumn(
        Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
      item {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("استوديو الإنتاج السينمائي", style = MaterialTheme.typography.headlineSmall)
        Text(
            "حوّل فكرة أو رواية إلى حزمة مشروع قابلة للتحرير: عالم وشخصيات ومواقع وحلقات ومشاهد ولقطات وبرومبتات صورة/فيديو/إطار أول وصوت منفصل. لا ينشئ التطبيق ملفات فيديو أو صوراً أو صوتاً فعلياً.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        com.forgeprom.studio.ui.components.NavShortcut(
            androidx.compose.material.icons.Icons.Outlined.Videocam,
            "صانع البرومبتات السينمائي",
            "قوالب تاريخية محلية: صورة وحركة وسلبي",
            onOpenPrompt
        )
        com.forgeprom.studio.ui.components.NavShortcut(
            androidx.compose.material.icons.Icons.Outlined.ViewTimeline,
            "لوحة لقطات الحلقة",
            "SH01..SH20 بمجموع مستهدف 200 ثانية",
            onOpenBoard
        )

        }
      }
      item {
        Section("مشروع جديد أو استكمال") {
            OutlinedTextField(title, { title = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("عنوان المشروع") }, singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { format = "short"; duration = "10"; episodeCount = "1"; scenesPerEpisode = "4"; shotsPerScene = "3" }) { Text("فيلم قصير") }
                TextButton(onClick = { format = "series"; duration = "45"; episodeCount = "6"; scenesPerEpisode = "6"; shotsPerScene = "3" }) { Text("مسلسل 6 حلقات") }
                TextButton(onClick = { source = ""; episodeCount = "1"; scenesPerEpisode = "3" }) { Text("ابدأ من سطر") }
            }
            OutlinedTextField(
                source, { source = it.take(30_000) }, Modifier.fillMaxWidth(),
                label = { Text("فكرة، سطر، قصة أو جزء رواية (حتى 30,000 محرف)") },
                minLines = 4, maxLines = 8
            )
            OutlinedButton(onClick = { bookPicker.launch(arrayOf("text/plain", "application/pdf", "application/epub+zip", "*/*")) }, enabled = !importingBook, modifier = Modifier.fillMaxWidth()) {
                if (importingBook) CircularProgressIndicator(Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp) else Text("استيراد نص / PDF / EPUB محلياً")
            }
            if (importMessage.isNotBlank()) Text(importMessage, style = MaterialTheme.typography.bodySmall)
            if (state.sourceBooks.isNotEmpty()) {
                Text("مكتبة القصة · أضف الأجزاء بالتتابع لاستيعاب الروايات الطويلة:", style = MaterialTheme.typography.labelLarge)
                state.sourceBooks.forEach { book ->
                    var partNumber by remember(book.id, book.partCount) { mutableStateOf(1) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(book.title, style = MaterialTheme.typography.bodyMedium)
                            Text("${book.partCount} جزء · محفوظ على الجهاز", style = MaterialTheme.typography.bodySmall)
                        }
                        ChoiceRow(partNumber.toString(), (1..book.partCount.coerceAtLeast(1)).map { it.toString() to "جزء $it" }, Modifier.weight(1f)) { partNumber = it.toIntOrNull() ?: 1 }
                        TextButton(onClick = { viewModel.loadBookPart(book.id, partNumber - 1) }) { Text("إضافة الجزء") }
                    }
                }
            }
            Text("نوع الإنتاج", style = MaterialTheme.typography.labelLarge)
            ChoiceRow(format, listOf("film" to "فيلم", "series" to "مسلسل", "short" to "قصة قصيرة", "trailer" to "تريلر")) { format = it }
            Text("اللغة", style = MaterialTheme.typography.labelLarge)
            ChoiceRow(language, listOf("ar" to "العربية", "en" to "English", "dual" to "ثنائي اللغة")) { language = it }
            Text("الحقبة", style = MaterialTheme.typography.labelLarge)
            ChoiceRow(era, CinematicEraCatalog.presets.map { it to it }) { era = it }
            TextButton(onClick = { era = CinematicEraCatalog.detect(source) }) { Text("اقتراح الحقبة من الكلمات الواضحة (يحتاج مراجعتك)") }
            Text("الأسلوب السينمائي", style = MaterialTheme.typography.labelLarge)
            ChoiceRow(style, CinematicStyleCatalog.styles.map { it to it }) { style = it }
            Text("النبرة", style = MaterialTheme.typography.labelLarge)
            ChoiceRow(tone, listOf("درامي" to "درامي", "غامض" to "غموض", "ملحمي" to "ملحمي", "مشوق" to "تشويق", "هادئ" to "هادئ")) { tone = it }
            Text("نسبة العرض", style = MaterialTheme.typography.labelLarge)
            ChoiceRow(ratio, listOf("16:9" to "16:9 · سينمائي", "9:16" to "9:16 · عمودي", "1:1" to "1:1 · مربع")) { ratio = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberInput("دقائق", duration, { duration = it }, Modifier.weight(1f))
                NumberInput("الحلقات", episodeCount, { episodeCount = it }, Modifier.weight(1f))
                NumberInput("مشاهد/حلقة", scenesPerEpisode, { scenesPerEpisode = it }, Modifier.weight(1f))
                NumberInput("لقطات/مشهد", shotsPerScene, { shotsPerScene = it }, Modifier.weight(1f))
            }
            Text("المحرك المحلي القاعدي ينشئ مخططاً أولياً صادقاً دون اختراع تفاصيل القصة. لتوسعة السيناريو آلياً اختر محركاً عصبياً/سحابياً في الإعدادات؛ ولا يُرسل محتوى سحابياً دون موافقتك الصريحة.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        viewModel.generate(source, title, currentOptions(), continueSelected = false)
                        source = ""
                    },
                    enabled = !state.busy && source.isNotBlank(), modifier = Modifier.weight(1f)
                ) {
                    if (state.busy) CircularProgressIndicator(Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp)
                    else Text("إنشاء مشروع")
                }
                if (selected != null) {
                    OutlinedButton(
                        onClick = {
                            viewModel.generate(source, selected.document.title, selected.document.toOptions().copy(episodes = 1), continueSelected = true)
                            source = ""
                        }, enabled = !state.busy && source.isNotBlank(), modifier = Modifier.weight(1f)
                    ) { Text("استكمال المحدد") }
                }
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            if (state.engineNote.isNotBlank()) Text(state.engineNote, style = MaterialTheme.typography.bodySmall)
        }

      }
      item {
        Section("مشاريعك السينمائية · محفوظة محلياً") {
            if (state.loading) CircularProgressIndicator()
            if (!state.loading && state.projects.isEmpty()) Text("لا توجد مشاريع سينمائية بعد. ابدأ بسطر واحد أو استورد نصاً من مكتبة الكتب والصقه هنا.")
            state.projects.forEach { project ->
                val doc = project.document
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = if (selected?.project?.id == project.project.id) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(project.project.name, style = MaterialTheme.typography.titleMedium)
                            Text("${doc.format} · ${doc.era} · ${doc.episodes.sumOf { it.scenes.size }} مشهد · ${doc.characters.size} شخصية", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { viewModel.select(project.project.id) }) { Text(if (selected?.project?.id == project.project.id) "مفتوح" else "فتح") }
                    }
                }
            }
        }

      }
      if (selected != null && editedDocument != null) {
        item {
          Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            val doc = editedDocument!!
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { viewModel.updateDocument(doc) }, enabled = !state.busy, modifier = Modifier.weight(1f)) { Text("حفظ التعديلات") }
                OutlinedButton(onClick = { editedDocument = CinematicPromptComposer.refreshDerivedPrompts(doc) }, modifier = Modifier.weight(1f)) { Text("تحديث البرومبتات من الثبات") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val payload = CinematicDocumentCodec.encode(doc)
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "application/json"; putExtra(Intent.EXTRA_TEXT, payload) }, "مشاركة ملف الإنتاج السينمائي"))
                }, modifier = Modifier.weight(1f)) { Text("تصدير JSON") }
                OutlinedButton(onClick = {
                    val payload = CinematicExport.markdown(doc)
                    context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/markdown"; putExtra(Intent.EXTRA_TEXT, payload) }, "مشاركة السيناريو") )
                }, modifier = Modifier.weight(1f)) { Text("تصدير Markdown") }
            }
            OutlinedButton(onClick = {
                clipboard.setText(AnnotatedString(CinematicExport.markdown(doc)))
            }, modifier = Modifier.fillMaxWidth()) { Text("نسخ الحزمة الكاملة") }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { deleteConfirmation = true }, modifier = Modifier.weight(1f)) { Text("حذف المشروع") }
                OutlinedButton(onClick = { viewModel.clearSelection(); editedDocument = null }, modifier = Modifier.weight(1f)) { Text("إغلاق التفاصيل") }
            }
            state.engineNote.takeIf { it.isNotBlank() }?.let { Section("المحرك المستخدم") { Text(it) } }

            Section("حجم الإنتاج والتقدير") {
                val scenes = doc.episodes.sumOf { it.scenes.size }
                val shots = doc.episodes.flatMap { it.scenes }.sumOf { it.shots.size }
                val words = (doc.fullScript + " " + doc.episodes.flatMap { it.scenes }.joinToString(" ") { it.visualScript + " " + it.dialogue }).trim().split(Regex("\\s+")).count { it.isNotBlank() }
                val estimate = TokenEstimator.estimateRequest(listOf(doc.sourceText, doc.fullScript), maxOutputTokens = 0)
                Text("${doc.episodes.size} حلقة · $scenes مشهد · $shots لقطة · قرابة $words كلمة.")
                Text("تقدير إدخال تقريبي: ${estimate.inputTokens} رمز. لا توجد قيمة مالية معروضة لأن التسعير يختلف حسب المزوّد والطراز والحصة، وهذا التقدير ليس فاتورة.", style = MaterialTheme.typography.bodySmall)
            }

            Section("القصة والبنية") {
                OutlinedTextField(doc.title, { editedDocument = doc.copy(title = it.take(200)) }, Modifier.fillMaxWidth(), label = { Text("العنوان") }, singleLine = true)
                OutlinedTextField(doc.synopsis, { editedDocument = doc.copy(synopsis = it.take(6000)) }, Modifier.fillMaxWidth(), label = { Text("الملخص") }, minLines = 3)
                DetailLine("الفكرة", doc.premise)
                DetailLine("الموضوع", doc.theme)
                DetailLine("الصراع", doc.conflict)
                DetailLine("النهاية", doc.ending)
                DetailLine("الهيكل", doc.structure)
                OutlinedTextField(doc.fullScript, { editedDocument = doc.copy(fullScript = it.take(120_000)) }, Modifier.fillMaxWidth(), label = { Text("السيناريو الكامل (قابل للتحرير)") }, minLines = 6)
                OutlinedTextField(doc.worldBible, { editedDocument = doc.copy(worldBible = it.take(10_000)) }, Modifier.fillMaxWidth(), label = { Text("دليل العالم والحقبة والأسلوب") }, minLines = 3)
            }

            Section("كتاب الشخصيات · قفل الهوية النصية") {
                OutlinedButton(onClick = {
                    val character = CinematicCharacter(id = java.util.UUID.randomUUID().toString(), name = "شخصية جديدة", locked = false)
                    editedDocument = doc.copy(characters = doc.characters + character)
                    editRequest = EditRequest.Character(character)
                }, modifier = Modifier.fillMaxWidth()) { Text("إضافة شخصية") }
                if (doc.characters.isEmpty()) Text("لم تُستخرج شخصيات منظمة؛ أضفها يدوياً أو استخدم محركاً يدعم الإخراج المنظم.")
                doc.characters.forEach { character ->
                    CharacterCard(character, onEdit = { editRequest = EditRequest.Character(character) }, onLock = { locked ->
                        editedDocument = doc.copy(characters = doc.characters.map { if (it.id == character.id) it.copy(locked = locked) else it })
                    }, onCopySheet = {
                        clipboard.setText(AnnotatedString(CinematicPromptComposer.characterSheetPrompt(character, doc.style, doc.era)))
                    })
                }
                Text("القفل يكرر الوصف المرجعي في البرومبتات، لكنه لا يضمن تطابق هوية الصورة أو الفيديو؛ ذلك يعتمد على نموذج التوليد ومرجع بصري خارجي.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            Section("خريطة علاقات الشخصيات") {
                if (doc.relationships.isEmpty()) Text("لم يحدد النموذج علاقات منظمة؛ لا تُستنتج علاقات غير مذكورة تلقائياً.")
                doc.relationships.forEach { relationship ->
                    val from = doc.characters.firstOrNull { it.id == relationship.fromCharacterId }?.name ?: "؟"
                    val to = doc.characters.firstOrNull { it.id == relationship.toCharacterId }?.name ?: "؟"
                    Text("$from ↔ $to · ${relationship.nature}\nالتطور: ${relationship.evolution}", style = MaterialTheme.typography.bodySmall)
                }
            }

            Section("دليل المواقع والخلفيات") {
                OutlinedButton(onClick = {
                    val location = CinematicLocation(id = java.util.UUID.randomUUID().toString(), name = "موقع جديد", era = doc.era, locked = false)
                    editedDocument = doc.copy(locations = doc.locations + location)
                    editRequest = EditRequest.Location(location)
                }, modifier = Modifier.fillMaxWidth()) { Text("إضافة موقع") }
                if (doc.locations.isEmpty()) Text("لم تُستخرج مواقع منظمة بعد.")
                doc.locations.forEach { location ->
                    LocationCard(location, onEdit = { editRequest = EditRequest.Location(location) }, onCopySheet = {
                        clipboard.setText(AnnotatedString(CinematicPromptComposer.locationSheetPrompt(location, doc.style, doc.era)))
                    }, onLock = { locked ->
                        editedDocument = doc.copy(locations = doc.locations.map { if (it.id == location.id) it.copy(locked = locked) else it })
                    })
                }
            }

            Section("الحلقات والمشاهد واللقطات · Timeline") {
                Text("قالب صياغة البرومبت (تنسيق نصي إرشادي فقط، وليس تكاملاً مباشراً مع المنصة)", style = MaterialTheme.typography.bodySmall)
                ChoiceRow(videoProvider, CinematicProviderTemplates.providers.map { it to it }) { videoProvider = it }
                OutlinedButton(onClick = {
                    val episode = com.forgeprom.studio.domain.CinematicEpisode((doc.episodes.maxOfOrNull { it.number } ?: 0) + 1, "حلقة جديدة")
                    editedDocument = doc.copy(episodes = doc.episodes + episode)
                    editRequest = EditRequest.Episode(episode)
                }, modifier = Modifier.fillMaxWidth()) { Text("إضافة حلقة / فصل") }
                doc.episodes.forEach { episode ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("الحلقة ${episode.number}: ${episode.title}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { editRequest = EditRequest.Episode(episode) }) { Text("تعديل الحلقة") }
                    }
                    if (episode.synopsis.isNotBlank()) Text(episode.synopsis, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = {
                        val scene = CinematicScene(
                            id = java.util.UUID.randomUUID().toString(), number = episode.scenes.size + 1,
                            title = "مشهد جديد", locationId = doc.locations.firstOrNull()?.id.orEmpty(),
                            locationName = doc.locations.firstOrNull()?.name.orEmpty(),
                            characterIds = doc.characters.filter { it.locked }.map { it.id }.take(10),
                            continuityBefore = "حدّد الحالة المتوارثة من المشهد السابق.",
                            shots = listOf(com.forgeprom.studio.domain.CinematicShot(1, action = "حدد فعلاً بصرياً واحداً."))
                        )
                        editedDocument = doc.copy(episodes = doc.episodes.map { ep -> if (ep.number == episode.number) ep.copy(scenes = ep.scenes + scene) else ep })
                        editRequest = EditRequest.Scene(scene)
                    }, modifier = Modifier.fillMaxWidth()) { Text("إضافة مشهد إلى الحلقة") }
                    episode.scenes.forEachIndexed { sceneIndex, scene ->
                        SceneCard(scene, onCopy = { key ->
                            val value = if (key == "video") CinematicProviderTemplates.video(videoProvider, scene, doc.aspectRatio) else scene.textFor(key)
                            clipboard.setText(AnnotatedString(value))
                        }, onEdit = { editRequest = EditRequest.Scene(scene) }, onCopyShot = { shot ->
                            clipboard.setText(AnnotatedString(shot.videoPrompt.ifBlank { "${shot.framing}; ${shot.cameraMove}; ${shot.action}; ${shot.durationSeconds}s" } + "\nNegative: " + shot.negativePrompt))
                        }, onMoveUp = { editedDocument = com.forgeprom.studio.domain.CinematicTimeline.moveScene(doc, episode.number, sceneIndex, -1) },
                            onMoveDown = { editedDocument = com.forgeprom.studio.domain.CinematicTimeline.moveScene(doc, episode.number, sceneIndex, 1) },
                            onDelete = { editedDocument = doc.copy(episodes = doc.episodes.map { ep ->
                                if (ep.number == episode.number) ep.copy(scenes = ep.scenes.filterNot { it.id == scene.id }.mapIndexed { index, value -> value.copy(number = index + 1) }) else ep
                            }) })
                    }
                }
            }

            Section("نسخ المشروع والمقارنة والاستعادة · آخر 10 نسخ") {
                if (state.versions.isEmpty()) Text("سيُنشأ أول إصدار سابق تلقائياً عند حفظ التعديل التالي.")
                state.versions.forEach { version ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("نسخة ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault()).format(java.util.Date(version.updatedAt))}", style = MaterialTheme.typography.bodySmall)
                            Text("${version.content.length} محرف", style = MaterialTheme.typography.labelSmall)
                        }
                        TextButton(onClick = { viewModel.compareVersion(version.id) }) { Text("مقارنة") }
                        TextButton(onClick = { restoreVersionId = version.id }) { Text("استعادة") }
                    }
                }
                if (state.versionDiff.isNotBlank()) {
                    Text(state.versionDiff, style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = viewModel::clearVersionDiff) { Text("إخفاء المقارنة") }
                }
            }

            Section("فحص الاستمرارية والحقبة") {
                val report = state.report ?: CinematicContinuityChecker.check(doc)
                Text("درجة فحص استرشادية: ${report.score}/100 — ليست ضماناً آلياً للصحة.", style = MaterialTheme.typography.titleSmall)
                report.checks.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                if (report.warnings.isEmpty()) Text("لا توجد تحذيرات بحسب الفحوص المحدودة الحالية.")
                report.warnings.forEach { Text("⚠ $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
          }
        }
      }
    }

    if (editRequest != null && editedDocument != null) {
        val request = editRequest!!
        val fieldValues = request.initialValues()
        EditTextDialog(request.title, fieldValues, request.labels, onDismiss = { editRequest = null }) { values ->
            val doc = editedDocument!!
            editedDocument = when (request) {
                is EditRequest.Character -> doc.copy(characters = doc.characters.map { c -> if (c.id == request.character.id) c.copy(
                    name = values.getOrElse(0) { c.name }.ifBlank { c.name }, role = values.getOrElse(1) { c.role }, age = values.getOrElse(2) { c.age },
                    appearance = values.getOrElse(3) { c.appearance }, wardrobe = values.getOrElse(4) { c.wardrobe },
                    voiceProfile = values.getOrElse(5) { c.voiceProfile }, speechStyle = values.getOrElse(6) { c.speechStyle },
                    personality = values.getOrElse(7) { c.personality }, motivation = values.getOrElse(8) { c.motivation },
                    arc = values.getOrElse(9) { c.arc }, identityPrompt = values.getOrElse(10) { c.identityPrompt },
                    negativeRules = values.getOrElse(11) { c.negativeRules }, seed = values.getOrElse(12) { c.seed }
                ) else c })
                is EditRequest.Location -> doc.copy(locations = doc.locations.map { l -> if (l.id == request.location.id) l.copy(
                    name = values.getOrElse(0) { l.name }.ifBlank { l.name }, era = values.getOrElse(1) { l.era }, kind = values.getOrElse(2) { l.kind },
                    description = values.getOrElse(3) { l.description }, keyObjects = values.getOrElse(4) { l.keyObjects },
                    lighting = values.getOrElse(5) { l.lighting }, backgroundPrompt = values.getOrElse(6) { l.backgroundPrompt }
                ) else l })
                is EditRequest.Scene -> doc.copy(episodes = doc.episodes.map { ep -> ep.copy(scenes = ep.scenes.map { s -> if (s.id == request.scene.id) {
                    s.copy(
                        title = values.getOrElse(0) { s.title }.ifBlank { s.title }, locationName = values.getOrElse(1) { s.locationName },
                        time = values.getOrElse(2) { s.time }, objective = values.getOrElse(3) { s.objective }, conflict = values.getOrElse(4) { s.conflict },
                        visualScript = values.getOrElse(5) { s.visualScript }, dialogue = values.getOrElse(6) { s.dialogue },
                        audioPrompt = values.getOrElse(7) { s.audioPrompt }, videoPrompt = values.getOrElse(8) { s.videoPrompt },
                        negativePrompt = values.getOrElse(9) { s.negativePrompt }, continuityBefore = values.getOrElse(10) { s.continuityBefore },
                        continuityAfter = values.getOrElse(11) { s.continuityAfter }, importance = values.getOrElse(12) { s.importance },
                        durationSeconds = values.getOrElse(13) { s.durationSeconds.toString() }.toIntOrNull()?.coerceIn(3, 180) ?: s.durationSeconds
                    )
                } else s }) })
                is EditRequest.Episode -> doc.copy(episodes = doc.episodes.map { ep -> if (ep.number == request.episode.number) ep.copy(
                    title = values.getOrElse(0) { ep.title }.ifBlank { ep.title }, synopsis = values.getOrElse(1) { ep.synopsis }
                ) else ep })
            }
            editRequest = null
        }
    }

    restoreVersionId?.let { versionId ->
        AlertDialog(
            onDismissRequest = { restoreVersionId = null },
            title = { Text("استعادة نسخة سينمائية؟") },
            text = { Text("ستُستعاد النسخة المختارة، مع حفظ المستند الحالي أولاً في سجل النسخ. لن تُحذف النسخ السابقة.") },
            confirmButton = { TextButton(onClick = { restoreVersionId = null; viewModel.restoreVersion(versionId) }) { Text("استعادة") } },
            dismissButton = { TextButton(onClick = { restoreVersionId = null }) { Text("إلغاء") } }
        )
    }

    if (deleteConfirmation && selected != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirmation = false },
            title = { Text("حذف المشروع السينمائي؟") },
            text = { Text("سيُحذف ملف الإنتاج والسيناريو والمشاهد المرتبطة به من المشروع. لا يمكن التراجع.") },
            confirmButton = { TextButton(onClick = { deleteConfirmation = false; viewModel.deleteSelected(); editedDocument = null }) { Text("حذف") } },
            dismissButton = { TextButton(onClick = { deleteConfirmation = false }) { Text("إلغاء") } }
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun NumberInput(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(value, { onChange(it.filter(Char::isDigit).take(3)) }, modifier, label = { Text(label) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
}

@Composable
private fun ChoiceRow(current: String, options: List<Pair<String, String>>, modifier: Modifier = Modifier.fillMaxWidth(), onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { expanded = true }, modifier = modifier) {
        Text(options.firstOrNull { it.first == current }?.second ?: current)
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        options.forEach { (value, label) -> DropdownMenuItem(text = { Text(label) }, onClick = { onSelect(value); expanded = false }) }
    }
}

@Composable
private fun DetailLine(label: String, text: String) {
    if (text.isNotBlank()) Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun CharacterCard(character: CinematicCharacter, onEdit: () -> Unit, onLock: (Boolean) -> Unit, onCopySheet: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(character.name, style = MaterialTheme.typography.titleSmall)
            Text("${character.role} · ${character.age}", style = MaterialTheme.typography.bodySmall)
            DetailLine("الوصف القانوني للهوية", character.identityPrompt.ifBlank { character.appearance })
            if (character.seed.isNotBlank()) DetailLine("Seed", character.seed)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("قفل مرجع الهوية", Modifier.weight(1f))
                Switch(checked = character.locked, onCheckedChange = onLock)
                TextButton(onClick = onEdit) { Text("تعديل") }
                TextButton(onClick = onCopySheet) { Text("نسخ برومبت بطاقة الهوية") }
            }
        }
    }
}

@Composable
private fun LocationCard(location: CinematicLocation, onEdit: () -> Unit, onCopySheet: () -> Unit, onLock: (Boolean) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(location.name, style = MaterialTheme.typography.titleSmall)
            Text("${location.era} · ${location.kind}", style = MaterialTheme.typography.bodySmall)
            DetailLine("الخلفية الثابتة", location.backgroundPrompt.ifBlank { location.description })
            DetailLine("أشياء يجب تثبيتها", location.keyObjects)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("قفل تخطيط الموقع", Modifier.weight(1f))
                Switch(checked = location.locked, onCheckedChange = onLock)
            }
            Row {
                TextButton(onClick = onEdit) { Text("تعديل المكان") }
                TextButton(onClick = onCopySheet) { Text("نسخ برومبت مرجع المكان") }
            }
        }
    }
}

@Composable
private fun SceneCard(
    scene: CinematicScene,
    onCopy: (String) -> Unit,
    onEdit: () -> Unit,
    onCopyShot: (com.forgeprom.studio.domain.CinematicShot) -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("${scene.number}. ${scene.title} · ${scene.importance}", style = MaterialTheme.typography.titleSmall)
            Text("${scene.locationName} · ${scene.time} · ${scene.durationSeconds} ثانية تقريباً", style = MaterialTheme.typography.labelSmall)
            DetailLine("ما تراه الكاميرا", scene.visualScript)
            DetailLine("الحوار", scene.dialogue)
            if (scene.shots.isNotEmpty()) {
                Text("اللقطات القصيرة:", style = MaterialTheme.typography.labelLarge)
                scene.shots.forEach { shot ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${shot.number} · ${shot.framing} · ${shot.cameraMove} · ${shot.durationSeconds}s — ${shot.action}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { onCopyShot(shot) }) { Text("نسخ اللقطة") }
                    }
                }
            }
            DetailLine("برومبت صورة ثابتة", scene.imagePrompt)
            DetailLine("برومبت فيديو", scene.videoPrompt)
            DetailLine("برومبت أول إطار", scene.firstFramePrompt)
            DetailLine("برومبت صوت وحوار", scene.audioPrompt)
            DetailLine("Negative prompt", scene.negativePrompt)
            DetailLine("استمرارية قبل المشهد", scene.continuityBefore)
            DetailLine("أثر المشهد", scene.continuityAfter)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { onCopy("visual") }) { Text("نسخ بصري") }
                TextButton(onClick = { onCopy("image") }) { Text("نسخ صورة") }
                TextButton(onClick = { onCopy("video") }) { Text("نسخ فيديو") }
                TextButton(onClick = { onCopy("audio") }) { Text("نسخ صوت") }
                TextButton(onClick = { onCopy("first") }) { Text("نسخ الإطار") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onMoveUp) { Text("↑ ترتيب سابق") }
                TextButton(onClick = onMoveDown) { Text("↓ ترتيب لاحق") }
                TextButton(onClick = onEdit) { Text("تعديل المشهد / الاتساق") }
                TextButton(onClick = onDelete) { Text("حذف") }
            }
        }
    }
}

private fun CinematicScene.textFor(key: String): String = when (key) {
    "visual" -> visualScript
    "image" -> imagePrompt + "\n\nNegative: " + negativePrompt
    "video" -> videoPrompt + "\n\nNegative: " + negativePrompt
    "audio" -> audioPrompt + "\n\n" + dialogue
    "first" -> firstFramePrompt
    else -> visualScript
}

private sealed interface EditRequest {
    val title: String
    val labels: List<String>
    data class Character(val character: CinematicCharacter) : EditRequest {
        override val title = "تعديل الشخصية: ${character.name}"
        override val labels = listOf("الاسم", "الدور", "العمر", "المظهر الثابت", "الملابس الأساسية", "الطبقة والنبرة الصوتية", "أسلوب الحديث", "السمات الشخصية", "الدافع", "قوس التطور", "وصف الهوية في البرومبت", "قواعد منع التغير", "Seed / معرّف ثابت إن دعمه المزوّد")
    }
    data class Location(val location: CinematicLocation) : EditRequest {
        override val title = "تعديل الموقع: ${location.name}"
        override val labels = listOf("اسم الموقع", "الحقبة", "نوع المكان", "وصف المكان", "الأشياء الثابتة", "الإضاءة", "برومبت الخلفية")
    }
    data class Episode(val episode: com.forgeprom.studio.domain.CinematicEpisode) : EditRequest {
        override val title = "تعديل الحلقة: ${episode.title}"
        override val labels = listOf("العنوان", "ملخص الحلقة")
    }
    data class Scene(val scene: CinematicScene) : EditRequest {
        override val title = "تعديل المشهد: ${scene.title}"
        override val labels = listOf("العنوان", "الموقع", "الوقت", "هدف المشهد", "الصراع", "النص البصري", "الحوار", "الصوت والموسيقى", "برومبت الفيديو", "Negative prompt", "استمرارية قبل المشهد", "الأثر بعد المشهد", "أهمية المشهد", "المدة المقترحة بالثواني")
    }
    fun initialValues(): List<String> = when (this) {
        is Character -> listOf(character.name, character.role, character.age, character.appearance, character.wardrobe, character.voiceProfile, character.speechStyle, character.personality, character.motivation, character.arc, character.identityPrompt, character.negativeRules, character.seed)
        is Location -> listOf(location.name, location.era, location.kind, location.description, location.keyObjects, location.lighting, location.backgroundPrompt)
        is Episode -> listOf(episode.title, episode.synopsis)
        is Scene -> listOf(scene.title, scene.locationName, scene.time, scene.objective, scene.conflict, scene.visualScript, scene.dialogue, scene.audioPrompt, scene.videoPrompt, scene.negativePrompt, scene.continuityBefore, scene.continuityAfter, scene.importance, scene.durationSeconds.toString())
    }
}

@Composable
private fun EditTextDialog(title: String, initial: List<String>, labels: List<String>, onDismiss: () -> Unit, onSave: (List<String>) -> Unit) {
    val values = remember(title) { mutableStateListOf<String>().apply { addAll(initial) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth().height(480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                labels.forEachIndexed { index, label ->
                    OutlinedTextField(
                        value = values.getOrElse(index) { "" },
                        onValueChange = { value -> if (index < values.size) values[index] = value.take(6000) },
                        modifier = Modifier.fillMaxWidth(), label = { Text(label) }, minLines = 2, maxLines = 6
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(values.toList()) }) { Text("حفظ") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

private object CinematicExport {
    fun markdown(document: CinematicDocument): String = buildString {
        appendLine("# ${document.title}")
        appendLine("${document.format} · ${document.era} · ${document.style} · ${document.aspectRatio}")
        appendLine("## الفكرة والملخص\n${document.premise}\n\n${document.synopsis}")
        appendLine("## الموضوع والصراع\n${document.theme}\n\n${document.conflict}")
        appendLine("## العالم\n${document.worldBible}")
        appendLine("## الشخصيات")
        document.characters.forEach { c -> appendLine("### ${c.name}\n- الدور: ${c.role}\n- مظهر ثابت: ${c.identityPrompt}\n- ملابس: ${c.wardrobe}\n- صوت/حديث: ${c.voiceProfile} / ${c.speechStyle}\n- الدافع/القوس: ${c.motivation} / ${c.arc}") }
        appendLine("## المواقع")
        document.locations.forEach { l -> appendLine("### ${l.name}\n${l.backgroundPrompt}\nأشياء ثابتة: ${l.keyObjects}\nإضاءة: ${l.lighting}") }
        appendLine("## السيناريو الكامل\n${document.fullScript}")
        document.episodes.forEach { ep ->
            appendLine("## الحلقة ${ep.number}: ${ep.title}\n${ep.synopsis}")
            ep.scenes.forEach { s ->
                appendLine("### المشهد ${s.number}: ${s.title}\nالمكان: ${s.locationName} — ${s.time}\n\n#### الصورة\n${s.visualScript}\n\n#### الحوار\n${s.dialogue}\n\n#### لقطات\n")
                s.shots.forEach { sh -> appendLine("${sh.number}. ${sh.framing}; ${sh.cameraMove}; ${sh.angle}; ${sh.durationSeconds}s — ${sh.action}") }
                appendLine("\n#### برومبت الفيديو\n${s.videoPrompt}\n\n#### الإطار الأول\n${s.firstFramePrompt}\n\n#### الصوت\n${s.audioPrompt}\n${s.dialogue}\n\n#### Negative\n${s.negativePrompt}\n\n#### الاستمرارية\nقبل: ${s.continuityBefore}\nبعد: ${s.continuityAfter}")
            }
        }
        appendLine("## تقرير الاتساق\n${document.continuityWarnings.joinToString("\n") { "- $it" }}")
    }
}

private fun CinematicDocument.toOptions() = CinematicOptions(
    format = format, language = language, era = era, style = style, tone = tone,
    aspectRatio = aspectRatio, targetMinutes = targetMinutes,
    episodes = episodes.size.coerceAtLeast(1), scenesPerEpisode = episodes.maxOfOrNull { it.scenes.size }?.coerceAtLeast(1) ?: 3,
    shotsPerScene = episodes.flatMap { it.scenes }.maxOfOrNull { it.shots.size }?.coerceAtLeast(1) ?: 2
)
