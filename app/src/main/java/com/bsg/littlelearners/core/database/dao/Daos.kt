package com.bsg.littlelearners.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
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
import kotlinx.coroutines.flow.Flow

data class ContentBundle(
    val languages: List<LanguageEntity>,
    val categories: List<CategoryEntity>,
    val activities: List<ActivityEntity>,
    val categoryActivities: List<CategoryActivityEntity>,
    val content: List<LearningContentEntity>,
    val acceptedAnswers: List<AcceptedAnswerEntity>,
    val mediaAssets: List<MediaAssetEntity>,
    val achievements: List<AchievementEntity>,
)

data class CategoryItemCount(val categoryId: String, val count: Int)

@Dao
interface ContentDao {
    @Query("SELECT * FROM categories ORDER BY displayOrder")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM categories ORDER BY displayOrder")
    suspend fun getCategories(): List<CategoryEntity>

    @Query("SELECT * FROM categories WHERE id = :id")
    suspend fun getCategory(id: String): CategoryEntity?

    @Query("SELECT * FROM category_activities ORDER BY categoryId, position")
    suspend fun getCategoryActivities(): List<CategoryActivityEntity>

    @Query("SELECT * FROM learning_content WHERE categoryId = :categoryId ORDER BY displayOrder")
    suspend fun getContent(categoryId: String): List<LearningContentEntity>

    @Query("SELECT a.* FROM accepted_answers a INNER JOIN learning_content c ON a.contentId = c.id WHERE c.categoryId = :categoryId")
    suspend fun getAcceptedAnswers(categoryId: String): List<AcceptedAnswerEntity>

    @Query("SELECT categoryId, COUNT(*) AS count FROM learning_content GROUP BY categoryId")
    suspend fun getItemCounts(): List<CategoryItemCount>

    @Query("SELECT * FROM achievements")
    fun observeAchievements(): Flow<List<AchievementEntity>>

    @Query("SELECT * FROM achievements")
    suspend fun getAchievements(): List<AchievementEntity>

    @Query("SELECT * FROM media_assets ORDER BY type, id")
    suspend fun getMediaAssets(): List<MediaAssetEntity>

    @Query("SELECT COUNT(*) FROM categories")
    suspend fun countCategories(): Int

    @Query("DELETE FROM accepted_answers") suspend fun clearAcceptedAnswers()
    @Query("DELETE FROM category_activities") suspend fun clearCategoryActivities()
    @Query("DELETE FROM learning_content") suspend fun clearContent()
    @Query("DELETE FROM categories") suspend fun clearCategories()
    @Query("DELETE FROM activities") suspend fun clearActivities()
    @Query("DELETE FROM achievements") suspend fun clearAchievements()
    @Query("DELETE FROM media_assets") suspend fun clearMediaAssets()
    @Query("DELETE FROM languages") suspend fun clearLanguages()

    @Insert suspend fun insertLanguages(items: List<LanguageEntity>)
    @Insert suspend fun insertCategories(items: List<CategoryEntity>)
    @Insert suspend fun insertActivities(items: List<ActivityEntity>)
    @Insert suspend fun insertCategoryActivities(items: List<CategoryActivityEntity>)
    @Insert suspend fun insertContent(items: List<LearningContentEntity>)
    @Insert suspend fun insertAcceptedAnswers(items: List<AcceptedAnswerEntity>)
    @Insert suspend fun insertMediaAssets(items: List<MediaAssetEntity>)
    @Insert suspend fun insertAchievements(items: List<AchievementEntity>)

    /** Atomically replaces all bundled content. User tables are untouched. */
    @Transaction
    suspend fun replaceAll(bundle: ContentBundle) {
        clearAcceptedAnswers(); clearCategoryActivities(); clearContent(); clearCategories()
        clearActivities(); clearAchievements(); clearMediaAssets(); clearLanguages()
        insertLanguages(bundle.languages)
        insertActivities(bundle.activities)
        insertCategories(bundle.categories)
        insertCategoryActivities(bundle.categoryActivities)
        insertContent(bundle.content)
        insertAcceptedAnswers(bundle.acceptedAnswers)
        insertMediaAssets(bundle.mediaAssets)
        insertAchievements(bundle.achievements)
    }
}

@Dao
interface ProfileDao {
    @Query("SELECT * FROM child_profiles ORDER BY createdAt")
    fun observeProfiles(): Flow<List<ChildProfileEntity>>

