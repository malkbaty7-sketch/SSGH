package com.forgeprom.studio.domain

import com.forgeprom.studio.core.cinematic.EpisodeCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class EpisodeBoardTest {

    @Test
    fun defaultBoardIsTwentyShotsTotallingTwoHundredSeconds() {
        val board = EpisodeBoard.new("ep1", "الحلقة الأولى")
        assertEquals(20, board.shots.size)
        assertEquals("SH01", board.shots.first().code)
        assertEquals("SH20", board.shots.last().code)
        assertEquals(200, board.totalSeconds)
        assertTrue(board.isExactTarget)
        assertEquals(0, board.remainingSeconds)
    }

    @Test
    fun durationChangesMoveTotalAndRemaining() {
        val board = EpisodeBoard.new("ep1", "حلقة")
            .withShot(EpisodeShot(number = 1, durationSeconds = 15))
        assertEquals(205, board.totalSeconds)
        assertEquals(-5, board.remainingSeconds)
    }

    @Test
    fun characterInsertedVerbatimOncePerShot() {
        val card = CharacterCard("c1", "الملكة", "modest queen, golden crown", "long gown")
        val board = EpisodeBoard.new("ep1", "حلقة")
            .insertCharacterVerbatim(3, card)
            .insertCharacterVerbatim(3, card)
        val shot = board.shots.first { it.number == 3 }
        assertEquals(1, shot.imagePrompt.split(card.verbatim()).size - 1)
        assertEquals(1, shot.motionPrompt.split(card.verbatim()).size - 1)
        assertEquals(listOf("c1"), board.characterIds)
    }

    @Test
    fun shotCopyTextIsIndependentAndComplete() {
        val shot = EpisodeShot(
            number = 7,
            durationSeconds = 10,
            imagePrompt = "image",
            motionPrompt = "motion",
            negativePrompt = "negative",
            voiceoverAr = "تعليق",
            status = ShotStatus.GENERATED
        )
        val text = shot.copyText(AspectRatio.VERTICAL)
        assertTrue(text.contains("SH07"))
        assertTrue(text.contains("image"))
        assertTrue(text.contains("motion"))
        assertTrue(text.contains("negative"))
        assertTrue(text.contains("تعليق"))
    }

    @Test
    fun episodeJsonRoundTripsWithoutLoss() {
        val card = CharacterCard("c1", "الملك", "king identity", "cloak", "changing face", 42L)
        var board = EpisodeBoard.new("ep9", "أبرهة", AspectRatio.WIDESCREEN)
        board = board.insertCharacterVerbatim(1, card)
        board = board.withShot(
            board.shots.first().copy(
                voiceoverAr = "أشعل المنارات",
                status = ShotStatus.MERGED
            )
        )
        val json = EpisodeCodec.toJson(board, listOf(card))
        val imported = EpisodeCodec.fromJson(json)
        assertEquals(board.title, imported.board.title)
        assertEquals(board.aspect, imported.board.aspect)
        assertEquals(200, imported.board.totalSeconds)
        assertEquals("أشعل المنارات", imported.board.shots.first().voiceoverAr)
        assertEquals(ShotStatus.MERGED, imported.board.shots.first().status)
        assertEquals(listOf(card), imported.characters)
        assertTrue(imported.board.toMarkdown(imported.characters).contains("SH20"))
    }

    @Test
    fun episodeImportRejectsForeignAndDuplicateFiles() {
        try {
            EpisodeCodec.fromJson("""{"format":"other","version":1,"shots":[]}""")
            fail("foreign format must be rejected")
        } catch (_: IllegalArgumentException) {
            // expected
        }
        val duplicate = EpisodeCodec.toJson(
            EpisodeBoard(
                id = "ep",
                title = "حلقة",
                shots = listOf(EpisodeShot(1), EpisodeShot(1))
            ),
            emptyList()
        )
        try {
            EpisodeCodec.fromJson(duplicate)
            fail("duplicate shots must be rejected")
        } catch (_: IllegalArgumentException) {
            // expected
        }
    }
}
