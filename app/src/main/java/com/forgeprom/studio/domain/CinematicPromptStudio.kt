package com.forgeprom.studio.domain

/**
 * صانع برومبتات سينمائي محلي كامل (مرحلتا 1+3 من خطة تعميق SSGH).
 *
 * يعمل دون أي شبكة: قوالب تاريخية جاهزة، شخصية ثابتة تُدرج حرفيًا،
 * وقاموس مصطلحات يقترح وصفًا إنجليزيًا قابلًا للتحرير. لا ترجمة آلية
 * مدعاة للجمل الحرة: ما يكتبه المستخدم بالعربية يبقى كما هو في المراجعة
 * العربية، والوصف الإنجليزي يأتي من القالب والقاموس وتحرير المستخدم فقط.
 */
enum class AspectRatio(val label: String, val english: String) {
    VERTICAL("9:16", "vertical 9:16 aspect ratio"),
    WIDESCREEN("16:9", "widescreen 16:9 aspect ratio"),
    SQUARE("1:1", "square 1:1 aspect ratio"),
    CINEMATIC("21:9", "ultra-wide cinematic 21:9 aspect ratio")
}

/** بطاقة شخصية ثابتة: وصفها يُدرج حرفيًا في كل برومبت لثبات الهوية. */
data class CharacterCard(
    val id: String,
    val name: String,
    val identityPrompt: String,
    val wardrobe: String = "",
    val negativeRules: String = "",
    val updatedAt: Long = 0L
) {
    /** النص الحرفي الذي يُدرج في البرومبتات دون أي إعادة صياغة. */
    fun verbatim(): String = buildString {
        append(name.trim()).append(": ").append(identityPrompt.trim())
        if (wardrobe.isNotBlank()) append("; wardrobe: ").append(wardrobe.trim())
    }.trim()
}

data class CinematicTemplate(
    val id: String,
    val titleAr: String,
    val sceneAr: String,
    val imageEn: String,
    val motionEn: String,
    val negativeEn: String,
    val defaultAspect: AspectRatio
)

object CinematicTemplates {
    const val BASE_NEGATIVE =
        "changing identity, inconsistent face, morphing, extra limbs, distorted hands, " +
            "modern objects, smartphones, cars, electric lights, readable text, watermark, low resolution"

