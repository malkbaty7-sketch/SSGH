package com.forgeprom.studio.core.backup

/** حدود صريحة تمنع ملفات ضخمة أو مشوّهة من إغراق الذاكرة أو قاعدة البيانات. */
object BackupRules {
    const val FORMAT = "forgeprom.backup"
    const val VERSION = 4
    const val PREVIOUS_VERSION = 1
    const val MAX_FILE_BYTES = 8 * 1024 * 1024
    const val MAX_PROJECTS = 2_000
    const val MAX_PROMPTS = 20_000
    const val MAX_PROMPT_VERSIONS = 100_000
    const val MAX_CHILDREN = 20_000
    const val MAX_CONVERSATIONS = 20_000
    const val MAX_MESSAGES = 100_000
    const val MAX_BOOKS = 1_000
    const val MAX_BOOK_PARTS = 100_000
    const val MAX_NAME_CHARS = 200
    const val MAX_TEXT_CHARS = 400_000
    const val MAX_JSON_CHARS = 400_000
    const val MAX_BOOK_PART_CHARS = 10_000
    const val MAX_EPISODES = 1_000
    const val MAX_CHARACTERS = 1_000
    const val MAX_EPISODE_JSON_CHARS = 400_000
    // الغلاف المشفر أكبر من النص الصريح بنحو الثلث (Base64)؛ سقف قراءته أوسع
    // بينما يبقى سقف النص الصريح بعد فك التشفير هو MAX_FILE_BYTES نفسه.
    const val MAX_ENCRYPTED_FILE_BYTES = 12 * 1024 * 1024
}

