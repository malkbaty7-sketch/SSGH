package com.forgeprom.studio.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.forgeprom.studio.core.jobs.PendingSceneStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class LocalDataRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: ForgepromDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, ForgepromDatabase::class.java).build()
    }

    @After
    fun tearDown() {
        db.close()
        context.getSharedPreferences("forgeprom_editor_drafts", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("forgeprom_provider_hub", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun deletesContentAndDraftPreferencesButKeepsProviderConnections() = runBlocking(Dispatchers.IO) {
        db.projectDao().insert(ProjectEntity(name = "مشروع محلي", createdAt = 1, updatedAt = 1))
        context.getSharedPreferences("forgeprom_editor_drafts", Context.MODE_PRIVATE)
            .edit().putString("prompt_1", "مسودة").commit()
        context.getSharedPreferences("forgeprom_provider_hub", Context.MODE_PRIVATE)
            .edit().putString("selected", "provider-a").commit()

        LocalDataRepository.deleteLocalContent(context, db, PendingSceneStore(context))

        assertEquals(0, db.projectDao().count())
        assertFalse(context.getSharedPreferences("forgeprom_editor_drafts", Context.MODE_PRIVATE).contains("prompt_1"))
        assertTrue(context.getSharedPreferences("forgeprom_provider_hub", Context.MODE_PRIVATE).contains("selected"))
    }
}
