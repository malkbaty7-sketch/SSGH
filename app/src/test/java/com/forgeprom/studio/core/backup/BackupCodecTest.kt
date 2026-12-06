package com.forgeprom.studio.core.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecTest {

    private fun sample(): BackupDocument = BackupDocument(
        exportedAt = "2026-11-20T10:15:30Z",
        projects = listOf(
            BackupProject(
                id = 7,
                name = "متجر «عربي»",
                description = "وصف بسطر\nجديد و\"اقتباس\"",
                tags = "تصميم, تجارة",
                isPinned = true,
                createdAt = 1_700_000_000_000L,
                updatedAt = 1_700_000_100_000L
            )
        ),
        prompts = listOf(
            BackupPrompt(
                id = 11,
                projectId = 7,
                title = "موجّه المتجر",
                content = "الهدف:\nمتجر إلكتروني\n\n\"قيود\" و\\رموز\\",
                qualityScore = 100,
                createdAt = 1_700_000_050_000L,
                updatedAt = 1_700_000_150_000L
            )
        ),
        promptVersions = listOf(
            BackupPromptVersion(21, 11, "قبل التعديل", "نسخة قديمة من الموجه", 1_700_000_040_000L)
        ),
        analyses = listOf(
            BackupAnalysis(
                id = 3,
                projectId = 7,
                summary = "تحليل مختصر",
                questionsJson = "[\"سؤال واحد\"]",
                createdAt = 1_700_000_060_000L
            )
        ),
        editorFiles = listOf(
            BackupEditorFile(
                id = 2,
                projectId = 7,
                fileName = "notes.md",
                content = "# ملاحظات",
                createdAt = 1_700_000_070_000L,
                updatedAt = 1_700_000_080_000L
            )
        ),
        imageAnalyses = listOf(
            BackupImageAnalysis(
                id = 1,
                projectId = 7,
                screenType = "شاشة رئيسية",
                confidence = 0.75f,
                createdAt = 1_700_000_090_000L
            )
        ),
        conversations = listOf(BackupConversation(12, 7, "تسجيل الدخول", 1_700_000_100_000L, 1_700_000_200_000L)),
        messages = listOf(BackupMessage(14, 12, "user", "أضف تسجيل الدخول مع سياق المتجر", 1_700_000_150_000L)),
        storyBooks = listOf(
            BackupStoryBook(
                id = "book-1", projectId = 7, promptId = 11, title = "رواية",
                sourceName = "novel.epub", sourceType = "epub", partCount = 2,
                createdAt = 1_700_000_100_000L, updatedAt = 1_700_000_200_000L
            )
        ),
        storyBookParts = listOf(
            BackupStoryBookPart("book-1", 1, "الجزء الأول"),
            BackupStoryBookPart("book-1", 2, "الجزء الثاني")
        )
    )

    @Test
    fun `round trip preserves every field and arabic text`() {
        val decoded = BackupDocument.fromJson(sample().toJson())
        assertEquals(sample(), decoded)
    }

    @Test
    fun `empty document round trips`() {
        val empty = BackupDocument(exportedAt = "2026-11-20T10:15:30Z")
        assertTrue(empty.isEmpty)
        assertEquals(empty, BackupDocument.fromJson(empty.toJson()))
    }

    @Test
    fun `simple json handles nested values and escapes`() {
        val value = mapOf(
            "text" to "سطر\n\"مقتبس\"\\",
            "list" to listOf(1L, 2.5, true, null, "نص"),
            "nested" to mapOf("ok" to false)
        )
        val decoded = SimpleJson.parse(SimpleJson.stringify(value)) as Map<*, *>
        assertEquals("سطر\n\"مقتبس\"\\", decoded["text"])
        assertEquals(listOf(1L, 2.5, true, null, "نص"), decoded["list"])
        assertEquals(mapOf("ok" to false), decoded["nested"])
    }

    @Test
    fun `rejects files from another app`() {
        val notBackup = SimpleJson.stringify(mapOf("format" to "other", "version" to 1))
        assertTrue(runCatching { BackupDocument.fromJson(notBackup) }.isFailure)
    }

    @Test
    fun `v2 documents remain readable without books`() {
        val v2 = SimpleJson.stringify(
            mapOf(
                "format" to BackupRules.FORMAT,
                "version" to 2,
                "exportedAt" to "now",
                "projects" to listOf(mapOf("id" to 1L, "name" to "قديم")),
                "messages" to emptyList<Any>()
            )
        )
        val decoded = BackupDocument.fromJson(v2)
        assertEquals("قديم", decoded.projects.single().name)
        assertTrue(decoded.storyBooks.isEmpty())
    }

    @Test
    fun `rejects unsupported versions`() {
        val future = SimpleJson.stringify(
            mapOf("format" to BackupRules.FORMAT, "version" to 99, "projects" to emptyList<Any>())
        )
        assertTrue(runCatching { BackupDocument.fromJson(future) }.isFailure)
    }

    @Test
    fun `rejects oversized text fields`() {
        val huge = sample().copy(
            projects = listOf(sample().projects.first().copy(name = "ا".repeat(BackupRules.MAX_NAME_CHARS + 1)))
        )
        assertTrue(runCatching { BackupDocument.fromJson(huge.toJson()) }.isFailure)
    }

    @Test
    fun `v1 documents remain readable and v3 books have bounded fields`() {
        val v1 = SimpleJson.stringify(
            mapOf("format" to BackupRules.FORMAT, "version" to 1, "exportedAt" to "now")
        )
        assertTrue(BackupDocument.fromJson(v1).storyBooks.isEmpty())
        assertTrue(BackupDocument.fromJson(v1).storyBookParts.isEmpty())
        val invalid = sample().copy(
            storyBookParts = listOf(BackupStoryBookPart("book-1", 1, "x".repeat(BackupRules.MAX_BOOK_PART_CHARS + 1)))
        )
        assertTrue(runCatching { BackupDocument.fromJson(invalid.toJson()) }.isFailure)
        val orphanPart = sample().copy(
            storyBookParts = listOf(BackupStoryBookPart("missing-book", 1, "text"))
        )
        assertEquals(1, BackupDocument.fromJson(orphanPart.toJson()).storyBookParts.size)
    }

    @Test
    fun `rejects duplicate book ids and part keys`() {
        val duplicateBooks = sample().copy(
            storyBooks = sample().storyBooks + sample().storyBooks.first()
        )
        assertTrue(runCatching { BackupDocument.fromJson(duplicateBooks.toJson()) }.isFailure)
        val duplicateParts = sample().copy(
            storyBookParts = sample().storyBookParts + sample().storyBookParts.first()
        )
        assertTrue(runCatching { BackupDocument.fromJson(duplicateParts.toJson()) }.isFailure)
    }

    @Test
    fun `rejects duplicate primary row ids before restore planning`() {
        val duplicateProjects = sample().copy(projects = sample().projects + sample().projects.first())
        val duplicatePrompts = sample().copy(prompts = sample().prompts + sample().prompts.first())
        val duplicateConversations = sample().copy(conversations = sample().conversations + sample().conversations.first())
        assertTrue(runCatching { BackupDocument.fromJson(duplicateProjects.toJson()) }.isFailure)
        assertTrue(runCatching { BackupDocument.fromJson(duplicatePrompts.toJson()) }.isFailure)
        assertTrue(runCatching { BackupDocument.fromJson(duplicateConversations.toJson()) }.isFailure)
    }

    @Test
    fun `missing arrays decode as empty`() {
        val minimal = SimpleJson.stringify(
            mapOf("format" to BackupRules.FORMAT, "version" to 1, "exportedAt" to "now")
        )
        val decoded = BackupDocument.fromJson(minimal)
        assertFalse(decoded.projects.isNotEmpty())
        assertTrue(decoded.isEmpty)
    }
}
