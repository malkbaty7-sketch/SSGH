package com.forgeprom.studio.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.ai.GenerationRequest
import com.forgeprom.studio.core.ai.generationContext
import com.forgeprom.studio.core.common.UiState
import com.forgeprom.studio.domain.AnalysisDraft
import com.forgeprom.studio.domain.Critique
import com.forgeprom.studio.domain.IdeaAnalyzer
import com.forgeprom.studio.domain.PromptBuilder
import com.forgeprom.studio.domain.QualityChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Owns the analysis → generation → quality pipeline and streaming output. */
class GenerationViewModel(private val container: AppContainer) : ViewModel() {

    data class State(
        val draft: AnalysisDraft? = null,
        val prompt: String = "",
        val generation: UiState<String> = UiState.Empty,
        val error: String? = null,
        /** True exactly once when a completed result is ready to open. */
        val resultPending: Boolean = false
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()
    private var generationJob: Job? = null

    fun analyze(idea: String, goal: String, tech: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            val draft = withContext(Dispatchers.Default) { IdeaAnalyzer.analyze(idea, goal, tech) }
            container.session.clear()
            container.session.draft = draft
            container.session.sourceInstruction = idea
            container.session.goal = goal
            container.session.tech = tech
            _state.value = State(draft = draft)
            container.logActivity("analyze", draft.summary)
            onDone()
        }
    }

    fun updateSummary(summary: String) {
        val current = _state.value.draft ?: return
        _state.value = _state.value.copy(draft = current.copy(summary = summary))
    }

    /** Rehydrate state when another feature (image analysis) populated the session. */
    fun loadFromSession() {
        val draft = container.session.draft ?: return
        _state.value = State(draft = draft, prompt = container.session.promptText)
    }

    /** Fresh create flow: clear the previous local/cloud result for this VM. */
    fun reset() {
        generationJob?.cancel()
        container.session.clear()
        _state.value = State()
    }

    fun generate(language: com.forgeprom.studio.core.settings.PromptLanguage) {
        val draft = _state.value.draft ?: return
        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            _state.value = _state.value.copy(generation = UiState.Loading, error = null)
            try {
                val engine = container.engines.defaultForTask("general")
                if (!engine.isLocal && container.engines.cloudGate().isFailure) {
                    error("موافقة السحابة غير ممنوحة")
                }
                val request = GenerationRequest(
                    instruction = container.session.sourceInstruction,
                    goal = container.session.goal,
                    tech = container.session.tech,
                    projectContext = container.session.imageAnalysis?.generationContext().orEmpty(),
                    promptLanguage = language,
                    isImageInspired = container.session.isImageInspired
                )
                val text = StringBuilder()
                var lastUiUpdate = 0L
                engine.stream(request).collect { event ->
                    when (event) {
                        is com.forgeprom.studio.core.ai.GenerationEvent.TextDelta -> {
                            text.append(event.text)
                            // تهدئة تحديث الواجهة: إعادة قياس النص الكامل مع كل
                            // دلتا مكلفة مع الردود الطويلة؛ 75ms كافية للسلاسة.
                            val now = System.currentTimeMillis()
                            if (now - lastUiUpdate >= 75) {
                                lastUiUpdate = now
                                _state.value = _state.value.copy(
                                    generation = UiState.Content(text.toString(), refreshing = true)
                                )
                            }
                        }
                        is com.forgeprom.studio.core.ai.GenerationEvent.Completed -> {
                            text.clear()
                            text.append(event.text)
                        }
                    }
                }
                finalize(draft, text.toString())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Honest fallback: preserve the local-first path when a cloud
                // provider cannot serve the request.
                val local = withContext(Dispatchers.Default) {
                    PromptBuilder.build(
                        draft, container.session.tech, language, container.session.isImageInspired
                    )
                }
                _state.value = _state.value.copy(
                    error = "تعذر المحرك الافتراضي (" + (e.message ?: "") + ") — تم التوليد بالمحرك المحلي القاعدي."
                )
                finalize(draft, local)
            }
        }
    }

    private suspend fun finalize(draft: AnalysisDraft, promptText: String) {
        val isImageInspired = container.session.isImageInspired
        val (fixed, fixedReport) = withContext(Dispatchers.Default) {
            val report = QualityChecker.check(promptText, draft, isImageInspired)
            val fixedText =
                if (report.score < 70) PromptBuilder.autoFix(promptText, report.missing) else promptText
            fixedText to QualityChecker.check(fixedText, draft, isImageInspired)
        }
        container.session.draft = draft
        container.session.promptText = fixed
        container.session.report = fixedReport
        container.session.critique = Critique.critique(
            draft, fixedReport, container.session.sourceInstruction
        )
        container.logActivity("generate", "توليد موجه — جودة " + fixedReport.score + "/100")
        _state.value = _state.value.copy(
            draft = draft,
            prompt = fixed,
            generation = UiState.Content(fixed),
            error = _state.value.error,
            resultPending = true
        )
    }

    fun consumeResultNavigation() {
        _state.value = _state.value.copy(resultPending = false)
    }

    fun dismissError() {
        _state.value = _state.value.copy(error = null)
    }
}
