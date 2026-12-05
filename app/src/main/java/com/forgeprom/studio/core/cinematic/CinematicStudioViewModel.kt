package com.forgeprom.studio.core.cinematic

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.ai.GenerationRequest
import com.forgeprom.studio.domain.CinematicContinuityChecker
import com.forgeprom.studio.domain.CinematicDocument
import com.forgeprom.studio.domain.CinematicEpisode
import com.forgeprom.studio.domain.CinematicOptions
import com.forgeprom.studio.domain.CinematicProductionPipeline
import com.forgeprom.studio.domain.CinematicPromptComposer
import com.forgeprom.studio.domain.CinematicScene
import com.forgeprom.studio.core.data.StoryBookEntity
import com.forgeprom.studio.core.data.EditorFileEntity
import com.forgeprom.studio.domain.TextDiff
import com.forgeprom.studio.domain.DiffLineKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class CinematicStudioViewModel(private val container: AppContainer) : ViewModel() {
    data class State(
        val projects: List<CinematicProjectRepository.SavedProject> = emptyList(),
        val sourceBooks: List<StoryBookEntity> = emptyList(),
        val inputDraft: String? = null,
        val selected: CinematicProjectRepository.SavedProject? = null,
        val versions: List<EditorFileEntity> = emptyList(),
        val versionDiff: String = "",
        val busy: Boolean = false,
        val loading: Boolean = true,
        val error: String? = null,
        val message: String? = null,
        val engineNote: String = "",
        val report: com.forgeprom.studio.domain.CinematicContinuityReport? = null
    )

    private val repository = CinematicProjectRepository(container.db)
    private val mutableState = MutableStateFlow(State())
    val state: StateFlow<State> = mutableState.asStateFlow()

    init {
        refresh()
        viewModelScope.launch {
            container.storyBooks.books().collect { books ->
                mutableState.value = mutableState.value.copy(sourceBooks = books)
            }
        }
    }

    fun consumeInputDraft() { mutableState.value = mutableState.value.copy(inputDraft = null) }

    fun loadBookPart(bookId: String, partIndex: Int) {
        viewModelScope.launch {
            try {
                val content = withContext(Dispatchers.IO) { container.storyBooks.loadParts(bookId).getOrNull(partIndex) }
                    ?: error("الجزء غير موجود")
                mutableState.value = mutableState.value.copy(
                    inputDraft = content.take(CinematicProductionPipeline.MAX_SOURCE_CHARS),
                    message = "حُمّل الجزء ${partIndex + 1} من الكتاب محلياً. أضف الأجزاء بالتتابع لاستكمال القصة.", error = null
                )
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { mutableState.value = mutableState.value.copy(error = "تعذّر تحميل الجزء: ${e.message.orEmpty()}") }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            try {
                val projects = withContext(Dispatchers.IO) { repository.list() }
                val selectedId = mutableState.value.selected?.project?.id
                mutableState.value = mutableState.value.copy(
                    projects = projects,
                    selected = selectedId?.let { id -> projects.firstOrNull { it.project.id == id } },
                    loading = false,
                    error = null
                )
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                mutableState.value = mutableState.value.copy(loading = false, error = "تعذّر تحميل استوديو الإنتاج السينمائي: ${e.message.orEmpty()}")
            }
        }
    }

    fun select(projectId: Long) {
        val project = mutableState.value.projects.firstOrNull { it.project.id == projectId } ?: return
        mutableState.value = mutableState.value.copy(selected = project, versions = emptyList(), versionDiff = "", report = CinematicContinuityChecker.check(project.document), error = null)
        viewModelScope.launch { mutableState.value = mutableState.value.copy(versions = withContext(Dispatchers.IO) { repository.versions(projectId) }) }
    }

    fun clearSelection() { mutableState.value = mutableState.value.copy(selected = null, versions = emptyList(), versionDiff = "", report = null) }

    fun compareVersion(fileId: Long) {
        val selected = mutableState.value.selected ?: return
        viewModelScope.launch {
            try {
                val version = withContext(Dispatchers.IO) { container.db.editorFileDao().byId(fileId) }
                    ?.takeIf { it.projectId == selected.project.id && it.fileName.startsWith("cinematic-history-") }
                    ?: error("النسخة غير موجودة")
                val old = CinematicDocumentCodec.decode(version.content)
                val diff = TextDiff.diffLines(compareSummary(old), compareSummary(selected.document))
                    .take(120).joinToString("\n") { line ->
                        (when (line.kind) { DiffLineKind.ADDED -> "+ "; DiffLineKind.REMOVED -> "− "; else -> "  " }) + line.text.take(500)
                    }
                mutableState.value = mutableState.value.copy(versionDiff = "مقارنة النسخة مع الحالية (${old.title}):\n$diff")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { mutableState.value = mutableState.value.copy(error = "تعذّرت مقارنة النسخة: ${e.message.orEmpty()}") }
        }
    }

    fun clearVersionDiff() { mutableState.value = mutableState.value.copy(versionDiff = "") }

    fun restoreVersion(fileId: Long) {
        val selected = mutableState.value.selected ?: return
        if (mutableState.value.busy) return
        mutableState.value = mutableState.value.copy(busy = true, error = null, message = null)
        viewModelScope.launch {
            try {
                val restored = withContext(Dispatchers.IO) { repository.restoreVersion(selected.project.id, fileId) }
                    ?: error("النسخة غير موجودة")
                val all = withContext(Dispatchers.IO) { repository.list() }
                val versions = withContext(Dispatchers.IO) { repository.versions(selected.project.id) }
                val report = CinematicContinuityChecker.check(restored.document)
                mutableState.value = mutableState.value.copy(
                    projects = all, selected = restored, versions = versions, report = report, busy = false,
                    versionDiff = "", message = "استُعيدت النسخة، وحُفظت الحالة السابقة في سجل الإصدارات.", error = null
                )
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { mutableState.value = mutableState.value.copy(busy = false, error = "تعذّر استعادة النسخة: ${e.message.orEmpty()}") }
        }
    }

    fun generate(source: String, title: String, options: CinematicOptions, continueSelected: Boolean = false) {
        val cleanSource = source.trim()
        if (cleanSource.isBlank()) {
            mutableState.value = mutableState.value.copy(error = "أدخل فكرة أو نصاً قبل التوليد.")
            return
        }
        if (cleanSource.length > CinematicProductionPipeline.MAX_SOURCE_CHARS) {
            mutableState.value = mutableState.value.copy(error = "النص يتجاوز ${CinematicProductionPipeline.MAX_SOURCE_CHARS} محرفاً؛ قسّمه إلى أجزاء أو أضفه إلى مكتبة الكتب.")
            return
        }
        if (mutableState.value.busy) return
        val existing = mutableState.value.selected.takeIf { continueSelected }
        mutableState.value = mutableState.value.copy(busy = true, error = null, message = null, engineNote = "")
        viewModelScope.launch {
            var note = ""
            try {
                val context = existing?.document?.let(::continuityContext).orEmpty()
                val request = CinematicProductionPipeline.request(cleanSource, title, options, context)
                val engine = container.engines.defaultForTask("general")
                val canUseEngine = when {
                    engine.isLocal && engine.id == "local.rules" -> false
                    !engine.isLocal -> container.engines.cloudGate().isSuccess
                    else -> engine.status(container.settings.settings.first()).isReady
                }
                val generated = if (canUseEngine) {
                    try {
                        engine.generate(request).getOrThrow().also { note = "تم التوليد عبر ${engine.label}." }
                    } catch (e: CancellationException) { throw e }
                    catch (e: Exception) {
                        note = "تعذّر استخدام ${engine.label}; لم يُفقد النص. أُنشئت مسودة محلية قابلة للتحرير${e.message?.let { " ($it)" }.orEmpty()}."
                        ""
                    }
                } else {
                    note = if (!engine.isLocal && engine.id != "local.rules")
                        "لم تُرسل أي بيانات سحابياً: موافقة السحابة غير مفعلة. أُنشئت مسودة محلية."
                    else "المحرك المحلي القاعدي لا يكتب سيناريو حراً؛ أُنشئت مسودة منظمة محلياً دون اتصال."
                    ""
                }
                val document = if (generated.isBlank()) {
                    CinematicDocumentCodec.localDraft(cleanSource, title, options)
                } else {
                    runCatching { CinematicDocumentCodec.fromGeneration(generated, cleanSource, title, options) }
                        .getOrElse { parseError ->
                            val draft = CinematicDocumentCodec.localDraft(cleanSource, title, options)
                            note += " تعذّر تحليل المخرجات المنظمة، فحُفظ النص الخام داخل السيناريو للمراجعة (${parseError.message.orEmpty()})."
                            draft.copy(
                                fullScript = generated.take(100_000),
                                synopsis = generated.take(1500),
                                continuityWarnings = listOf("ناتج النموذج لم يطابق البنية المنظمة؛ راجع النص المحفوظ قبل اعتماده.")
                            )
                        }
                }
                val finalDoc = CinematicPromptComposer.refreshDerivedPrompts(if (existing == null) document else extend(existing.document, document))
                val checked = finalDoc.copy(continuityWarnings = CinematicContinuityChecker.check(finalDoc).warnings)
                val saved = withContext(Dispatchers.IO) {
                    repository.save(checked, existing?.project?.id ?: 0L)
                }
                val all = withContext(Dispatchers.IO) { repository.list() }
                val report = CinematicContinuityChecker.check(saved.document)
                val versions = withContext(Dispatchers.IO) { repository.versions(saved.project.id) }
                mutableState.value = mutableState.value.copy(
                    projects = all,
                    selected = saved,
                    versions = versions,
                    busy = false,
                    report = report,
                    engineNote = note,
                    message = if (existing == null) "حُفظ المشروع السينمائي محلياً. كل النصوص والبرومبتات قابلة للمراجعة." else "أُلحقت المادة بالمشروع وحُفظت نسخة محدثة.",
                    error = null
                )
                container.logActivity("cinematic", "${saved.project.name} — ${saved.document.episodes.sumOf { it.scenes.size }} مشهد")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                mutableState.value = mutableState.value.copy(busy = false, error = "تعذّر حفظ المشروع السينمائي: ${e.message.orEmpty()}")
            }
        }
    }

    fun updateDocument(document: CinematicDocument) {
        if (mutableState.value.busy) return
        mutableState.value = mutableState.value.copy(busy = true, error = null, message = null)
        viewModelScope.launch {
            try {
                val report = CinematicContinuityChecker.check(document)
                val updated = document.copy(continuityWarnings = report.warnings)
                val saved = withContext(Dispatchers.IO) { repository.save(updated, updated.projectId) }
                val all = withContext(Dispatchers.IO) { repository.list() }
                val versions = withContext(Dispatchers.IO) { repository.versions(saved.project.id) }
                mutableState.value = mutableState.value.copy(
                    projects = all, selected = saved, versions = versions, busy = false, report = report,
                    message = "حُفظت تعديلات المشروع محلياً.", error = null
                )
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { mutableState.value = mutableState.value.copy(busy = false, error = "تعذّر حفظ التعديل: ${e.message.orEmpty()}") }
        }
    }

    fun deleteSelected() {
        val selected = mutableState.value.selected ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { container.db.projectDao().deleteCompletely(selected.project.id) }
                mutableState.value = mutableState.value.copy(selected = null, message = "حُذف المشروع السينمائي وملفاته من الجهاز.", report = null)
                refresh()
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { mutableState.value = mutableState.value.copy(error = "تعذّر حذف المشروع: ${e.message.orEmpty()}") }
        }
    }

    private fun compareSummary(document: CinematicDocument): String = buildString {
        appendLine("العنوان: ${document.title} · الحقبة: ${document.era} · الأسلوب: ${document.style}")
        appendLine("الفكرة: ${document.premise.take(400)}")
        appendLine("الملخص: ${document.synopsis.take(500)}")
        appendLine("العالم: ${document.worldBible.take(500)}")
        document.characters.forEach { appendLine("شخصية ${it.name}: ${it.identityPrompt.take(300)} · ${it.wardrobe.take(120)}") }
        document.locations.forEach { appendLine("موقع ${it.name}: ${it.backgroundPrompt.take(300)}") }
        document.episodes.forEach { episode ->
            appendLine("حلقة ${episode.number}: ${episode.title} · ${episode.synopsis.take(250)}")
            episode.scenes.forEach { appendLine("مشهد ${episode.number}.${it.number}: ${it.title} · ${it.visualScript.take(300)}") }
        }
    }

    private fun extend(current: CinematicDocument, addition: CinematicDocument): CinematicDocument {
        val characterMap = addition.characters.associate { character ->
            val match = current.characters.firstOrNull { it.name.trim().equals(character.name.trim(), ignoreCase = true) }
            character.id to (match?.id ?: character.id)
        }
        val characters = (current.characters + addition.characters.filter { new -> current.characters.none { it.name.trim().equals(new.name.trim(), true) } }).take(300)
        val locationMap = addition.locations.associate { location ->
            val match = current.locations.firstOrNull { it.name.trim().equals(location.name.trim(), ignoreCase = true) }
            location.id to (match?.id ?: location.id)
        }
        val locations = (current.locations + addition.locations.filter { new -> current.locations.none { it.name.trim().equals(new.name.trim(), true) } }).take(300)
        val startEpisode = (current.episodes.maxOfOrNull { it.number } ?: 0) + 1
        val newEpisodes = addition.episodes.mapIndexed { index, episode ->
            episode.copy(
                number = startEpisode + index,
                scenes = episode.scenes.mapIndexed { sceneIndex, scene ->
                    scene.copy(
                        number = sceneIndex + 1,
                        characterIds = scene.characterIds.map { characterMap[it] ?: it },
                        locationId = locationMap[scene.locationId] ?: scene.locationId
                    )
                }
            )
        }
        return current.copy(
            episodes = (current.episodes + newEpisodes).take(12),
            characters = characters,
            relationships = (current.relationships + addition.relationships.map { relationship -> relationship.copy(
                fromCharacterId = characterMap[relationship.fromCharacterId] ?: relationship.fromCharacterId,
                toCharacterId = characterMap[relationship.toCharacterId] ?: relationship.toCharacterId
            ) }).distinctBy { Triple(it.fromCharacterId, it.toCharacterId, it.nature) },
            locations = locations,
            fullScript = listOf(current.fullScript, addition.fullScript).filter(String::isNotBlank).joinToString("\n\n"),
            synopsis = listOf(current.synopsis, "استكمال: ${addition.synopsis}").filter(String::isNotBlank).joinToString("\n"),
            sourceText = listOf(current.sourceText, addition.sourceText).joinToString("\n\n").take(30_000)
        )
    }

    private fun continuityContext(document: CinematicDocument): String = buildString {
        appendLine("عنوان المشروع: ${document.title}; الحقبة: ${document.era}; الأسلوب: ${document.style}; النبرة: ${document.tone}.")
        appendLine("قواعد العالم: ${document.worldBible.take(2000)}")
        document.characters.forEach { c ->
            appendLine("شخصية ثابتة ${c.name}: ${c.identityPrompt}; الملابس: ${c.wardrobe}; الصوت: ${c.voiceProfile}; الدافع/القوس: ${c.motivation} / ${c.arc}.")
        }
        document.locations.forEach { l -> appendLine("مكان ثابت ${l.name}: ${l.backgroundPrompt}; الأشياء: ${l.keyObjects}; الإضاءة: ${l.lighting}.") }
        document.episodes.takeLast(3).forEach { ep ->
            appendLine("الحلقة ${ep.number} ${ep.title}: ${ep.synopsis}")
            ep.scenes.takeLast(4).forEach { scene -> appendLine("${scene.title}: ${scene.continuityAfter}؛ ${scene.visualScript.take(240)}") }
        }
        appendLine("لا تتعارض مع الحقائق أعلاه؛ حافظ على المعرّفات والملامح المتعارف عليها. لا تغيّر شيئاً مقفلاً إلا بطلب صريح.")
    }.take(CinematicProductionPipeline.MAX_CONTEXT_CHARS)
}
