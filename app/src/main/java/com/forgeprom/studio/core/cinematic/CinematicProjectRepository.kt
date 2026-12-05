package com.forgeprom.studio.core.cinematic

import androidx.room.withTransaction
import com.forgeprom.studio.core.data.EditorFileEntity
import com.forgeprom.studio.core.data.ForgepromDatabase
import com.forgeprom.studio.core.data.ProjectEntity
import com.forgeprom.studio.domain.CinematicDocument

/**
 * Cinema projects are first-class Forgeprom projects. Their versioned production
 * bible is stored as one bounded document in Room's existing editor_files table,
 * so existing project deletion, backup/restore, local-only ownership and migrations
 * continue to work without changing or discarding prior user data.
 */
class CinematicProjectRepository(private val db: ForgepromDatabase) {
    data class SavedProject(val project: ProjectEntity, val document: CinematicDocument)

    suspend fun list(): List<SavedProject> {
        val files = db.editorFileDao().allOnce().filter { it.fileName == CinematicDocumentCodec.FILE_NAME }.associateBy { it.projectId }
        return db.projectDao().allOnce().asSequence()
            .filter { it.kind == "cinematic" }
            .mapNotNull { project -> files[project.id]?.let { file ->
                runCatching { SavedProject(project, CinematicDocumentCodec.decode(file.content).copy(projectId = project.id)) }.getOrNull()
            } }
            .sortedByDescending { it.project.updatedAt }
            .toList()
    }

    suspend fun versions(projectId: Long): List<EditorFileEntity> = db.editorFileDao().allOnce()
        .filter { it.projectId == projectId && it.fileName.startsWith("cinematic-history-") }
        .sortedByDescending { it.updatedAt }
        .take(10)

    suspend fun restoreVersion(projectId: Long, fileId: Long): SavedProject? {
        val version = db.editorFileDao().byId(fileId)?.takeIf {
            it.projectId == projectId && it.fileName.startsWith("cinematic-history-")
        } ?: return null
        return save(CinematicDocumentCodec.decode(version.content).copy(projectId = projectId), projectId)
    }

    suspend fun load(projectId: Long): SavedProject? {
        val project = db.projectDao().byId(projectId) ?: return null
        val file = db.editorFileDao().byProjectAndName(projectId, CinematicDocumentCodec.FILE_NAME) ?: return null
        val document = CinematicDocumentCodec.decode(file.content).copy(projectId = projectId)
        return SavedProject(project, document)
    }

    suspend fun save(document: CinematicDocument, existingProjectId: Long = document.projectId): SavedProject =
        db.withTransaction {
            val now = System.currentTimeMillis()
            val previous = if (existingProjectId > 0) db.projectDao().byId(existingProjectId) else null
            val projectId = if (previous == null) {
                db.projectDao().insert(
                    ProjectEntity(
                        name = document.title.trim().take(200).ifBlank { "مشروع سينمائي" },
                        description = document.synopsis.take(1000),
                        kind = "cinematic",
                        tags = "cinema,story,screenplay",
                        createdAt = now,
                        updatedAt = now
                    )
                )
            } else {
                db.projectDao().updateDetails(
                    id = previous.id,
                    name = document.title.trim().take(200).ifBlank { previous.name },
                    description = document.synopsis.take(1000),
                    tags = (previous.tags.split(',').map(String::trim) + listOf("cinema", "story", "screenplay")).distinct().joinToString(","),
                    now = now
                )
                previous.id
            }
            val storedDocument = document.copy(projectId = projectId, updatedAt = now)
            val json = CinematicDocumentCodec.encode(storedDocument)
            val existingFile = db.editorFileDao().byProjectAndName(projectId, CinematicDocumentCodec.FILE_NAME)
            if (existingFile != null && existingFile.content != json) {
                val revisionId = System.nanoTime().toString()
                db.editorFileDao().insert(existingFile.copy(
                    id = 0,
                    fileName = "cinematic-history-$now-$revisionId.json",
                    createdAt = now,
                    updatedAt = now
                ))
                db.editorFileDao().allOnce()
                    .filter { it.projectId == projectId && it.fileName.startsWith("cinematic-history-") }
                    .sortedByDescending { it.updatedAt }
                    .drop(10)
                    .forEach { db.editorFileDao().delete(it.id) }
            }
            if (existingFile == null) {
                db.editorFileDao().insert(
                    EditorFileEntity(
                        projectId = projectId,
                        fileName = CinematicDocumentCodec.FILE_NAME,
                        language = "json",
                        content = json,
                        createdAt = now,
                        updatedAt = now
                    )
                )
            } else {
                db.editorFileDao().update(existingFile.copy(content = json, updatedAt = now))
            }
            val savedProject = db.projectDao().byId(projectId) ?: previous?.copy(
                name = storedDocument.title, description = storedDocument.synopsis.take(1000), updatedAt = now
            ) ?: ProjectEntity(id = projectId, name = storedDocument.title)
            SavedProject(savedProject, storedDocument)
        }

}