    val all: List<CinematicTemplate> = listOf(
        CinematicTemplate(
            id = "marib-dam",
            titleAr = "سد مأرب",
            sceneAr = "سد مأرب العظيم في اليمن القديم وقت الفجر، مياه تتدفق عبر بوابات حجرية إلى قنوات ري خضراء، مزارعون يعملون في الحقول المتدرجة وأبراج حجرية على الجانبين.",
            imageEn = "the Great Dam of Marib in ancient Yemen at dawn, massive dressed-stone dam wall between two mountains, water flowing through stone sluice gates into green irrigation channels, terraced palm groves and fields below, farmers in ancient South Arabian clothing working the fields, warm golden first light, detailed stonework, epic historical documentary cinematography",
            motionEn = "slow aerial push-in over the dam wall toward the sluice gates, water shimmering and flowing below, palm fronds swaying gently, morning mist drifting through the valley, one continuous smooth camera move",
            negativeEn = BASE_NEGATIVE,
            defaultAspect = AspectRatio.WIDESCREEN
        ),
        CinematicTemplate(
            id = "king-council",
            titleAr = "مجلس الملك",
            sceneAr = "مجلس ملك يمني قديم داخل قاعة قصر حجرية بأعمدة مزخرفة بنقوش مسندية، الملك على عرشه والمستشارون حوله، ضوء مشاعل دافئ ووجوه جادة تقرأ قرارًا مصيريًا.",
            imageEn = "an ancient Yemeni king holding council inside a stone palace hall with tall carved pillars and Musnad inscriptions, the king seated on a raised throne, advisors in embroidered robes and curved janbiya daggers standing in a semicircle, warm torchlight, incense smoke in shafts of light, solemn expressions, richly detailed ancient South Arabian architecture",
            motionEn = "slow dolly-in from the hall entrance toward the throne, torch flames flickering, incense smoke curling upward, advisors turning their heads toward the king, dignified and still atmosphere",
            negativeEn = BASE_NEGATIVE,
            defaultAspect = AspectRatio.WIDESCREEN
        ),
        CinematicTemplate(
            id = "modest-queen",
            titleAr = "الملكة بحشمة صريحة",
            sceneAr = "ملكة يمنية قديمة في قصرها الفخم، ثوب ملكي طويل واسع بأكمام طويلة وياقة مغلقة عالية محتشمة تمامًا، تاج ذهبي وضفائر، تقف بوقار أمام نافذة تطل على مملكتها.",
            imageEn = "an ancient Yemeni queen in her lavish palace, wearing a fully modest royal gown: long sleeves, high closed neckline, loose full-length flowing fabric with gold embroidery, golden crown and braided hair, dignified regal posture standing before a tall palace window overlooking her kingdom, warm majestic light, preserving her beauty and honor",
            motionEn = "gentle slow push-in toward the queen, her gown fabric moving softly in a light breeze, golden light shifting across the palace columns, calm and majestic stillness",
            negativeEn = BASE_NEGATIVE + ", revealing clothing, exposed shoulders, low neckline, short sleeves, tight dress, immodest outfit",
            defaultAspect = AspectRatio.VERTICAL
        ),
        CinematicTemplate(
            id = "king-portrait",
            titleAr = "بورتريه ملك",
            sceneAr = "بورتريه قريب لملك يمني قديم بملامح ثابتة: لحية مشذبة، تاج برونزي، عباءة مطرزة وخنجر جنبية، نظرة واثقة إلى الأفق وخلفية قصر حجرية ضبابية.",
            imageEn = "close royal portrait of an ancient Yemeni king, strong calm face with a neatly trimmed beard, bronze crown, embroidered ceremonial cloak and curved janbiya dagger at his belt, confident gaze toward the horizon, blurred stone palace background, soft directional light sculpting the face, photorealistic skin detail",
            motionEn = "very slow push-in on the king's face, subtle blink and slight head turn, cloak edge moving in a faint breeze, background staying softly blurred",
            negativeEn = BASE_NEGATIVE,
            defaultAspect = AspectRatio.VERTICAL
        ),
        CinematicTemplate(
            id = "army-march",
            titleAr = "زحف جيش",
            sceneAr = "جيش يمني قديم يزحف عبر وادٍ صحراوي عند الشروق، رايات مرفوعة ورماح ودروع برونزية تلمع، غبار يتصاعد خلف الصفوف وجبال بعيدة.",
            imageEn = "an ancient South Arabian army marching through a desert valley at sunrise, rows of spearmen with bronze shields and raised banners, dust rising behind the columns, war camels and standard bearers, distant rugged mountains, long golden shadows, epic scale historical cinematography",
            motionEn = "tracking shot moving alongside the marching columns, banners rippling in the wind, dust drifting through shafts of sunrise light, rhythmic steady advance",
            negativeEn = BASE_NEGATIVE,
            defaultAspect = AspectRatio.CINEMATIC
        ),
        CinematicTemplate(
            id = "incense-caravan",
            titleAr = "قافلة بخور",
            sceneAr = "قافلة بخور ولبان تعبر رمال اليمن القديم، جمال محملة بأكياس البخور وحراس مسلحون، شمس غاربة تلون الكثبان بالذهبي وطريق تجاري قديم يمتد للأفق.",
            imageEn = "an ancient incense caravan crossing Yemeni desert dunes at sunset, camels loaded with sacks of frankincense and myrrh, armed guards walking beside the line, golden light over rippled sand, the old incense road stretching to the horizon, atmospheric haze",
            motionEn = "slow aerial tracking shot following the caravan line across the dunes, camel bells swaying, sand streaming off dune crests in the wind, long shadows lengthening",
            negativeEn = BASE_NEGATIVE,
            defaultAspect = AspectRatio.CINEMATIC
        ),
        CinematicTemplate(
            id = "old-market",
            titleAr = "سوق قديم",
            sceneAr = "سوق يمني قديم نابض: أكشاك بخور وتوابل وأقمشة ملونة، تجار وزبائن بملابس تقليدية، بيوت حجرية برجية مزخرفة بالجص الأبيض حول السوق.",
            imageEn = "a bustling ancient Yemeni market, stalls of frankincense, spices and colorful woven fabrics, merchants and customers in traditional robes, tower houses with white gypsum ornamentation rising around the square, dappled shade and warm afternoon light, rich everyday detail",
            motionEn = "slow steadicam walk through the market lane, merchants gesturing and weighing spices, fabrics fluttering, crowd flowing naturally around the camera",
            negativeEn = BASE_NEGATIVE,
            defaultAspect = AspectRatio.WIDESCREEN
        ),
        CinematicTemplate(
            id = "port",
            titleAr = "ميناء",
            sceneAr = "ميناء يمني قديم على البحر الأحمر: سفن شراعية خشبية ترسو، عمال يحملون أكياس البخور والبن، منارة حجرية وطيور بحرية فوق أمواج هادئة وقت الغروب.",
            imageEn = "an ancient Yemeni port on the Red Sea at golden hour, wooden sailing dhows with lateen sails at anchor, dock workers carrying sacks of incense and coffee, a stone lighthouse, gulls circling over calm waves, warm reflections on the water",
            motionEn = "slow crane rise from the dock over the harbor, sails billowing gently, workers moving along the pier, waves lapping against wooden hulls",
            negativeEn = BASE_NEGATIVE,
            defaultAspect = AspectRatio.WIDESCREEN
        )
    )

