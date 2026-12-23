package com.forgeprom.studio.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** تعميق 2: صحة برومبت، بحث مرتب، قوالب، مقتطفات، صور، حلقة، حدود. */
class Deepening2DomainTest {

    @Test
    fun `health detects ambiguity contradiction and missing sections`() {
        val report = PromptHealth.analyze(
            "اصنع شيئا جميلا يعمل بدون انترنت مع مزامنة فورية لكل شيء"
        )
        assertTrue(report.hasContradiction)
        assertTrue(report.findings.any { it.kind == HealthKind.AMBIGUITY })
        assertTrue(report.findings.any { it.kind == HealthKind.MISSING_SECTION })
        assertTrue(report.score < 100)
    }

    @Test
    fun `health short text and local fixes are idempotent`() {
        assertEquals(
            HealthKind.TOO_SHORT,
            PromptHealth.analyze("متجر").findings.single().kind
        )
        val prompt = "الهدف: تطبيق مهام للمستخدم على اندرويد مع معايير القبول وحالة الخطأ والوصولية"
        val report = PromptHealth.analyze("تطبيق مهام بسيط للمستخدم")
        val fixed = PromptHealth.applyLocalFixes(prompt, report)
        assertEquals(fixed, PromptHealth.applyLocalFixes(fixed, report))
    }

    @Test
    fun `arabic search normalizes digits and ranks title phrase first`() {
        assertTrue(ArabicSearch.matches("حلقة 200 ثانية", "٢٠٠"))
        val titleHit = ArabicSearch.score("سد مأرب", "نص آخر", "سد مأرب")
        val bodyHit = ArabicSearch.score("عنوان", "سد مأرب في النص", "سد مأرب")
        assertTrue(titleHit > bodyHit)
        assertEquals(0, ArabicSearch.score("سد", "مأرب", "سد غيرموجود"))
        val snippet = ArabicSearch.snippet("أ".repeat(200) + " سد مأرب " + "ب".repeat(200), "مأرب")
        assertTrue(snippet.contains("مأرب"))
        assertTrue(snippet.startsWith("…"))
    }

    @Test
    fun `template engine validates renders and reports missing`() {
        assertEquals(listOf("التقنية", "الهدف"), TemplateEngine.placeholders("{{التقنية}} و{{ الهدف }} و{{التقنية}}"))
        assertTrue(TemplateEngine.validate("", "نص").isNotEmpty())
        assertTrue(TemplateEngine.validate("عنوان", "{{غير مغلق").isNotEmpty())
        assertTrue(TemplateEngine.isValid("عنوان", "ابنِ بـ{{التقنية}}"))
        val rendered = TemplateEngine.render(
            "ابنِ بـ{{التقنية}} لهدف {{الهدف}}",
            mapOf("التقنية" to "Kotlin", "زائد" to "x")
        )
        assertEquals("ابنِ بـKotlin لهدف {{الهدف}}", rendered.text)
        assertEquals(listOf("الهدف"), rendered.missing)
        assertEquals(listOf("زائد"), rendered.unused)
        // قيمة تحتوي قالبًا لا تُصيَّر متداخلة
        val nested = TemplateEngine.render("{{أ}}", mapOf("أ" to "{{ب}}", "ب" to "سر"))
        assertEquals("{{ب}}", nested.text)
    }

    @Test
    fun `diff stats count and similarity`() {
        val stats = TextDiff.stats("أ\nب\nج", "أ\nب2\nج\nد")
        assertEquals(2, stats.added)
        assertEquals(1, stats.removed)
        assertEquals(2, stats.unchanged)
        assertFalse(stats.isIdentical)
        assertTrue(TextDiff.stats("أ", "أ").isIdentical)
    }

    @Test
    fun `excerpt pack dedupes budgets and cites sources`() {
        val pack = ExcerptPack.build(
            listOf(
                CitedExcerpt("كتاب اليمن", "الفصل الأول", 1, "سد مأرب عظيم"),
                CitedExcerpt("كتاب اليمن", "الفصل الأول", 2, "سد مأرب عظيم"),
                CitedExcerpt("كتاب آخر", "", 0, "ن".repeat(500))
            ),
            budgetChars = 200
        )
        assertEquals(1, pack.included.size)
        assertEquals(1, pack.droppedDuplicates)
        assertEquals(1, pack.droppedOverBudget)
        assertTrue(pack.toContextText().contains("المصدر: كتاب اليمن"))
    }

