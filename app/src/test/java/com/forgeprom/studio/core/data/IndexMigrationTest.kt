package com.forgeprom.studio.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** عقد ترحيل v4→v5: فهارس إضافية فقط، بلا أي مساس بالبيانات. */
class IndexMigrationTest {
    @Test
    fun migrationOnlyCreatesIndexes() {
        val statements = ForgepromDatabase.INDEX_MIGRATION_STATEMENTS
        assertEquals(8, statements.size)
        assertTrue(statements.all { it.startsWith("CREATE INDEX IF NOT EXISTS") })
        val destructive = Regex("^(DROP|DELETE|ALTER|TRUNCATE)\\b", RegexOption.IGNORE_CASE)
        assertTrue(statements.none { destructive.containsMatchIn(it.trimStart()) })
        // أسماء الفهارس تطابق اصطلاح Room للفهارس المعلنة في الكيانات.
        assertTrue(statements.any { it.contains("`index_prompts_projectId_updatedAt`") })
        assertTrue(statements.any { it.contains("`index_prompt_versions_promptId_createdAt_id`") })
        assertEquals(4, ForgepromDatabase.MIGRATION_4_5.startVersion)
        assertEquals(5, ForgepromDatabase.MIGRATION_4_5.endVersion)
    }
}
