package com.forgeprom.studio.domain

import com.forgeprom.studio.core.data.AnalysisEntity
import com.forgeprom.studio.core.data.EditorFileEntity
import com.forgeprom.studio.core.data.ProjectMessageContext
import com.forgeprom.studio.core.data.PromptEntity

enum class ProjectSearchKind(val labelAr: String) {
    PROMPT("موجّه"),
    ANALYSIS("تحليل"),
    FILE("ملف محرّر"),
    MESSAGE("رسالة محادثة")
}

data class ProjectSearchHit(
    val kind: ProjectSearchKind,
    val title: String,
    val snippet: String,
    val targetId: Long,
    /** درجة ترتيب ArabicSearch.score — الأعلى أولًا (تعميق 2). */
    val score: Int = 0
)

/**
 * Unified Arabic-aware search across all artifacts of a project:
 * prompts, analyses, editor files, and conversation messages.
 *
 * تعميق 2: ترتيب بالدرجة (عنوان/عبارة/بادئة)، فلتر أنواع اختياري،
 * ومقتطف حول موضع التطابق بدل بداية النص.
 */
object ProjectUnifiedSearch {

    fun search(
        query: String,
        prompts: List<PromptEntity>,
        analyses: List<AnalysisEntity>,
        files: List<EditorFileEntity>,
        messages: List<ProjectMessageContext>,
        limit: Int = 30,
        kinds: Set<ProjectSearchKind>? = null
    ): List<ProjectSearchHit> {
        val trimmed = query.trim()
        if (trimmed.isEmpty() || limit <= 0) return emptyList()
        fun wanted(kind: ProjectSearchKind) = kinds == null || kind in kinds
        val hits = mutableListOf<ProjectSearchHit>()

        if (wanted(ProjectSearchKind.PROMPT)) {
            for (p in prompts) {
                val score = ArabicSearch.score(p.title, p.content + " " + p.goal, trimmed)
                if (score > 0) {
                    hits += ProjectSearchHit(
                        ProjectSearchKind.PROMPT, p.title,
                        ArabicSearch.snippet(p.content, trimmed), p.id, score
                    )
                }
            }
        }
        if (wanted(ProjectSearchKind.ANALYSIS)) {
            for (a in analyses) {
                val score = ArabicSearch.score(a.intent, a.summary + " " + a.requirementsJson, trimmed)
                if (score > 0) {
                    hits += ProjectSearchHit(
                        ProjectSearchKind.ANALYSIS, a.intent.ifBlank { "تحليل فكرة" },
                        ArabicSearch.snippet(a.summary, trimmed), a.id, score
                    )
                }
            }
        }
        if (wanted(ProjectSearchKind.FILE)) {
            for (f in files) {
                val score = ArabicSearch.score(f.fileName, f.content, trimmed)
                if (score > 0) {
                    hits += ProjectSearchHit(
                        ProjectSearchKind.FILE, f.fileName,
                        ArabicSearch.snippet(f.content, trimmed), f.id, score
                    )
                }
            }
        }
        if (wanted(ProjectSearchKind.MESSAGE)) {
            for (m in messages) {
                val score = ArabicSearch.score(m.conversationTitle, m.content, trimmed)
                if (score > 0) {
                    hits += ProjectSearchHit(
                        ProjectSearchKind.MESSAGE, m.conversationTitle,
                        ArabicSearch.snippet(m.content, trimmed), m.conversationId, score
                    )
                }
            }
        }

        // ترتيب ثابت: الدرجة تنازليًا، وعند التعادل ترتيب الإدخال الأصلي.
        return hits.withIndex()
            .sortedWith(
                compareByDescending<IndexedValue<ProjectSearchHit>> { it.value.score }
                    .thenBy { it.index }
            )
            .take(limit)
            .map { it.value }
    }
}
