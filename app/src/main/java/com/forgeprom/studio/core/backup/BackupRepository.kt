package com.forgeprom.studio.core.backup

import androidx.room.withTransaction
import com.forgeprom.studio.core.data.AnalysisEntity
import com.forgeprom.studio.core.data.EditorFileEntity
import com.forgeprom.studio.core.data.ForgepromDatabase
import com.forgeprom.studio.core.data.ImageAnalysisEntity
import com.forgeprom.studio.core.data.ProjectEntity
import com.forgeprom.studio.core.data.PromptEntity
import com.forgeprom.studio.core.data.ProjectConversationEntity
import com.forgeprom.studio.core.data.ProjectMessageEntity
import com.forgeprom.studio.core.data.StoryBookEntity
import com.forgeprom.studio.core.data.StoryBookPartEntity
import com.forgeprom.studio.domain.ArabicSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.OffsetDateTime

/** نتيجة الاستعادة: ما أُضيف فعلاً وما تُجوهل لأنه موجود مسبقاً. */
data class RestorePreview(
    val sourceVersion: Int,
    val exportedAt: String,
    val fileBytes: Long,
    val projectsToAdd: Int,
    val promptsToAdd: Int,
    val promptVersionsToAdd: Int,
    val attachmentsToAdd: Int,
    val booksToAdd: Int,
    val projectsSkipped: Int,
    val booksSkipped: Int,
    val rowIdsRemapped: Int,
    val projectNameConflicts: Int
)

data class RestoreReport(
    val projectsRestored: Int = 0,
    val promptsRestored: Int = 0,
    val promptVersionsRestored: Int = 0,
    val attachmentsRestored: Int = 0,
    val projectsSkipped: Int = 0,
    val booksRestored: Int = 0,
    val booksSkipped: Int = 0
) {
    val totalRestored: Int get() = projectsRestored + promptsRestored + promptVersionsRestored + attachmentsRestored + booksRestored
}

/**
 * نسخ احتياطي محلي كامل (تصدير/استعادة) بصيغة JSON.
 *
 * الاستعادة **دمج فقط**: لا تحذف شيئاً. تُتجاهل المشاريع الموجودة مسبقاً
 * (نفس الاسم وتاريخ الإنشاء) مع ملحقاتها، وتُعاد تسمية المعرّفات الداخلية
 * كي لا تتصادم مع بيانات المشاريع الحالية.
 */
class BackupRepository(private val db: ForgepromDatabase) {

    suspend fun exportJson(exportedAt: String = OffsetDateTime.now().toString()): String =
        withContext(Dispatchers.IO) {
            // Snapshot all collections in one transaction so a concurrent
            // project/book edit cannot produce a half-consistent file.
            db.withTransaction {
                val promptVersionCount = db.promptVersionDao().countAll()
                if (promptVersionCount > BackupRules.MAX_PROMPT_VERSIONS) {
                    throw JsonSizeLimitException("Too many prompt versions for one backup")
                }
                val bookCount = db.storyBookDao().bookCount()
                val bookParts = db.storyBookDao().partCount()
                val bookBytes = db.storyBookDao().contentBytes()
                if (bookCount > BackupRules.MAX_BOOKS || bookParts > BackupRules.MAX_BOOK_PARTS ||
                    bookBytes > BackupRules.MAX_FILE_BYTES
                ) {
                    throw JsonSizeLimitException("Story books are too large for one backup")
                }
                val document = BackupDocument(
                    exportedAt = exportedAt,
                    projects = db.projectDao().allOnce().map { it.toBackup() },
                    prompts = db.promptDao().allOnce().map { it.toBackup() },
                    promptVersions = db.promptVersionDao().allOnce().map { it.toBackup() },
                    analyses = db.analysisDao().allOnce().map { it.toBackup() },
                    editorFiles = db.editorFileDao().allOnce().map { it.toBackup() },
                    imageAnalyses = db.imageAnalysisDao().allOnce().map { it.toBackup() },
                    conversations = db.projectConversationDao().allOnce().map { it.toBackup() },
                    messages = db.projectMessageDao().allOnce().map { it.toBackup() },
                    storyBooks = db.storyBookDao().allBooksOnce().map { it.toBackup() },
                    storyBookParts = db.storyBookDao().allPartsOnce().map { it.toBackup() }
                )
                document.toJson()
            }
        }

