package com.englishomega.app.domain

import kotlin.math.roundToInt

enum class ExerciseType { GRAMMAR, VOCABULARY, READING, LISTENING, WRITING, SPEAKING }

data class Exercise(
    val id: String,
    val type: ExerciseType,
    val level: CefrLevel,
    val prompt: String,
    val choices: List<String>,
    val correctChoice: Int,
    val explanationArabic: String
)

data class ExerciseAttempt(
    val exerciseId: String,
    val level: CefrLevel,
    val type: ExerciseType,
    val correct: Boolean,
    val answeredAt: Long = System.currentTimeMillis()
)

data class SkillSnapshot(val type: ExerciseType, val attempts: Int, val accuracy: Int)

data class AdaptiveRecommendation(
    val currentLevel: CefrLevel,
    val nextLevel: CefrLevel,
    val focus: ExerciseType,
    val accuracy: Int,
    val shouldAdvance: Boolean
)

/** Deterministic adaptive placement/recommendation logic; AI-generated content is a separate layer. */
class AdaptiveLearningEngine {
    fun recommend(attempts: List<ExerciseAttempt>, current: CefrLevel): AdaptiveRecommendation {
        val recent = attempts.takeLast(30)
        val weakest = ExerciseType.entries
            .map { type -> type to recent.filter { it.type == type } }
            .filter { it.second.isNotEmpty() }
            .minByOrNull { (_, rows) -> rows.count { it.correct }.toDouble() / rows.size }
        val accuracy = if (recent.isEmpty()) 0 else
            (recent.count { it.correct } * 100.0 / recent.size).roundToInt()
        val focus = weakest?.first ?: ExerciseType.GRAMMAR
        val enoughEvidence = recent.size >= 10
        val advance = enoughEvidence && accuracy >= 80 &&
            (weakest == null || weakest.second.count { it.correct } * 100 / weakest.second.size >= 70)
        val levels = CefrLevel.entries
        val next = if (advance) levels[(levels.indexOf(current) + 1).coerceAtMost(levels.lastIndex)] else current
        return AdaptiveRecommendation(current, next, focus, accuracy, advance && next != current)
    }

    fun grade(exercise: Exercise, selectedIndex: Int): Pair<Boolean, String> {
        val correct = selectedIndex == exercise.correctChoice
        return correct to if (correct) "إجابة صحيحة. ${exercise.explanationArabic}"
        else "الإجابة الصحيحة: ${exercise.choices.getOrNull(exercise.correctChoice).orEmpty()}. ${exercise.explanationArabic}"
    }
}
