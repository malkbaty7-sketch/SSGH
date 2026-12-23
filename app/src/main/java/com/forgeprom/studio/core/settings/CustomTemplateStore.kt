package com.forgeprom.studio.core.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** User-defined reusable prompt template supporting {{placeholder}} variables. */
data class CustomPromptTemplate(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val category: String = "عام",
    val body: String,
    val createdAt: Long = System.currentTimeMillis()
)

/** Persistent store for user-defined prompt templates. */
class CustomTemplateStore internal constructor(private val prefs: SharedPreferences) {
    constructor(context: Context) : this(
        context.getSharedPreferences("forgeprom_custom_templates", Context.MODE_PRIVATE)
    )

    companion object {
        private const val KEY_TEMPLATES = "templates_json"

        /**
         * Replaces {{key}} placeholders via TemplateEngine (تعميق 2):
         * يدعم مسافات داخل الأقواس، ويبقي المتغير بلا قيمة ظاهرًا
         * ليملأه المستخدم بدل محوه بصمت، ولا يصيّر القيم كقوالب متداخلة.
         */
        fun render(body: String, variables: Map<String, String>): String =
            com.forgeprom.studio.domain.TemplateEngine.render(body, variables).text

        /** مشكلات تحقق القالب قبل الحفظ (فارغ/طويل/أقواس غير مكتملة). */
        fun validate(template: CustomPromptTemplate): List<String> =
            com.forgeprom.studio.domain.TemplateEngine
                .validate(template.title, template.body)
                .map { it.messageAr }
    }

    private val _templates = MutableStateFlow(loadAll())
    val templates: StateFlow<List<CustomPromptTemplate>> = _templates.asStateFlow()

    fun upsert(template: CustomPromptTemplate): CustomPromptTemplate {
        val current = _templates.value.toMutableList()
        val idx = current.indexOfFirst { it.id == template.id }
        if (idx >= 0) current[idx] = template else current.add(0, template)
        persist(current)
        return template
    }

    fun delete(id: String) {
        persist(_templates.value.filterNot { it.id == id })
    }

    private fun persist(list: List<CustomPromptTemplate>) {
        val arr = JSONArray()
        list.forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("category", t.category)
                    .put("body", t.body)
                    .put("createdAt", t.createdAt)
            )
        }
        prefs.edit().putString(KEY_TEMPLATES, arr.toString()).apply()
        _templates.value = list
    }

    private fun loadAll(): List<CustomPromptTemplate> {
        val raw = prefs.getString(KEY_TEMPLATES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        CustomPromptTemplate(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            category = o.optString("category", "عام"),
                            body = o.optString("body"),
                            createdAt = o.optLong("createdAt", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