    suspend fun previewRestore(document: BackupDocument, rawJson: String): RestorePreview = withContext(Dispatchers.IO) {
        db.withTransaction {
            val existingProjects = db.projectDao().allOnce()
            val existingByKey = existingProjects.associateBy { projectKey(it.name, it.createdAt) }
            val existingBookIds = db.storyBookDao().allBooksOnce().mapTo(HashSet()) { it.id }
            val existingProjectIds = existingProjects.mapTo(HashSet()) { it.id }
            val existingPromptIds = db.promptDao().allOnce().mapTo(HashSet()) { it.id }
            val existingConversationIds = db.projectConversationDao().allOnce().mapTo(HashSet()) { it.id }
            val plan = BackupImportPlan.from(
                document = document,
                existingBook = { it in existingBookIds },
                existingProject = { project -> existingByKey[projectKey(project.name, project.createdAt)]?.id }
            )
            RestorePreview(
                sourceVersion = document.sourceVersion,
                exportedAt = document.exportedAt,
                fileBytes = SimpleJson.utf8Length(rawJson),
                projectsToAdd = plan.projectsToInsert.size,
                promptsToAdd = plan.promptsToInsert.size,
                promptVersionsToAdd = plan.promptVersionsToInsert.size,
                attachmentsToAdd = plan.attachmentsToInsert,
                booksToAdd = plan.booksToInsert.size,
                projectsSkipped = plan.projectsSkipped,
                booksSkipped = plan.booksSkipped,
                rowIdsRemapped = plan.projectsToInsert.count { it.id in existingProjectIds } +
                    plan.promptsToInsert.count { it.id in existingPromptIds } +
                    plan.conversationsToInsert.count { it.id in existingConversationIds },
                projectNameConflicts = plan.projectsToInsert.count { imported ->
                    val normalized = ArabicSearch.normalize(imported.name).trim()
                    normalized.isNotEmpty() && existingProjects.any {
                        ArabicSearch.normalize(it.name).trim() == normalized
                    }
                }
            )
        }
    }

    suspend fun restoreJson(text: String): RestoreReport = withContext(Dispatchers.IO) {
        val document = BackupDocument.fromJson(text)
        var projectsSkipped = 0
        var booksSkipped = 0

        db.withTransaction {
            val existingByKey = db.projectDao().allOnce()
                .associateBy { projectKey(it.name, it.createdAt) }
            val existingBookIds = db.storyBookDao().allBooksOnce().mapTo(HashSet()) { it.id }
            val plan = BackupImportPlan.from(
                document = document,
                existingBook = { it in existingBookIds },
                existingProject = { project -> existingByKey[projectKey(project.name, project.createdAt)]?.id }
            )
            projectsSkipped = plan.projectsSkipped
            booksSkipped = plan.booksSkipped

            val projectIdMap = HashMap<Long, Long>()
            plan.projectsToInsert.forEach { planned ->
                projectIdMap[planned.id] = db.projectDao().insert(planned.copy(id = 0))
            }
            val promptIdMap = HashMap<Long, Long>()
            plan.promptsToInsert.forEach { planned ->
                val projectId = projectIdMap[planned.projectId] ?: return@forEach
                promptIdMap[planned.id] = db.promptDao().insert(
                    planned.copy(id = 0, projectId = projectId)
                )
            }
            val restoredPromptVersions = plan.promptVersionsToInsert.mapNotNull { planned ->
                val promptId = promptIdMap[planned.promptId] ?: return@mapNotNull null
                planned.copy(id = 0, promptId = promptId)
            }
            restoredPromptVersions.forEach { db.promptVersionDao().insert(it) }
            plan.analysesToInsert.forEach { planned ->
                val projectId = projectIdMap[planned.projectId] ?: return@forEach
                db.analysisDao().insert(planned.copy(id = 0, projectId = projectId))
            }
            plan.editorFilesToInsert.forEach { planned ->
                val projectId = projectIdMap[planned.projectId] ?: return@forEach
                db.editorFileDao().insert(planned.copy(id = 0, projectId = projectId))
            }
            plan.imageAnalysesToInsert.forEach { planned ->
                val projectId = projectIdMap[planned.projectId] ?: return@forEach
                db.imageAnalysisDao().insert(planned.copy(id = 0, projectId = projectId))
            }
            val conversationIdMap = HashMap<Long, Long>()
            plan.conversationsToInsert.forEach { planned ->
                val projectId = projectIdMap[planned.projectId] ?: return@forEach
                conversationIdMap[planned.id] = db.projectConversationDao().insert(
                    planned.copy(id = 0, projectId = projectId)
                )
            }
            plan.messagesToInsert.forEach { planned ->
                val conversationId = conversationIdMap[planned.conversationId] ?: return@forEach
                db.projectMessageDao().insert(planned.copy(id = 0, conversationId = conversationId))
            }
            plan.booksToInsert.forEach { planned ->
                val projectId = if (planned.projectId == 0L) 0L else projectIdMap[planned.projectId]
                if (projectId == null) return@forEach
                val promptId = if (planned.promptId == 0L) 0L else promptIdMap[planned.promptId] ?: 0L
                db.storyBookDao().insertBook(planned.copy(projectId = projectId, promptId = promptId))
            }
            plan.partsToInsert.chunked(100).forEach { db.storyBookDao().insertParts(it) }

            RestoreReport(
                projectsRestored = projectIdMap.size,
                promptsRestored = promptIdMap.size,
                promptVersionsRestored = restoredPromptVersions.size,
                attachmentsRestored = plan.attachmentsToInsert,
                projectsSkipped = projectsSkipped,
                booksRestored = plan.booksToInsert.count { planned ->
                    val pid = if (planned.projectId == 0L) 0L else projectIdMap[planned.projectId]
                    pid != null
                },
                booksSkipped = booksSkipped
            )
        }
    }

