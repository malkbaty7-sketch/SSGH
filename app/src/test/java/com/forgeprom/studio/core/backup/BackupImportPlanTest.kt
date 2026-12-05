package com.forgeprom.studio.core.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupImportPlanTest {

    private fun project(id: Long, name: String = "مشروع") = BackupProject(
        id = id, name = name, createdAt = 1_700_000_000_000L, updatedAt = 1_700_000_000_000L
    )

    private fun prompt(id: Long, projectId: Long) = BackupPrompt(
        id = id, projectId = projectId, title = "موجّه", content = "محتوى"
    )

    @Test
    fun `existing project skips every child and its book`() {
        val document = BackupDocument(
            exportedAt = "now",
            projects = listOf(project(7)),
            prompts = listOf(prompt(11, 7)),
            promptVersions = listOf(BackupPromptVersion(21, 11, "قديم", "نص قديم")),
            analyses = listOf(BackupAnalysis(id = 1, projectId = 7, summary = "ملخص")),
            editorFiles = listOf(BackupEditorFile(id = 1, projectId = 7, fileName = "a.md")),
            imageAnalyses = listOf(BackupImageAnalysis(id = 1, projectId = 7, screenType = "شاشة")),
            conversations = listOf(BackupConversation(id = 1, projectId = 7, title = "محادثة")),
            messages = listOf(BackupMessage(id = 1, conversationId = 1, role = "user", content = "رسالة")),
            storyBooks = listOf(BackupStoryBook(id = "book-1", projectId = 7, title = "كتاب")),
            storyBookParts = listOf(BackupStoryBookPart("book-1", 1, "نص"))
        )
        val plan = BackupImportPlan.from(document) {
            if (it.name == "مشروع" && it.createdAt == 1_700_000_000_000L) 1L else null
        }
        assertTrue(plan.projectsToInsert.isEmpty())
        assertEquals(setOf(7L), plan.skippedProjectIds)
        assertTrue(plan.promptsToInsert.isEmpty())
        assertTrue(plan.promptVersionsToInsert.isEmpty())
        assertEquals(0, plan.attachmentsToInsert)
        assertTrue(plan.booksToInsert.isEmpty())
        assertEquals(0, plan.partsToInsert.size)
    }

    @Test
    fun `new project remaps prompt ids for prompt-owned books`() {
        val document = BackupDocument(
            exportedAt = "now",
            projects = listOf(project(7)),
            prompts = listOf(prompt(11, 7)),
            storyBooks = listOf(BackupStoryBook(id = "book-1", projectId = 7, promptId = 11, title = "كتاب"))
        )
        val plan = BackupImportPlan.from(document) { null }
        assertEquals(1, plan.projectsToInsert.size)
        assertEquals(1, plan.promptsToInsert.size)
        assertEquals(1, plan.booksToInsert.size)
        assertEquals(7L, plan.booksToInsert.single().projectId)
        assertEquals(11L, plan.booksToInsert.single().promptId)
        assertEquals(7L, plan.projectsToInsert.single().id)
        assertEquals(11L, plan.promptsToInsert.single().id)
        assertEquals(7L, plan.promptsToInsert.single().projectId)
    }

    @Test
    fun `prompt versions follow remapped prompt and are capped to twenty latest`() {
        val document = BackupDocument(
            exportedAt = "now",
            projects = listOf(project(7)),
            prompts = listOf(prompt(11, 7)),
            promptVersions = (1..25).map { index ->
                BackupPromptVersion(index.toLong(), 11, "v$index", "content$index", index.toLong())
            }
        )
        val plan = BackupImportPlan.from(document) { null }
        assertEquals(20, plan.promptVersionsToInsert.size)
        assertTrue(plan.promptVersionsToInsert.all { it.promptId == 11L && it.id == 0L })
        assertEquals(25L, plan.promptVersionsToInsert.maxOf { it.createdAt })
        assertEquals(6L, plan.promptVersionsToInsert.minOf { it.createdAt })
    }

    @Test
    fun `independent books survive without projects and orphan parts are ignored`() {
        val document = BackupDocument(
            exportedAt = "now",
            storyBooks = listOf(BackupStoryBook(id = "book-1", title = "كتاب حر") ),
            storyBookParts = listOf(
                BackupStoryBookPart("book-1", 1, "أ"),
                BackupStoryBookPart("missing", 1, "ب")
            )
        )
        val plan = BackupImportPlan.from(document) { null }
        assertEquals(1, plan.booksToInsert.size)
        assertEquals(1, plan.partsToInsert.size)
        assertEquals("book-1", plan.partsToInsert.single().bookId)
    }

    @Test
    fun `existing book is skipped without duplicate parts`() {
        val document = BackupDocument(
            exportedAt = "now",
            storyBooks = listOf(BackupStoryBook(id = "book-1", title = "كتاب") ),
            storyBookParts = listOf(BackupStoryBookPart("book-1", 1, "أ"))
        )
        val plan = BackupImportPlan.from(document, existingBook = { it == "book-1" }) { null }
        assertTrue(plan.booksToInsert.isEmpty())
        assertTrue(plan.partsToInsert.isEmpty())
        assertEquals(1, plan.booksSkipped)
    }

    @Test
    fun `book part count reflects decoded parts`() {
        val document = BackupDocument(
            exportedAt = "now",
            storyBooks = listOf(BackupStoryBook(id = "book-1", title = "كتاب", partCount = 99) ),
            storyBookParts = listOf(
                BackupStoryBookPart("book-1", 1, "أ"),
                BackupStoryBookPart("book-1", 2, "ب")
            )
        )
        val plan = BackupImportPlan.from(document) { null }
        assertEquals(2, plan.booksToInsert.single().partCount)
    }
}
