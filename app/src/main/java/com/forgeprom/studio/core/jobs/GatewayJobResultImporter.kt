package com.forgeprom.studio.core.jobs

import androidx.room.withTransaction
import com.forgeprom.studio.core.data.ForgepromDatabase
import com.forgeprom.studio.core.data.ProjectEntity
import com.forgeprom.studio.core.data.PromptEntity

/** Copies a completed gateway result into ordinary local project data after an explicit user action. */
object GatewayJobResultImporter {
    private val uuid = Regex("[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")

    suspend fun saveToEditor(db: ForgepromDatabase, jobId: String, content: String): Long {
        require(uuid.matches(jobId)) { "Invalid gateway job id" }
        require(content.isNotBlank() && content.length <= 100_000) { "Invalid gateway job result" }
        return db.withTransaction {
            val now = System.currentTimeMillis()
            val suffix = jobId.take(8)
            val projectId = db.projectDao().insert(
                ProjectEntity(
                    name = "نتيجة مهمة $suffix",
                    description = "نتيجة مستعادة يدوياً من سجل مهام البوابة؛ أُنشئ هذا المشروع محلياً.",
                    createdAt = now,
                    updatedAt = now
                )
            )
            db.promptDao().insert(
                PromptEntity(
                    projectId = projectId,
                    title = "مخرج مهمة $suffix",
                    content = content,
                    createdAt = now,
                    updatedAt = now
                )
            )
        }
    }
}
