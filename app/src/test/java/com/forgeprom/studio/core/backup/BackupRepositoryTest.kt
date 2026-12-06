package com.forgeprom.studio.core.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.forgeprom.studio.core.data.AnalysisEntity
import com.forgeprom.studio.core.data.EditorFileEntity
import com.forgeprom.studio.core.data.ForgepromDatabase
import com.forgeprom.studio.core.data.ImageAnalysisEntity
import com.forgeprom.studio.core.data.ProjectConversationEntity
import com.forgeprom.studio.core.data.ProjectEntity
import com.forgeprom.studio.core.data.ProjectMessageEntity
import com.forgeprom.studio.core.data.PromptEntity
import com.forgeprom.studio.core.data.PromptVersionEntity
import com.forgeprom.studio.core.data.StoryBookEntity
import com.forgeprom.studio.core.data.StoryBookPartEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BackupRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var source: ForgepromDatabase
    private lateinit var target: ForgepromDatabase

    @Before
    fun setUp() {
        source = Room.inMemoryDatabaseBuilder(context, ForgepromDatabase::class.java).build()
        target = Room.inMemoryDatabaseBuilder(context, ForgepromDatabase::class.java).build()
    }

    @After
    fun tearDown() {
        source.close()
        target.close()
    }

    @Test
    fun malformedBackupIsRejectedBeforeAnyDatabaseChanges() = runBlocking(Dispatchers.IO) {
        target.projectDao().insert(ProjectEntity(name = "محفوظ", createdAt = 1, updatedAt = 1))
        val malformed = BackupDocument(
            exportedAt = "now",
            projects = listOf(BackupProject(id = 7, name = "مكرر"), BackupProject(id = 7, name = "مكرر آخر"))
        ).toJson()
        assertEquals(1, target.projectDao().count())
        try {
            BackupRepository(target).restoreJson(malformed)
            throw AssertionError("Malformed backup should be rejected")
        } catch (_: IllegalArgumentException) {
            // Expected: parse validation precedes the Room restore transaction.
        }
        assertEquals("محفوظ", target.projectDao().allOnce().single().name)
    }

    @Test
    fun restorePreviewCountsIdsThatWillBeSafelyRemapped() = runBlocking(Dispatchers.IO) {
        target.projectDao().insert(ProjectEntity(name = "مشروع قائم", createdAt = 10, updatedAt = 10))
        target.projectDao().insert(ProjectEntity(name = "مشروع مستورد", createdAt = 30, updatedAt = 30))
        val json = BackupDocument(
            exportedAt = "now",
            projects = listOf(BackupProject(id = 1, name = "مشروع مستورد", createdAt = 20))
        ).toJson()
        val preview = BackupRepository(target).previewRestore(BackupDocument.fromJson(json), json)
        assertEquals(1, preview.projectsToAdd)
        assertEquals(1, preview.rowIdsRemapped)
        assertEquals(1, preview.projectNameConflicts)
        assertEquals(0, preview.projectsSkipped)
    }

    @Test
    fun exportAndRestoreRoundTripsBooksAndRemapsProjectAndPromptIds() = runBlocking(Dispatchers.IO) {
        val projectId = source.projectDao().insert(
            ProjectEntity(name = "مشروع", description = "وصف", createdAt = 10, updatedAt = 20)
        )
        val promptId = source.promptDao().insert(
            PromptEntity(projectId = projectId, title = "موجّه", content = "محتوى", createdAt = 11, updatedAt = 21)
        )
        source.promptVersionDao().insert(
            PromptVersionEntity(promptId = promptId, title = "نسخة سابقة", content = "محتوى سابق", createdAt = 9)
        )
        val conversationId = source.projectConversationDao().insert(
            ProjectConversationEntity(projectId = projectId, title = "محادثة", createdAt = 12, updatedAt = 22)
        )
        source.projectMessageDao().insert(
            ProjectMessageEntity(conversationId = conversationId, role = "user", content = "رسالة", createdAt = 13)
        )
        source.analysisDao().insert(
            AnalysisEntity(projectId = projectId, summary = "ملخص", intent = "تطبيق كامل", createdAt = 14)
        )
        source.editorFileDao().insert(
            EditorFileEntity(projectId = projectId, fileName = "a.md", content = "نص", createdAt = 15, updatedAt = 16)
        )
        source.imageAnalysisDao().insert(
            ImageAnalysisEntity(projectId = projectId, screenType = "شاشة", createdAt = 17)
        )
        source.storyBookDao().insertBook(
            StoryBookEntity(
                id = "book-1", projectId = projectId, promptId = promptId, title = "كتاب",
                sourceName = "book.pdf", sourceType = "pdf", partCount = 1, createdAt = 18, updatedAt = 19
            )
        )
        source.storyBookDao().insertParts(listOf(StoryBookPartEntity("book-1", 1, "جزء")))
        source.storyBookDao().insertBook(
            StoryBookEntity(id = "free", title = "كتاب حر", partCount = 1, createdAt = 20, updatedAt = 21)
        )
        source.storyBookDao().insertParts(listOf(StoryBookPartEntity("free", 1, "حر")))

        val json = BackupRepository(source).exportJson(exportedAt = "now")
        val targetRepository = BackupRepository(target)
        val preview = targetRepository.previewRestore(BackupDocument.fromJson(json), json)
        assertEquals(1, preview.projectsToAdd)
        assertEquals(1, preview.promptsToAdd)
        assertEquals(1, preview.promptVersionsToAdd)
        assertEquals(2, preview.booksToAdd)
        assertEquals(0, preview.projectsSkipped)
        val report = targetRepository.restoreJson(json)

        assertEquals(1, report.projectsRestored)
        assertEquals(1, report.promptsRestored)
        assertEquals(1, report.promptVersionsRestored)
        assertEquals(5, report.attachmentsRestored)
        assertEquals(2, report.booksRestored)
        assertEquals(0, report.projectsSkipped)

        val restoredProject = target.projectDao().allOnce().single()
        val restoredPrompt = target.promptDao().allOnce().single()
        assertEquals(restoredProject.id, restoredPrompt.projectId)
        val restoredVersion = target.promptVersionDao().recentOnce(restoredPrompt.id).single()
        assertEquals(restoredPrompt.id, restoredVersion.promptId)
        assertEquals("نسخة سابقة", restoredVersion.title)
        assertEquals(1, target.analysisDao().allOnce().size)
        assertEquals(1, target.editorFileDao().allOnce().size)
        assertEquals(1, target.imageAnalysisDao().allOnce().size)
        assertEquals(1, target.projectConversationDao().allOnce().size)
        assertEquals(1, target.projectMessageDao().allOnce().size)
        assertEquals(restoredProject.id, target.projectConversationDao().allOnce().single().projectId)
        assertEquals(
            target.projectConversationDao().allOnce().single().id,
            target.projectMessageDao().allOnce().single().conversationId
        )

        val book = target.storyBookDao().byId("book-1")!!
        assertEquals(restoredProject.id, book.projectId)
        assertEquals(restoredPrompt.id, book.promptId)
        assertEquals(1, book.partCount)
        assertEquals("جزء", target.storyBookDao().partsOnce("book-1").single().content)
        assertEquals(0L, target.storyBookDao().byId("free")!!.projectId)
        assertEquals("حر", target.storyBookDao().partsOnce("free").single().content)
    }

    @Test
    fun repeatedRestoreSkipsExistingProjectChildrenAndBooks() = runBlocking(Dispatchers.IO) {
        val projectId = source.projectDao().insert(
            ProjectEntity(name = "موجود", createdAt = 100, updatedAt = 100)
        )
        val promptId = source.promptDao().insert(
            PromptEntity(projectId = projectId, title = "موجّه", content = "محتوى", createdAt = 101, updatedAt = 101)
        )
        source.analysisDao().insert(
            AnalysisEntity(projectId = projectId, summary = "ملخص", intent = "", createdAt = 102)
        )
        source.projectConversationDao().insert(
            ProjectConversationEntity(projectId = projectId, title = "محادثة", createdAt = 103, updatedAt = 103)
        )
        source.storyBookDao().insertBook(
            StoryBookEntity(id = "book-1", projectId = projectId, promptId = promptId, title = "كتاب", partCount = 1)
        )
        source.storyBookDao().insertParts(listOf(StoryBookPartEntity("book-1", 1, "جزء")))
        source.storyBookDao().insertBook(
            StoryBookEntity(id = "free", title = "كتاب حر", partCount = 1)
        )
        source.storyBookDao().insertParts(listOf(StoryBookPartEntity("free", 1, "حر")))

        val json = BackupRepository(source).exportJson(exportedAt = "now")
        val targetProjectId = target.projectDao().insert(
            ProjectEntity(name = "موجود", createdAt = 100, updatedAt = 100)
        )
        target.promptDao().insert(
            PromptEntity(projectId = targetProjectId, title = "قديم", content = "قديم")
        )
        target.storyBookDao().insertBook(
            StoryBookEntity(id = "free", title = "كتاب حر قديم", partCount = 1)
        )
        target.storyBookDao().insertParts(listOf(StoryBookPartEntity("free", 1, "قديم")))

        val report = BackupRepository(target).restoreJson(json)

        assertEquals(1, report.projectsSkipped)
        assertEquals(0, report.projectsRestored)
        assertEquals(0, report.promptsRestored)
        assertEquals(0, report.attachmentsRestored)
        assertEquals(1, report.booksSkipped)
        assertEquals(0, report.booksRestored)
        assertEquals(1, target.projectDao().count())
        assertEquals(1, target.promptDao().count())
        assertEquals(0, target.analysisDao().allOnce().size)
        assertEquals(0, target.projectConversationDao().allOnce().size)
        assertNull(target.storyBookDao().byId("book-1"))
        assertEquals("كتاب حر قديم", target.storyBookDao().byId("free")!!.title)
        assertEquals("قديم", target.storyBookDao().partsOnce("free").single().content)
    }

    @Test
    fun restoresIndependentBooksEvenWhenAProjectIsSkipped() = runBlocking(Dispatchers.IO) {
        source.projectDao().insert(ProjectEntity(name = "موجود", createdAt = 5, updatedAt = 5))
        source.storyBookDao().insertBook(
            StoryBookEntity(id = "free", title = "كتاب حر", partCount = 1)
        )
        source.storyBookDao().insertParts(listOf(StoryBookPartEntity("free", 1, "حر")))
        val json = BackupRepository(source).exportJson(exportedAt = "now")
        target.projectDao().insert(ProjectEntity(name = "موجود", createdAt = 5, updatedAt = 5))

        val report = BackupRepository(target).restoreJson(json)

        assertEquals(1, report.projectsSkipped)
        assertEquals(1, report.booksRestored)
        assertEquals("كتاب حر", target.storyBookDao().byId("free")!!.title)
        assertEquals(1, target.storyBookDao().partCount())
    }
}
