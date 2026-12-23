package com.forgeprom.studio.domain

/**
 * تطبيع النص العربي للبحث المحلي.
 *
 * يزيل التشكيل والتطويل، ويوحّد الألف والياء والتاء المربوطة والهمزتين،
 * ثم يحوّل الحروف إلى صغيرة — حتى يجد المستخدم «مشروعى» عند كتابة «مشروعي»
 * أو «إنشاء» عند كتابة «انشاء». لا يغيّر النص المخزّن نفسه.
 */
object ArabicSearch {

    fun normalize(input: String): String {
        if (input.isEmpty()) return input
        val out = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '\u0610'..'\u061A', in '\u064B'..'\u065F', '\u0670',
                in '\u06D6'..'\u06ED', '\u0640' -> Unit

                'أ', 'إ', 'آ', 'ٱ' -> out.append('ا')
                'ى' -> out.append('ي')
                'ة' -> out.append('ه')
                'ؤ' -> out.append('و')
                'ئ' -> out.append('ي')
                // أرقام عربية مشرقية وفارسية إلى غربية: «٢٠٠» تجد «200».
                in '٠'..'٩' -> out.append('0' + (ch - '٠'))
                in '۰'..'۹' -> out.append('0' + (ch - '۰'))
                else -> out.append(ch)
            }
        }
        return out.toString().lowercase()
    }

    /** هل يحتوي النص على كل كلمات الاستعلام بعد التطبيع؟ */
    fun matches(haystack: String, query: String): Boolean {
        val terms = terms(query)
        if (terms.isEmpty()) return true
        val target = normalize(haystack)
        return terms.all { target.contains(it) }
    }

    /** كلمات الاستعلام المطبعة بلا تكرار وبسقف يحمي من استعلامات ضخمة. */
    fun terms(query: String): List<String> =
        normalize(query.take(MAX_QUERY_CHARS)).split(Regex("\\s+"))
            .filter { it.isNotEmpty() }.distinct().take(MAX_TERMS)

    /**
     * درجة ترتيب حتمية (تعميق 2): عبارة كاملة في العنوان أعلى، ثم كلمات
     * العنوان، ثم بادئة كلمة، ثم تغطية النص. صفر يعني لا تطابق كامل.
     */
    fun score(title: String, body: String, query: String): Int {
        val terms = terms(query)
        if (terms.isEmpty()) return 0
        val normTitle = normalize(title)
        val normBody = normalize(body)
        val phrase = terms.joinToString(" ")
        var score = 0
        if (normTitle.contains(phrase)) score += 100
        if (normBody.contains(phrase)) score += 40
        val titleWords = normTitle.split(Regex("\\s+")).filter { it.isNotEmpty() }
        for (term in terms) {
            when {
                titleWords.any { it == term } -> score += 25
                titleWords.any { it.startsWith(term) } -> score += 15
                normTitle.contains(term) -> score += 10
            }
            if (normBody.contains(term)) score += 5
        }
        // لا نتيجة جزئية: كل كلمات الاستعلام يجب أن توجد في العنوان أو النص.
        val covered = terms.all { normTitle.contains(it) || normBody.contains(it) }
        return if (covered) score else 0
    }

    /**
     * مقتطف حول أول تطابق بدل بداية النص دائمًا، مع علامتي حذف صادقتين.
     * يعمل على النص الأصلي؛ موضع التطابق يُحسب بالمطبع ثم يُقصّ الأصلي
     * بنفس الفهارس تقريبًا (التطبيع لا يغيّر الطول إلا بحذف التشكيل).
     */
    fun snippet(text: String, query: String, radius: Int = 70): String {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        if (clean.length <= radius * 2) return clean
        val normalized = normalize(clean)
        val index = terms(query).map { normalized.indexOf(it) }.filter { it >= 0 }.minOrNull()
            ?: return clean.take(radius * 2) + "…"
        val start = (index - radius).coerceAtLeast(0)
        val end = (index + radius).coerceAtMost(clean.length)
        return (if (start > 0) "…" else "") + clean.substring(start, end) +
            (if (end < clean.length) "…" else "")
    }

    const val MAX_QUERY_CHARS = 200
    const val MAX_TERMS = 12
}
