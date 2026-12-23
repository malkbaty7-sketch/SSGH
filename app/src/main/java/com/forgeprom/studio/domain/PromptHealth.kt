package com.forgeprom.studio.domain

/**
 * فحص صحة محلي للفكرة/البرومبت (تعميق 2): غموض، تناقض، أقسام ناقصة،
 * مع اقتراح إصلاح محلي لكل ملاحظة. قاعدي بالكامل — صفر شبكة، ولا يدّعي
 * فهمًا دلاليًا؛ كل ملاحظة مربوطة بعبارة وجدها فعلًا في النص.
 */
enum class HealthSeverity { HIGH, MEDIUM, LOW }

enum class HealthKind { AMBIGUITY, CONTRADICTION, MISSING_SECTION, TOO_SHORT, TOO_LONG }

data class HealthFinding(
    val kind: HealthKind,
    val severity: HealthSeverity,
    /** العبارة التي أطلقت الملاحظة كما وردت (أو اسم القسم الناقص). */
    val evidence: String,
    val messageAr: String,
    val fixAr: String
)

data class PromptHealthReport(
    val findings: List<HealthFinding>,
    /** 0..100 — خصم حسب الخطورة، لا درجة شكلية بلا ملاحظات. */
    val score: Int
) {
    val hasContradiction: Boolean get() = findings.any { it.kind == HealthKind.CONTRADICTION }
}

object PromptHealth {

    const val MAX_IDEA_CHARS = 20_000
    const val MIN_USEFUL_CHARS = 24

    private val vaguePhrases = listOf(
        "شيء ما" to "حدّد الشيء بالاسم: ما الذي سيظهر للمستخدم بالضبط؟",
        "أي شيء" to "استبدل «أي شيء» بقائمة محددة أو مثال واحد على الأقل.",
        "جميل جدا" to "صف الجمال بعناصر قابلة للتنفيذ: ألوان، خط، مسافات، أسلوب.",
        "جميل جدًا" to "صف الجمال بعناصر قابلة للتنفيذ: ألوان، خط، مسافات، أسلوب.",
        "سريع جدا" to "حدّد رقمًا: زمن تحميل مستهدف أو حجم أقصى.",
        "سريع جدًا" to "حدّد رقمًا: زمن تحميل مستهدف أو حجم أقصى.",
        "احترافي" to "عرّف الاحترافية هنا: حالات كاملة؟ وصولية؟ اختبارات؟ اذكرها.",
        "عصري" to "اذكر مرجعًا أو عناصر الأسلوب العصري المقصودة بدل الصفة وحدها.",
        "متكامل" to "عدّد ما يشمله التكامل قسمًا قسمًا حتى لا يتضخم النطاق.",
        "كل شيء" to "«كل شيء» نطاق مفتوح؛ حدّد أهم ثلاث ميزات للإصدار الأول.",
        "كما تريد" to "قرارك هنا أهم من تخمين النموذج؛ اختر خيارًا واحدًا صريحًا.",
        "something" to "Name the thing explicitly instead of leaving it open.",
        "somehow" to "Describe the mechanism, or state that any mechanism is acceptable.",
        "very fast" to "Give a number: target load time or size budget.",
        "beautiful" to "Describe beauty with executable elements: colors, type, spacing, style."
    )

    /** أزواج عبارات لا تجتمع عادة؛ وجود الطرفين تناقض يحتاج حسم المستخدم. */
    private val contradictionPairs = listOf(
        Triple(
            listOf("بدون انترنت", "دون انترنت", "بلا انترنت", "اوفلاين", "offline"),
            listOf("مزامنة فورية", "مزامنه فوريه", "real-time sync", "realtime sync", "بث مباشر دائم"),
            "عمل دون إنترنت ومزامنة/بث فوري دائم لا يجتمعان؛ حدّد سلوك غياب الاتصال ومتى تحدث المزامنة."
        ),
        Triple(
            listOf("مجاني تماما", "مجاني بالكامل", "بدون دفع", "لا دفع"),
            listOf("دفع داخل التطبيق", "بوابة دفع", "اشتراك مدفوع", "stripe", "paypal"),
            "مجانية كاملة مع دفع/اشتراك متناقضان؛ حدّد نموذج الربح أو احذف الدفع."
        ),
        Triple(
            listOf("بسيط جدا", "بسيط جدًا", "صفحة واحدة فقط", "شاشة واحدة فقط"),
            listOf("كل الميزات", "لوحة تحكم كاملة", "نظام كامل", "منصة متكاملة"),
            "بساطة قصوى/شاشة واحدة مع نظام كامل متناقضان؛ رتّب الأولويات للإصدار الأول."
        ),
        Triple(
            listOf("عربي فقط", "العربية فقط"),
            listOf("انجليزي فقط", "إنجليزي فقط", "english only"),
            "لغة واحدة فقط ذُكرت بلغتين؛ احسم لغة الواجهة أو اطلب دعم اللغتين صراحة."
        ),
        Triple(
            listOf("داكن فقط", "الوضع الداكن فقط"),
            listOf("فاتح فقط", "الوضع الفاتح فقط"),
            "وضع داكن فقط وفاتح فقط متناقضان؛ اختر واحدًا أو اطلب الوضعين."
        ),
        Triple(
            listOf("بدون تسجيل", "دون حساب", "بلا حساب"),
            listOf("تسجيل الدخول الزامي", "تسجيل الدخول إلزامي", "حساب الزامي", "حساب إلزامي"),
            "استعمال دون حساب مع تسجيل إلزامي متناقضان؛ حدّد ما يعمل كضيف وما يتطلب حسابًا."
        ),
        Triple(
            listOf("لا تخزن", "بدون تخزين", "لا حفظ"),
            listOf("احفظ كل", "تخزين دائم", "سجل كامل محفوظ"),
            "منع التخزين مع حفظ دائم متناقضان؛ حدّد ما يُحفظ وأين ولأي مدة."
        )
    )

