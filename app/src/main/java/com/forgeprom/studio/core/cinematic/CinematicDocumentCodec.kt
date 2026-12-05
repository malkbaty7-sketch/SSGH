package com.forgeprom.studio.core.cinematic

import com.forgeprom.studio.core.backup.SimpleJson
import com.forgeprom.studio.domain.CinematicCharacter
import com.forgeprom.studio.domain.CinematicDocument
import com.forgeprom.studio.domain.CinematicEpisode
import com.forgeprom.studio.domain.CinematicLocation
import com.forgeprom.studio.domain.CinematicOptions
import com.forgeprom.studio.domain.CinematicEraCatalog
import com.forgeprom.studio.domain.CinematicStyleCatalog
import com.forgeprom.studio.domain.CinematicPromptComposer
import com.forgeprom.studio.domain.CinematicScene
import com.forgeprom.studio.domain.CinematicShot
import java.util.UUID

/** JSON codec and bounded parser for the document stored in the existing project files/backup flow. */
object CinematicDocumentCodec {
    const val FORMAT = "forgeprom.cinematic"
    const val VERSION = 1
    const val FILE_NAME = "cinematic-production.json"
    // BackupCodec limits an individual editor file to 400k characters. Keep headroom for JSON escaping.
    const val MAX_DOCUMENT_CHARS = 350_000

    fun encode(document: CinematicDocument): String {
        validate(document)
        return SimpleJson.stringify(toMap(document))
    }

