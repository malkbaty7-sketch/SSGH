package com.forgeprom.studio.domain

/**
 * لوحة لقطات حلقة (مرحلة 3): SH01..SH20 بمدة كل لقطة ومجموع مستهدف
 * 200 ثانية، لكل لقطة صورة/حركة/سلبي/تعليق صوتي/حالة. محلي بالكامل؛
 * التوليد الخارجي يبقى خارج التطبيق ولا يُدعى غير ذلك.
 */
enum class ShotStatus(val labelAr: String) {
    PLANNED("مخططة"),
    GENERATED("مُولّدة خارجيًا"),
    MERGED("مدموجة")
}

data class EpisodeShot(
    val number: Int,
    val durationSeconds: Int = 10,
    val imagePrompt: String = "",
    val motionPrompt: String = "",
    val negativePrompt: String = CinematicTemplates.BASE_NEGATIVE,
    val voiceoverAr: String = "",
    val status: ShotStatus = ShotStatus.PLANNED
) {
    val code: String get() = "SH" + number.toString().padStart(2, '0')

    /** نص نسخ مستقل للقطة واحدة يلصق في تطبيق التوليد الخارجي. */
    fun copyText(aspect: AspectRatio): String = buildString {
        appendLine("$code · $durationSeconds ثانية · ${aspect.label} · ${status.labelAr}")
        appendLine()
        appendLine("Image prompt:")
        appendLine(imagePrompt)
        appendLine()
        appendLine("Motion prompt:")
        appendLine(motionPrompt)
        appendLine()
        appendLine("Negative prompt:")
        appendLine(negativePrompt)
        if (voiceoverAr.isNotBlank()) {
            appendLine()
            appendLine("التعليق الصوتي:")
            append(voiceoverAr)
        }
    }
}

data class EpisodeBoard(
    val id: String,
    val title: String,
    val aspect: AspectRatio = AspectRatio.VERTICAL,
    val targetSeconds: Int = TARGET_SECONDS,
    val shots: List<EpisodeShot> = defaultShots(),
    val characterIds: List<String> = emptyList(),
    val updatedAt: Long = 0L
) {
    val totalSeconds: Int get() = shots.sumOf { it.durationSeconds }
    val remainingSeconds: Int get() = targetSeconds - totalSeconds
    val isExactTarget: Boolean get() = totalSeconds == targetSeconds

    fun withShot(shot: EpisodeShot): EpisodeBoard =
        copy(shots = shots.map { if (it.number == shot.number) shot else it })

    /** يدرج بطاقة الشخصية حرفيًا في برومبتَي صورة وحركة اللقطة المحددة. */
    fun insertCharacterVerbatim(shotNumber: Int, card: CharacterCard): EpisodeBoard {
        val shot = shots.firstOrNull { it.number == shotNumber } ?: return this
        val verbatim = card.verbatim()
        fun appendVerbatim(text: String): String = when {
            text.contains(verbatim) -> text
            text.isBlank() -> "Character identity lock — $verbatim."
            else -> text.trimEnd() + " Character identity lock — $verbatim."
        }
        return withShot(
            shot.copy(
                imagePrompt = appendVerbatim(shot.imagePrompt),
                motionPrompt = appendVerbatim(shot.motionPrompt)
            )
        ).copy(characterIds = (characterIds + card.id).distinct())
    }

    fun toMarkdown(characters: List<CharacterCard> = emptyList()): String = buildString {
        appendLine("# حزمة حلقة: $title")
        appendLine()
        appendLine("- النسبة: ${aspect.label}")
        appendLine("- عدد اللقطات: ${shots.size}")
        appendLine("- مجموع المدد: $totalSeconds ثانية (المستهدف $targetSeconds)")
        if (characters.isNotEmpty()) {
            appendLine()
            appendLine("## بطاقات الشخصيات الثابتة (تُدرج حرفيًا)")
            characters.forEach { card ->
                appendLine()
                appendLine("### ${card.name}")
                appendLine(card.verbatim())
                if (card.negativeRules.isNotBlank()) {
                    appendLine("قواعد سلبية: ${card.negativeRules}")
                }
            }
        }
        shots.forEach { shot ->
            appendLine()
            appendLine("## ${shot.code} — ${shot.durationSeconds} ثانية — ${shot.status.labelAr}")
            appendLine()
            appendLine("### برومبت الصورة")
            appendLine(shot.imagePrompt.ifBlank { "—" })
            appendLine()
            appendLine("### برومبت الحركة")
            appendLine(shot.motionPrompt.ifBlank { "—" })
            appendLine()
            appendLine("### البرومبت السلبي")
            appendLine(shot.negativePrompt.ifBlank { "—" })
            appendLine()
            appendLine("### التعليق الصوتي")
            append(shot.voiceoverAr.ifBlank { "—" })
            appendLine()
        }
    }

    companion object {
        const val SHOT_COUNT = 20
        const val TARGET_SECONDS = 200

        /** 20 لقطة × 10 ثوانٍ = 200 ثانية بالضبط. */
        fun defaultShots(): List<EpisodeShot> =
            (1..SHOT_COUNT).map { EpisodeShot(number = it, durationSeconds = TARGET_SECONDS / SHOT_COUNT) }

        fun new(id: String, title: String, aspect: AspectRatio = AspectRatio.VERTICAL): EpisodeBoard =
            EpisodeBoard(id = id, title = title, aspect = aspect)
    }
}