data class BackupProject(
    val id: Long,
    val name: String,
    val description: String = "",
    val kind: String = "prompt",
    val tags: String = "",
    val isPinned: Boolean = false,
    val isArchived: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

data class BackupPrompt(
    val id: Long,
    val projectId: Long,
    val title: String,
    val content: String,
    val language: String = "ar",
    val qualityScore: Int = 0,
    val goal: String = "",
    val tech: String = "",
    val isImageInspired: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

data class BackupPromptVersion(
    val id: Long,
    val promptId: Long,
    val title: String,
    val content: String,
    val createdAt: Long = 0L
)

data class BackupAnalysis(
    val id: Long,
    val projectId: Long,
    val summary: String,
    val intent: String = "",
    val goalsJson: String = "[]",
    val featuresJson: String = "[]",
    val requirementsJson: String = "[]",
    val constraintsJson: String = "[]",
    val assumptionsJson: String = "[]",
    val questionsJson: String = "[]",
    val createdAt: Long = 0L
)

data class BackupEditorFile(
    val id: Long,
    val projectId: Long,
    val fileName: String,
    val language: String = "plaintext",
    val content: String = "",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

data class BackupImageAnalysis(
    val id: Long,
    val projectId: Long,
    val screenType: String,
    val componentsJson: String = "[]",
    val colorsJson: String = "{}",
    val layout: String = "",
    val statesJson: String = "[]",
    val assumptionsJson: String = "[]",
    val confidence: Float = 0f,
    val createdAt: Long = 0L
)

data class BackupConversation(
    val id: Long,
    val projectId: Long,
    val title: String,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

data class BackupMessage(
    val id: Long,
    val conversationId: Long,
    val role: String,
    val content: String,
    val createdAt: Long = 0L
)

data class BackupStoryBook(
    val id: String,
    val projectId: Long = 0,
    val promptId: Long = 0,
    val title: String,
    val sourceName: String = "",
    val sourceType: String = "text",
    val partCount: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

data class BackupStoryBookPart(
    val bookId: String,
    val partIndex: Int,
    val content: String
)

/** لوحة حلقة SH01..SH20 كما تُحفظ (JSON حزمة الحلقة نفسه). */
data class BackupEpisode(
    val id: String,
    val title: String,
    val boardJson: String,
    val updatedAt: Long = 0L
)

data class BackupCharacter(
    val id: String,
    val name: String,
    val identityPrompt: String,
    val wardrobe: String = "",
    val negativeRules: String = "",
    val updatedAt: Long = 0L
)

/**
 * مستند النسخ الاحتياطي — يعرض مشاريع المستخدم وموجّاته وملحقاتها.
 *
 * لا يحتوي مفاتيح API ولا إعدادات الجهاز ولا مسودات المحرر غير المحفوظة.
 */
data class BackupDocument(
    val exportedAt: String,
    val sourceVersion: Int = BackupRules.VERSION,
    val projects: List<BackupProject> = emptyList(),
    val prompts: List<BackupPrompt> = emptyList(),
    val promptVersions: List<BackupPromptVersion> = emptyList(),
    val analyses: List<BackupAnalysis> = emptyList(),
    val editorFiles: List<BackupEditorFile> = emptyList(),
    val imageAnalyses: List<BackupImageAnalysis> = emptyList(),
    val conversations: List<BackupConversation> = emptyList(),
    val messages: List<BackupMessage> = emptyList(),
    val storyBooks: List<BackupStoryBook> = emptyList(),
    val storyBookParts: List<BackupStoryBookPart> = emptyList(),
    val episodes: List<BackupEpisode> = emptyList(),
    val characters: List<BackupCharacter> = emptyList()
) {

    val isEmpty: Boolean
        get() = projects.isEmpty() && prompts.isEmpty() && promptVersions.isEmpty() && analyses.isEmpty() &&
            editorFiles.isEmpty() && imageAnalyses.isEmpty() && conversations.isEmpty() &&
            messages.isEmpty() && storyBooks.isEmpty() && storyBookParts.isEmpty() &&
            episodes.isEmpty() && characters.isEmpty()

    /** نسخة بلا كتب: تقسيم يبقي كل ملف ضمن سقف التوافق 8 MiB. */
    fun withoutBooks(): BackupDocument = copy(storyBooks = emptyList(), storyBookParts = emptyList())

    /** ملف كتب فقط: يُستعاد دمجًا كأي نسخة، والكتب الموجودة تُتخطى. */
    fun booksOnly(): BackupDocument = copy(
        projects = emptyList(), prompts = emptyList(), promptVersions = emptyList(),
        analyses = emptyList(), editorFiles = emptyList(), imageAnalyses = emptyList(),
        conversations = emptyList(), messages = emptyList(),
        episodes = emptyList(), characters = emptyList()
    )

    fun toJson(): String {
        val bookBytes = storyBookParts.sumOf { SimpleJson.utf8Length(it.content) }
        require(bookBytes <= BackupRules.MAX_FILE_BYTES) { "Story books are too large for one backup" }
        require(promptVersions.size <= BackupRules.MAX_PROMPT_VERSIONS) { "Too many prompt versions" }
        require(promptVersions.all { it.content.length <= BackupRules.MAX_TEXT_CHARS && it.title.length <= BackupRules.MAX_NAME_CHARS }) {
            "Prompt version is too large"
        }
        require(storyBooks.size <= BackupRules.MAX_BOOKS) { "Too many story books" }
        require(storyBookParts.size <= BackupRules.MAX_BOOK_PARTS) { "Too many story book parts" }
        require(storyBookParts.all { it.content.length <= BackupRules.MAX_BOOK_PART_CHARS }) {
            "Story book part is too large"
        }
        require(episodes.size <= BackupRules.MAX_EPISODES) { "Too many episodes" }
        require(episodes.all { it.boardJson.length <= BackupRules.MAX_EPISODE_JSON_CHARS }) {
            "Episode is too large"
        }
        require(characters.size <= BackupRules.MAX_CHARACTERS) { "Too many characters" }
        // بصمة سلامة اختيارية (تعميق 2): تُحسب على الحمولة دون حقلها،
        // والقارئ الأقدم يتجاهل الحقل فلا ينكسر، والعبث بأي محتوى يُرفض.
        val payload = payloadMap()
        val payloadJson = SimpleJson.stringifyLimited(payload, BackupRules.MAX_FILE_BYTES)
        val withChecksum = LinkedHashMap(payload)
        withChecksum["checksum"] = BackupIntegrity.sha256Hex(payloadJson)
        val json = SimpleJson.stringifyLimited(withChecksum, BackupRules.MAX_FILE_BYTES)
        if (SimpleJson.utf8Length(json) > BackupRules.MAX_FILE_BYTES) {
            throw JsonSizeLimitException("Backup exceeds ${BackupRules.MAX_FILE_BYTES} UTF-8 bytes")
        }
        return json
    }

    /** بصمة هذا المستند كما ستُكتب في الملف — للمعاينة والتحقق. */
    fun checksum(): String =
        BackupIntegrity.sha256Hex(
            SimpleJson.stringifyLimited(payloadMap(), BackupRules.MAX_FILE_BYTES)
        )

    private fun payloadMap(): LinkedHashMap<String, Any?> = linkedMapOf(
        "format" to BackupRules.FORMAT,
        "version" to BackupRules.VERSION,
        "exportedAt" to exportedAt,
        "projects" to projects.map { it.toMap() },
        "prompts" to prompts.map { it.toMap() },
        "promptVersions" to promptVersions.map { it.toMap() },
        "analyses" to analyses.map { it.toMap() },
        "editorFiles" to editorFiles.map { it.toMap() },
        // ثقة مقيدة 0..1 حتى تتطابق بصمة التصدير مع بصمة إعادة القراءة.
        "imageAnalyses" to imageAnalyses.map {
            it.copy(confidence = it.confidence.coerceIn(0f, 1f)).toMap()
        },
        "conversations" to conversations.map { it.toMap() },
        "messages" to messages.map { it.toMap() },
        "storyBooks" to storyBooks.map { it.toMap() },
        "storyBookParts" to storyBookParts.map { it.toMap() },
        // حقول إضافية اختيارية: قارئ v4 الأقدم يتجاهلها ولا ينكسر.
        "episodes" to episodes.map { it.toMap() },
        "characters" to characters.map { it.toMap() }
    )

    companion object {

        fun fromJson(text: String): BackupDocument {
            require(SimpleJson.utf8Length(text) <= BackupRules.MAX_FILE_BYTES) { "Backup file is too large" }
            val root = SimpleJson.parse(text) as? Map<*, *>
                ?: throw IllegalArgumentException("Backup root must be a JSON object")
            val format = root["format"] as? String
            require(format == BackupRules.FORMAT) { "Not a Forgeprom backup file" }
            val version = root.longField("version", 0L)
            require(version in BackupRules.PREVIOUS_VERSION.toLong()..BackupRules.VERSION.toLong()) {
                "Unsupported backup version: $version"
            }

            val projectsRaw = root.listField("projects")
            val promptsRaw = root.listField("prompts")
            val promptVersionsRaw = root.listField("promptVersions")
            val analysesRaw = root.listField("analyses")
            val editorFilesRaw = root.listField("editorFiles")
            val imageAnalysesRaw = root.listField("imageAnalyses")
            val conversationsRaw = root.listField("conversations")
            val messagesRaw = root.listField("messages")
            val storyBooksRaw = root.listField("storyBooks")
            val storyBookPartsRaw = root.listField("storyBookParts")
            val episodesRaw = root.listField("episodes")
            val charactersRaw = root.listField("characters")
            require(projectsRaw.size <= BackupRules.MAX_PROJECTS) { "Too many projects" }
            require(promptsRaw.size <= BackupRules.MAX_PROMPTS) { "Too many prompts" }
            require(promptVersionsRaw.size <= BackupRules.MAX_PROMPT_VERSIONS) { "Too many prompt versions" }
            val promptVersionIds = promptVersionsRaw.mapIndexed { i, item ->
                item.objectField("promptVersions", i).longField("id", 0L)
            }
            require(promptVersionIds.all { it > 0L } && promptVersionIds.distinct().size == promptVersionIds.size) {
                "Duplicate or invalid prompt version ids"
            }
            require(analysesRaw.size <= BackupRules.MAX_CHILDREN) { "Too many analyses" }
            require(editorFilesRaw.size <= BackupRules.MAX_CHILDREN) { "Too many editor files" }
            require(imageAnalysesRaw.size <= BackupRules.MAX_CHILDREN) { "Too many image analyses" }
            require(conversationsRaw.size <= BackupRules.MAX_CONVERSATIONS) { "Too many conversations" }
            require(messagesRaw.size <= BackupRules.MAX_MESSAGES) { "Too many messages" }
            require(storyBooksRaw.size <= BackupRules.MAX_BOOKS) { "Too many story books" }
            require(storyBookPartsRaw.size <= BackupRules.MAX_BOOK_PARTS) { "Too many story book parts" }
            require(episodesRaw.size <= BackupRules.MAX_EPISODES) { "Too many episodes" }
            require(charactersRaw.size <= BackupRules.MAX_CHARACTERS) { "Too many characters" }
            val episodeIds = episodesRaw.map { (it as? Map<*, *>)?.get("id") as? String ?: "" }
            require(episodeIds.all { it.isNotBlank() } && episodeIds.distinct().size == episodeIds.size) {
                "Duplicate or invalid episode ids"
            }
            val characterIds = charactersRaw.map { (it as? Map<*, *>)?.get("id") as? String ?: "" }
            require(characterIds.all { it.isNotBlank() } && characterIds.distinct().size == characterIds.size) {
                "Duplicate or invalid character ids"
            }
            val bookIds = storyBooksRaw.mapIndexed { i, item ->
                (item as? Map<*, *>)?.get("id") as? String ?: ""
            }
            require(bookIds.all { it.isNotBlank() } && bookIds.distinct().size == bookIds.size) {
                "Duplicate or invalid story book ids"
            }
            val partKeys = storyBookPartsRaw.mapIndexed { i, item ->
                val m = item as? Map<*, *>
                ((m?.get("bookId") as? String) ?: "") to (m?.get("partIndex") as? Number)?.toLong()
            }
            require(partKeys.all { it.first.isNotBlank() && it.second != null } && partKeys.distinct().size == partKeys.size) {
                "Duplicate or invalid story book parts"
            }

            val document = BackupDocument(
                exportedAt = root["exportedAt"] as? String ?: "",
                sourceVersion = version.toInt(),
                projects = projectsRaw.mapIndexed { i, item -> project(item.objectField("projects", i)) },
                prompts = promptsRaw.mapIndexed { i, item -> prompt(item.objectField("prompts", i)) },
                promptVersions = promptVersionsRaw.mapIndexed { i, item -> promptVersion(item.objectField("promptVersions", i)) },
                analyses = analysesRaw.mapIndexed { i, item -> analysis(item.objectField("analyses", i)) },
                editorFiles = editorFilesRaw.mapIndexed { i, item -> editorFile(item.objectField("editorFiles", i)) },
                imageAnalyses = imageAnalysesRaw.mapIndexed { i, item ->
                    imageAnalysis(item.objectField("imageAnalyses", i))
                },
                conversations = conversationsRaw.mapIndexed { i, item ->
                    conversation(item.objectField("conversations", i))
                },
                messages = messagesRaw.mapIndexed { i, item ->
                    message(item.objectField("messages", i))
                },
                storyBooks = storyBooksRaw.mapIndexed { i, item ->
                    storyBook(item.objectField("storyBooks", i))
                },
                storyBookParts = storyBookPartsRaw.mapIndexed { i, item ->
                    storyBookPart(item.objectField("storyBookParts", i))
                },
                episodes = episodesRaw.mapIndexed { i, item -> episode(item.objectField("episodes", i)) },
                characters = charactersRaw.mapIndexed { i, item ->
                    character(item.objectField("characters", i))
                }
            )
            // بصمة سلامة إن وُجدت (تعميق 2): عبث بأي محتوى بعد التصدير
            // يُرفض صراحة؛ غيابها في ملفات v1–v4 القديمة يبقى مقبولًا.
            val declaredChecksum = root["checksum"] as? String
            if (declaredChecksum != null) {
                require(
                    BackupIntegrity.checksumMatches(declaredChecksum, document.checksum())
                ) { "Backup checksum mismatch: file was modified after export" }
            }
            return document
        }

        private fun project(m: Map<String, Any?>): BackupProject {
            val id = m.longField("id", 0L)
            return BackupProject(
                id = id,
                name = m.textField("name", BackupRules.MAX_NAME_CHARS),
                description = m.textField("description", BackupRules.MAX_TEXT_CHARS),
                kind = m.textField("kind", 32, "prompt"),
                tags = m.textField("tags", 500),
                isPinned = m.boolField("isPinned"),
                isArchived = m.boolField("isArchived"),
                createdAt = m.longField("createdAt", 0L),
                updatedAt = m.longField("updatedAt", 0L)
            )
        }

        private fun prompt(m: Map<String, Any?>): BackupPrompt = BackupPrompt(
            id = m.longField("id", 0L),
            projectId = m.longField("projectId", 0L),
            title = m.textField("title", BackupRules.MAX_NAME_CHARS),
            content = m.textField("content", BackupRules.MAX_TEXT_CHARS),
            language = m.textField("language", 16, "ar"),
            qualityScore = m.longField("qualityScore", 0L).coerceIn(0L, 100L).toInt(),
            goal = m.textField("goal", BackupRules.MAX_TEXT_CHARS),
            tech = m.textField("tech", BackupRules.MAX_TEXT_CHARS),
            isImageInspired = m.boolField("isImageInspired"),
            createdAt = m.longField("createdAt", 0L),
            updatedAt = m.longField("updatedAt", 0L)
        )

        private fun promptVersion(m: Map<String, Any?>): BackupPromptVersion = BackupPromptVersion(
            id = m.longField("id", 0L),
            promptId = m.longField("promptId", 0L),
            title = m.textField("title", BackupRules.MAX_NAME_CHARS),
            content = m.textField("content", BackupRules.MAX_TEXT_CHARS),
            createdAt = m.longField("createdAt", 0L)
        )

        private fun analysis(m: Map<String, Any?>): BackupAnalysis = BackupAnalysis(
            id = m.longField("id", 0L),
            projectId = m.longField("projectId", 0L),
            summary = m.textField("summary", BackupRules.MAX_TEXT_CHARS),
            intent = m.textField("intent", BackupRules.MAX_NAME_CHARS),
            goalsJson = m.textField("goalsJson", BackupRules.MAX_JSON_CHARS, "[]"),
            featuresJson = m.textField("featuresJson", BackupRules.MAX_JSON_CHARS, "[]"),
            requirementsJson = m.textField("requirementsJson", BackupRules.MAX_JSON_CHARS, "[]"),
            constraintsJson = m.textField("constraintsJson", BackupRules.MAX_JSON_CHARS, "[]"),
            assumptionsJson = m.textField("assumptionsJson", BackupRules.MAX_JSON_CHARS, "[]"),
            questionsJson = m.textField("questionsJson", BackupRules.MAX_JSON_CHARS, "[]"),
            createdAt = m.longField("createdAt", 0L)
        )

        private fun editorFile(m: Map<String, Any?>): BackupEditorFile = BackupEditorFile(
            id = m.longField("id", 0L),
            projectId = m.longField("projectId", 0L),
            fileName = m.textField("fileName", BackupRules.MAX_NAME_CHARS),
            language = m.textField("language", 32, "plaintext"),
            content = m.textField("content", BackupRules.MAX_TEXT_CHARS),
            createdAt = m.longField("createdAt", 0L),
            updatedAt = m.longField("updatedAt", 0L)
        )

        private fun imageAnalysis(m: Map<String, Any?>): BackupImageAnalysis = BackupImageAnalysis(
            id = m.longField("id", 0L),
            projectId = m.longField("projectId", 0L),
            screenType = m.textField("screenType", BackupRules.MAX_NAME_CHARS),
            componentsJson = m.textField("componentsJson", BackupRules.MAX_JSON_CHARS, "[]"),
            colorsJson = m.textField("colorsJson", BackupRules.MAX_JSON_CHARS, "{}"),
            layout = m.textField("layout", BackupRules.MAX_TEXT_CHARS),
            statesJson = m.textField("statesJson", BackupRules.MAX_JSON_CHARS, "[]"),
            assumptionsJson = m.textField("assumptionsJson", BackupRules.MAX_JSON_CHARS, "[]"),
            confidence = m.doubleField("confidence", 0.0).coerceIn(0.0, 1.0).toFloat(),
            createdAt = m.longField("createdAt", 0L)
        )

        private fun conversation(m: Map<String, Any?>): BackupConversation = BackupConversation(
            id = m.longField("id", 0L),
            projectId = m.longField("projectId", 0L),
            title = m.textField("title", BackupRules.MAX_NAME_CHARS),
            createdAt = m.longField("createdAt", 0L),
            updatedAt = m.longField("updatedAt", 0L)
        )

        private fun message(m: Map<String, Any?>): BackupMessage = BackupMessage(
            id = m.longField("id", 0L),
            conversationId = m.longField("conversationId", 0L),
            role = m.textField("role", 16),
            content = m.textField("content", BackupRules.MAX_TEXT_CHARS),
            createdAt = m.longField("createdAt", 0L)
        )

        private fun storyBook(m: Map<String, Any?>): BackupStoryBook {
            val id = m.textField("id", 64)
            require(id.isNotBlank() && id.length <= 64) { "Invalid story book id" }
            val partCount = m.longField("partCount", 0L)
            require(partCount in 0L..BackupRules.MAX_BOOK_PARTS.toLong()) { "Invalid part count" }
            return BackupStoryBook(
                id = id,
                projectId = m.longField("projectId", 0L),
                promptId = m.longField("promptId", 0L),
                title = m.textField("title", BackupRules.MAX_NAME_CHARS),
                sourceName = m.textField("sourceName", BackupRules.MAX_NAME_CHARS),
                sourceType = m.textField("sourceType", 32, "text"),
                partCount = partCount.toInt(),
                createdAt = m.longField("createdAt", 0L),
                updatedAt = m.longField("updatedAt", 0L)
            )
        }

        private fun episode(m: Map<String, Any?>): BackupEpisode {
            val id = m.textField("id", 64)
            require(id.isNotBlank()) { "Invalid episode id" }
            return BackupEpisode(
                id = id,
                title = m.textField("title", BackupRules.MAX_NAME_CHARS),
                boardJson = m.textField("boardJson", BackupRules.MAX_EPISODE_JSON_CHARS),
                updatedAt = m.longField("updatedAt", 0L)
            )
        }

        private fun character(m: Map<String, Any?>): BackupCharacter {
            val id = m.textField("id", 64)
            require(id.isNotBlank()) { "Invalid character id" }
            return BackupCharacter(
                id = id,
                name = m.textField("name", BackupRules.MAX_NAME_CHARS),
                identityPrompt = m.textField("identityPrompt", BackupRules.MAX_TEXT_CHARS),
                wardrobe = m.textField("wardrobe", BackupRules.MAX_TEXT_CHARS),
                negativeRules = m.textField("negativeRules", BackupRules.MAX_TEXT_CHARS),
                updatedAt = m.longField("updatedAt", 0L)
            )
        }

        private fun storyBookPart(m: Map<String, Any?>): BackupStoryBookPart {
            val bookId = m.textField("bookId", 64)
            require(bookId.isNotBlank()) { "Invalid book part id" }
            val partIndex = m.longField("partIndex", 0L)
            require(partIndex in 1L..BackupRules.MAX_BOOK_PARTS.toLong()) { "Invalid part index" }
            return BackupStoryBookPart(
                bookId = bookId,
                partIndex = partIndex.toInt(),
                content = m.textField("content", BackupRules.MAX_BOOK_PART_CHARS)
            )
        }
    }
}

private fun BackupProject.toMap(): Map<String, Any?> = linkedMapOf(
    "id" to id, "name" to name, "description" to description, "kind" to kind, "tags" to tags,
    "isPinned" to isPinned, "isArchived" to isArchived, "createdAt" to createdAt, "updatedAt" to updatedAt
)

private fun BackupPrompt.toMap(): Map<String, Any?> = linkedMapOf(
    "id" to id, "projectId" to projectId, "title" to title, "content" to content,
    "language" to language, "qualityScore" to qualityScore, "goal" to goal, "tech" to tech,
    "isImageInspired" to isImageInspired, "createdAt" to createdAt, "updatedAt" to updatedAt
)

private fun BackupPromptVersion.toMap(): Map<String, Any?> = linkedMapOf(
    "id" to id, "promptId" to promptId, "title" to title, "content" to content, "createdAt" to createdAt
)

private fun BackupAnalysis.toMap(): Map<String, Any?> = linkedMapOf(
    "id" to id, "projectId" to projectId, "summary" to summary, "intent" to intent,
    "goalsJson" to goalsJson, "featuresJson" to featuresJson, "requirementsJson" to requirementsJson,
    "constraintsJson" to constraintsJson, "assumptionsJson" to assumptionsJson,
    "questionsJson" to questionsJson, "createdAt" to createdAt
)

private fun BackupEditorFile.toMap(): Map<String, Any?> = linkedMapOf(
    "id" to id, "projectId" to projectId, "fileName" to fileName, "language" to language,
    "content" to content, "createdAt" to createdAt, "updatedAt" to updatedAt
)

private fun BackupImageAnalysis.toMap(): Map<String, Any?> = linkedMapOf(
    "id" to id, "projectId" to projectId, "screenType" to screenType,
    "componentsJson" to componentsJson, "colorsJson" to colorsJson, "layout" to layout,
    "statesJson" to statesJson, "assumptionsJson" to assumptionsJson,
    "confidence" to confidence, "createdAt" to createdAt
)

private fun BackupConversation.toMap(): Map<String, Any?> = linkedMapOf(
    "id" to id, "projectId" to projectId, "title" to title,
    "createdAt" to createdAt, "updatedAt" to updatedAt
)

private fun BackupMessage.toMap(): Map<String, Any?> = linkedMapOf(
    "id" to id, "conversationId" to conversationId, "role" to role,
    "content" to content, "createdAt" to createdAt
)

private fun BackupStoryBook.toMap(): Map<String, Any?> = linkedMapOf(
    "id" to id, "projectId" to projectId, "promptId" to promptId, "title" to title,
    "sourceName" to sourceName, "sourceType" to sourceType, "partCount" to partCount,
    "createdAt" to createdAt, "updatedAt" to updatedAt
)

private fun BackupStoryBookPart.toMap(): Map<String, Any?> = linkedMapOf(
    "bookId" to bookId, "partIndex" to partIndex, "content" to content
)

private fun BackupEpisode.toMap(): Map<String, Any?> = linkedMapOf(
    "id" to id, "title" to title, "boardJson" to boardJson, "updatedAt" to updatedAt
)

private fun BackupCharacter.toMap(): Map<String, Any?> = linkedMapOf(
    "id" to id, "name" to name, "identityPrompt" to identityPrompt,
    "wardrobe" to wardrobe, "negativeRules" to negativeRules, "updatedAt" to updatedAt
)

private fun Any?.objectField(field: String, index: Int): Map<String, Any?> {
    val map = this as? Map<*, *> ?: throw IllegalArgumentException("$field[$index] must be an object")
    @Suppress("UNCHECKED_CAST")
    return map as Map<String, Any?>
}

private fun Map<*, *>.listField(key: String): List<Any?> {
    val value = this[key] ?: return emptyList()
    return value as? List<*> ?: throw IllegalArgumentException("'$key' must be an array")
}

private fun Map<*, *>.textField(key: String, max: Int, default: String = ""): String {
    val value = this[key] ?: return default
    val text = value as? String ?: throw IllegalArgumentException("'$key' must be a string")
    require(text.length <= max) { "'$key' is too long" }
    return text
}

private fun Map<*, *>.longField(key: String, default: Long): Long {
    val value = this[key] ?: return default
    val number = value as? Number ?: throw IllegalArgumentException("'$key' must be a number")
    return number.toLong()
}

private fun Map<*, *>.doubleField(key: String, default: Double): Double {
    val value = this[key] ?: return default
    val number = value as? Number ?: throw IllegalArgumentException("'$key' must be a number")
    return number.toDouble()
}

private fun Map<*, *>.boolField(key: String, default: Boolean = false): Boolean {
    val value = this[key] ?: return default
    return value as? Boolean ?: throw IllegalArgumentException("'$key' must be a boolean")
}
