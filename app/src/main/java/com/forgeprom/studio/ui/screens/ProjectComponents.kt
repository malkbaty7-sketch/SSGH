package com.forgeprom.studio.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.forgeprom.studio.R
import com.forgeprom.studio.core.data.ProjectEntity
import com.forgeprom.studio.domain.ProjectTags
import com.forgeprom.studio.ui.components.ActionGroup
import com.forgeprom.studio.ui.components.ScreenNotice
import com.forgeprom.studio.ui.i18n.Text as LocalizedText
import com.forgeprom.studio.ui.i18n.translate

/** Reusable project row extracted from the screen. */
@Composable
fun ProjectRow(
    project: ProjectEntity,
    enabled: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onTagClick: (String) -> Unit,
    onPin: (() -> Unit)?,
    onArchive: () -> Unit,
    onDelete: () -> Unit
) {
    val tags = ProjectTags.parse(project.tags)
    Card(onClick = onOpen, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LocalizedText(
                project.name,
                style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Content)
            )
            if (project.isPinned && !project.isArchived) {
                LocalizedText("مشروع مثبّت", style = MaterialTheme.typography.labelMedium)
            }
            if (project.description.isNotBlank()) {
                LocalizedText(
                    project.description,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (tags.isNotEmpty()) {
                ActionGroup {
                    tags.forEach { value ->
                        AssistChip(modifier = Modifier.minimumInteractiveComponentSize(), 
                            onClick = { onTagClick(value) },
                            enabled = enabled,
                            label = {
                                LocalizedText("#" + value, style = MaterialTheme.typography.labelSmall)
                            }
                        )
                    }
                }
            }
            ActionGroup {
                IconButton(onClick = onEdit, enabled = enabled) {
                    Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.project_edit))
                }
                if (onPin != null) IconButton(onClick = onPin, enabled = enabled) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = translate(if (project.isPinned) "إلغاء التثبيت" else "تثبيت المشروع")
                    )
                }
                IconButton(onClick = onArchive, enabled = enabled) {
                    Icon(
                        Icons.Filled.Archive,
                        contentDescription = translate(if (project.isArchived) "استعادة المشروع" else "أرشفة المشروع")
                    )
                }
                IconButton(onClick = onDelete, enabled = enabled) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = stringResource(R.string.project_delete),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
fun ProjectFormDialog(
    original: ProjectEntity?,
    busy: Boolean,
    formError: String?,
    onDismiss: () -> Unit,
    onSave: (name: String, description: String, tags: String) -> Unit
) {
    var name by remember(original?.id) { mutableStateOf(original?.name.orEmpty()) }
    var description by remember(original?.id) { mutableStateOf(original?.description.orEmpty()) }
    var tagsText by remember(original?.id) { mutableStateOf(original?.tags.orEmpty()) }
    val nameError = name.trim().length > 120
    val descriptionError = description.trim().length > 2000
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = {
            LocalizedText(stringResource(if (original == null) R.string.project_new else R.string.project_edit))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    enabled = !busy,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { LocalizedText(stringResource(R.string.project_name)) },
                    isError = nameError,
                    supportingText = {
                        LocalizedText(
                            stringResource(
                                if (nameError) R.string.project_name_limit else R.string.project_name_required
                            )
                        )
                    }
                )
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    enabled = !busy,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                    label = { LocalizedText(stringResource(R.string.project_description)) },
                    isError = descriptionError,
                    supportingText = {
                        if (descriptionError) LocalizedText(stringResource(R.string.project_description_limit))
                        else LocalizedText("اكتب ملخصاً ثابتاً عن التطبيق وتقنياته وقراراته؛ سيستخدمه مساعد المشروع في جميع محادثاته.")
                    }
                )
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it.take(300) },
                    enabled = !busy,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    label = { LocalizedText("الوسوم (اختياري)") },
                    supportingText = { LocalizedText("حتى ١٢ وسماً، مفصولة بفاصلة. مثال: تصميم، عربي") }
                )
                if (busy) ScreenNotice(stringResource(R.string.project_saving), loading = true)
                formError?.let { ScreenNotice(it) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && name.isNotBlank() && !nameError && !descriptionError,
                onClick = { onSave(name, description, tagsText) }
            ) {
                LocalizedText(
                    stringResource(if (original == null) R.string.project_create else R.string.action_save)
                )
            }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) {
                LocalizedText(stringResource(R.string.action_cancel))
            }
        }
    )
}
