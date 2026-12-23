package com.forgeprom.studio.domain

/**
 * تحقق حزمة حلقة واستمرارية شخصيات وتوقيت لقطات (تعميق 2) — محلي نقي.
 * لا يولّد ولا يرسل؛ يكشف ما سيكسر الإنتاج الخارجي قبل تصدير الحزمة:
 * ترقيم، مدد، برومبتات فارغة، تعليق أطول من لقطته، وبطاقة شخصية
 * مُعلنة لكن نصها الحرفي غائب عن اللقطات.
 */
enum class EpisodeIssueSeverity { ERROR, WARNING }

data class EpisodeIssue(
    val severity: EpisodeIssueSeverity,
    val shotCode: String?,
    val messageAr: String
)

data class ShotTiming(
    val code: String,
    val startSecond: Int,
    val endSecond: Int,
    val durationSeconds: Int
)

data class EpisodeValidation(
    val issues: List<EpisodeIssue>,
    val timings: List<ShotTiming>,
    val totalSeconds: Int,
    val targetSeconds: Int
) {
    val errors: List<EpisodeIssue> get() = issues.filter { it.severity == EpisodeIssueSeverity.ERROR }
    val isExportReady: Boolean get() = errors.isEmpty()
}

object EpisodeValidator {

    const val MIN_SHOT_SECONDS = 3
    const val MAX_SHOT_SECONDS = 30
    /** أحرف تعليق عربي تقريبية في الثانية عند إلقاء قصصي هادئ. */
    const val VOICEOVER_CHARS_PER_SECOND = 13

