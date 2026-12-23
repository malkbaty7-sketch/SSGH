package com.forgeprom.studio.domain

/**
 * محرك قوالب مخصصة {{متغير}} (تعميق 2): استخراج، تحقق، تصيير مع تقرير
 * نواقص. نقي ومحلي؛ لا تنفيذ كود ولا تعبيرات — استبدال نصي فقط.
 */
data class TemplateIssue(val code: String, val messageAr: String)

data class TemplateRenderResult(
    val text: String,
    /** متغيرات في القالب بلا قيمة — تبقى كما هي في النص وتُعلن هنا. */
    val missing: List<String>,
    /** قيم زائدة لم يستعملها القالب. */
    val unused: List<String>
)

object TemplateEngine {

    const val MAX_TITLE_CHARS = 120
    const val MAX_BODY_CHARS = 20_000
    const val MAX_PLACEHOLDERS = 32
    const val MAX_TEMPLATES = 200

    private val placeholder = Regex("\\{\\{\\s*([^{}]+?)\\s*\\}\\}")
    private val validName = Regex("^[\\p{L}\\p{N}_\\- ]{1,40}$")

    /** أسماء المتغيرات بترتيب أول ظهور، بلا تكرار. */
    fun placeholders(body: String): List<String> =
        placeholder.findAll(body).map { it.groupValues[1].trim() }
            .filter { it.isNotEmpty() }.distinct().toList()

    fun validate(title: String, body: String): List<TemplateIssue> {
        val issues = mutableListOf<TemplateIssue>()
        if (title.isBlank()) issues += TemplateIssue("title_blank", "عنوان القالب فارغ.")
        if (title.length > MAX_TITLE_CHARS) {
            issues += TemplateIssue("title_long", "العنوان أطول من $MAX_TITLE_CHARS حرفًا.")
        }
        if (body.isBlank()) issues += TemplateIssue("body_blank", "نص القالب فارغ.")
        if (body.length > MAX_BODY_CHARS) {
            issues += TemplateIssue("body_long", "النص أطول من $MAX_BODY_CHARS حرف.")
        }
        // أقواس مفتوحة بلا إغلاق أو فارغة: {{ }} أو {{ دون }}
        val withoutValid = placeholder.replace(body, "")
        if (withoutValid.contains("{{") || withoutValid.contains("}}")) {
            issues += TemplateIssue(
                "unclosed", "يوجد {{ أو }} غير مكتمل؛ الصيغة الصحيحة {{اسم_المتغير}}."
            )
        }
        val names = placeholders(body)
        if (names.size > MAX_PLACEHOLDERS) {
            issues += TemplateIssue("too_many", "متغيرات أكثر من $MAX_PLACEHOLDERS؛ قسّم القالب.")
        }
        for (name in names) {
            if (!validName.matches(name)) {
                issues += TemplateIssue(
                    "bad_name", "اسم متغير غير صالح: «$name» (حروف وأرقام و_ و- ومسافة فقط)."
                )
            }
        }
        return issues
    }

    fun isValid(title: String, body: String): Boolean = validate(title, body).isEmpty()

    /**
     * تصيير آمن: قيمة المتغير تُدرج حرفيًا ولا تُفسَّر كقالب آخر
     * (لا تصيير متداخل يفتح باب حقن قالب داخل قيمة).
     */
    fun render(body: String, variables: Map<String, String>): TemplateRenderResult {
        val names = placeholders(body)
        val missing = names.filter { variables[it].isNullOrBlank() }
        val unused = variables.keys.filter { it !in names }
        val text = placeholder.replace(body) { match ->
            val name = match.groupValues[1].trim()
            variables[name]?.takeIf { it.isNotBlank() } ?: match.value
        }
        return TemplateRenderResult(text, missing, unused)
    }
}
