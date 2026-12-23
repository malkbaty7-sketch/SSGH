package com.forgeprom.studio.core.backup

import com.forgeprom.studio.core.editor.DraftRecovery
import com.forgeprom.studio.core.editor.DraftRecoveryDecision
import com.forgeprom.studio.core.editor.EditorDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** تعميق 2: بصمة نسخة ورفض عبث، معاينة يتامى، قرار استعادة مسودة. */
class Deepening2BackupTest {

    private fun sample() = BackupDocument(
        exportedAt = "2026-12-23T00:00:00Z",
        projects = listOf(BackupProject(id = 1, name = "مشروع سد مأرب")),
        prompts = listOf(
            BackupPrompt(id = 2, projectId = 1, title = "موجّه", content = "محتوى أصلي")
        ),
        imageAnalyses = listOf(
            BackupImageAnalysis(id = 3, projectId = 1, screenType = "home", confidence = 0.85f)
        )
    )

    @Test
    fun `checksum round trips and tampering is rejected`() {
        val json = sample().toJson()
        assertTrue(json.contains("\"checksum\""))
        assertEquals(sample().projects, BackupDocument.fromJson(json).projects)
        val tampered = json.replace("محتوى أصلي", "محتوى معبوث")
        assertTrue(runCatching { BackupDocument.fromJson(tampered) }.isFailure)
    }

    @Test
    fun `legacy backup without checksum still reads`() {
        val legacy = """
            {"format":"forgeprom.backup","version":1,"exportedAt":"2026-01-01",
             "projects":[{"id":1,"name":"قديم"}]}
        """.trimIndent()
        assertEquals("قديم", BackupDocument.fromJson(legacy).projects.single().name)
    }

    @Test
    fun `preview reports orphans and bad roles`() {
        val document = sample().copy(
            prompts = sample().prompts + BackupPrompt(
                id = 9, projectId = 404, title = "يتيم", content = "x"
            ),
            messages = listOf(BackupMessage(id = 1, conversationId = 404, role = "root", content = "x"))
        )
        val preview = BackupIntegrity.preview(document)
        assertEquals(1, preview.projects)
        assertTrue(preview.problemsAr.any { it.contains("بلا مشروع") })
        assertTrue(preview.problemsAr.any { it.contains("دور غير معروف") })
        assertTrue(BackupIntegrity.preview(sample()).isClean)
    }

    @Test
    fun `draft recovery decisions`() {
        val now = 1_000_000_000_000L
        assertEquals(
            DraftRecoveryDecision.NONE,
            DraftRecovery.plan(null, "t", "c", now, now).decision
        )
        assertEquals(
            DraftRecoveryDecision.IDENTICAL_TO_SAVED,
            DraftRecovery.plan(EditorDraft("t", "c", now), "t", "c", now, now).decision
        )
        assertEquals(
            DraftRecoveryDecision.OFFER_RESTORE,
            DraftRecovery.plan(EditorDraft("t", "جديد", now), "t", "قديم", now - 1000, now).decision
        )
        assertEquals(
            DraftRecoveryDecision.OLDER_THAN_SAVED,
            DraftRecovery.plan(EditorDraft("t", "جديد", now - 5000), "t", "قديم", now, now).decision
        )
        assertEquals(
            DraftRecoveryDecision.OFFER_RESTORE_STALE,
            DraftRecovery.plan(
                EditorDraft("t", "جديد", now - DraftRecovery.STALE_AFTER_MS - 1),
                "t", "قديم", 0, now
            ).decision
        )
    }
}
