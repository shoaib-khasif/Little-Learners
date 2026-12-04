package com.bsg.littlelearners.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.bsg.littlelearners.core.database.dao.ContentDao
import com.bsg.littlelearners.core.database.dao.ProfileDao
import com.bsg.littlelearners.core.database.dao.ProgressDao
import com.bsg.littlelearners.core.database.dao.SessionDao
import com.bsg.littlelearners.core.database.dao.SettingsDao
import com.bsg.littlelearners.core.database.entity.AcceptedAnswerEntity
import com.bsg.littlelearners.core.database.entity.AchievementEntity
import com.bsg.littlelearners.core.database.entity.ActivityEntity
import com.bsg.littlelearners.core.database.entity.AttemptEntity
import com.bsg.littlelearners.core.database.entity.CategoryActivityEntity
import com.bsg.littlelearners.core.database.entity.CategoryEntity
import com.bsg.littlelearners.core.database.entity.ChildAchievementEntity
import com.bsg.littlelearners.core.database.entity.ChildProfileEntity
import com.bsg.littlelearners.core.database.entity.LanguageEntity
import com.bsg.littlelearners.core.database.entity.LearningContentEntity
import com.bsg.littlelearners.core.database.entity.LocalSettingsEntity
import com.bsg.littlelearners.core.database.entity.MediaAssetEntity
import com.bsg.littlelearners.core.database.entity.ProgressEntity
import com.bsg.littlelearners.core.database.entity.SessionEntity
import com.bsg.littlelearners.core.database.entity.SessionQuestionEntity

/**
 * Local-only database. Schema history is exported to app/schemas and every version bump ships an
 * explicit [androidx.room.migration.Migration] (no destructive fallback: children's progress must
 * survive app updates).
 */
@Database(
    entities = [
        // user data
        ChildProfileEntity::class,
        LocalSettingsEntity::class,
        SessionEntity::class,
        SessionQuestionEntity::class,
        AttemptEntity::class,
        ProgressEntity::class,
        ChildAchievementEntity::class,
        // bundled content
        LanguageEntity::class,
        CategoryEntity::class,
        ActivityEntity::class,
        CategoryActivityEntity::class,
        LearningContentEntity::class,
        AcceptedAnswerEntity::class,
        MediaAssetEntity::class,
        AchievementEntity::class,
    ],
    version = AppDatabase.VERSION,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun contentDao(): ContentDao
    abstract fun profileDao(): ProfileDao
    abstract fun settingsDao(): SettingsDao
    abstract fun sessionDao(): SessionDao
    abstract fun progressDao(): ProgressDao

    companion object {
        const val VERSION = 3
        const val NAME = "little_learners_database"

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
                .addMigrations(*Migrations.ALL)
                .build()
    }
}
