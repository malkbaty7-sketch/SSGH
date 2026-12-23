package com.forgeprom.studio.core.cinematic

import com.forgeprom.studio.core.backup.SimpleJson
import com.forgeprom.studio.domain.AspectRatio
import com.forgeprom.studio.domain.CharacterCard
import com.forgeprom.studio.domain.EpisodeBoard
import com.forgeprom.studio.domain.EpisodeShot
import com.forgeprom.studio.domain.ShotStatus

/**
 * ترميز حزمة حلقة واحدة (Markdown للقراءة + JSON للاستيراد).
 * حدود صريحة تمنع ملفات مشوهة من إغراق الذاكرة؛ الاستيراد يتحقق من
 * الصيغة والإصدار وعدد اللقطات قبل أي حفظ.
 */
object EpisodeCodec {
    const val FORMAT = "forgeprom.episode"
    const val VERSION = 1
    const val MAX_JSON_BYTES = 2 * 1024 * 1024
    private const val MAX_TEXT_CHARS = 20_000
    private const val MAX_SHOTS = 60

    fun toJson(board: EpisodeBoard, characters: List<CharacterCard>): String =
        SimpleJson.stringifyLimited(
            linkedMapOf<String, Any?>(
                "format" to FORMAT,
                "version" to VERSION,
                "id" to board.id,
                "title" to board.title,
                "aspect" to board.aspect.name,
                "targetSeconds" to board.targetSeconds,
                "updatedAt" to board.updatedAt,
                "characterIds" to board.characterIds,
                "characters" to characters.map { card ->
                    linkedMapOf<String, Any?>(
                        "id" to card.id,
                        "name" to card.name,
                        "identityPrompt" to card.identityPrompt,
                        "wardrobe" to card.wardrobe,
                        "negativeRules" to card.negativeRules,
                        "updatedAt" to card.updatedAt
                    )
                },
                "shots" to board.shots.map { shot ->
                    linkedMapOf<String, Any?>(
                        "number" to shot.number,
                        "durationSeconds" to shot.durationSeconds,
                        "imagePrompt" to shot.imagePrompt,
                        "motionPrompt" to shot.motionPrompt,
                        "negativePrompt" to shot.negativePrompt,
                        "voiceoverAr" to shot.voiceoverAr,
                        "status" to shot.status.name
                    )
                }
            ),
            MAX_JSON_BYTES
        )

    data class Imported(val board: EpisodeBoard, val characters: List<CharacterCard>)

    fun fromJson(text: String): Imported {
        require(SimpleJson.utf8Length(text) <= MAX_JSON_BYTES) { "Episode file is too large" }
        val root = SimpleJson.parse(text) as? Map<*, *>
            ?: throw IllegalArgumentException("Episode root must be a JSON object")
        require(root["format"] == FORMAT) { "Not a Forgeprom episode file" }
        val version = (root["version"] as? Number)?.toLong() ?: 0L
        require(version == VERSION.toLong()) { "Unsupported episode version: $version" }

        val shotsRaw = root["shots"] as? List<*> ?: throw IllegalArgumentException("'shots' must be an array")
        require(shotsRaw.size in 1..MAX_SHOTS) { "Invalid shot count" }
        val shots = shotsRaw.mapIndexed { index, item ->
            val m = item as? Map<*, *> ?: throw IllegalArgumentException("shots[$index] must be an object")
            EpisodeShot(
                number = intField(m, "number", index + 1).coerceIn(1, MAX_SHOTS),
                durationSeconds = intField(m, "durationSeconds", 10).coerceIn(1, 120),
                imagePrompt = textField(m, "imagePrompt"),
                motionPrompt = textField(m, "motionPrompt"),
                negativePrompt = textField(m, "negativePrompt"),
                voiceoverAr = textField(m, "voiceoverAr"),
                status = runCatching {
                    ShotStatus.valueOf(textField(m, "status", ShotStatus.PLANNED.name))
                }.getOrDefault(ShotStatus.PLANNED)
            )
        }.sortedBy { it.number }
        require(shots.map { it.number }.distinct().size == shots.size) { "Duplicate shot numbers" }

        val charactersRaw = root["characters"] as? List<*> ?: emptyList<Any?>()
        require(charactersRaw.size <= 100) { "Too many characters" }
        val characters = charactersRaw.mapIndexed { index, item ->
            val m = item as? Map<*, *> ?: throw IllegalArgumentException("characters[$index] must be an object")
            val id = textField(m, "id", max = 64)
            require(id.isNotBlank()) { "Invalid character id" }
            CharacterCard(
                id = id,
                name = textField(m, "name", max = 200),
                identityPrompt = textField(m, "identityPrompt"),
                wardrobe = textField(m, "wardrobe"),
                negativeRules = textField(m, "negativeRules"),
                updatedAt = longField(m, "updatedAt")
            )
        }

        val aspect = runCatching {
            AspectRatio.valueOf(textField(root, "aspect", AspectRatio.VERTICAL.name, max = 32))
        }.getOrDefault(AspectRatio.VERTICAL)
        val board = EpisodeBoard(
            id = textField(root, "id", max = 64).ifBlank { "episode-imported" },
            title = textField(root, "title", max = 200).ifBlank { "حلقة مستوردة" },
            aspect = aspect,
            targetSeconds = intField(root, "targetSeconds", EpisodeBoard.TARGET_SECONDS).coerceIn(1, 3600),
            shots = shots,
            characterIds = (root["characterIds"] as? List<*>)
                ?.mapNotNull { (it as? String)?.take(64) } ?: characters.map { it.id },
            updatedAt = longField(root, "updatedAt")
        )
        return Imported(board, characters)
    }

    private fun textField(m: Map<*, *>, key: String, default: String = "", max: Int = MAX_TEXT_CHARS): String {
        val value = m[key] ?: return default
        val text = value as? String ?: throw IllegalArgumentException("'$key' must be a string")
        require(text.length <= max) { "'$key' is too long" }
        return text
    }

    private fun intField(m: Map<*, *>, key: String, default: Int): Int {
        val value = m[key] ?: return default
        return (value as? Number)?.toInt() ?: throw IllegalArgumentException("'$key' must be a number")
    }

    private fun longField(m: Map<*, *>, key: String): Long {
        val value = m[key] ?: return 0L
        return (value as? Number)?.toLong() ?: throw IllegalArgumentException("'$key' must be a number")
    }
}