    fun validate(
        board: EpisodeBoard,
        characters: List<CharacterCard> = emptyList()
    ): EpisodeValidation {
        val issues = mutableListOf<EpisodeIssue>()
        val shots = board.shots.sortedBy { it.number }

        if (shots.isEmpty()) {
            issues += EpisodeIssue(EpisodeIssueSeverity.ERROR, null, "اللوحة بلا لقطات.")
        }
        val numbers = shots.map { it.number }
        if (numbers.distinct().size != numbers.size) {
            issues += EpisodeIssue(
                EpisodeIssueSeverity.ERROR, null,
                "أرقام لقطات مكررة: " +
                    numbers.groupBy { it }.filterValues { it.size > 1 }.keys
                        .joinToString("، ") { "SH" + it.toString().padStart(2, '0') }
            )
        }
        val expected = (1..EpisodeBoard.SHOT_COUNT).toList()
        if (numbers != expected) {
            val missing = expected.filter { it !in numbers }
            if (missing.isNotEmpty()) {
                issues += EpisodeIssue(
                    EpisodeIssueSeverity.WARNING, null,
                    "لقطات ناقصة من SH01..SH20: " +
                        missing.joinToString("، ") { "SH" + it.toString().padStart(2, '0') }
                )
            }
        }

        for (shot in shots) {
            if (shot.durationSeconds < MIN_SHOT_SECONDS || shot.durationSeconds > MAX_SHOT_SECONDS) {
                issues += EpisodeIssue(
                    EpisodeIssueSeverity.ERROR, shot.code,
                    "${shot.code}: مدة ${shot.durationSeconds} ثانية خارج النطاق الآمن " +
                        "$MIN_SHOT_SECONDS–$MAX_SHOT_SECONDS."
                )
            }
            if (shot.imagePrompt.isBlank()) {
                issues += EpisodeIssue(
                    EpisodeIssueSeverity.ERROR, shot.code,
                    "${shot.code}: برومبت الصورة فارغ."
                )
            }
            if (shot.motionPrompt.isBlank()) {
                issues += EpisodeIssue(
                    EpisodeIssueSeverity.WARNING, shot.code,
                    "${shot.code}: برومبت الحركة فارغ؛ ستخرج اللقطة ثابتة."
                )
            }
            if (shot.negativePrompt.isBlank()) {
                issues += EpisodeIssue(
                    EpisodeIssueSeverity.WARNING, shot.code,
                    "${shot.code}: البرومبت السلبي فارغ؛ خطر هوية متغيرة ونص مقروء."
                )
            }
            val voiceChars = shot.voiceoverAr.trim().length
            val capacity = shot.durationSeconds * VOICEOVER_CHARS_PER_SECOND
            if (voiceChars > capacity) {
                issues += EpisodeIssue(
                    EpisodeIssueSeverity.WARNING, shot.code,
                    "${shot.code}: التعليق $voiceChars حرفًا أطول من سعة " +
                        "${shot.durationSeconds} ثانية (~$capacity حرفًا)؛ قصّره أو أطل اللقطة."
                )
            }
        }

        val total = shots.sumOf { it.durationSeconds }
        if (total != board.targetSeconds) {
            val diff = total - board.targetSeconds
            issues += EpisodeIssue(
                EpisodeIssueSeverity.WARNING, null,
                "مجموع المدد $total ثانية والمستهدف ${board.targetSeconds} " +
                    "(فرق ${if (diff > 0) "+" else ""}$diff)؛ أعد التوازن أو عدّل المستهدف بوعي."
            )
        }

        // استمرارية: بطاقة مُعلنة في اللوحة يجب أن يظهر نصها الحرفي في
        // لقطة واحدة على الأقل، وإلا فهي وعد استمرارية غير منفذ.
        val byId = characters.associateBy { it.id }
        for (characterId in board.characterIds) {
            val card = byId[characterId]
            if (card == null) {
                issues += EpisodeIssue(
                    EpisodeIssueSeverity.WARNING, null,
                    "بطاقة شخصية مُعلنة غير موجودة في البطاقات المحفوظة ($characterId)."
                )
                continue
            }
            val verbatim = card.verbatim()
            val used = shots.any {
                it.imagePrompt.contains(verbatim) || it.motionPrompt.contains(verbatim)
            }
            if (!used) {
                issues += EpisodeIssue(
                    EpisodeIssueSeverity.WARNING, null,
                    "شخصية «${card.name}» مُعلنة لكن نصها الحرفي غائب عن كل اللقطات؛ " +
                        "أدرجه حرفيًا لثبات الهوية."
                )
            }
            if (card.negativeRules.isNotBlank()) {
                val negativeUsed = shots.any { it.negativePrompt.contains(card.negativeRules.trim()) }
                if (!negativeUsed) {
                    issues += EpisodeIssue(
                        EpisodeIssueSeverity.WARNING, null,
                        "قواعد «${card.name}» السلبية غير موجودة في البرومبت السلبي لأي لقطة."
                    )
                }
            }
        }

        var cursor = 0
        val timings = shots.map { shot ->
            val timing = ShotTiming(shot.code, cursor, cursor + shot.durationSeconds, shot.durationSeconds)
            cursor += shot.durationSeconds
            timing
        }
        return EpisodeValidation(issues, timings, total, board.targetSeconds)
    }

    /**
     * إعادة توازن المدد إلى المستهدف بالضبط مع الحفاظ النسبي على إيقاع
     * اللقطات (أكبر باقٍ)، وبحد أدنى ثانية لكل لقطة. لا يغيّر النصوص.
     */
    fun rebalanceDurations(board: EpisodeBoard): EpisodeBoard {
        val shots = board.shots.sortedBy { it.number }
        if (shots.isEmpty() || board.targetSeconds < shots.size) return board
        val total = shots.sumOf { it.durationSeconds.coerceAtLeast(1) }
        val raw = shots.map {
            it.durationSeconds.coerceAtLeast(1).toDouble() * board.targetSeconds / total
        }
        val base = raw.map { it.toInt().coerceAtLeast(1) }.toMutableList()
        var remaining = board.targetSeconds - base.sum()
        val order = raw.indices.sortedByDescending { raw[it] - raw[it].toInt() }
        var i = 0
        while (remaining > 0 && order.isNotEmpty()) {
            base[order[i % order.size]]++
            remaining--
            i++
        }
        while (remaining < 0) {
            val idx = base.indices.filter { base[it] > 1 }.maxByOrNull { base[it] } ?: break
            base[idx]--
            remaining++
        }
        val durations = shots.mapIndexed { index, shot -> shot.number to base[index] }.toMap()
        return board.copy(
            shots = board.shots.map { it.copy(durationSeconds = durations[it.number] ?: it.durationSeconds) }
        )
    }
}
