package com.englishomega.app.data.room

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [VocabularyEntity::class, MistakeEntity::class, LearningProgressEntity::class, ExerciseAttemptEntity::class, ConversationMessageEntity::class],
    version = 4,
    exportSchema = false
)
abstract class LearningDatabase : RoomDatabase() {
    abstract fun learningDao(): LearningDao
}
