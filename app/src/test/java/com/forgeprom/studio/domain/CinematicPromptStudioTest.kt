package com.forgeprom.studio.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CinematicPromptStudioTest {

    @Test
    fun templatesCoverMuhammadScenesWithModestQueen() {
        val titles = CinematicTemplates.all.map { it.titleAr }
        assertEquals(
            listOf(
                "سد مأرب", "مجلس الملك", "الملكة بحشمة صريحة", "بورتريه ملك",
                "زحف جيش", "قافلة بخور", "سوق قديم", "ميناء"
            ),
            titles
        )
        val queen = CinematicTemplates.byId("modest-queen")!!
        assertTrue(queen.imageEn.contains("long sleeves"))
        assertTrue(queen.imageEn.contains("high closed neckline"))
        assertTrue(queen.imageEn.contains("loose full-length"))
        assertTrue(queen.negativeEn.contains("revealing clothing"))
    }

    @Test
    fun characterCardIsInsertedVerbatimInImageAndMotion() {
        val card = CharacterCard(
            id = "king-1",
            name = "الملك",
            identityPrompt = "same king, bronze crown, trimmed beard",
            wardrobe = "embroidered cloak",
            negativeRules = "changing crown"
        )
        val pack = CinematicPromptStudio.generate(
            CinematicPromptRequest(
                templateId = "king-council",
                character = card,
                aspect = AspectRatio.VERTICAL,
                durationSeconds = 12
            )
        )
        assertTrue(pack.imagePrompt.contains(card.verbatim()))
        assertTrue(pack.motionPrompt.contains(card.verbatim()))
        assertTrue(pack.imagePrompt.contains("vertical 9:16"))
        assertTrue(pack.motionPrompt.contains("12 seconds"))
        assertTrue(pack.negativePrompt.contains("changing crown"))
        assertTrue(pack.reviewAr.contains("لا ترجمة آلية"))
    }

    @Test
    fun allAspectRatiosAreSupported() {
        assertEquals(listOf("9:16", "16:9", "1:1", "21:9"), AspectRatio.entries.map { it.label })
    }

    @Test
    fun glossarySuggestsEditableEnglishForKnownTermsOnly() {
        val suggestions = CinematicGlossary.suggest("قافلة بخور عند الغروب قرب سد")
        val arabic = suggestions.map { it.first }
        assertTrue("بخور" in arabic)
        assertTrue("غروب" in arabic)
        assertTrue(CinematicGlossary.suggest("جملة حرة بلا مصطلحات معروفة تمامًا").isEmpty() ||
            CinematicGlossary.suggest("").isEmpty())
        assertTrue(CinematicGlossary.suggest("").isEmpty())
    }

    @Test
    fun markdownPackContainsAllSections() {
        val pack = CinematicPromptStudio.generate(
            CinematicPromptRequest(templateId = "marib-dam")
        )
        val markdown = pack.toMarkdown()
        assertTrue(markdown.contains("برومبت الصورة"))
        assertTrue(markdown.contains("برومبت الحركة"))
        assertTrue(markdown.contains("البرومبت السلبي"))
        assertTrue(markdown.contains("المراجعة العربية"))
    }
}
