package com.englishomega.app.data.room

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

object LearningDatabaseProvider {
    private val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE vocabulary ADD COLUMN repetitions INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE vocabulary ADD COLUMN intervalDays INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE vocabulary ADD COLUMN easeFactor REAL NOT NULL DEFAULT 2.5")
        }
    }

    private val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS exercise_attempts (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    exerciseId TEXT NOT NULL,
                    level TEXT NOT NULL,
                    type TEXT NOT NULL,
                    correct INTEGER NOT NULL,
                    answeredAt INTEGER NOT NULL
                )
            """.trimIndent())
        }
    }

    @Volatile private var instance: LearningDatabase? = null

    fun get(context: Context): LearningDatabase =
        instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                LearningDatabase::class.java,
                "english_omega_learning.db"
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).build().also { instance = it }
        }
}
