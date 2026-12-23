package com.forgeprom.studio.domain

/**
 * حدود إدخال موحدة (تعميق 2): سقوف صريحة لكل حقل يدخله المستخدم أو
 * يأتي من ملف، مع قصّ معلن لا صامت. تحمي الذاكرة والكلفة والواجهة.
 */
object InputLimits {

    const val IDEA_CHARS = 20_000
    const val PROMPT_CHARS = 400_000
    const val TITLE_CHARS = 200
    const val SEARCH_QUERY_CHARS = ArabicSearch.MAX_QUERY_CHARS
    const val TEMPLATE_BODY_CHARS = TemplateEngine.MAX_BODY_CHARS
    const val CHAT_MESSAGE_CHARS = 20_000
    const val CONTEXT_CHARS = 60_000

    data class ClampResult(val text: String, val wasClamped: Boolean, val originalChars: Int)

    /** قصّ عند حد مع إعلان أن القصّ حدث وكم كان الأصل. */
    fun clamp(text: String, maxChars: Int): ClampResult {
        val max = maxChars.coerceAtLeast(0)
        return if (text.length <= max) {
            ClampResult(text, wasClamped = false, originalChars = text.length)
        } else {
            ClampResult(text.take(max), wasClamped = true, originalChars = text.length)
        }
    }

    /** إزالة محارف تحكم خطرة مع إبقاء الأسطر والتبويب. */
    fun stripControlChars(text: String): String =
        text.filter { ch -> ch == '\n' || ch == '\t' || ch == '\r' || !ch.isISOControl() }

    fun hasControlChars(text: String): Boolean =
        text.any { ch -> ch != '\n' && ch != '\t' && ch != '\r' && ch.isISOControl() }

    /** تحقق عنوان: غير فارغ، ضمن الحد، بلا محارف تحكم. */
    fun titleProblemAr(title: String): String? = when {
        title.isBlank() -> "العنوان فارغ."
        title.length > TITLE_CHARS -> "العنوان أطول من $TITLE_CHARS حرف."
        hasControlChars(title) -> "العنوان يحتوي محارف تحكم غير مرئية."
        else -> null
    }
}
