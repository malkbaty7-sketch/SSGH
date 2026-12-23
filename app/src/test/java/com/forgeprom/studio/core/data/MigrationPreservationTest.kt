package com.forgeprom.studio.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Device migration contract: start from the complete production v3 schema,
 * migrate to v4, and prove existing rows plus the new book tables work.
 *
 * The DDL mirrors the entities; Room validates the full schema on open, so a
 * missing column/table/index in the migration fails this test rather than a
 * user's upgrade.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MigrationPreservationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun v3DataSurvivesV4BookMigration() {
        val name = "migration-test.db"
        context.deleteDatabase(name)
        createV3(name)
        val db = Room.databaseBuilder(context, ForgepromDatabase::class.java, name)
            .addMigrations(
                ForgepromDatabase.MIGRATION_3_4,
                ForgepromDatabase.MIGRATION_4_5,
                ForgepromDatabase.MIGRATION_5_6
            )
            .build()
        try {
            runBlocking(Dispatchers.IO) {
                assertEquals("قديم", db.projectDao().byId(1)?.name)
                assertEquals(1, db.promptDao().allOnce().size)
                assertEquals(1, db.analysisDao().allOnce().size)
                assertEquals(1, db.activityDao().count())
                assertEquals(1, db.editorFileDao().allOnce().size)
                assertEquals(1, db.imageAnalysisDao().allOnce().size)
                assertEquals(1, db.promptVersionDao().recentOnce(1).size)
                assertEquals(1, db.projectConversationDao().allOnce().size)
                assertEquals(1, db.projectMessageDao().allOnce().size)

                val tables = db.openHelper.writableDatabase.query(
                    "SELECT name FROM sqlite_master WHERE type='table' AND name IN ('story_books','story_book_parts')",
                    emptyArray<Any?>()
                ).use { cursor ->
                    buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
                }
                assertEquals(listOf("story_book_parts", "story_books"), tables.sorted())

                val book = db.storyBookDao().run { insertBook(book()); insertParts(parts()); byId("book-1") }
                assertEquals(1, book?.partCount ?: 0)
                assertEquals(1, db.storyBookDao().partsOnce("book-1").size)
                db.storyBookDao().deleteBook("book-1")
                assertEquals(0, db.storyBookDao().partsOnce("book-1").size)
            }
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    private fun createV3(name: String) {
        val sqlite = context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null)
        sqlite.execSQL("CREATE TABLE projects (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, description TEXT NOT NULL, kind TEXT NOT NULL, tags TEXT NOT NULL, isPinned INTEGER NOT NULL, isArchived INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
        sqlite.execSQL("CREATE TABLE prompts (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, projectId INTEGER NOT NULL, title TEXT NOT NULL, content TEXT NOT NULL, language TEXT NOT NULL, qualityScore INTEGER NOT NULL, goal TEXT NOT NULL, tech TEXT NOT NULL, isImageInspired INTEGER NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
        sqlite.execSQL("CREATE TABLE analyses (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, projectId INTEGER NOT NULL, summary TEXT NOT NULL, intent TEXT NOT NULL, goalsJson TEXT NOT NULL, featuresJson TEXT NOT NULL, requirementsJson TEXT NOT NULL, constraintsJson TEXT NOT NULL, assumptionsJson TEXT NOT NULL, questionsJson TEXT NOT NULL, createdAt INTEGER NOT NULL)")
        sqlite.execSQL("CREATE TABLE activities (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, type TEXT NOT NULL, detail TEXT NOT NULL, at INTEGER NOT NULL)")
        sqlite.execSQL("CREATE TABLE editor_files (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, projectId INTEGER NOT NULL, fileName TEXT NOT NULL, language TEXT NOT NULL, content TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
        sqlite.execSQL("CREATE TABLE image_analyses (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, projectId INTEGER NOT NULL, screenType TEXT NOT NULL, componentsJson TEXT NOT NULL, colorsJson TEXT NOT NULL, layout TEXT NOT NULL, statesJson TEXT NOT NULL, assumptionsJson TEXT NOT NULL, confidence REAL NOT NULL, createdAt INTEGER NOT NULL)")
        sqlite.execSQL("CREATE TABLE prompt_versions (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, promptId INTEGER NOT NULL, title TEXT NOT NULL, content TEXT NOT NULL, createdAt INTEGER NOT NULL)")
        sqlite.execSQL("CREATE TABLE project_conversations (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, projectId INTEGER NOT NULL, title TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, FOREIGN KEY(projectId) REFERENCES projects(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        sqlite.execSQL("CREATE INDEX index_project_conversations_projectId ON project_conversations(projectId)")
        sqlite.execSQL("CREATE TABLE project_messages (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, conversationId INTEGER NOT NULL, role TEXT NOT NULL, content TEXT NOT NULL, createdAt INTEGER NOT NULL, FOREIGN KEY(conversationId) REFERENCES project_conversations(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
        sqlite.execSQL("CREATE INDEX index_project_messages_conversationId_createdAt_id ON project_messages(conversationId, createdAt, id)")
        sqlite.execSQL("INSERT INTO projects(id,name,description,kind,tags,isPinned,isArchived,createdAt,updatedAt) VALUES(1,'قديم','بيانات','prompt','',0,0,1,1)")
        sqlite.execSQL("INSERT INTO prompts(id,projectId,title,content,language,qualityScore,goal,tech,isImageInspired,createdAt,updatedAt) VALUES(1,1,'موجّه','محتوى','ar',100,'','',0,1,1)")
        sqlite.execSQL("INSERT INTO analyses(id,projectId,summary,intent,goalsJson,featuresJson,requirementsJson,constraintsJson,assumptionsJson,questionsJson,createdAt) VALUES(1,1,'ملخص','تطبيق كامل','[]','[]','[]','[]','[]','[]',1)")
        sqlite.execSQL("INSERT INTO activities(id,type,detail,at) VALUES(1,'test','قديم',1)")
        sqlite.execSQL("INSERT INTO editor_files(id,projectId,fileName,language,content,createdAt,updatedAt) VALUES(1,1,'a.md','plaintext','text',1,1)")
        sqlite.execSQL("INSERT INTO image_analyses(id,projectId,screenType,componentsJson,colorsJson,layout,statesJson,assumptionsJson,confidence,createdAt) VALUES(1,1,'شاشة','[]','{}','','[]','[]',0.5,1)")
        sqlite.execSQL("INSERT INTO prompt_versions(id,promptId,title,content,createdAt) VALUES(1,1,'موجّه','قديم',1)")
        sqlite.execSQL("INSERT INTO project_conversations(id,projectId,title,createdAt,updatedAt) VALUES(1,1,'محادثة',1,1)")
        sqlite.execSQL("INSERT INTO project_messages(id,conversationId,role,content,createdAt) VALUES(1,1,'user','رسالة',1)")
        sqlite.version = 3
        sqlite.close()
    }

    private fun book() = StoryBookEntity(
        id = "book-1", projectId = 1, promptId = 1, title = "كتاب",
        sourceName = "book.pdf", sourceType = "pdf", partCount = 1,
        createdAt = 1, updatedAt = 1
    )

    private fun parts() = listOf(StoryBookPartEntity("book-1", 1, "نص الجزء"))
}
