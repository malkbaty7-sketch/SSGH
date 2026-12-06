package com.forgeprom.studio.core.data

import android.content.Context
import com.forgeprom.studio.core.jobs.PendingSceneStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Deletes user-authored content on this device, while retaining connection settings and API keys. */
object LocalDataRepository {
    private val contentPreferences = listOf(
        "forgeprom_editor_drafts",
        "forgeprom_continuity",
        "forgeprom_story_bible",
        "forgeprom_custom_templates",
        "forgeprom_provider_metrics",
        "forgeprom_daily_usage"
    )

    suspend fun deleteLocalContent(
        context: Context,
        db: ForgepromDatabase,
        pendingScenes: PendingSceneStore
    ) = withContext(Dispatchers.IO) {
        pendingScenes.clearAll()
        db.clearAllTables()
        contentPreferences.forEach { name ->
            check(context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
                .edit().clear().commit()) { "Could not clear local preference file: $name" }
        }
    }
}
