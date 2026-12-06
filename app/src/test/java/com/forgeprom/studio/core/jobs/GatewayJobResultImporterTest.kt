package com.forgeprom.studio.core.jobs

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.forgeprom.studio.core.data.ForgepromDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class GatewayJobResultImporterTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: ForgepromDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, ForgepromDatabase::class.java).build()
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun completedGatewayResultIsCopiedIntoLocalPromptForEditor() = runBlocking(Dispatchers.IO) {
        val id = "7da74cd1-ead8-4a35-85b9-72c1b749d6b3"
        val promptId = GatewayJobResultImporter.saveToEditor(db, id, "نتيجة محفوظة محلياً")
        val project = db.projectDao().allOnce().single()
        val prompt = db.promptDao().allOnce().single()
        assertEquals(project.id, prompt.projectId)
        assertEquals("نتيجة مهمة ${id.take(8)}", project.name)
        assertEquals("نتيجة محفوظة محلياً", prompt.content)
        assertEquals(prompt.id, promptId)
    }

    @Test
    fun rejectsMalformedJobIdOrEmptyResultWithoutCreatingRows() = runBlocking(Dispatchers.IO) {
        assertTrue(runCatching { GatewayJobResultImporter.saveToEditor(db, "bad", "text") }.isFailure)
        assertTrue(runCatching {
            GatewayJobResultImporter.saveToEditor(db, "7da74cd1-ead8-4a35-85b9-72c1b749d6b3", " ")
        }.isFailure)
        assertEquals(0, db.projectDao().count())
    }
}