    fun decode(text: String): CinematicDocument {
        require(text.length <= MAX_DOCUMENT_CHARS) { "ملف المشروع السينمائي أكبر من الحد المسموح." }
        val root = SimpleJson.parse(text).obj()
        require(root.text("format") == FORMAT) { "صيغة ملف المشروع السينمائي غير معروفة." }
        require(root.number("version", 0).toInt() in 1..VERSION) { "إصدار المشروع السينمائي غير مدعوم." }
        val chars = root.array("characters").take(300).mapIndexed { index, value ->
            val c = value.obj()
            CinematicCharacter(
                id = c.text("id").ifBlank { "character-$index" }, name = c.text("name").take(120),
                role = c.text("role").take(300), age = c.text("age").take(80), appearance = c.text("appearance").take(3000),
                wardrobe = c.text("wardrobe").take(1500), voiceProfile = c.text("voiceProfile").take(1000),
                speechStyle = c.text("speechStyle").take(1000), personality = c.text("personality").take(1500),
                motivation = c.text("motivation").take(1000), arc = c.text("arc").take(1500),
                identityPrompt = c.text("identityPrompt").take(3000), negativeRules = c.text("negativeRules").take(1500),
                seed = c.text("seed").take(120), locked = c.boolean("locked", true)
            )
        }
        val characterByName = chars.associateBy { it.name.trim().lowercase() }
        val relationships = root.array("relationships").take(1_000).mapIndexedNotNull { index, value ->
            val relationship = value.obj()
            val from = characterByName[relationship.text("from").trim().lowercase()] ?: return@mapIndexedNotNull null
            val to = characterByName[relationship.text("to").trim().lowercase()] ?: return@mapIndexedNotNull null
            com.forgeprom.studio.domain.CinematicRelationship(
                id = relationship.text("id").ifBlank { "relationship-$index" },
                fromCharacterId = from.id, toCharacterId = to.id,
                nature = relationship.text("nature").take(500), evolution = relationship.text("evolution").take(1000)
            )
        }
        val locations = root.array("locations").take(300).mapIndexed { index, value ->
            val l = value.obj()
            CinematicLocation(
                id = l.text("id").ifBlank { "location-$index" }, name = l.text("name").take(160), era = l.text("era").take(120),
                kind = l.text("kind").take(120), description = l.text("description").take(3000),
                keyObjects = l.text("keyObjects").take(2000), lighting = l.text("lighting").take(1200),
                backgroundPrompt = l.text("backgroundPrompt").take(4000), locked = l.boolean("locked", true)
            )
        }
        val locationByName = locations.associateBy { it.name.trim().lowercase() }
        val episodes = root.array("episodes").take(12).mapIndexed { episodeIndex, value ->
            val e = value.obj()
            val scenes = e.array("scenes").take(12).mapIndexed { sceneIndex, sceneValue ->
                val s = sceneValue.obj()
                val locationName = s.text("locationName").take(160)
                val location = locationByName[locationName.trim().lowercase()]
                val names = s.array("characters").mapNotNull { (it as? String)?.take(120) }.take(30)
                val ids = names.mapNotNull { characterByName[it.trim().lowercase()]?.id }.distinct()
                val shots = s.array("shots").take(6).mapIndexed { shotIndex, shotValue ->
                    val sh = shotValue.obj()
                    CinematicShot(
                        number = shotIndex + 1, framing = sh.text("framing").take(120), cameraMove = sh.text("cameraMove").take(200),
                        angle = sh.text("angle").take(120), lens = sh.text("lens").take(80), composition = sh.text("composition").take(500),
                        action = sh.text("action").take(1200), durationSeconds = sh.number("durationSeconds", 5).toInt().coerceIn(1, 30)
                    )
                }
                val scene = CinematicScene(
                    id = s.text("id").ifBlank { "${episodeIndex + 1}-${sceneIndex + 1}-${UUID.randomUUID()}" },
                    number = sceneIndex + 1, title = s.text("title").ifBlank { "مشهد ${sceneIndex + 1}" }.take(160),
                    locationId = location?.id.orEmpty(), locationName = locationName,
                    time = s.text("time").take(120), characterIds = ids,
                    objective = s.text("objective").take(1000), conflict = s.text("conflict").take(1200),
                    visualScript = s.text("visualScript").take(5000), dialogue = s.text("dialogue").take(5000),
                    audioPrompt = s.text("audioPrompt").take(2500), continuityBefore = s.text("continuityBefore").take(1500),
                    continuityAfter = s.text("continuityAfter").take(1500), importance = s.text("importance").ifBlank { "تطور" }.take(80),
                    durationSeconds = s.number("durationSeconds", 12).toInt().coerceIn(3, 180), shots = shots
                )
                scene.copy(
                    videoPrompt = CinematicPromptComposer.videoPrompt(scene, chars, location, root.text("style"), root.text("era")),
                    imagePrompt = "${root.text("style")}; ${root.text("era")}; ${location?.backgroundPrompt.orEmpty()}; ${scene.visualScript}; first frame, cinematic composition, ${scene.characterIds.mapNotNull { id -> chars.firstOrNull { it.id == id }?.identityPrompt }.joinToString("; ")}".take(5000),
                    firstFramePrompt = "First frame, clear stable character identity and wardrobe, fixed location layout and lighting: ${scene.visualScript}".take(3000),
                    shots = shots.map { shot -> shot.copy(videoPrompt = CinematicPromptComposer.shotVideoPrompt(scene, shot, chars, location, root.text("style"), root.text("era"))) }
                )
            }
            CinematicEpisode(
                number = e.number("number", episodeIndex + 1).coerceIn(1, 12),
                title = e.text("title").ifBlank { "الحلقة ${episodeIndex + 1}" }.take(160),
                synopsis = e.text("synopsis").take(2500), scenes = scenes
            )
        }
        val document = CinematicDocument(
            schemaVersion = VERSION,
            projectId = root.number("projectId", 0L),
            title = root.text("title").ifBlank { "مشروع سينمائي" }.take(200),
            format = root.text("projectFormat").ifBlank { "film" }.take(80),
            language = root.text("language").ifBlank { "ar" }.take(40),
            era = root.text("era").ifBlank { "غير محددة" }.take(120),
            style = root.text("style").ifBlank { "واقعي سينمائي" }.take(120),
            tone = root.text("tone").ifBlank { "درامي" }.take(120),
            aspectRatio = root.text("aspectRatio").ifBlank { "16:9" }.take(20),
            targetMinutes = root.number("targetMinutes", 10).toInt().coerceIn(1, 240),
            sourceText = root.text("sourceText").take(30_000),
            premise = root.text("premise").take(3000), synopsis = root.text("synopsis").take(6000),
            theme = root.text("theme").take(2000), conflict = root.text("conflict").take(3000),
            ending = root.text("ending").take(4000), structure = root.text("structure").take(500),
            fullScript = root.text("fullScript").take(120_000), worldBible = root.text("worldBible").take(10_000),
            characters = chars, relationships = relationships, locations = locations, episodes = episodes,
            continuityWarnings = root.array("continuityWarnings").mapNotNull { it as? String }.take(300),
            updatedAt = root.number("updatedAt", System.currentTimeMillis())
        )
        validate(document)
        return document
    }

