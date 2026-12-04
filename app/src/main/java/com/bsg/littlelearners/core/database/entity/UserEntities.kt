package com.bsg.littlelearners.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * User data – everything here belongs to the family and never leaves the device unless a parent
 * explicitly exports it. Columns added in schema v3 declare defaultValue so that the
 * ALTER TABLE ... ADD COLUMN migration produces exactly the schema Room expects.
 */

@Entity(tableName = "child_profiles")
data class ChildProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    /** Avatar emoji key. (Column name kept from v2.) */
    val avatarRes: String,
    val age: Int,
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "'en'") val preferredLanguage: String = "en",
)

/** Parent settings. Single row with id = 1. */
@Entity(tableName = "local_settings")
data class LocalSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val soundEffectsEnabled: Boolean = true,
    val voicePromptsEnabled: Boolean = true,
    val voiceInputEnabled: Boolean = true,
    val dailyLimitMinutes: Int = 30,
    val defaultSessionSize: Int = 10,
    val defaultDifficulty: String = "EASY",
    /** Version of the bundled content currently seeded into the content tables. */
    val contentVersion: Int = 0,
)

@Entity(tableName = "sessions", indices = [Index("profileId")])
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val profileId: Long,
    val startTime: Long = System.currentTimeMillis(),
    val endTime: Long? = null,
    val totalScore: Int = 0,
    @ColumnInfo(defaultValue = "''") val categoryId: String = "",
    @ColumnInfo(defaultValue = "'en'") val languageCode: String = "en",
    @ColumnInfo(defaultValue = "'PRACTICE'") val mode: String = "PRACTICE",
    @ColumnInfo(defaultValue = "'EASY'") val difficulty: String = "EASY",
    @ColumnInfo(defaultValue = "0") val questionCount: Int = 0,
    @ColumnInfo(defaultValue = "0") val attemptedCount: Int = 0,
    @ColumnInfo(defaultValue = "0") val correctCount: Int = 0,
    @ColumnInfo(defaultValue = "0") val retryCount: Int = 0,
    @ColumnInfo(defaultValue = "0") val unclearCount: Int = 0,
    @ColumnInfo(defaultValue = "0") val starsEarned: Int = 0,
)

/** One generated question as it was presented in a session (the "questions" log). */
@Entity(tableName = "questions", indices = [Index("sessionId")])
data class SessionQuestionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val position: Int,
    val itemKey: String,
    val categoryId: String,
    val activityType: String,
    val inputMode: String,
    val languageCode: String,
    val prompt: String,
    val correctAnswer: String,
    /** QuestionOutcome name once resolved, null while in progress. */
    val outcome: String?,
)

/** Every individual answer attempt (tapped or spoken). */
@Entity(tableName = "attempts", indices = [Index("profileId"), Index("sessionId")])
data class AttemptEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val questionId: Long,
    val profileId: Long,
    /** What the child said/tapped (transcript text only; audio is never stored). */
    val userAnswer: String,
    val isCorrect: Boolean,
    val timestamp: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "''") val categoryId: String = "",
    @ColumnInfo(defaultValue = "''") val itemKey: String = "",
    @ColumnInfo(defaultValue = "''") val activityType: String = "",
    @ColumnInfo(defaultValue = "'TAP'") val inputMode: String = "TAP",
    @ColumnInfo(defaultValue = "'en'") val languageCode: String = "en",
    @ColumnInfo(defaultValue = "''") val expectedAnswer: String = "",
    /** CORRECT | RETRY | UNCLEAR */
    @ColumnInfo(defaultValue = "''") val result: String = "",
    @ColumnInfo(defaultValue = "''") val reason: String = "",
    val confidence: Float? = null,
    @ColumnInfo(defaultValue = "1") val attemptNumber: Int = 1,
)

/** Aggregated per-profile, per-category progress. Exactly one row per (profileId, categoryId). */
@Entity(tableName = "progress", indices = [Index(value = ["profileId", "categoryId"], unique = true)])
data class ProgressEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val profileId: Long,
    val categoryId: String,
    /** Distinct items answered correctly at least once. */
    val completedItems: Int = 0,
    val totalItems: Int = 0,
    val starsEarned: Int = 0,
    val lastStudied: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0") val questionsAttempted: Int = 0,
    @ColumnInfo(defaultValue = "0") val correctAnswers: Int = 0,
    @ColumnInfo(defaultValue = "0") val sessionsCompleted: Int = 0,
    @ColumnInfo(defaultValue = "0") val bestStars: Int = 0,
)

@Entity(tableName = "child_achievements", indices = [Index(value = ["profileId", "achievementId"], unique = true)])
data class ChildAchievementEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val profileId: Long,
    val achievementId: String,
    val unlockedAt: Long = System.currentTimeMillis(),
)