    @Query("SELECT * FROM child_profiles ORDER BY createdAt")
    suspend fun getProfiles(): List<ChildProfileEntity>

    @Query("SELECT * FROM child_profiles WHERE id = :id")
    suspend fun getProfile(id: Long): ChildProfileEntity?

    @Query("SELECT * FROM child_profiles WHERE id = :id")
    fun observeProfile(id: Long): Flow<ChildProfileEntity?>

    @Insert suspend fun insert(profile: ChildProfileEntity): Long
    @Update suspend fun update(profile: ChildProfileEntity)

    @Query("DELETE FROM child_profiles WHERE id = :id") suspend fun deleteProfileRow(id: Long)
    @Query("DELETE FROM attempts WHERE profileId = :id") suspend fun deleteAttempts(id: Long)
    @Query("DELETE FROM questions WHERE sessionId IN (SELECT id FROM sessions WHERE profileId = :id)") suspend fun deleteQuestions(id: Long)
    @Query("DELETE FROM sessions WHERE profileId = :id") suspend fun deleteSessions(id: Long)
    @Query("DELETE FROM progress WHERE profileId = :id") suspend fun deleteProgress(id: Long)
    @Query("DELETE FROM child_achievements WHERE profileId = :id") suspend fun deleteAchievements(id: Long)

    /** Removes a child's learning history and rewards but keeps the profile. */
    @Transaction
    suspend fun resetProgress(id: Long) {
        deleteAttempts(id); deleteQuestions(id); deleteSessions(id); deleteProgress(id); deleteAchievements(id)
    }

    /** Deletes a child profile and every row that belongs to it. */
    @Transaction
    suspend fun deleteProfileCompletely(id: Long) {
        resetProgress(id)
        deleteProfileRow(id)
    }
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM local_settings WHERE id = 1")
    fun observe(): Flow<LocalSettingsEntity?>

    @Query("SELECT * FROM local_settings WHERE id = 1")
    suspend fun get(): LocalSettingsEntity?

    @Upsert suspend fun upsert(settings: LocalSettingsEntity)
}

data class CategoryStatRow(val categoryId: String, val attempts: Int, val correct: Int, val incorrect: Int, val unclear: Int)
data class LanguageStatRow(val languageCode: String, val attempts: Int, val correct: Int)
data class MissedItemRow(val categoryId: String, val itemKey: String, val expectedAnswer: String, val misses: Int)

@Dao
interface SessionDao {
    @Insert suspend fun insertSession(session: SessionEntity): Long
    @Update suspend fun updateSession(session: SessionEntity)

    @Query("SELECT * FROM sessions WHERE id = :id") suspend fun getSession(id: Long): SessionEntity?

    @Insert suspend fun insertQuestions(questions: List<SessionQuestionEntity>): List<Long>

    @Query("UPDATE questions SET outcome = :outcome WHERE id = :questionId")
    suspend fun setQuestionOutcome(questionId: Long, outcome: String)

    @Insert suspend fun insertAttempt(attempt: AttemptEntity): Long

    @Query("SELECT * FROM sessions WHERE profileId = :profileId AND endTime IS NOT NULL ORDER BY startTime DESC LIMIT :limit")
    fun observeHistory(profileId: Long, limit: Int = 200): Flow<List<SessionEntity>>

    @Query("SELECT * FROM questions WHERE sessionId = :sessionId ORDER BY position")
    suspend fun getSessionQuestions(sessionId: Long): List<SessionQuestionEntity>

    @Query("SELECT * FROM attempts WHERE sessionId = :sessionId ORDER BY timestamp")
    suspend fun getSessionAttempts(sessionId: Long): List<AttemptEntity>

    @Query("SELECT COALESCE(SUM(endTime - startTime), 0) FROM sessions WHERE profileId = :profileId AND endTime IS NOT NULL AND startTime >= :since")
    fun observeLearningMillisSince(profileId: Long, since: Long): Flow<Long>

    @Query(
        """
        SELECT categoryId,
               COUNT(*) AS attempts,
               SUM(CASE WHEN result = 'CORRECT' THEN 1 ELSE 0 END) AS correct,
               SUM(CASE WHEN result = 'RETRY' THEN 1 ELSE 0 END) AS incorrect,
               SUM(CASE WHEN result = 'UNCLEAR' THEN 1 ELSE 0 END) AS unclear
        FROM attempts WHERE profileId = :profileId GROUP BY categoryId
        """
    )
    fun observeCategoryStats(profileId: Long): Flow<List<CategoryStatRow>>

