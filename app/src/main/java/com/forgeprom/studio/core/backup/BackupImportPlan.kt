package com.forgeprom.studio.core.backup

import com.forgeprom.studio.core.data.AnalysisEntity
import com.forgeprom.studio.core.data.EditorFileEntity
import com.forgeprom.studio.core.data.ImageAnalysisEntity
import com.forgeprom.studio.core.data.ProjectConversationEntity
import com.forgeprom.studio.core.data.ProjectEntity
import com.forgeprom.studio.core.data.ProjectMessageEntity
import com.forgeprom.studio.core.data.PromptEntity
import com.forgeprom.studio.core.data.PromptVersionEntity
import com.forgeprom.studio.core.data.CharacterCardEntity
import com.forgeprom.studio.core.data.CinematicEpisodeEntity
import com.forgeprom.studio.core.data.StoryBookEntity
import com.forgeprom.studio.core.data.StoryBookPartEntity

/**
 * Pure restore planning. Room execution stays in [BackupRepository], while
 * skip/remap decisions are testable without Android or SQLite.
 */
data class BackupImportPlan(
    val projectsToInsert: List<ProjectEntity>,
    val promptsToInsert: List<PromptEntity>,
    val promptVersionsToInsert: List<PromptVersionEntity>,
    val analysesToInsert: List<AnalysisEntity>,
    val editorFilesToInsert: List<EditorFileEntity>,
    val imageAnalysesToInsert: List<ImageAnalysisEntity>,
    val conversationsToInsert: List<ProjectConversationEntity>,
    val messagesToInsert: List<ProjectMessageEntity>,
    val booksToInsert: List<StoryBookEntity>,
    val partsToInsert: List<StoryBookPartEntity>,
    val episodesToInsert: List<CinematicEpisodeEntity> = emptyList(),
    val charactersToInsert: List<CharacterCardEntity> = emptyList(),
    val episodesSkipped: Int = 0,
    val charactersSkipped: Int = 0,
    val skippedProjectIds: Set<Long>,
    val projectsSkipped: Int,
    val booksSkipped: Int
) {
    val attachmentsToInsert: Int get() =
        analysesToInsert.size + editorFilesToInsert.size + imageAnalysesToInsert.size +
            conversationsToInsert.size + messagesToInsert.size

    companion object {
        fun from(
            document: BackupDocument,
            existingBook: (String) -> Boolean = { false },
            existingEpisode: (String) -> Boolean = { false },
            existingCharacter: (String) -> Boolean = { false },
            existingProject: (BackupProject) -> Long?
        ): BackupImportPlan {
            val projectIdMap = linkedMapOf<Long, Long>()
            val skippedProjectIds = linkedSetOf<Long>()
            val projects = mutableListOf<ProjectEntity>()
            var projectsSkipped = 0

            for (project in document.projects) {
                val match = existingProject(project)
                if (match != null) {
                    skippedProjectIds += project.id
                    projectsSkipped++
                    continue
                }
                val newId = project.id
                projectIdMap[project.id] = newId
                projects += ProjectEntity(
                    id = newId,
                    name = project.name,
                    description = project.description,
                    kind = project.kind,
                    tags = project.tags,
                    isPinned = project.isPinned,
                    isArchived = project.isArchived,
                    createdAt = project.createdAt,
                    updatedAt = project.updatedAt
                )
            }

            val promptIdMap = linkedMapOf<Long, Long>()
            val prompts = mutableListOf<PromptEntity>()
            for (prompt in document.prompts) {
                if (prompt.projectId in skippedProjectIds) continue
                val projectId = projectIdMap[prompt.projectId] ?: continue
                val newId = prompt.id
                promptIdMap[prompt.id] = newId
                prompts += PromptEntity(
                    id = newId,
                    projectId = projectId,
                    title = prompt.title,
                    content = prompt.content,
                    language = prompt.language,
                    qualityScore = prompt.qualityScore,
                    goal = prompt.goal,
                    tech = prompt.tech,
                    isImageInspired = prompt.isImageInspired,
                    createdAt = prompt.createdAt,
                    updatedAt = prompt.updatedAt
                )
            }

            val promptVersions = document.promptVersions
                .groupBy { it.promptId }
                .values
                .flatMap { versions -> versions.sortedByDescending { it.createdAt }.take(20) }
                .mapNotNull { version ->
                    val promptId = promptIdMap[version.promptId] ?: return@mapNotNull null
                    PromptVersionEntity(
                        id = 0,
                        promptId = promptId,
                        title = version.title,
                        content = version.content,
                        createdAt = version.createdAt
                    )
                }

            val analyses = mutableListOf<AnalysisEntity>()
            val files = mutableListOf<EditorFileEntity>()
            val images = mutableListOf<ImageAnalysisEntity>()
            val conversations = mutableListOf<ProjectConversationEntity>()
            val messages = mutableListOf<ProjectMessageEntity>()
            val conversationIdMap = linkedMapOf<Long, Long>()

            for (analysis in document.analyses) {
                if (analysis.projectId in skippedProjectIds) continue
                val projectId = projectIdMap[analysis.projectId] ?: continue
                analyses += AnalysisEntity(
                    projectId = projectId,
                    summary = analysis.summary,
                    intent = analysis.intent,
                    goalsJson = analysis.goalsJson,
                    featuresJson = analysis.featuresJson,
                    requirementsJson = analysis.requirementsJson,
                    constraintsJson = analysis.constraintsJson,
                    assumptionsJson = analysis.assumptionsJson,
                    questionsJson = analysis.questionsJson,
                    createdAt = analysis.createdAt
                )
            }
            for (file in document.editorFiles) {
                if (file.projectId in skippedProjectIds) continue
                val projectId = projectIdMap[file.projectId] ?: continue
                files += EditorFileEntity(
                    projectId = projectId,
                    fileName = file.fileName,
                    language = file.language,
                    content = file.content,
                    createdAt = file.createdAt,
                    updatedAt = file.updatedAt
                )
            }
            for (image in document.imageAnalyses) {
                if (image.projectId in skippedProjectIds) continue
                val projectId = projectIdMap[image.projectId] ?: continue
                images += ImageAnalysisEntity(
                    projectId = projectId,
                    screenType = image.screenType,
                    componentsJson = image.componentsJson,
                    colorsJson = image.colorsJson,
                    layout = image.layout,
                    statesJson = image.statesJson,
                    assumptionsJson = image.assumptionsJson,
                    confidence = image.confidence,
                    createdAt = image.createdAt
                )
            }
            for (conversation in document.conversations) {
                if (conversation.projectId in skippedProjectIds) continue
                val projectId = projectIdMap[conversation.projectId] ?: continue
                val newId = conversation.id
                conversationIdMap[conversation.id] = newId
                conversations += ProjectConversationEntity(
                    id = newId,
                    projectId = projectId,
                    title = conversation.title,
                    createdAt = conversation.createdAt,
                    updatedAt = conversation.updatedAt
                )
            }
            for (message in document.messages) {
                val conversationId = conversationIdMap[message.conversationId] ?: continue
                if (message.role !in setOf("user", "assistant")) continue
                messages += ProjectMessageEntity(
                    conversationId = conversationId,
                    role = message.role,
                    content = message.content,
                    createdAt = message.createdAt
                )
            }

            val books = mutableListOf<StoryBookEntity>()
            val parts = mutableListOf<StoryBookPartEntity>()
            var booksSkipped = 0
            val partsByBook = document.storyBookParts.groupBy { it.bookId }
            for (book in document.storyBooks) {
                if (book.projectId in skippedProjectIds) continue
                val projectId = if (book.projectId == 0L) 0L else projectIdMap[book.projectId] ?: continue
                if (existingBook(book.id)) {
                    booksSkipped++
                    continue
                }
                val promptId = if (book.promptId == 0L) 0L else promptIdMap[book.promptId] ?: 0L
                books += StoryBookEntity(
                    id = book.id,
                    projectId = projectId,
                    promptId = promptId,
                    title = book.title,
                    sourceName = book.sourceName,
                    sourceType = book.sourceType,
                    partCount = partsByBook[book.id]?.size ?: 0,
                    createdAt = book.createdAt,
                    updatedAt = book.updatedAt
                )
                partsByBook[book.id].orEmpty().forEach { part ->
                    parts += StoryBookPartEntity(book.id, part.partIndex, part.content)
                }
            }

            val episodes = mutableListOf<CinematicEpisodeEntity>()
            var episodesSkipped = 0
            for (episode in document.episodes) {
                if (existingEpisode(episode.id)) {
                    episodesSkipped++
                    continue
                }
                episodes += CinematicEpisodeEntity(
                    id = episode.id,
                    title = episode.title,
                    boardJson = episode.boardJson,
                    updatedAt = episode.updatedAt
                )
            }
            val characters = mutableListOf<CharacterCardEntity>()
            var charactersSkipped = 0
            for (character in document.characters) {
                if (existingCharacter(character.id)) {
                    charactersSkipped++
                    continue
                }
                characters += CharacterCardEntity(
                    id = character.id,
                    name = character.name,
                    identityPrompt = character.identityPrompt,
                    wardrobe = character.wardrobe,
                    negativeRules = character.negativeRules,
                    updatedAt = character.updatedAt
                )
            }

            return BackupImportPlan(
                projectsToInsert = projects,
                promptsToInsert = prompts,
                promptVersionsToInsert = promptVersions,
                analysesToInsert = analyses,
                editorFilesToInsert = files,
                imageAnalysesToInsert = images,
                conversationsToInsert = conversations,
                messagesToInsert = messages,
                booksToInsert = books,
                partsToInsert = parts,
                episodesToInsert = episodes,
                charactersToInsert = characters,
                episodesSkipped = episodesSkipped,
                charactersSkipped = charactersSkipped,
                skippedProjectIds = skippedProjectIds,
                projectsSkipped = projectsSkipped,
                booksSkipped = booksSkipped
            )
        }
    }
}
