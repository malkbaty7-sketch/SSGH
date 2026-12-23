package com.forgeprom.studio.core.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * لوحات حلقات SH01..SH20 وبطاقات شخصيات ثابتة (Room v6، إضافي).
 * محتوى اللوحة JSON واحد عبر EpisodeCodec كي يبقى التصدير/الاستيراد
 * والنسخ الاحتياطي بصيغة واحدة لا تتفرع.
 */
@Entity(tableName = "cinematic_episodes", indices = [Index(value = ["updatedAt"])])
data class CinematicEpisodeEntity(
    @PrimaryKey val id: String,
    val title: String,
    val boardJson: String,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "character_cards", indices = [Index(value = ["updatedAt"])])
data class CharacterCardEntity(
    @PrimaryKey val id: String,
    val name: String,
    val identityPrompt: String,
    val wardrobe: String = "",
    val negativeRules: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Dao
interface CinematicBoardDao {
    @Query("SELECT * FROM cinematic_episodes ORDER BY updatedAt DESC, title ASC")
    fun episodes(): Flow<List<CinematicEpisodeEntity>>

    @Query("SELECT * FROM cinematic_episodes ORDER BY updatedAt DESC, title ASC")
    suspend fun allEpisodesOnce(): List<CinematicEpisodeEntity>

    @Query("SELECT * FROM cinematic_episodes WHERE id = :id")
    suspend fun episodeById(id: String): CinematicEpisodeEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisode(episode: CinematicEpisodeEntity)

    @Query("DELETE FROM cinematic_episodes WHERE id = :id")
    suspend fun deleteEpisode(id: String)

    @Query("SELECT * FROM character_cards ORDER BY updatedAt DESC, name ASC")
    fun characters(): Flow<List<CharacterCardEntity>>

    @Query("SELECT * FROM character_cards ORDER BY updatedAt DESC, name ASC")
    suspend fun allCharactersOnce(): List<CharacterCardEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCharacter(card: CharacterCardEntity)

    @Query("DELETE FROM character_cards WHERE id = :id")
    suspend fun deleteCharacter(id: String)
}
