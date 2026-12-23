package com.forgeprom.studio.core.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** عقد ترحيل v5→v6: جدولا لوحات الحلقات وبطاقات الشخصيات، إضافي فقط. */
class CinematicBoardMigrationTest {
    @Test
    fun migrationOnlyCreatesNewTablesAndIndexes() {
        val statements = ForgepromDatabase.CINEMATIC_BOARD_MIGRATION_STATEMENTS
        assertEquals(4, statements.size)
        assertTrue(statements.all {
            it.startsWith("CREATE TABLE IF NOT EXISTS") ||
                it.startsWith("CREATE INDEX IF NOT EXISTS")
        })
        val destructive = Regex("^(DROP|DELETE|ALTER|TRUNCATE)\\b", RegexOption.IGNORE_CASE)
        assertTrue(statements.none { destructive.containsMatchIn(it.trimStart()) })
        assertTrue(statements.any { it.contains("`cinematic_episodes`") })
        assertTrue(statements.any { it.contains("`character_cards`") })
        assertTrue(statements.any { it.contains("`index_cinematic_episodes_updatedAt`") })
        assertTrue(statements.any { it.contains("`index_character_cards_updatedAt`") })
        assertEquals(5, ForgepromDatabase.MIGRATION_5_6.startVersion)
        assertEquals(6, ForgepromDatabase.MIGRATION_5_6.endVersion)
    }
}
