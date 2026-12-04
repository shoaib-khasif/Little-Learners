package com.bsg.littlelearners.data.repository

import androidx.room.withTransaction
import com.bsg.littlelearners.core.database.AppDatabase
import com.bsg.littlelearners.core.database.dao.ContentDao
import com.bsg.littlelearners.core.database.dao.ProgressDao
import com.bsg.littlelearners.core.database.dao.SessionDao
import com.bsg.littlelearners.core.database.entity.AttemptEntity
import com.bsg.littlelearners.core.database.entity.ChildAchievementEntity
import com.bsg.littlelearners.core.database.entity.ProgressEntity
import com.bsg.littlelearners.core.database.entity.SessionEntity
import com.bsg.littlelearners.core.database.entity.SessionQuestionEntity
import com.bsg.littlelearners.domain.engine.AchievementEvaluator
import com.bsg.littlelearners.domain.engine.EvaluationResult
import com.bsg.littlelearners.domain.engine.ProfileStats
import com.bsg.littlelearners.domain.engine.QuestionOutcome
import com.bsg.littlelearners.domain.engine.RewardsCalculator
import com.bsg.littlelearners.domain.engine.SessionSummary
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.Difficulty
import com.bsg.littlelearners.domain.model.InputMode
import com.bsg.littlelearners.domain.model.LearningQuestion
import com.bsg.littlelearners.domain.model.SessionMode
import com.bsg.littlelearners.domain.repository.AttemptDetail
import com.bsg.littlelearners.domain.repository.CategoryProgress
import com.bsg.littlelearners.domain.repository.CategoryStat
import com.bsg.littlelearners.domain.repository.ContentRepository
import com.bsg.littlelearners.domain.repository.DashboardStats
import com.bsg.littlelearners.domain.repository.LanguageStat
import com.bsg.littlelearners.domain.repository.MissedItem
import com.bsg.littlelearners.domain.repository.ProgressRepository
import com.bsg.littlelearners.domain.repository.RewardsState
import com.bsg.littlelearners.domain.repository.SessionHandle
import com.bsg.littlelearners.domain.repository.SessionHistoryItem
import com.bsg.littlelearners.domain.repository.SessionResult
import com.bsg.littlelearners.domain.repository.UnlockedAchievement
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.util.Calendar
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ProgressRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val sessionDao: SessionDao,
    private val progressDao: ProgressDao,
    private val contentDao: ContentDao,
    private val contentRepository: ContentRepository,
) : ProgressRepository {

    override suspend fun startSession(
        profileId: Long,
        categoryId: String,
        language: AppLanguage,
        mode: SessionMode,
        difficulty: Difficulty,
        questions: List<LearningQuestion>,
    ): SessionHandle = db.withTransaction {
        val now = System.currentTimeMillis()
        val sessionId = sessionDao.insertSession(
            SessionEntity(
                profileId = profileId, startTime = now, categoryId = categoryId, languageCode = language.code,
                mode = mode.name, difficulty = difficulty.name, questionCount = questions.size,
            )
        )
        val ids = sessionDao.insertQuestions(
            questions.mapIndexed { i, q ->
                SessionQuestionEntity(
                    sessionId = sessionId, position = i, itemKey = q.itemKey, categoryId = q.categoryId,
                    activityType = q.activity.name, inputMode = q.inputMode.name, languageCode = q.language.code,
                    prompt = listOfNotNull(q.instruction, q.clozeText ?: q.visual?.text).joinToString(" — "),
                    correctAnswer = q.correctAnswer, outcome = null,
                )
            }
        )
        SessionHandle(sessionId, ids, now)
    }

    override suspend fun recordAttempt(
        handle: SessionHandle,
        profileId: Long,
        questionIndex: Int,
        question: LearningQuestion,
        answerText: String,
        result: EvaluationResult,
        inputMode: InputMode,
        attemptNumber: Int,
    ) {
        sessionDao.insertAttempt(
            AttemptEntity(
                sessionId = handle.sessionId,
                questionId = handle.questionIds.getOrElse(questionIndex) { 0L },
                profileId = profileId,
                userAnswer = answerText,
                isCorrect = result.state.name == "CORRECT",
                categoryId = question.categoryId,
                itemKey = question.itemKey,
                activityType = question.activity.name,
                inputMode = inputMode.name,
                languageCode = question.language.code,
                expectedAnswer = question.correctAnswer,
                result = result.state.name,
                reason = result.reason.name,
                confidence = null,
                attemptNumber = attemptNumber,
            )
        )
    }

    override suspend fun resolveQuestion(handle: SessionHandle, questionIndex: Int, outcome: QuestionOutcome) {
        handle.questionIds.getOrNull(questionIndex)?.let { sessionDao.setQuestionOutcome(it, outcome.name) }
    }

    override suspend fun completeSession(handle: SessionHandle, profileId: Long, summary: SessionSummary, stars: Int): SessionResult =
        db.withTransaction {
            val now = System.currentTimeMillis()
            finishSessionRow(handle, summary, stars, now)

            // Per-category progress (a random-mix session touches several categories).
            val byCategory = summary.records.groupBy { it.question.categoryId }
            val starCategory = byCategory.maxByOrNull { it.value.size }?.key
            var sessionCategoryMastery: Float? = null
            for ((categoryId, records) in byCategory) {
                val category = contentRepository.getCategory(categoryId) ?: continue
                val existing = progressDao.getProgress(profileId, categoryId)
                val mastered = sessionDao.countMasteredItems(profileId, categoryId)
                val total = contentRepository.totalItems(category)
                val categoryStars = if (categoryId == starCategory) stars else 0
                progressDao.upsert(
                    ProgressEntity(
                        id = existing?.id ?: 0L,
                        profileId = profileId,
                        categoryId = categoryId,
                        completedItems = mastered,
                        totalItems = total,
                        starsEarned = (existing?.starsEarned ?: 0) + categoryStars,
                        lastStudied = now,
                        questionsAttempted = (existing?.questionsAttempted ?: 0) + records.count { it.outcome != QuestionOutcome.SKIPPED },
                        correctAnswers = (existing?.correctAnswers ?: 0) + records.count {
                            it.outcome == QuestionOutcome.CORRECT_FIRST_TRY || it.outcome == QuestionOutcome.CORRECT_AFTER_RETRY
                        },
                        sessionsCompleted = (existing?.sessionsCompleted ?: 0) + 1,
                        bestStars = maxOf(existing?.bestStars ?: 0, categoryStars),
                    )
                )
                if (byCategory.size == 1) sessionCategoryMastery = RewardsCalculator.mastery(mastered, total)
            }

            // Achievements.
            val progress = progressDao.getProgress(profileId)
            val stats = ProfileStats(
                sessionsCompleted = sessionDao.countCompletedSessions(profileId),
                totalStars = sessionDao.getTotalStars(profileId),
                categoriesPlayed = progress.filter { it.sessionsCompleted > 0 }.map { it.categoryId }.toSet(),
                languagesPlayed = sessionDao.getLanguagesPlayed(profileId).toSet(),
                voiceCorrectAnswers = sessionDao.countVoiceCorrect(profileId),
                categoryMastery = progress.associate { it.categoryId to RewardsCalculator.mastery(it.completedItems, it.totalItems) },
                categoryBestStars = progress.associate { it.categoryId to it.bestStars },
            )
            val definitions = contentDao.getAchievements().map { it.toDomain() }
            val already = progressDao.getUnlocked(profileId).map { it.achievementId }.toSet()
            val newlyUnlocked = AchievementEvaluator.newlyUnlocked(definitions, already, stats, summary)
            progressDao.insertUnlocked(newlyUnlocked.map { ChildAchievementEntity(profileId = profileId, achievementId = it.id, unlockedAt = now) })

            SessionResult(stars, newlyUnlocked, sessionCategoryMastery, stats.totalStars)
        }

    override suspend fun abandonSession(handle: SessionHandle, summary: SessionSummary) {
        finishSessionRow(handle, summary, stars = 0, now = System.currentTimeMillis())
    }

    private suspend fun finishSessionRow(handle: SessionHandle, summary: SessionSummary, stars: Int, now: Long) {
        val session = sessionDao.getSession(handle.sessionId) ?: return
        sessionDao.updateSession(
            session.copy(
                endTime = now,
                totalScore = summary.correct * POINTS_PER_CORRECT,
                questionCount = summary.total,
                attemptedCount = summary.attempted,
                correctCount = summary.correct,
                retryCount = summary.retryCount,
                unclearCount = summary.unclearCount,
                starsEarned = stars,
            )
        )
    }

    override suspend fun revisionKeys(profileId: Long, categoryId: String): Set<String> =
        sessionDao.getRevisionKeys(profileId, categoryId).toSet()

    override fun observeCategoryProgress(profileId: Long): Flow<Map<String, CategoryProgress>> =
        progressDao.observeProgress(profileId).map { rows ->
            rows.associate {
                it.categoryId to CategoryProgress(
                    categoryId = it.categoryId, masteredItems = it.completedItems, totalItems = it.totalItems,
                    stars = it.starsEarned, bestStars = it.bestStars, questionsAttempted = it.questionsAttempted,
                    correctAnswers = it.correctAnswers, sessionsCompleted = it.sessionsCompleted, lastStudied = it.lastStudied,
                )
            }
        }

    override fun observeTotalStars(profileId: Long): Flow<Int> = sessionDao.observeTotalStars(profileId)

    override fun observeTodayLearningMillis(profileId: Long): Flow<Long> =
        sessionDao.observeLearningMillisSince(profileId, startOfToday())

    override fun observeDashboard(profileId: Long): Flow<DashboardStats> = combine(
        sessionDao.observeCategoryStats(profileId),
        sessionDao.observeLanguageStats(profileId),
        sessionDao.observeFrequentlyMissed(profileId),
    ) { categories, languages, missed ->
        DashboardStats(
            categoryStats = categories.map { CategoryStat(it.categoryId, it.attempts, it.correct, it.incorrect, it.unclear) },
            languageStats = languages.map { LanguageStat(AppLanguage.fromCode(it.languageCode), it.attempts, it.correct) },
            frequentlyMissed = missed.map { MissedItem(it.categoryId, it.itemKey, it.expectedAnswer, it.misses) },
        )
    }

    override fun observeHistory(profileId: Long): Flow<List<SessionHistoryItem>> = sessionDao.observeHistory(profileId).map { rows ->
        rows.map {
            SessionHistoryItem(
                id = it.id, categoryId = it.categoryId, language = AppLanguage.fromCode(it.languageCode),
                mode = runCatching { SessionMode.valueOf(it.mode) }.getOrDefault(SessionMode.PRACTICE),
                startTime = it.startTime, endTime = it.endTime ?: it.startTime, questionCount = it.questionCount,
                attempted = it.attemptedCount, correct = it.correctCount, retries = it.retryCount,
                unclear = it.unclearCount, stars = it.starsEarned,
            )
        }
    }

    override suspend fun sessionDetail(sessionId: Long): List<AttemptDetail> {
        val questions = sessionDao.getSessionQuestions(sessionId).associateBy { it.id }
        return sessionDao.getSessionAttempts(sessionId).map { a ->
            AttemptDetail(
                prompt = questions[a.questionId]?.prompt.orEmpty(),
                expected = a.expectedAnswer,
                answer = a.userAnswer,
                result = a.result,
                inputMode = runCatching { InputMode.valueOf(a.inputMode) }.getOrDefault(InputMode.TAP),
                timestamp = a.timestamp,
            )
        }
    }

    override fun observeRewards(profileId: Long): Flow<RewardsState> = combine(
        contentDao.observeAchievements(),
        progressDao.observeUnlocked(profileId),
        sessionDao.observeTotalStars(profileId),
    ) { definitions, unlocked, stars ->
        val defs = definitions.map { it.toDomain() }
        val byId = defs.associateBy { it.id }
        RewardsState(
            totalStars = stars,
            definitions = defs,
            unlocked = unlocked.mapNotNull { u -> byId[u.achievementId]?.let { u.achievementId to UnlockedAchievement(it, u.unlockedAt) } }.toMap(),
        )
    }

    private fun startOfToday(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private companion object {
        const val POINTS_PER_CORRECT = 10
    }
}