    fun byId(id: String): CinematicTemplate? = all.firstOrNull { it.id == id }
}

/**
 * قاموس مصطلحات عربي ← وصف إنجليزي مقترح. الاقتراح قابل للتحرير دائمًا،
 * ولا يُدعى أنه ترجمة للجمل الحرة.
 */
object CinematicGlossary {
    val terms: List<Pair<String, String>> = listOf(
        "فجر" to "at dawn, soft golden first light",
        "غروب" to "at sunset, warm golden hour light",
        "مشاعل" to "lit by flickering torches",
        "بخور" to "frankincense smoke curling in the air",
        "جنبية" to "curved janbiya dagger at the belt",
        "نقوش مسندية" to "carved Musnad inscriptions on stone",
        "قصر حجري" to "ancient stone palace with carved pillars",
        "عرش" to "seated on a raised royal throne",
        "قافلة جمال" to "camel caravan in single file",
        "رايات" to "raised war banners rippling in the wind",
        "سد" to "massive ancient stone dam wall",
        "قنوات ري" to "irrigation channels feeding green fields",
        "سوق" to "bustling ancient market stalls",
        "ميناء" to "ancient harbor with wooden sailing dhows",
        "جبال" to "rugged mountains in the distance",
        "صحراء" to "vast desert dunes",
        "واحة" to "palm oasis with still water",
        "معبد" to "ancient temple with tall stone columns",
        "زحف" to "marching in disciplined columns",
        "بورتريه قريب" to "close-up portrait, shallow depth of field",
        "لقطة جوية" to "aerial shot",
        "حركة كاميرا بطيئة" to "slow smooth camera movement",
        "ثبات الشخصية" to "same exact face, age, hair and wardrobe, identity locked",
        "حشمة كاملة" to "fully modest clothing, long sleeves, high closed neckline, loose full-length gown",
        "تفاصيل واقعية" to "photorealistic detail, natural skin texture",
        "إضاءة سينمائية" to "cinematic lighting with soft shadows"
    )

    /** يقترح عبارات إنجليزية للمصطلحات العربية الواردة في النص. */
    fun suggest(arabicText: String): List<Pair<String, String>> {
        if (arabicText.isBlank()) return emptyList()
        val normalized = ArabicSearch.normalize(arabicText)
        return terms.filter { (ar, _) -> normalized.contains(ArabicSearch.normalize(ar)) }
    }
}