    private fun projectKey(name: String, createdAt: Long): String =
        ArabicSearch.normalize(name).trim() + "|" + createdAt
}

private fun ProjectEntity.toBackup(): BackupProject = BackupProject(
    id = id, name = name, description = description, kind = kind, tags = tags,
    isPinned = isPinned, isArchived = isArchived, createdAt = createdAt, updatedAt = updatedAt
)

private fun PromptEntity.toBackup(): BackupPrompt = BackupPrompt(
    id = id, projectId = projectId, title = title, content = content, language = language,
    qualityScore = qualityScore, goal = goal, tech = tech, isImageInspired = isImageInspired,
    createdAt = createdAt, updatedAt = updatedAt
)

private fun com.forgeprom.studio.core.data.PromptVersionEntity.toBackup(): BackupPromptVersion = BackupPromptVersion(
    id = id, promptId = promptId, title = title, content = content, createdAt = createdAt
)

private fun AnalysisEntity.toBackup(): BackupAnalysis = BackupAnalysis(
    id = id, projectId = projectId, summary = summary, intent = intent, goalsJson = goalsJson,
    featuresJson = featuresJson, requirementsJson = requirementsJson, constraintsJson = constraintsJson,
    assumptionsJson = assumptionsJson, questionsJson = questionsJson, createdAt = createdAt
)

private fun EditorFileEntity.toBackup(): BackupEditorFile = BackupEditorFile(
    id = id, projectId = projectId, fileName = fileName, language = language,
    content = content, createdAt = createdAt, updatedAt = updatedAt
)

private fun ImageAnalysisEntity.toBackup(): BackupImageAnalysis = BackupImageAnalysis(
    id = id, projectId = projectId, screenType = screenType, componentsJson = componentsJson,
    colorsJson = colorsJson, layout = layout, statesJson = statesJson,
    assumptionsJson = assumptionsJson, confidence = confidence, createdAt = createdAt
)

private fun ProjectConversationEntity.toBackup(): BackupConversation = BackupConversation(
    id = id, projectId = projectId, title = title, createdAt = createdAt, updatedAt = updatedAt
)

private fun ProjectMessageEntity.toBackup(): BackupMessage = BackupMessage(
    id = id, conversationId = conversationId, role = role, content = content, createdAt = createdAt
)

private fun StoryBookEntity.toBackup(): BackupStoryBook = BackupStoryBook(
    id = id, projectId = projectId, promptId = promptId, title = title,
    sourceName = sourceName, sourceType = sourceType, partCount = partCount,
    createdAt = createdAt, updatedAt = updatedAt
)

private fun StoryBookPartEntity.toBackup(): BackupStoryBookPart = BackupStoryBookPart(
    bookId = bookId, partIndex = partIndex, content = content
)
