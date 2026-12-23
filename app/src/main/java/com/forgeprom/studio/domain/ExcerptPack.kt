package com.forgeprom.studio.domain

/**
 * حزمة مقتطفات كتب بمصدرها (تعميق 2): كل مقتطف يحمل كتابه وفصله وموضعه،
 * إزالة تكرار بالمطبع العربي، وسقف أحرف يحترم ترتيب المصدر ولا يقطع
 * مقتطفًا في منتصفه بصمت — ما لا يتسع يُستبعد ويُعدّ.
 */
data class CitedExcerpt(
    val bookTitle: String,
    val chapterLabel: String,
    val partIndex: Int,
    val text: String
) {
    fun citationAr(): String = buildString {
        append("المصدر: ").append(bookTitle.ifBlank { "كتاب بلا عنوان" })
        if (chapterLabel.isNotBlank()) append(" — ").append(chapterLabel)
        if (partIndex > 0) append(" — جزء ").append(partIndex)
    }
}

data class ExcerptPackResult(
    val included: List<CitedExcerpt>,
    val droppedDuplicates: Int,
    val droppedOverBudget: Int,
    val totalChars: Int
) {
    /** نص سياق جاهز: كل مقتطف يتبعه مصدره صراحة. */
    fun toContextText(): String = included.joinToString("\n\n") { excerpt ->
        excerpt.text.trim() + "\n[" + excerpt.citationAr() + "]"
    }
}

object ExcerptPack {

    const val DEFAULT_BUDGET_CHARS = 6_000

    fun build(
        excerpts: List<CitedExcerpt>,
        budgetChars: Int = DEFAULT_BUDGET_CHARS
    ): ExcerptPackResult {
        val budget = budgetChars.coerceAtLeast(0)
        val seen = mutableSetOf<String>()
        val included = mutableListOf<CitedExcerpt>()
        var duplicates = 0
        var overBudget = 0
        var total = 0
        for (excerpt in excerpts) {
            val text = excerpt.text.trim()
            if (text.isEmpty()) continue
            val key = ArabicSearch.normalize(text).replace(Regex("\\s+"), " ")
            if (!seen.add(key)) {
                duplicates++
                continue
            }
            val cost = text.length + excerpt.citationAr().length + 4
            if (total + cost > budget) {
                overBudget++
                continue
            }
            included += excerpt.copy(text = text)
            total += cost
        }
        return ExcerptPackResult(included, duplicates, overBudget, total)
    }
}
