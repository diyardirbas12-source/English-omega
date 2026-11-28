package com.englishomega.app.data.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LearningDao {
    @Insert
    suspend fun insertVocabulary(item: VocabularyEntity)

    @Query("SELECT * FROM vocabulary ORDER BY nextReviewAt ASC")
    fun observeVocabulary(): Flow<List<VocabularyEntity>>

    @Insert
    suspend fun insertMistake(item: MistakeEntity)

    @Query("SELECT * FROM mistakes ORDER BY createdAt DESC")
    fun observeMistakes(): Flow<List<MistakeEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProgress(item: LearningProgressEntity)

    @Query("SELECT * FROM learning_progress WHERE id = 1")
    fun observeProgress(): Flow<LearningProgressEntity?>

    @Query("UPDATE learning_progress SET totalMessages = totalMessages + 1, updatedAt = :now WHERE id = 1")
    suspend fun incrementMessages(now: Long = System.currentTimeMillis())

    @Query("SELECT COUNT(*) FROM vocabulary")
    suspend fun vocabularyCount(): Int

    @Query("SELECT COUNT(*) FROM mistakes")
    suspend fun mistakeCount(): Int
}
