package com.forgeprom.studio.core.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * قاعدة البيانات المحلية — Room، الإصدار 6.
 * v2 أضاف سجل الإصدارات؛ v3 أضاف محادثات المشروع؛ v4 يضيف الكتب وأجزاءها؛
 * v5 يضيف فهارس مفاتيح الربط والترتيب فقط؛ v6 يضيف لوحات الحلقات
 * وبطاقات الشخصيات (إضافي، لا يمس البيانات القائمة).
 */
@Database(
    entities = [
        ProjectEntity::class,
        PromptEntity::class,
        AnalysisEntity::class,
        ActivityEntity::class,
        EditorFileEntity::class,
        ImageAnalysisEntity::class,
        PromptVersionEntity::class,
        ProjectConversationEntity::class,
        ProjectMessageEntity::class,
        StoryBookEntity::class,
        StoryBookPartEntity::class,
        CinematicEpisodeEntity::class,
        CharacterCardEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class ForgepromDatabase : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun promptDao(): PromptDao
    abstract fun analysisDao(): AnalysisDao
    abstract fun activityDao(): ActivityDao
    abstract fun editorFileDao(): EditorFileDao
    abstract fun imageAnalysisDao(): ImageAnalysisDao
    abstract fun promptVersionDao(): PromptVersionDao
    abstract fun projectConversationDao(): ProjectConversationDao
    abstract fun projectMessageDao(): ProjectMessageDao
    abstract fun storyBookDao(): StoryBookDao
    abstract fun cinematicBoardDao(): CinematicBoardDao

    companion object {

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `prompt_versions` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`promptId` INTEGER NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`content` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `project_conversations` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`projectId` INTEGER NOT NULL, `title` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`projectId`) REFERENCES `projects`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_project_conversations_projectId` ON `project_conversations` (`projectId`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `project_messages` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`conversationId` INTEGER NOT NULL, `role` TEXT NOT NULL, " +
                        "`content` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`conversationId`) REFERENCES `project_conversations`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_project_messages_conversationId_createdAt_id` ON `project_messages` (`conversationId`, `createdAt`, `id`)")
            }
        }

        /**
         * v4 adds independent story books. The migration is additive and
         * preserves every project/prompt/conversation row.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                STORY_BOOK_MIGRATION_STATEMENTS.forEach { db.execSQL(it) }
            }
        }

        internal val STORY_BOOK_MIGRATION_STATEMENTS = listOf(
            "CREATE TABLE IF NOT EXISTS `story_books` (" +
                "`id` TEXT NOT NULL, `projectId` INTEGER NOT NULL, " +
                "`promptId` INTEGER NOT NULL, `title` TEXT NOT NULL, " +
                "`sourceName` TEXT NOT NULL, `sourceType` TEXT NOT NULL, " +
                "`partCount` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, " +
                "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE INDEX IF NOT EXISTS `index_story_books_projectId_promptId` ON `story_books` (`projectId`, `promptId`)",
            "CREATE INDEX IF NOT EXISTS `index_story_books_updatedAt` ON `story_books` (`updatedAt`)",
            "CREATE TABLE IF NOT EXISTS `story_book_parts` (" +
                "`bookId` TEXT NOT NULL, `partIndex` INTEGER NOT NULL, " +
                "`content` TEXT NOT NULL, PRIMARY KEY(`bookId`, `partIndex`), " +
                "FOREIGN KEY(`bookId`) REFERENCES `story_books`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE)",
            "CREATE INDEX IF NOT EXISTS `index_story_book_parts_bookId` ON `story_book_parts` (`bookId`)"
        )

        /** v5: فهارس فقط — CREATE INDEX إضافي لا يحذف ولا يعدّل أي صف. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                INDEX_MIGRATION_STATEMENTS.forEach { db.execSQL(it) }
            }
        }

        internal val INDEX_MIGRATION_STATEMENTS = listOf(
            "CREATE INDEX IF NOT EXISTS `index_projects_isArchived_updatedAt` ON `projects` (`isArchived`, `updatedAt`)",
            "CREATE INDEX IF NOT EXISTS `index_prompts_projectId_updatedAt` ON `prompts` (`projectId`, `updatedAt`)",
            "CREATE INDEX IF NOT EXISTS `index_prompts_updatedAt` ON `prompts` (`updatedAt`)",
            "CREATE INDEX IF NOT EXISTS `index_analyses_projectId_createdAt` ON `analyses` (`projectId`, `createdAt`)",
            "CREATE INDEX IF NOT EXISTS `index_activities_at` ON `activities` (`at`)",
            "CREATE INDEX IF NOT EXISTS `index_editor_files_projectId_updatedAt` ON `editor_files` (`projectId`, `updatedAt`)",
            "CREATE INDEX IF NOT EXISTS `index_image_analyses_projectId_createdAt` ON `image_analyses` (`projectId`, `createdAt`)",
            "CREATE INDEX IF NOT EXISTS `index_prompt_versions_promptId_createdAt_id` ON `prompt_versions` (`promptId`, `createdAt`, `id`)"
        )

        /** v6: جدولا لوحات الحلقات وبطاقات الشخصيات — إنشاء إضافي فقط. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                CINEMATIC_BOARD_MIGRATION_STATEMENTS.forEach { db.execSQL(it) }
            }
        }

        internal val CINEMATIC_BOARD_MIGRATION_STATEMENTS = listOf(
            "CREATE TABLE IF NOT EXISTS `cinematic_episodes` (" +
                "`id` TEXT NOT NULL, `title` TEXT NOT NULL, `boardJson` TEXT NOT NULL, " +
                "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE INDEX IF NOT EXISTS `index_cinematic_episodes_updatedAt` " +
                "ON `cinematic_episodes` (`updatedAt`)",
            "CREATE TABLE IF NOT EXISTS `character_cards` (" +
                "`id` TEXT NOT NULL, `name` TEXT NOT NULL, `identityPrompt` TEXT NOT NULL, " +
                "`wardrobe` TEXT NOT NULL, `negativeRules` TEXT NOT NULL, " +
                "`updatedAt` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "CREATE INDEX IF NOT EXISTS `index_character_cards_updatedAt` " +
                "ON `character_cards` (`updatedAt`)"
        )

        fun build(context: Context): ForgepromDatabase =
            Room.databaseBuilder(context, ForgepromDatabase::class.java, "forgeprom.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()
    }
}
