package com.englishomega.app

import com.englishomega.app.domain.*
import org.junit.Assert.*
import org.junit.Test

class LearningEngineTest {
    @Test fun placementRecognizesBeginnerEvidence() {
        val answers = CefrPlacementAssessment.questions
            .filter { it.level == CefrLevel.A1 }
            .associate { it.id to it.correctIndex }
        val result = CefrPlacementAssessment.assess(answers)
        assertEquals(CefrLevel.A1, result.estimatedLevel)
        assertEquals(3, result.correct)
    }

    @Test fun placementDoesNotPromoteWhenLevelEvidenceIsWeak() {
        val answers = CefrPlacementAssessment.questions
            .filter { it.level == CefrLevel.A1 || it.level == CefrLevel.A2 }
            .associate { it.id to if (it.level == CefrLevel.A1) it.correctIndex else -1 }
        val result = CefrPlacementAssessment.assess(answers)
        assertEquals(CefrLevel.A1, result.estimatedLevel)
    }

    @Test fun adaptiveEngineRequiresMinimumEvidenceBeforeAdvancing() {
        val attempts = (1..9).map {
            ExerciseAttempt("e$it", CefrLevel.A1, ExerciseType.GRAMMAR, correct = true)
        }
        val result = AdaptiveLearningEngine().recommend(attempts, CefrLevel.A1)
        assertFalse(result.shouldAdvance)
        assertEquals(CefrLevel.A1, result.nextLevel)
    }

    @Test fun adaptiveEngineAdvancesAfterStrongRecentEvidence() {
        val attempts = (1..10).map {
            ExerciseAttempt("e$it", CefrLevel.A1, ExerciseType.GRAMMAR, correct = true)
        }
        val result = AdaptiveLearningEngine().recommend(attempts, CefrLevel.A1)
        assertTrue(result.shouldAdvance)
        assertEquals(CefrLevel.A2, result.nextLevel)
    }

    @Test fun gradingReturnsArabicFeedback() {
        val exercise = Exercise("g1", ExerciseType.GRAMMAR, CefrLevel.A1,
            "She ___ happy.", listOf("am", "is", "are"), 1, "نستخدم is مع she.")
        val result = AdaptiveLearningEngine().grade(exercise, 0)
        assertFalse(result.first)
        assertTrue(result.second.contains("الإجابة الصحيحة"))
    }
}
