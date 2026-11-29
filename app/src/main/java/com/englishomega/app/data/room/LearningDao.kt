package com.englishomega.app.data.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LearningDao {
    @Insert
    suspend fun insertConversationMessage(item: ConversationMessageEntity)

    @Query("SELECT * FROM conversation_messages ORDER BY createdAt DESC, id DESC LIMIT :limit")
    suspend fun getRecentConversationMessages(limit: Int = 200): List<ConversationMessageEntity>

    @Query("DELETE FROM conversation_messages WHERE id NOT IN (SELECT id FROM conversation_messages ORDER BY createdAt DESC, id DESC LIMIT :keep)")
    suspend fun trimConversationHistory(keep: Int = 200)

    @Insert
    suspend fun insertExerciseAttempt(item: ExerciseAttemptEntity)

    @Query("SELECT * FROM exercise_attempts ORDER BY answeredAt ASC")
    fun observeExerciseAttempts(): Flow<List<ExerciseAttemptEntity>>

    @Insert
    suspend fun insertVocabulary(item: VocabularyEntity)

    @Query("SELECT * FROM vocabulary ORDER BY nextReviewAt ASC")
    fun observeVocabulary(): Flow<List<VocabularyEntity>>

    @Query("SELECT * FROM vocabulary ORDER BY id ASC")
    suspend fun getAllVocabulary(): List<VocabularyEntity>

    @Query("SELECT * FROM vocabulary WHERE nextReviewAt <= :now ORDER BY nextReviewAt ASC")
    fun observeDueVocabulary(now: Long = System.currentTimeMillis()): Flow<List<VocabularyEntity>>

    @Query("SELECT COUNT(*) FROM vocabulary WHERE nextReviewAt <= :now")
    suspend fun dueVocabularyCount(now: Long = System.currentTimeMillis()): Int

    @Query("SELECT * FROM vocabulary WHERE id = :id LIMIT 1")
    suspend fun getVocabulary(id: Long): VocabularyEntity?

    @Query("SELECT * FROM vocabulary WHERE lower(word) = lower(:word) LIMIT 1")
    suspend fun findVocabularyByWord(word: String): VocabularyEntity?

    @Query("UPDATE vocabulary SET meaningArabic = :meaningArabic, example = :example, level = :level, repetitions = :repetitions, intervalDays = :intervalDays, easeFactor = :easeFactor, nextReviewAt = :nextReviewAt WHERE id = :id")
    suspend fun updateVocabularyDetails(id: Long, meaningArabic: String, example: String, level: String, repetitions: Int, intervalDays: Int, easeFactor: Double, nextReviewAt: Long)

    @Query("UPDATE vocabulary SET repetitions = :repetitions, intervalDays = :intervalDays, easeFactor = :easeFactor, nextReviewAt = :nextReviewAt WHERE id = :id")
    suspend fun updateReviewSchedule(id: Long, repetitions: Int, intervalDays: Int, easeFactor: Double, nextReviewAt: Long)

    @Query("DELETE FROM vocabulary WHERE id = :id")
    suspend fun deleteVocabulary(id: Long)

    @Insert
    suspend fun insertMistake(item: MistakeEntity)

    @Query("SELECT * FROM mistakes ORDER BY createdAt DESC")
    fun observeMistakes(): Flow<List<MistakeEntity>>

    @Query("DELETE FROM mistakes WHERE id = :id")
    suspend fun deleteMistake(id: Long)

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
