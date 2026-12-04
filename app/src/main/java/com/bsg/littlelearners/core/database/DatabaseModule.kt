package com.bsg.littlelearners.core.database

import android.content.Context
import com.bsg.littlelearners.core.database.dao.ContentDao
import com.bsg.littlelearners.core.database.dao.ProfileDao
import com.bsg.littlelearners.core.database.dao.ProgressDao
import com.bsg.littlelearners.core.database.dao.SessionDao
import com.bsg.littlelearners.core.database.dao.SettingsDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase = AppDatabase.build(context)

    @Provides fun provideContentDao(db: AppDatabase): ContentDao = db.contentDao()
    @Provides fun provideProfileDao(db: AppDatabase): ProfileDao = db.profileDao()
    @Provides fun provideSettingsDao(db: AppDatabase): SettingsDao = db.settingsDao()
    @Provides fun provideSessionDao(db: AppDatabase): SessionDao = db.sessionDao()
    @Provides fun provideProgressDao(db: AppDatabase): ProgressDao = db.progressDao()
}
