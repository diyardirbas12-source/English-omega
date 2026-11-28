package com.englishomega.app.data.room

import android.content.Context
import androidx.room.Room

object LearningDatabaseProvider {
    @Volatile private var instance: LearningDatabase? = null

    fun get(context: Context): LearningDatabase =
        instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                LearningDatabase::class.java,
                "english_omega_learning.db"
            ).build().also { instance = it }
        }
}
