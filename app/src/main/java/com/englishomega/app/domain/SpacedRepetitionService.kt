package com.englishomega.app.domain

import com.englishomega.app.data.room.LearningDao
import com.englishomega.app.data.room.VocabularyEntity
import kotlinx.coroutines.flow.Flow

enum class RecallGrade { AGAIN, HARD, GOOD, EASY }

/** SM-2 inspired scheduler. Intervals are stored in days and timestamps in UTC epoch ms. */
class SpacedRepetitionService(private val dao: LearningDao) {
    fun observeAll(): Flow<List<VocabularyEntity>> = dao.observeVocabulary()
    fun observeDue(): Flow<List<VocabularyEntity>> = dao.observeDueVocabulary()

    suspend fun add(word: String, meaningArabic: String, example: String, level: String) {
        require(word.isNotBlank() && meaningArabic.isNotBlank())
        dao.insertVocabulary(VocabularyEntity(
            word = word.trim(), meaningArabic = meaningArabic.trim(),
            example = example.trim(), level = level
        ))
    }

    suspend fun grade(id: Long, grade: RecallGrade) {
        val item = dao.getVocabulary(id) ?: return
        val (repetitions, interval, ease) = when (grade) {
            RecallGrade.AGAIN -> Triple(0, 1, (item.easeFactor - 0.2).coerceAtLeast(1.3))
            RecallGrade.HARD -> Triple(item.repetitions + 1, when (item.repetitions) {
                0 -> 1
                1 -> 2
                else -> (item.intervalDays * 1.2).toInt().coerceAtLeast(1)
            }, (item.easeFactor - 0.15).coerceAtLeast(1.3))
            RecallGrade.GOOD -> Triple(item.repetitions + 1, when (item.repetitions) {
                0 -> 1
                1 -> 3
                else -> (item.intervalDays * item.easeFactor).toInt().coerceAtLeast(1)
            }, item.easeFactor)
            RecallGrade.EASY -> Triple(item.repetitions + 1, when (item.repetitions) {
                0 -> 2
                1 -> 5
                else -> (item.intervalDays * item.easeFactor * 1.3).toInt().coerceAtLeast(1)
            }, (item.easeFactor + 0.15).coerceAtMost(3.0))
        }
        val next = System.currentTimeMillis() + interval * 24L * 60L * 60L * 1000L
        dao.updateReviewSchedule(id, repetitions, interval, ease, next)
    }
}
