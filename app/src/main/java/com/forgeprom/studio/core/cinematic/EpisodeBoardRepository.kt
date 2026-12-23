package com.forgeprom.studio.core.cinematic

import com.forgeprom.studio.core.data.CharacterCardEntity
import com.forgeprom.studio.core.data.CinematicEpisodeEntity
import com.forgeprom.studio.core.data.ForgepromDatabase
import com.forgeprom.studio.domain.CharacterCard
import com.forgeprom.studio.domain.EpisodeBoard
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** حفظ محلي للوحات الحلقات وبطاقات الشخصيات؛ يدخل النسخ الاحتياطي. */
class EpisodeBoardRepository(private val db: ForgepromDatabase) {
    private val dao get() = db.cinematicBoardDao()

    fun episodes(): Flow<List<EpisodeBoard>> = dao.episodes().map { rows ->
        rows.mapNotNull { row -> runCatching { EpisodeCodec.fromJson(row.boardJson).board }.getOrNull() }
    }

    fun characters(): Flow<List<CharacterCard>> = dao.characters().map { rows ->
        rows.map { it.toCard() }
    }

    suspend fun save(board: EpisodeBoard, characters: List<CharacterCard>) {
        val now = System.currentTimeMillis()
        val stamped = board.copy(updatedAt = now)
        dao.upsertEpisode(
            CinematicEpisodeEntity(
                id = stamped.id,
                title = stamped.title,
                boardJson = EpisodeCodec.toJson(stamped, characters),
                updatedAt = now
            )
        )
    }

    suspend fun deleteEpisode(id: String) = dao.deleteEpisode(id)

    suspend fun saveCharacter(card: CharacterCard) {
        dao.upsertCharacter(
            CharacterCardEntity(
                id = card.id,
                name = card.name,
                identityPrompt = card.identityPrompt,
                wardrobe = card.wardrobe,
                negativeRules = card.negativeRules,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteCharacter(id: String) = dao.deleteCharacter(id)
}

internal fun CharacterCardEntity.toCard(): CharacterCard = CharacterCard(
    id = id,
    name = name,
    identityPrompt = identityPrompt,
    wardrobe = wardrobe,
    negativeRules = negativeRules,
    updatedAt = updatedAt
)