    @Test
    fun `image header detects kind dimensions and extension mismatch`() {
        val png = ByteArray(24)
        png[0] = 0x89.toByte(); png[1] = 0x50; png[2] = 0x4E; png[3] = 0x47
        png[18] = 0x04; png[19] = 0x00 // width 1024
        png[22] = 0x03; png[23] = 0x00 // height 768
        val info = ImageHeaderCheck.inspect(png, "jpg")
        assertEquals(ImageKind.PNG, info.kind)
        assertEquals(1024, info.width)
        assertEquals(768, info.height)
        assertTrue(info.problemsAr.any { it.contains("لا يطابق") })
        assertFalse(ImageHeaderCheck.inspect(byteArrayOf(1, 2, 3)).isUsable)
        val jpeg = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xC0.toByte(),
            0, 17, 8, 0x03, 0x00.toByte(), 0x04, 0x00.toByte()
        )
        val jpegInfo = ImageHeaderCheck.inspect(jpeg, "jpeg")
        assertEquals(ImageKind.JPEG, jpegInfo.kind)
        assertEquals(1024, jpegInfo.width)
        assertEquals(768, jpegInfo.height)
    }

    @Test
    fun `episode validator catches empty prompts timing and continuity`() {
        val card = CharacterCard("c1", "الملك", "tall king, bronze crown")
        val board = EpisodeBoard.new("e1", "حلقة").copy(characterIds = listOf("c1"))
        val validation = EpisodeValidator.validate(board, listOf(card))
        assertFalse(validation.isExportReady)
        assertTrue(validation.issues.any { it.messageAr.contains("برومبت الصورة فارغ") })
        assertTrue(validation.issues.any { it.messageAr.contains("غائب عن كل اللقطات") })
        assertEquals(20, validation.timings.size)
        assertEquals(190, validation.timings.last().startSecond)
        assertEquals(200, validation.timings.last().endSecond)
    }

    @Test
    fun `episode rebalance hits target exactly`() {
        val board = EpisodeBoard.new("e1", "حلقة").copy(
            shots = EpisodeBoard.defaultShots().map {
                it.copy(durationSeconds = if (it.number == 1) 25 else 5)
            }
        )
        val rebalanced = EpisodeValidator.rebalanceDurations(board)
        assertEquals(200, rebalanced.totalSeconds)
        assertTrue(rebalanced.shots.all { it.durationSeconds >= 1 })
        assertTrue(
            rebalanced.shots.first { it.number == 1 }.durationSeconds >
                rebalanced.shots.first { it.number == 2 }.durationSeconds
        )
    }

    @Test
    fun `voiceover longer than shot warns`() {
        val board = EpisodeBoard.new("e1", "حلقة").copy(
            shots = EpisodeBoard.defaultShots().map {
                if (it.number == 1) {
                    it.copy(
                        imagePrompt = "dam", motionPrompt = "push",
                        voiceoverAr = "كلمة ".repeat(60)
                    )
                } else {
                    it.copy(imagePrompt = "dam", motionPrompt = "push")
                }
            }
        )
        val validation = EpisodeValidator.validate(board)
        assertTrue(validation.issues.any { it.messageAr.contains("أطول من سعة") })
    }

    @Test
    fun `input limits clamp with disclosure and strip controls`() {
        val clamped = InputLimits.clamp("أ".repeat(300), InputLimits.TITLE_CHARS)
        assertTrue(clamped.wasClamped)
        assertEquals(300, clamped.originalChars)
        assertEquals(200, clamped.text.length)
        assertEquals("أب\nج", InputLimits.stripControlChars("أ\u0000ب\nج"))
        assertTrue(InputLimits.titleProblemAr("") != null)
        assertEquals(null, InputLimits.titleProblemAr("عنوان سليم"))
    }
}
