package com.forgeprom.studio.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.R
import com.forgeprom.studio.core.AppContainer
import com.forgeprom.studio.core.backup.PromptFile
import com.forgeprom.studio.core.common.UiState
import com.forgeprom.studio.core.data.ProjectEntity
import com.forgeprom.studio.core.util.UriText
import com.forgeprom.studio.domain.ProjectFilterMode
import com.forgeprom.studio.domain.ProjectTags
import com.forgeprom.studio.ui.components.ActionGroup
import com.forgeprom.studio.ui.components.PrimaryActionButton
import com.forgeprom.studio.ui.components.ScreenNotice
import com.forgeprom.studio.ui.i18n.Text as LocalizedText
import com.forgeprom.studio.ui.state.ProjectsViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * R2/R14/R21 — projects UI. All reads/writes go through [ProjectsViewModel],
 * leaving composables responsible for presentation and dialog visibility only.
 */
@Composable
fun ProjectsScreen(
    container: AppContainer,
    viewModel: ProjectsViewModel,
    onOpen: (Long) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val notice by viewModel.notice.collectAsStateWithLifecycle()
    val totalCount by viewModel.totalCount.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ProjectEntity?>(null) }
    var deleting by remember { mutableStateOf<ProjectEntity?>(null) }
    var formSaving by remember { mutableStateOf(false) }
    var importBusy by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }
    var importNotice by remember { mutableStateOf<String?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }
    val busy = formSaving || importBusy

    LaunchedEffect(notice) {
        val current = notice ?: return@LaunchedEffect
        if (showForm && !current.error) showForm = false
        if (current.error) formError = current.text
        formSaving = false
    }

    fun openForm(project: ProjectEntity? = null) {
        editing = project
        formError = null
        showForm = true
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        importBusy = true
        importNotice = null
        importError = null
        kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    UriText.readLimited(context, uri, PromptFile.MAX_FILE_CHARS)
                }
                if (text == null) {
                    importError = "تعذّرت قراءة الملف أو أنه يتجاوز الحد الأقصى."
                    importBusy = false
                } else {
                    val data = try {
                        PromptFile.decode(text)
                    } catch (_: IllegalArgumentException) {
                        importError = "الملف ليس ملف موجّه Forgeprom صالحاً أو أن إصداره غير مدعوم."
                        importBusy = false
                        return@launch
                    }
                    if (data.content.isBlank()) {
                        importError = "ملف الموجّه لا يحتوي نصاً قابلاً للاستيراد."
                        importBusy = false
                    } else {
                        viewModel.importPrompt(data,
                            onSuccess = {
                                importNotice = it
                                importBusy = false
                            },
                            onError = {
                                importError = it
                                importBusy = false
                            }
                        )
                    }
                }
            } catch (e: CancellationException) {
                importBusy = false
                throw e
            } catch (_: Exception) {
                importError = "تعذّر الاستيراد. تحقّق من الملف ثم أعد المحاولة."
                importBusy = false
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            PrimaryActionButton(enabled = !busy, onClick = { openForm() }) {
                Icon(Icons.Filled.Add, contentDescription = null)
                LocalizedText(" جديد")
            }
        }

        OutlinedTextField(
            value = filter.query,
            onValueChange = viewModel::setQuery,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = {
                if (filter.query.isNotEmpty()) {
                    IconButton(onClick = { viewModel.setQuery("") }) {
                        Icon(Icons.Filled.Clear, contentDescription = "مسح البحث")
                    }
                }
            },
            placeholder = { LocalizedText("ابحث بالاسم أو الوصف أو الوسم") },
            label = { LocalizedText("بحث") }
        )

        OutlinedButton(
            enabled = !busy,
            onClick = { importLauncher.launch(arrayOf("*/*")) }
        ) { LocalizedText("استيراد موجّه (.forgeprom)") }

        if (busy && !showForm) ScreenNotice("جارٍ تحديث المشاريع…", loading = true)
        importNotice?.let { ScreenNotice(it) }
        importError?.let { ScreenNotice(it) }
        notice?.let { current ->
            ScreenNotice(current.text)
            LaunchedEffect(current) { viewModel.consumeNotice() }
        }

        val current = state
        when (current) {
            is UiState.Loading -> ScreenNotice("جارٍ تحميل المشاريع…", loading = true)
            is UiState.Error -> ScreenNotice(
                "تعذّر تحميل المشاريع.",
                action = "إعادة المحاولة"
            ) { viewModel.retry() }
            is UiState.Empty -> {
                if (filter.isActive) ScreenNotice(
                    "لا توجد مشاريع مطابقة للبحث أو التصفية الحالية.",
                    action = "مسح الفلاتر"
                ) { viewModel.clearFilters() }
                else ScreenNotice(
                    stringResource(R.string.projects_empty),
                    action = stringResource(R.string.project_new)
                ) { openForm() }
            }
            is UiState.Content -> {
                val all = current.value
                val availableTags = ProjectTags.all(all.map { it.tags })
                ActionGroup {
                    FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                        selected = filter.mode == ProjectFilterMode.ALL,
                        onClick = { viewModel.setMode(ProjectFilterMode.ALL) },
                        label = { LocalizedText("الكل") }
                    )
                    FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                        selected = filter.mode == ProjectFilterMode.PINNED,
                        onClick = { viewModel.setMode(ProjectFilterMode.PINNED) },
                        label = { LocalizedText("المثبتة") }
                    )
                    FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                        selected = filter.mode == ProjectFilterMode.ARCHIVED,
                        onClick = { viewModel.setMode(ProjectFilterMode.ARCHIVED) },
                        label = { LocalizedText("المؤرشفة") }
                    )
                }
                if (availableTags.isNotEmpty()) {
                    ActionGroup {
                        availableTags.forEach { available ->
                            val selected = filter.tag != null && ProjectTags.sameTag(available, filter.tag!!)
                            FilterChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                                selected = selected,
                                onClick = { viewModel.setTag(if (selected) null else available) },
                                label = { LocalizedText("#" + available) }
                            )
                        }
                    }
                }
                if (filter.isActive) {
                    LocalizedText(
                        "النتائج: " + all.size + " من " + totalCount,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val active = all.filter { !it.isArchived }
                val archived = all.filter { it.isArchived }
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(active, key = { "active-${it.id}" }) { project ->
                        ProjectRow(
                            project = project,
                            enabled = !busy,
                            onEdit = { openForm(project) },
                            onOpen = { onOpen(project.id) },
                            onTagClick = { clicked ->
                                val selected = filter.tag != null && ProjectTags.sameTag(clicked, filter.tag!!)
                                viewModel.setTag(if (selected) null else clicked)
                            },
                            onPin = { viewModel.setPinned(project) },
                            onArchive = { viewModel.setArchived(project) },
                            onDelete = { deleting = project }
                        )
                    }
                    if (archived.isNotEmpty()) {
                        item {
                            LocalizedText(
                                "المؤرشفة (" + archived.size + ")",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(top = 12.dp)
                            )
                        }
                        items(archived, key = { "archived-${it.id}" }) { project ->
                            ProjectRow(
                                project = project,
                                enabled = !busy,
                                onEdit = { openForm(project) },
                                onOpen = { onOpen(project.id) },
                                onTagClick = { clicked ->
                                    val selected = filter.tag != null && ProjectTags.sameTag(clicked, filter.tag!!)
                                    viewModel.setTag(if (selected) null else clicked)
                                },
                                onPin = null,
                                onArchive = { viewModel.setArchived(project) },
                                onDelete = { deleting = project }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showForm) {
        ProjectFormDialog(
            original = editing,
            busy = busy,
            formError = formError,
            onDismiss = { showForm = false; formSaving = false; formError = null },
            onSave = { name, description, tags ->
                formSaving = true
                formError = null
                val original = editing
                if (original == null) viewModel.create(name, description, tags)
                else viewModel.update(original, name, description, tags)
            }
        )
    }

    deleting?.let { project ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { LocalizedText(stringResource(R.string.project_delete)) },
            text = {
                LocalizedText(
                    stringResource(
                        R.string.project_delete_confirmation,
                        "\u2068${project.name}\u2069"
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    deleting = null
                    viewModel.delete(project)
                }) {
                    LocalizedText(
                        stringResource(R.string.action_delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) {
                    LocalizedText(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}
