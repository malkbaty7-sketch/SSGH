package com.forgeprom.studio.core.story

import android.content.Context
import android.content.SharedPreferences

/**
 * تقدم فهرسة كتاب محفوظ محليًا (مرحلة 5): يبقى بعد إغلاق النافذة أو
 * التطبيق، فيُستأنف الرفع من الجزء التالي بدل إعادة رفع المكتمل.
 * لا يحتوي نص الكتاب نفسه، فقط عدّادات وجيل الفهرسة على البوابة.
 */
data class IndexProgress(
    val bookKey: String,
    val totalParts: Int,
    val uploadedParts: Int,
    val generation: Int,
    val updatedAt: Long
) {
    val isComplete: Boolean get() = totalParts > 0 && uploadedParts >= totalParts
    fun matches(total: Int): Boolean = totalParts == total && generation > 0
}

class IndexProgressStore private constructor(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    /** Test-only seam. */
    internal constructor(testPreferences: SharedPreferences, unused: Boolean) : this(testPreferences)

    fun load(bookKey: String): IndexProgress? {
        val raw = prefs.getString(key(bookKey), null) ?: return null
        val fields = raw.split('|')
        if (fields.size != 4) return null
        val total = fields[0].toIntOrNull() ?: return null
        val uploaded = fields[1].toIntOrNull() ?: return null
        val generation = fields[2].toIntOrNull() ?: return null
        val updatedAt = fields[3].toLongOrNull() ?: return null
        if (total <= 0 || uploaded !in 0..total || generation <= 0) return null
        return IndexProgress(bookKey, total, uploaded, generation, updatedAt)
    }

    fun save(progress: IndexProgress) {
        prefs.edit().putString(
            key(progress.bookKey),
            listOf(
                progress.totalParts, progress.uploadedParts,
                progress.generation, progress.updatedAt
            ).joinToString("|")
        ).apply()
    }

    fun clear(bookKey: String) {
        prefs.edit().remove(key(bookKey)).apply()
    }

    private fun key(bookKey: String): String = "index_progress_$bookKey"

    private companion object {
        const val PREFS_NAME = "forgeprom_index_progress"
    }
}

/** مصدر مقتطف يظهر مع كل استعمال: كتاب/فصل/مقتطف. */
object ExcerptCitation {
    fun format(bookTitle: String?, chapter: Int?, chunk: Int?, content: String): String {
        val source = buildString {
            append("المصدر: ")
            append(bookTitle?.takeIf { it.isNotBlank() } ?: "فهرس القصة على البوابة")
            if (chapter != null) append("، فصل/جزء ").append(chapter)
            if (chunk != null) append("، مقتطف ").append(chunk)
        }
        return "$source\n$content"
    }

    fun localNotes(content: String): String = "المصدر: ملاحظات القصة المحلية لهذا الموجّه\n$content"
}