    /** Parse the provider's JSON and safely apply user-selected project settings. */
    fun fromGeneration(raw: String, source: String, title: String, options: CinematicOptions): CinematicDocument {
        val clean = raw.trim().removePrefix("```json").removePrefix("```JSON").removePrefix("```").removeSuffix("```").trim()
        val start = clean.indexOf('{')
        val end = clean.lastIndexOf('}')
        require(start >= 0 && end > start) { "لم يُرجع المحرك حزمة JSON منظمة." }
        val parsed = decode(clean.substring(start, end + 1))
        return parsed.copy(
            title = parsed.title.takeIf { it.isNotBlank() && it != "مشروع سينمائي" } ?: title.ifBlank { "مشروع سينمائي" },
            format = options.format, language = options.language, era = options.era, style = options.style,
            tone = options.tone, aspectRatio = options.aspectRatio, targetMinutes = options.targetMinutes,
            sourceText = source.take(30_000)
        )
    }

    fun localDraft(source: String, title: String, options: CinematicOptions): CinematicDocument {
        val mainCharacter = CinematicCharacter(
            id = "character-main", name = "الشخصية المحورية (افتراضية)", role = "البطل/البطلة — عدّل التفاصيل بما يناسب قصتك",
            appearance = "لم يحدد المصدر مظهراً؛ أضف وصفاً ثابتاً قبل توليد أي صورة.",
            wardrobe = "ملابس غير محددة — راجع ملاءمتها للحقبة والمشهد.",
            voiceProfile = "غير محدد؛ اختر طبقة ونبرة مناسبة.", speechStyle = "يتبع الحوار المعتمد في السيناريو.",
            motivation = "تُستخلص من الفكرة: ${source.take(300)}", arc = "يُراجع بعد تحديد نهاية القصة.",
            identityPrompt = "هوية بصرية غير محددة بعد؛ لا تخترع تفاصيل الوجه تلقائياً.",
            negativeRules = "لا تغير ملامح الوجه أو العمر أو الشعر أو الملابس الأساسية دون قرار سردي."
        )
        val loc = CinematicLocation(
            id = "location-main", name = "الموقع الرئيسي (افتراضي)", era = options.era,
            kind = "يُحدد عند مراجعة المسودة", description = "استناداً إلى فكرة المستخدم: ${source.take(400)}",
            keyObjects = "راجع الأشياء الثابتة قبل متابعة المشاهد.", lighting = "تُحدد حسب وقت المشهد.",
            backgroundPrompt = "${options.era}؛ ${source.take(500)}؛ ثبّت التخطيط والألوان والعناصر بين عودة المشاهد إلى الموقع."
        )
        val safeOptions = options.bounded()
        val beatTitles = listOf("التأسيس", "التصاعد", "الذروة والخاتمة")
        val beats = listOf("تقديم العالم والشخصية والسؤال الدرامي", "اختبار الهدف وإظهار عائق واضح", "مواجهة العاقبة وترك نهاية قابلة للمراجعة")
        val episodes = (1..safeOptions.episodes).map { episodeNo ->
            val scenes = (1..safeOptions.scenesPerEpisode).map { sceneNo ->
                val beatIndex = (sceneNo - 1) % beats.size
                val script = "${beats[beatIndex]}. فكرة المصدر: ${source.take(700)}"
                val base = CinematicScene(
                    id = "episode-$episodeNo-scene-$sceneNo", number = sceneNo,
                    title = "${beatTitles[beatIndex]}${if (sceneNo > 3) " · متابعة $sceneNo" else ""}",
                    locationId = loc.id, locationName = loc.name, time = "يُحدد حسب الاستمرارية",
                    characterIds = listOf(mainCharacter.id), objective = beats[beatIndex],
                    conflict = "راجع العائق الدرامي؛ لا تفترض حقيقة لم يذكرها صاحب الفكرة.",
                    visualScript = script,
                    dialogue = "[${mainCharacter.name} — حوار يُكتب بعد اعتماد دوافع الشخصية]",
                    audioPrompt = "أصوات البيئة والموسيقى غير محددة؛ اخترها بعد اعتماد الحالة الشعورية.",
                    continuityBefore = if (episodeNo == 1 && sceneNo == 1) "افتتاح القصة" else "تابع نتيجة المشهد السابق مع حفظ حالة الشخصيات والأشياء.",
                    continuityAfter = if (sceneNo == safeOptions.scenesPerEpisode) "تحول/نهاية الحلقة يحتاج اعتماد المستخدم" else "سجّل التغيير الناتج قبل المشهد التالي.",
                    importance = when (beatIndex) { 0 -> "افتتاح"; 1 -> "تصعيد"; else -> "ذروة/ختام" },
                    durationSeconds = 12,
                    shots = (1..safeOptions.shotsPerScene).map { shotNo ->
                        CinematicShot(shotNo, if (shotNo == 1) "لقطة واسعة تأسيسية" else "لقطة متوسطة/قريبة", "حركة بطيئة واحدة", "مستوى العين", "35mm", "مركز بصري واضح", script, 5)
                    }
                )
                base.copy(
                    videoPrompt = CinematicPromptComposer.videoPrompt(base, listOf(mainCharacter), loc, options.style, options.era),
                    imagePrompt = "${CinematicStyleCatalog.guidance(options.style)} ${loc.backgroundPrompt} $script",
                    firstFramePrompt = "إطار افتتاحي ثابت؛ وجه وهوية وملابس واضحة؛ خلفية ${loc.backgroundPrompt}"
                )
            }
            CinematicEpisode(
                episodeNo,
                if (safeOptions.episodes == 1) "الفصل الأول — مسودة محلية" else "الحلقة $episodeNo — مسودة محلية",
                "هيكل أولي للحلقة من الفكرة، راجعه وأضف التفاصيل قبل الاعتماد.",
                scenes
            )
        }
        val allScenes = episodes.flatMap { it.scenes }
        return CinematicDocument(
            title = title.ifBlank { "مشروع سينمائي" }, format = options.format, language = options.language,
            era = options.era, style = options.style, tone = options.tone, aspectRatio = options.aspectRatio,
            targetMinutes = options.targetMinutes, sourceText = source.take(30_000),
            premise = source.take(1000), synopsis = "مسودة محلية أولية مبنية على الفكرة المدخلة؛ ليست بديلاً عن مراجعة الحبكة.",
            theme = "يحدده المؤلف بعد مراجعة المقصد.", conflict = "يحتاج إلى اعتماد وتفصيل من المؤلف.",
            ending = "نهاية مفتوحة للمراجعة — لم يُفترض حل نهائي.",
            structure = "تأسيس → تصاعد → ذروة/ختام (هيكل أولي)",
            fullScript = episodes.joinToString("\n\n") { episode -> "## ${episode.title}\n" + episode.scenes.joinToString("\n\n") { ".${it.title} - ${it.locationName} - ${it.time}\n\n${it.visualScript}\n\n${it.dialogue}" } },
            worldBible = "${options.era}. ${CinematicEraCatalog.guidance(options.era)}\n${CinematicStyleCatalog.guidance(options.style)}\nالمصدر: ${source.take(2000)}",
            characters = listOf(mainCharacter), locations = listOf(loc), episodes = episodes
        )
    }

