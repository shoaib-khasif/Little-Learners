package com.bsg.littlelearners.data.repository

import androidx.room.withTransaction
import com.bsg.littlelearners.core.database.AppDatabase
import com.bsg.littlelearners.core.database.dao.ProfileDao
import com.bsg.littlelearners.core.database.dao.ProgressDao
import com.bsg.littlelearners.core.database.dao.SessionDao
import com.bsg.littlelearners.core.database.dao.SettingsDao
import com.bsg.littlelearners.core.database.entity.AttemptEntity
import com.bsg.littlelearners.core.database.entity.ChildAchievementEntity
import com.bsg.littlelearners.core.database.entity.ChildProfileEntity
import com.bsg.littlelearners.core.database.entity.LocalSettingsEntity
import com.bsg.littlelearners.core.database.entity.ProgressEntity
import com.bsg.littlelearners.core.database.entity.SessionEntity
import com.bsg.littlelearners.domain.repository.DataManagementRepository
import com.bsg.littlelearners.domain.repository.SettingsRepository
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DataManagementRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val profileDao: ProfileDao,
    private val sessionDao: SessionDao,
    private val progressDao: ProgressDao,
    private val settingsDao: SettingsDao,
    private val settingsRepository: SettingsRepository,
) : DataManagementRepository {

    private class ChildData(
        val profile: ChildProfileEntity,
        val progress: List<ProgressEntity>,
        val achievements: List<ChildAchievementEntity>,
        val sessions: List<SessionEntity>,
        val attempts: List<AttemptEntity>,
    )

    override suspend fun exportAllData(): String {
        val settings = settingsDao.get() ?: LocalSettingsEntity()
        val children = profileDao.getProfiles().map { p ->
            ChildData(p, progressDao.getProgress(p.id), progressDao.getUnlocked(p.id), sessionDao.getAllSessions(p.id), sessionDao.getAllAttempts(p.id))
        }
        val root: JsonObject = buildJsonObject {
            put("app", "Little Learners")
            put("format", 1)
            put("exportedAt", System.currentTimeMillis())
            put("note", "Local export created by a parent. Contains answer transcripts only - no audio is ever recorded to storage.")
            putJsonObject("parentSettings") {
                put("soundEffectsEnabled", settings.soundEffectsEnabled)
                put("voicePromptsEnabled", settings.voicePromptsEnabled)
                put("voiceInputEnabled", settings.voiceInputEnabled)
                put("dailyLimitMinutes", settings.dailyLimitMinutes)
                put("defaultSessionSize", settings.defaultSessionSize)
                put("defaultDifficulty", settings.defaultDifficulty)
            }
            putJsonArray("children") {
                for (child in children) {
                    val p = child.profile
                    addJsonObject {
                        put("id", p.id); put("name", p.name); put("age", p.age)
                        put("avatar", p.avatarRes); put("preferredLanguage", p.preferredLanguage); put("createdAt", p.createdAt)
                        putJsonArray("progress") {
                            child.progress.forEach { r ->
                                addJsonObject {
                                    put("categoryId", r.categoryId); put("masteredItems", r.completedItems); put("totalItems", r.totalItems)
                                    put("stars", r.starsEarned); put("questionsAttempted", r.questionsAttempted)
                                    put("correctAnswers", r.correctAnswers); put("sessionsCompleted", r.sessionsCompleted); put("lastStudied", r.lastStudied)
                                }
                            }
                        }
                        putJsonArray("achievements") { child.achievements.forEach { add(it.achievementId) } }
                        putJsonArray("sessions") {
                            child.sessions.forEach { s ->
                                addJsonObject {
                                    put("id", s.id); put("categoryId", s.categoryId); put("language", s.languageCode); put("mode", s.mode)
                                    put("start", s.startTime); s.endTime?.let { put("end", it) }; put("questions", s.questionCount)
                                    put("correct", s.correctCount); put("retries", s.retryCount); put("unclear", s.unclearCount); put("stars", s.starsEarned)
                                }
                            }
                        }
                        putJsonArray("attempts") {
                            child.attempts.forEach { a ->
                                addJsonObject {
                                    put("sessionId", a.sessionId); put("categoryId", a.categoryId); put("item", a.itemKey)
                                    put("activity", a.activityType); put("input", a.inputMode); put("language", a.languageCode)
                                    put("expected", a.expectedAnswer); put("answer", a.userAnswer); put("result", a.result); put("time", a.timestamp)
                                }
                            }
                        }
                    }
                }
            }
        }
        return prettyJson.encodeToString(JsonObject.serializer(), root)
    }

    private companion object {
        val prettyJson = Json { prettyPrint = true }
    }

    override suspend fun deleteAllData() {
        db.withTransaction {
            profileDao.getProfiles().forEach { profileDao.deleteProfileCompletely(it.id) }
            val contentVersion = settingsDao.get()?.contentVersion ?: 0
            settingsDao.upsert(LocalSettingsEntity(contentVersion = contentVersion))
        }
        settingsRepository.clearPreferences()
    }
}
