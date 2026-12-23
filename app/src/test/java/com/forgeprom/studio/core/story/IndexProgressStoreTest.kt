package com.forgeprom.studio.core.story

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class IndexProgressStoreTest {

    private fun store(): IndexProgressStore {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("index_progress_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        return IndexProgressStore(prefs, unused = true)
    }

    @Test
    fun progressSurvivesAndMatchesOnlySameTotal() {
        val store = store()
        store.save(IndexProgress("prompt_1", totalParts = 20, uploadedParts = 7, generation = 3, updatedAt = 99))
        val loaded = store.load("prompt_1")
        assertEquals(7, loaded?.uploadedParts)
        assertEquals(3, loaded?.generation)
        assertTrue(loaded!!.matches(20))
        assertFalse(loaded.matches(21))
        assertFalse(loaded.isComplete)
        store.clear("prompt_1")
        assertNull(store.load("prompt_1"))
    }

    @Test
    fun excerptCitationNamesBookChapterAndChunk() {
        val cited = ExcerptCitation.format("ملوك اليمن", chapter = 4, chunk = 2, content = "نص")
        assertTrue(cited.startsWith("المصدر: ملوك اليمن، فصل/جزء 4، مقتطف 2"))
        assertTrue(cited.endsWith("نص"))
        assertTrue(ExcerptCitation.localNotes("نص").contains("ملاحظات القصة المحلية"))
    }
}