    @Query(
        """
        SELECT languageCode, COUNT(*) AS attempts, SUM(CASE WHEN result = 'CORRECT' THEN 1 ELSE 0 END) AS correct
        FROM attempts WHERE profileId = :profileId AND result != 'UNCLEAR' GROUP BY languageCode
        """
    )
    fun observeLanguageStats(profileId: Long): Flow<List<LanguageStatRow>>

    @Query(
        """
        SELECT categoryId, itemKey, expectedAnswer, COUNT(*) AS misses FROM attempts
        WHERE profileId = :profileId AND result = 'RETRY' AND itemKey != ''
        GROUP BY categoryId, itemKey ORDER BY misses DESC LIMIT :limit
        """
    )
    fun observeFrequentlyMissed(profileId: Long, limit: Int = 10): Flow<List<MissedItemRow>>

    /**
     * Items whose most recent resolution was "revealed" (the child didn't get it) and that have
     * not been answered correctly since. These feed revision mode.
     */
    @Query(
        """
        SELECT q.itemKey FROM questions q INNER JOIN sessions s ON q.sessionId = s.id
        WHERE s.profileId = :profileId AND q.categoryId = :categoryId AND q.outcome IS NOT NULL
        GROUP BY q.itemKey
        HAVING MAX(CASE WHEN q.outcome = 'REVEALED' THEN q.id ELSE 0 END) >
               MAX(CASE WHEN q.outcome IN ('CORRECT_FIRST_TRY', 'CORRECT_AFTER_RETRY') THEN q.id ELSE 0 END)
        """
    )
    suspend fun getRevisionKeys(profileId: Long, categoryId: String): List<String>

    @Query("SELECT COUNT(DISTINCT itemKey) FROM attempts WHERE profileId = :profileId AND categoryId = :categoryId AND result = 'CORRECT'")
    suspend fun countMasteredItems(profileId: Long, categoryId: String): Int

    @Query("SELECT COUNT(*) FROM attempts WHERE profileId = :profileId AND inputMode = 'VOICE' AND result = 'CORRECT'")
    suspend fun countVoiceCorrect(profileId: Long): Int

    @Query("SELECT DISTINCT languageCode FROM sessions WHERE profileId = :profileId AND endTime IS NOT NULL AND attemptedCount > 0")
    suspend fun getLanguagesPlayed(profileId: Long): List<String>

    /** Completed sessions always earn >= 1 star; abandoned ones are saved with 0. */
    @Query("SELECT COUNT(*) FROM sessions WHERE profileId = :profileId AND endTime IS NOT NULL AND starsEarned > 0")
    suspend fun countCompletedSessions(profileId: Long): Int

    @Query("SELECT COALESCE(SUM(starsEarned), 0) FROM sessions WHERE profileId = :profileId")
    fun observeTotalStars(profileId: Long): Flow<Int>

    @Query("SELECT COALESCE(SUM(starsEarned), 0) FROM sessions WHERE profileId = :profileId")
    suspend fun getTotalStars(profileId: Long): Int

    @Query("SELECT * FROM sessions WHERE profileId = :profileId ORDER BY startTime")
    suspend fun getAllSessions(profileId: Long): List<SessionEntity>

    @Query("SELECT * FROM attempts WHERE profileId = :profileId ORDER BY timestamp")
    suspend fun getAllAttempts(profileId: Long): List<AttemptEntity>
}

@Dao
interface ProgressDao {
    @Query("SELECT * FROM progress WHERE profileId = :profileId")
    fun observeProgress(profileId: Long): Flow<List<ProgressEntity>>

    @Query("SELECT * FROM progress WHERE profileId = :profileId")
    suspend fun getProgress(profileId: Long): List<ProgressEntity>

    @Query("SELECT * FROM progress WHERE profileId = :profileId AND categoryId = :categoryId")
    suspend fun getProgress(profileId: Long, categoryId: String): ProgressEntity?

    @Upsert suspend fun upsert(progress: ProgressEntity)

    @Query("SELECT * FROM child_achievements WHERE profileId = :profileId ORDER BY unlockedAt DESC")
    fun observeUnlocked(profileId: Long): Flow<List<ChildAchievementEntity>>

    @Query("SELECT * FROM child_achievements WHERE profileId = :profileId")
    suspend fun getUnlocked(profileId: Long): List<ChildAchievementEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertUnlocked(items: List<ChildAchievementEntity>)
}
