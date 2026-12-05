package com.forgeprom.studio.core.cinematic

import com.forgeprom.studio.domain.CinematicContinuityChecker
import com.forgeprom.studio.domain.CinematicOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CinematicDocumentCodecTest {
    @Test fun localDraftBuildsBoundedEpisodesShotsAndHonestAssumptions() {
        val document = CinematicDocumentCodec.localDraft(
            source = "فتاة تكتشف أن المدينة تختفي عند الفجر",
            title = "فجر المدينة",
            options = CinematicOptions(episodes = 2, scenesPerEpisode = 4, shotsPerScene = 3)
        )
        assertEquals(2, document.episodes.size)
        assertEquals(4, document.episodes.first().scenes.size)
        assertEquals(3, document.episodes.first().scenes.first().shots.size)
        assertTrue(document.characters.first().identityPrompt.contains("غير محددة"))
        assertTrue(document.fullScript.contains("الفكرة") || document.fullScript.contains("فكرة المصدر"))
        assertTrue(CinematicContinuityChecker.check(document).score > 0)
    }

    @Test fun encodeDecodePreservesProjectBiblesAndSceneOutputs() {
        val original = CinematicDocumentCodec.localDraft("مدينة تستيقظ كل مئة عام", "المدينة النائمة", CinematicOptions())
        val decoded = CinematicDocumentCodec.decode(CinematicDocumentCodec.encode(original))
        assertEquals(original.title, decoded.title)
        assertEquals(original.characters.first().identityPrompt, decoded.characters.first().identityPrompt)
        assertEquals(original.locations.first().keyObjects, decoded.locations.first().keyObjects)
        assertEquals(original.episodes.first().scenes.first().visualScript, decoded.episodes.first().scenes.first().visualScript)
        assertTrue(decoded.episodes.first().scenes.first().videoPrompt.isNotBlank())
        assertTrue(decoded.episodes.first().scenes.first().firstFramePrompt.isNotBlank())
    }

    @Test fun generationJsonIsConvertedIntoStableIdsAndDerivedPrompts() {
        val response = """{
          "format":"forgeprom.cinematic","version":1,"title":"عودة النهر","projectFormat":"film","language":"ar",
          "era":"العصر العباسي","style":"واقعي سينمائي","tone":"درامي","aspectRatio":"16:9","targetMinutes":12,
          "sourceText":"نص المستخدم","premise":"عودة النهر","synopsis":"ملخص","theme":"الذاكرة","conflict":"الجفاف",
          "ending":"المصالحة","structure":"ثلاثة فصول","worldBible":"مدينة على ضفة النهر","fullScript":"سيناريو",
          "characters":[{"name":"سلمى","role":"بطلة","age":"25","appearance":"وجه بيضاوي وشعر داكن","wardrobe":"عباءة زرقاء","voiceProfile":"هادئ","speechStyle":"مباشر","personality":"شجاعة","motivation":"البحث","arc":"تتعلم الثقة","identityPrompt":"وجه بيضاوي، شعر داكن","negativeRules":"لا تغير الشعر"}],
          "locations":[{"name":"السوق","era":"عباسي","kind":"سوق","description":"حوانيت حجرية","keyObjects":"فوانيس نحاس","lighting":"ضوء صباحي","backgroundPrompt":"سوق قديم وفوانيس"}],
          "episodes":[{"number":1,"title":"البداية","synopsis":"تبدأ الرحلة","scenes":[{"title":"باب السوق","locationName":"السوق","time":"فجر","characters":["سلمى"],"objective":"البحث","conflict":"بوابة مغلقة","visualScript":"تقترب سلمى من الباب","dialogue":"سلمى: افتحوا الباب","audioPrompt":"خطوات وفوانيس","continuityBefore":"الوصول","continuityAfter":"دخول السوق","importance":"افتتاح","durationSeconds":10,"shots":[{"framing":"لقطة واسعة","cameraMove":"اقتراب بطيء","angle":"مستوى العين","lens":"35mm","composition":"الباب في العمق","action":"تتقدم سلمى","durationSeconds":5}]}]}]
        }"""
        val document = CinematicDocumentCodec.fromGeneration(response, "قصة عن العودة", "اختبار", CinematicOptions(era = "العصر العباسي"))
        val scene = document.episodes.single().scenes.single()
        assertEquals("سلمى", document.characters.single().name)
        assertEquals(document.characters.single().id, scene.characterIds.single())
        assertTrue(scene.videoPrompt.contains("هوية ثابتة") || scene.videoPrompt.contains("Character identity lock"))
        assertTrue(scene.firstFramePrompt.contains("First frame"))
        assertFalse(scene.negativePrompt.isBlank())
    }

    @Test fun rejectsUnknownOrOversizedDocuments() {
        assertTrue(runCatching { CinematicDocumentCodec.decode("{}") }.isFailure)
        assertTrue(runCatching { CinematicDocumentCodec.decode(" ".repeat(CinematicDocumentCodec.MAX_DOCUMENT_CHARS + 1)) }.isFailure)
    }
}