    /** أقسام يُتوقع ذكرها في برومبت ناضج؛ غيابها ملاحظة لا خطأ. */
    private val expectedSections = listOf(
        Triple("الجمهور المستهدف", listOf("مستخدم", "جمهور", "audience", "users"), "اذكر من سيستعمل هذا: مستخدم عادي؟ مدير؟ طفل؟"),
        Triple("المنصة/التقنية", listOf("اندرويد", "أندرويد", "android", "ويب", "web", "ios", "kotlin", "flutter", "react"), "حدّد المنصة أو التقنية حتى لا تُقترح عليك تقنية لا تريدها."),
        Triple("معايير القبول", listOf("معايير القبول", "acceptance", "يعتبر ناجحا", "يعتبر ناجحًا"), "اكتب كيف تعرف أن الناتج صحيح: ثلاث حالات قابلة للفحص."),
        Triple("حالات الخطأ والفراغ", listOf("حالة الخطأ", "حالات الخطأ", "فراغ", "empty state", "error state"), "اذكر ماذا يظهر عند الفراغ والخطأ وانقطاع الاتصال."),
        Triple("الوصولية", listOf("وصولية", "accessibility", "قارئ شاشة", "تباين"), "اذكر هدف اللمس والتباين وتسميات قارئ الشاشة إن كانت الواجهة للمستخدمين.")
    )

    fun analyze(text: String, checkSections: Boolean = true): PromptHealthReport {
        val trimmed = text.trim()
        val findings = mutableListOf<HealthFinding>()
        if (trimmed.length < MIN_USEFUL_CHARS) {
            findings += HealthFinding(
                HealthKind.TOO_SHORT, HealthSeverity.HIGH, trimmed.take(40),
                "النص قصير جدًا (${trimmed.length} حرفًا)؛ النموذج سيخمّن معظم القرارات.",
                "اكتب الهدف والجمهور وأهم ثلاث ميزات في جمل صريحة."
            )
            return report(findings)
        }
        if (trimmed.length > MAX_IDEA_CHARS) {
            findings += HealthFinding(
                HealthKind.TOO_LONG, HealthSeverity.MEDIUM, "${trimmed.length}",
                "النص أطول من ${MAX_IDEA_CHARS} حرف؛ يرفع الكلفة ويشتت النموذج.",
                "لخّص الخلفية وأبقِ المتطلبات والقيود فقط."
            )
        }
        val normalized = ArabicSearch.normalize(trimmed)
        for ((phrase, fix) in vaguePhrases) {
            if (normalized.contains(ArabicSearch.normalize(phrase))) {
                findings += HealthFinding(
                    HealthKind.AMBIGUITY, HealthSeverity.LOW, phrase,
                    "عبارة غامضة: «$phrase» لا تعطي النموذج قرارًا قابلًا للتنفيذ.",
                    fix
                )
            }
        }
        for ((left, right, fix) in contradictionPairs) {
            val leftHit = left.firstOrNull { normalized.contains(ArabicSearch.normalize(it)) }
            val rightHit = right.firstOrNull { normalized.contains(ArabicSearch.normalize(it)) }
            if (leftHit != null && rightHit != null) {
                findings += HealthFinding(
                    HealthKind.CONTRADICTION, HealthSeverity.HIGH, "$leftHit + $rightHit",
                    "تناقض محتمل بين «$leftHit» و«$rightHit».",
                    fix
                )
            }
        }
        if (checkSections) {
            for ((label, keywords, fix) in expectedSections) {
                val present = keywords.any { normalized.contains(ArabicSearch.normalize(it)) }
                if (!present) {
                    findings += HealthFinding(
                        HealthKind.MISSING_SECTION, HealthSeverity.MEDIUM, label,
                        "قسم غير مذكور: $label.",
                        fix
                    )
                }
            }
        }
        return report(findings)
    }

    /**
     * إصلاح محلي آمن: يلحق هياكل الأقسام الناقصة فقط (لا يعيد صياغة كلام
     * المستخدم ولا يحسم تناقضًا عنه). إيدمبوتنت: تشغيله مرتين لا يكرر.
     */
    fun applyLocalFixes(prompt: String, report: PromptHealthReport): String {
        val missing = report.findings
            .filter { it.kind == HealthKind.MISSING_SECTION }
            .map { it.evidence }
            .distinct()
            .filter { label -> !prompt.contains("## $label") }
        if (missing.isEmpty()) return prompt
        return buildString {
            append(prompt.trimEnd())
            appendLine()
            for (label in missing) {
                appendLine()
                appendLine("## $label")
                appendLine("- (حدّد هنا قبل الإرسال — أُضيف محليًا كهيكل فقط)")
            }
        }
    }

    private fun report(findings: List<HealthFinding>): PromptHealthReport {
        val penalty = findings.fold(0) { acc, finding ->
            acc + when (finding.severity) {
                HealthSeverity.HIGH -> 15
                HealthSeverity.MEDIUM -> 7
                HealthSeverity.LOW -> 3
            }
        }
        return PromptHealthReport(findings, (100 - penalty).coerceIn(0, 100))
    }
}
