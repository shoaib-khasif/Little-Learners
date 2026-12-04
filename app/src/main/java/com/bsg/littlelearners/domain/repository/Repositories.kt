package com.bsg.littlelearners.domain.repository

import com.bsg.littlelearners.domain.engine.AchievementDef
import com.bsg.littlelearners.domain.engine.EvaluationResult
import com.bsg.littlelearners.domain.engine.QuestionOutcome
import com.bsg.littlelearners.domain.engine.SessionSummary
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.Category
import com.bsg.littlelearners.domain.model.ChildProfile
import com.bsg.littlelearners.domain.model.ContentItem
import com.bsg.littlelearners.domain.model.Difficulty
import com.bsg.littlelearners.domain.model.InputMode
import com.bsg.littlelearners.domain.model.LearningQuestion
import com.bsg.littlelearners.domain.model.ParentSettings
import com.bsg.littlelearners.domain.model.SessionMode
import kotlinx.coroutines.flow.Flow

interface ContentRepository {
    suspend fun ensureContentSeeded()
    fun observeCategories(): Flow<List<Category>>
    suspend fun getCategories(): List<Category>
    suspend fun getCategory(id: String): Category?
    suspend fun getItems(categoryId: String): List<ContentItem>
    /** Number of distinct items a child can master in a category (numbers: 1–100). */
    suspend fun totalItems(category: Category): Int
    suspend fun getLicenses(): List<LicenseInfo>
}

data class LicenseInfo(val title: String, val license: String, val attribution: String)

interface ProfileRepository {
    fun observeProfiles(): Flow<List<ChildProfile>>
    fun observeActiveProfile(): Flow<ChildProfile?>
    suspend fun getProfile(id: Long): ChildProfile?
    suspend fun createProfile(name: String, avatar: String, age: Int, language: AppLanguage): Long
    suspend fun updateProfile(profile: ChildProfile)
    suspend fun setActiveProfile(id: Long?)
    suspend fun deleteProfile(id: Long)
    suspend fun resetProgress(id: Long)
}

interface SettingsRepository {
    fun observeParentSettings(): Flow<ParentSettings>
    suspend fun updateParentSettings(transform: (ParentSettings) -> ParentSettings)
    fun observeAppLanguage(): Flow<AppLanguage>
    suspend fun setAppLanguage(language: AppLanguage)
    fun observeOnboardingComplete(): Flow<Boolean>
    suspend fun setOnboardingComplete(complete: Boolean)
    fun observeActiveProfileId(): Flow<Long?>
    suspend fun setActiveProfileId(id: Long?)
    suspend fun clearPreferences()
}

/** Opaque handle for a running session (database ids of the session and its questions). */
data class SessionHandle(val sessionId: Long, val questionIds: List<Long>, val startedAt: Long)

data class SessionResult(
    val stars: Int,
    val newAchievements: List<AchievementDef>,
    /** Category mastery 0..1 after this session (null for mixed sessions). */
    val categoryMastery: Float?,
    val totalStars: Int,
)

data class CategoryProgress(
    val categoryId: String,
    val masteredItems: Int,
    val totalItems: Int,
    val stars: Int,
    val bestStars: Int,
    val questionsAttempted: Int,
    val correctAnswers: Int,
    val sessionsCompleted: Int,
    val lastStudied: Long?,
) {
    val mastery: Float get() = if (totalItems == 0) 0f else (masteredItems.toFloat() / totalItems).coerceIn(0f, 1f)
}

data class CategoryStat(val categoryId: String, val attempts: Int, val correct: Int, val incorrect: Int, val unclear: Int) {
    /** Accuracy over answers that were actually judged (unclear audio excluded). */
    val accuracy: Float get() = if (correct + incorrect == 0) 0f else correct.toFloat() / (correct + incorrect)
}

data class LanguageStat(val language: AppLanguage, val attempts: Int, val correct: Int) {
    val accuracy: Float get() = if (attempts == 0) 0f else correct.toFloat() / attempts
}

data class MissedItem(val categoryId: String, val itemKey: String, val answer: String, val misses: Int)

data class DashboardStats(
    val categoryStats: List<CategoryStat>,
    val languageStats: List<LanguageStat>,
    val frequentlyMissed: List<MissedItem>,
) {
    val totalAttempts: Int get() = categoryStats.sumOf { it.attempts }
    val totalCorrect: Int get() = categoryStats.sumOf { it.correct }
    val totalIncorrect: Int get() = categoryStats.sumOf { it.incorrect }
    val totalUnclear: Int get() = categoryStats.sumOf { it.unclear }
}

data class SessionHistoryItem(
    val id: Long,
    val categoryId: String,
    val language: AppLanguage,
    val mode: SessionMode,
    val startTime: Long,
    val endTime: Long,
    val questionCount: Int,
    val attempted: Int,
    val correct: Int,
    val retries: Int,
    val unclear: Int,
    val stars: Int,
)

data class AttemptDetail(
    val prompt: String,
    val expected: String,
    val answer: String,
    val result: String,
    val inputMode: InputMode,
    val timestamp: Long,
)

data class UnlockedAchievement(val definition: AchievementDef, val unlockedAt: Long)

data class RewardsState(
    val totalStars: Int,
    val definitions: List<AchievementDef>,
    val unlocked: Map<String, UnlockedAchievement>,
)

interface ProgressRepository {
    suspend fun startSession(
        profileId: Long,
        categoryId: String,
        language: AppLanguage,
        mode: SessionMode,
        difficulty: Difficulty,
        questions: List<LearningQuestion>,
    ): SessionHandle

    suspend fun recordAttempt(
        handle: SessionHandle,
        profileId: Long,
        questionIndex: Int,
        question: LearningQuestion,
        answerText: String,
        result: EvaluationResult,
        inputMode: InputMode,
        attemptNumber: Int,
    )

    suspend fun resolveQuestion(handle: SessionHandle, questionIndex: Int, outcome: QuestionOutcome)

    /** Saves the session, updates per-category progress and unlocks achievements. */
    suspend fun completeSession(handle: SessionHandle, profileId: Long, summary: SessionSummary, stars: Int): SessionResult

    /** Ends an interrupted session so time limits and history stay correct (no stars). */
    suspend fun abandonSession(handle: SessionHandle, summary: SessionSummary)

    suspend fun revisionKeys(profileId: Long, categoryId: String): Set<String>

    fun observeCategoryProgress(profileId: Long): Flow<Map<String, CategoryProgress>>
    fun observeTotalStars(profileId: Long): Flow<Int>
    fun observeTodayLearningMillis(profileId: Long): Flow<Long>
    fun observeDashboard(profileId: Long): Flow<DashboardStats>
    fun observeHistory(profileId: Long): Flow<List<SessionHistoryItem>>
    suspend fun sessionDetail(sessionId: Long): List<AttemptDetail>
    fun observeRewards(profileId: Long): Flow<RewardsState>
}

interface DataManagementRepository {
    /** Human-readable JSON of all local data (for a parent-initiated local backup). */
    suspend fun exportAllData(): String
    /** Deletes every profile, all progress and preferences; bundled content is re-seeded. */
    suspend fun deleteAllData()
}
