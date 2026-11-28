package com.englishomega.app.data.room

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "vocabulary")
data class VocabularyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val word: String,
    val meaningArabic: String,
    val example: String,
    val level: String,
    val createdAt: Long = System.currentTimeMillis(),
    val nextReviewAt: Long = System.currentTimeMillis(),
    val repetitions: Int = 0,
    val intervalDays: Int = 0,
    val easeFactor: Double = 2.5
)

@Entity(tableName = "mistakes")
data class MistakeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val originalText: String,
    val correction: String,
    val explanationArabic: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "learning_progress")
data class LearningProgressEntity(
    @PrimaryKey val id: Int = 1,
    val cefrLevel: String = "B1",
    val totalMessages: Int = 0,
    val totalVocabulary: Int = 0,
    val totalMistakes: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "exercise_attempts")
data class ExerciseAttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val exerciseId: String,
    val level: String,
    val type: String,
    val correct: Boolean,
    val answeredAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "conversation_messages", indices = [Index(value = ["createdAt"])])
data class ConversationMessageEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val role: String, val content: String, val createdAt: Long = System.currentTimeMillis())
