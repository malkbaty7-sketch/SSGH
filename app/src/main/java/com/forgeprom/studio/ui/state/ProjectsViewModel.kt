package com.forgeprom.studio.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.withTransaction
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.backup.PromptFileData
import com.forgeprom.studio.core.common.UiState
import com.forgeprom.studio.core.data.ProjectEntity
import com.forgeprom.studio.core.data.PromptEntity
import com.forgeprom.studio.domain.ProjectFilter
import com.forgeprom.studio.domain.ProjectFilterMode
import com.forgeprom.studio.domain.ProjectFilters
import com.forgeprom.studio.domain.ProjectSearchFields
import com.forgeprom.studio.domain.ProjectTags
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Projects list, filters, and mutations. Composables no longer own persistence. */
class ProjectsViewModel(private val container: AppContainer) : ViewModel() {
    private val dao = container.db.projectDao()

    private val _filter = MutableStateFlow(ProjectFilter())
    val filter: StateFlow<ProjectFilter> = _filter.asStateFlow()

    data class Notice(val text: String, val error: Boolean = false)

    private val _notice = MutableStateFlow<Notice?>(null)
    val notice: StateFlow<Notice?> = _notice.asStateFlow()

    private val _retry = MutableStateFlow(0)

    private val allProjects = combine(dao.activeProjects(), dao.archivedProjects()) { active, archived ->
        (active + archived).distinctBy { it.id }
    }

    val allProjectsState: StateFlow<List<ProjectEntity>> = allProjects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val totalCount: StateFlow<Int> = allProjects
        .map { it.size }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    @OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
    val state: StateFlow<UiState<List<ProjectEntity>>> = _retry.flatMapLatest {
        // تهدئة كتابة البحث حتى لا يُعاد ترشيح كل المشاريع مع كل حرف.
        val debouncedFilter = _filter
            .debounce { filter -> if (filter.query.isBlank()) 0L else 200L }
            .distinctUntilChanged()
        combine(allProjects, debouncedFilter) { all, filter ->
            val filtered = all.filter { project ->
                ProjectFilters.matches(
                    ProjectSearchFields(
                        name = project.name,
                        description = project.description,
                        tags = project.tags,
                        isPinned = project.isPinned,
                        isArchived = project.isArchived
                    ),
                    filter
                )
            }
            if (filtered.isEmpty()) UiState.Empty else UiState.Content(filtered)
        }.catch { emit(UiState.Error(it.message ?: "تعذّر تحميل المشاريع")) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState.Loading)

    fun setQuery(query: String) { _filter.value = _filter.value.copy(query = query) }
    fun setMode(mode: ProjectFilterMode) { _filter.value = _filter.value.copy(mode = mode) }
    fun setTag(tag: String?) { _filter.value = _filter.value.copy(tag = tag) }
    fun clearFilters() { _filter.value = ProjectFilter() }
    fun retry() { _retry.value++ }

    fun create(name: String, description: String, tags: String) = mutate("أُنشئ المشروع.") {
        dao.insert(
            ProjectEntity(
                name = name.trim(),
                description = description.trim(),
                tags = ProjectTags.normalize(tags)
            )
        )
        container.logActivity("project", "إنشاء مشروع: ${name.trim()}")
    }

    fun update(project: ProjectEntity, name: String, description: String, tags: String) =
        mutate("حُفظت تعديلات المشروع.") {
            check(
                dao.updateDetails(
                    project.id, name.trim(), description.trim(),
                    ProjectTags.normalize(tags), System.currentTimeMillis()
                ) == 1
            )
        }

    fun setPinned(project: ProjectEntity) =
        mutate(if (project.isPinned) "أُلغي تثبيت المشروع." else "ثُبّت المشروع.") {
            dao.setPinned(project.id, !project.isPinned, System.currentTimeMillis())
        }

    fun setArchived(project: ProjectEntity) =
        mutate(if (project.isArchived) "استُعيد المشروع." else "أُرشف المشروع.") {
            dao.setArchived(project.id, !project.isArchived, System.currentTimeMillis())
        }

    fun delete(project: ProjectEntity) = mutate("حُذف المشروع.") { dao.deleteCompletely(project.id) }

    /** Import a `.forgeprom` prompt as a new project in one transaction. */
    fun importPrompt(data: PromptFileData, onSuccess: (String) -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch {
            try {
                val cleanTitle = data.title.trim().take(120).ifBlank { "موجّه مستورد" }
                container.db.withTransaction {
                    val projectId = dao.insert(
                        ProjectEntity(
                            name = cleanTitle,
                            description = data.goal.trim().take(2000),
                            kind = "prompt",
                            tags = ProjectTags.normalize(data.tags)
                        )
                    )
                    container.db.promptDao().insert(
                        PromptEntity(
                            projectId = projectId,
                            title = cleanTitle,
                            content = data.content,
                            language = data.language.ifBlank { "ar" },
                            goal = data.goal.trim().take(2000),
                            tech = data.tech.trim().take(2000)
                        )
                    )
                }
                container.logActivity("import", "استيراد موجّه: $cleanTitle")
                onSuccess("استُورد الموجّه في مشروع جديد: $cleanTitle")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                onError("تعذّر استيراد الملف. لم يُحفظ مشروع جديد.")
            }
        }
    }

    fun consumeNotice() { _notice.value = null }

    private fun mutate(success: String, block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
                _notice.value = Notice(success)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _notice.value = Notice(
                    e.message?.takeIf { it.isNotBlank() } ?: "تعذّر تنفيذ العملية.",
                    error = true
                )
            }
        }
    }
}