data class CinematicPromptRequest(
    val templateId: String? = null,
    val sceneAr: String = "",
    val englishDescription: String = "",
    val character: CharacterCard? = null,
    val aspect: AspectRatio = AspectRatio.WIDESCREEN,
    val durationSeconds: Int = 10,
    val cameraMoveEn: String = "",
    val extraNegativeEn: String = ""
)

data class CinematicPromptPack(
    val titleAr: String,
    val imagePrompt: String,
    val motionPrompt: String,
    val negativePrompt: String,
    val reviewAr: String,
    val aspect: AspectRatio,
    val durationSeconds: Int
) {
    fun toMarkdown(): String = buildString {
        appendLine("# ").appendLine(titleAr)
        appendLine()
        appendLine("- النسبة: ${aspect.label}")
        appendLine("- المدة: $durationSeconds ثانية")
        appendLine()
        appendLine("## برومبت الصورة (Image prompt)")
        appendLine()
        appendLine(imagePrompt)
        appendLine()
        appendLine("## برومبت الحركة (Motion prompt)")
        appendLine()
        appendLine(motionPrompt)
        appendLine()
        appendLine("## البرومبت السلبي (Negative prompt)")
        appendLine()
        appendLine(negativePrompt)
        appendLine()
        appendLine("## المراجعة العربية")
        appendLine()
        append(reviewAr)
    }
}

object CinematicPromptStudio {

    fun generate(request: CinematicPromptRequest): CinematicPromptPack {
        val template = request.templateId?.let(CinematicTemplates::byId)
        val duration = request.durationSeconds.coerceIn(1, 60)
        val sceneAr = request.sceneAr.ifBlank { template?.sceneAr.orEmpty() }.trim()
        val descriptionEn = request.englishDescription.ifBlank { template?.imageEn.orEmpty() }.trim()
        val motionEn = request.cameraMoveEn.ifBlank { template?.motionEn.orEmpty() }.trim()

        val imagePrompt = buildString {
            if (descriptionEn.isNotBlank()) append(descriptionEn).append(". ")
            request.character?.let {
                append("Character identity lock — ").append(it.verbatim()).append(". ")
                append("Keep the same exact face, age, hair, body and wardrobe. ")
            }
            append("Historical documentary cinematography, photorealistic detail, ")
            append(request.aspect.english).append('.')
        }.trim()

        val motionPrompt = buildString {
            if (motionEn.isNotBlank()) append(motionEn).append(". ")
            request.character?.let {
                append("Identity lock — ").append(it.verbatim()).append(". ")
            }
            append("Duration $duration seconds, ").append(request.aspect.english)
            append(", one continuous action, stable camera, no scene cut.")
        }.trim()

        val negative = listOf(
            template?.negativeEn ?: CinematicTemplates.BASE_NEGATIVE,
            request.character?.negativeRules.orEmpty(),
            request.extraNegativeEn
        ).map { it.trim().trim(',') }.filter { it.isNotBlank() }.distinct()
            .joinToString(", ")

        val reviewAr = buildString {
            appendLine("المشهد: ${sceneAr.ifBlank { "لم يُكتب وصف عربي بعد." }}")
            template?.let { appendLine("القالب: ${it.titleAr}") }
            request.character?.let {
                appendLine("الشخصية الثابتة: ${it.name} — تُدرج بطاقتها حرفيًا في برومبتَي الصورة والحركة.")
            }
            appendLine("النسبة: ${request.aspect.label} · المدة: $duration ثانية")
            append(
                "الوصف الإنجليزي من القالب/القاموس وتحريرك فقط؛ لا ترجمة آلية للجمل الحرة. " +
                    "راجع البرومبتات قبل لصقها في تطبيق التوليد الخارجي."
            )
        }

        return CinematicPromptPack(
            titleAr = template?.titleAr ?: "برومبت سينمائي",
            imagePrompt = imagePrompt,
            motionPrompt = motionPrompt,
            negativePrompt = negative,
            reviewAr = reviewAr,
            aspect = request.aspect,
            durationSeconds = duration
        )
    }
}