    fun validate(document: CinematicDocument) {
        require(document.schemaVersion in 1..VERSION)
        require(document.title.isNotBlank() && document.title.length <= 200)
        require(document.sourceText.length <= 30_000)
        require(document.characters.size <= 300 && document.locations.size <= 300 && document.episodes.size <= 12)
        require(document.episodes.all { it.scenes.size <= 12 })
        require(document.episodes.flatMap { it.scenes }.all { it.shots.size <= 6 })
        require((document.fullScript.length + document.worldBible.length + document.synopsis.length) <= 150_000)
        require(document.characters.all { it.name.isNotBlank() })
        require(document.locations.all { it.name.isNotBlank() })
        require(SimpleJson.utf8Length(encodeUnchecked(document)) <= MAX_DOCUMENT_CHARS)
    }

    private fun toMap(d: CinematicDocument): Map<String, Any?> = linkedMapOf(
        "format" to FORMAT, "version" to VERSION, "projectId" to d.projectId,
        "title" to d.title, "projectFormat" to d.format, "language" to d.language, "era" to d.era,
        "style" to d.style, "tone" to d.tone, "aspectRatio" to d.aspectRatio, "targetMinutes" to d.targetMinutes,
        "sourceText" to d.sourceText, "premise" to d.premise, "synopsis" to d.synopsis, "theme" to d.theme,
        "conflict" to d.conflict, "ending" to d.ending, "structure" to d.structure, "fullScript" to d.fullScript,
        "worldBible" to d.worldBible, "continuityWarnings" to d.continuityWarnings,
        "updatedAt" to d.updatedAt,
        "characters" to d.characters.map { c -> mapOf(
            "id" to c.id, "name" to c.name, "role" to c.role, "age" to c.age, "appearance" to c.appearance,
            "wardrobe" to c.wardrobe, "voiceProfile" to c.voiceProfile, "speechStyle" to c.speechStyle,
            "personality" to c.personality, "motivation" to c.motivation, "arc" to c.arc,
            "identityPrompt" to c.identityPrompt, "negativeRules" to c.negativeRules, "seed" to c.seed, "locked" to c.locked
        ) },
        "relationships" to d.relationships.map { r -> mapOf(
            "id" to r.id,
            "from" to d.characters.firstOrNull { it.id == r.fromCharacterId }?.name.orEmpty(),
            "to" to d.characters.firstOrNull { it.id == r.toCharacterId }?.name.orEmpty(),
            "nature" to r.nature, "evolution" to r.evolution
        ) },
        "locations" to d.locations.map { l -> mapOf(
            "id" to l.id, "name" to l.name, "era" to l.era, "kind" to l.kind,
            "description" to l.description, "keyObjects" to l.keyObjects, "lighting" to l.lighting,
            "backgroundPrompt" to l.backgroundPrompt, "locked" to l.locked
        ) },
        "episodes" to d.episodes.map { e -> mapOf(
            "number" to e.number, "title" to e.title, "synopsis" to e.synopsis,
            "scenes" to e.scenes.map { s -> mapOf(
                "id" to s.id, "number" to s.number, "title" to s.title, "locationId" to s.locationId,
                "locationName" to s.locationName, "time" to s.time, "characterIds" to s.characterIds,
                "characters" to s.characterIds.mapNotNull { id -> d.characters.firstOrNull { it.id == id }?.name },
                "objective" to s.objective, "conflict" to s.conflict, "visualScript" to s.visualScript,
                "dialogue" to s.dialogue, "audioPrompt" to s.audioPrompt, "videoPrompt" to s.videoPrompt,
                "imagePrompt" to s.imagePrompt, "firstFramePrompt" to s.firstFramePrompt, "negativePrompt" to s.negativePrompt,
                "continuityBefore" to s.continuityBefore, "continuityAfter" to s.continuityAfter,
                "importance" to s.importance, "durationSeconds" to s.durationSeconds,
                "shots" to s.shots.map { sh -> mapOf(
                    "number" to sh.number, "framing" to sh.framing, "cameraMove" to sh.cameraMove,
                    "angle" to sh.angle, "lens" to sh.lens, "composition" to sh.composition,
                    "action" to sh.action, "durationSeconds" to sh.durationSeconds,
                    "videoPrompt" to sh.videoPrompt, "negativePrompt" to sh.negativePrompt
                ) }
            ) }
        ) }
    )

    private fun encodeUnchecked(document: CinematicDocument) = SimpleJson.stringify(toMap(document))

    private fun Map<*, *>.text(key: String) = this[key] as? String ?: ""
    private fun Map<*, *>.number(key: String, fallback: Long) = (this[key] as? Number)?.toLong() ?: fallback
    private fun Map<*, *>.number(key: String, fallback: Int) = (this[key] as? Number)?.toInt() ?: fallback
    private fun Map<*, *>.boolean(key: String, fallback: Boolean) = this[key] as? Boolean ?: fallback
    private fun Map<*, *>.array(key: String) = this[key] as? List<*> ?: emptyList<Any?>()
    private fun Any?.obj() = this as? Map<*, *> ?: emptyMap<Any?, Any?>()
}
