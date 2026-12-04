package com.bsg.littlelearners.core.database

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Versioned schema migrations. Each one is covered by MigrationTest (instrumented, using the
 * exported schemas in app/schemas).
 */
object Migrations {

    /**
     * v2 -> v3: redesign for the reusable learning engine.
     *
     * User data is preserved:
     *  - child_profiles: + preferredLanguage
     *  - sessions / attempts: + descriptive columns (category, language, result, ...) + indices
     *  - progress: duplicate (profileId, categoryId) rows from the v2 bug are collapsed (latest row
     *    wins) and a UNIQUE index is added, + aggregate counters
     *  - local_settings: rebuilt with the new parent settings (sound/voice/time limit carried over).
     *    App language and active profile moved to DataStore; they fall back to defaults.
     *
     * Bundled-content tables (languages, categories, learning_content, questions, accepted_answers,
     * achievements) are dropped and recreated empty; contentVersion = 0 makes ContentSeeder refill
     * them from assets on next launch. v2 "achievements" only held demo rows and is not carried over.
     */
    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            // ---- child_profiles
            db.execSQL("ALTER TABLE `child_profiles` ADD COLUMN `preferredLanguage` TEXT NOT NULL DEFAULT 'en'")

            // ---- local_settings (rebuild)
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `local_settings_new` (`id` INTEGER NOT NULL, `soundEffectsEnabled` INTEGER NOT NULL, " +
                    "`voicePromptsEnabled` INTEGER NOT NULL, `voiceInputEnabled` INTEGER NOT NULL, `dailyLimitMinutes` INTEGER NOT NULL, " +
                    "`defaultSessionSize` INTEGER NOT NULL, `defaultDifficulty` TEXT NOT NULL, `contentVersion` INTEGER NOT NULL, PRIMARY KEY(`id`))"
            )
            db.execSQL(
                "INSERT INTO `local_settings_new` (id, soundEffectsEnabled, voicePromptsEnabled, voiceInputEnabled, dailyLimitMinutes, " +
                    "defaultSessionSize, defaultDifficulty, contentVersion) " +
                    "SELECT id, soundEnabled, speechEnabled, 1, dailyTimeLimitMinutes, 10, 'EASY', 0 FROM `local_settings`"
            )
            db.execSQL("DROP TABLE `local_settings`")
            db.execSQL("ALTER TABLE `local_settings_new` RENAME TO `local_settings`")

            // ---- sessions
            listOf(
                "`categoryId` TEXT NOT NULL DEFAULT ''",
                "`languageCode` TEXT NOT NULL DEFAULT 'en'",
                "`mode` TEXT NOT NULL DEFAULT 'PRACTICE'",
                "`difficulty` TEXT NOT NULL DEFAULT 'EASY'",
                "`questionCount` INTEGER NOT NULL DEFAULT 0",
                "`attemptedCount` INTEGER NOT NULL DEFAULT 0",
                "`correctCount` INTEGER NOT NULL DEFAULT 0",
                "`retryCount` INTEGER NOT NULL DEFAULT 0",
                "`unclearCount` INTEGER NOT NULL DEFAULT 0",
                "`starsEarned` INTEGER NOT NULL DEFAULT 0",
            ).forEach { db.execSQL("ALTER TABLE `sessions` ADD COLUMN $it") }
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_sessions_profileId` ON `sessions` (`profileId`)")

            // ---- attempts
            listOf(
                "`categoryId` TEXT NOT NULL DEFAULT ''",
                "`itemKey` TEXT NOT NULL DEFAULT ''",
                "`activityType` TEXT NOT NULL DEFAULT ''",
                "`inputMode` TEXT NOT NULL DEFAULT 'TAP'",
                "`languageCode` TEXT NOT NULL DEFAULT 'en'",
                "`expectedAnswer` TEXT NOT NULL DEFAULT ''",
                "`result` TEXT NOT NULL DEFAULT ''",
                "`reason` TEXT NOT NULL DEFAULT ''",
                "`confidence` REAL",
                "`attemptNumber` INTEGER NOT NULL DEFAULT 1",
            ).forEach { db.execSQL("ALTER TABLE `attempts` ADD COLUMN $it") }
            // Back-fill the result column from the v2 boolean so history stays meaningful.
            db.execSQL("UPDATE `attempts` SET `result` = CASE WHEN isCorrect = 1 THEN 'CORRECT' ELSE 'RETRY' END")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_attempts_profileId` ON `attempts` (`profileId`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_attempts_sessionId` ON `attempts` (`sessionId`)")

            // ---- progress
            db.execSQL("DELETE FROM `progress` WHERE id NOT IN (SELECT MAX(id) FROM `progress` GROUP BY profileId, categoryId)")
            listOf(
                "`questionsAttempted` INTEGER NOT NULL DEFAULT 0",
                "`correctAnswers` INTEGER NOT NULL DEFAULT 0",
                "`sessionsCompleted` INTEGER NOT NULL DEFAULT 0",
                "`bestStars` INTEGER NOT NULL DEFAULT 0",
            ).forEach { db.execSQL("ALTER TABLE `progress` ADD COLUMN $it") }
            db.execSQL("UPDATE `progress` SET bestStars = starsEarned, sessionsCompleted = 1")
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_progress_profileId_categoryId` ON `progress` (`profileId`, `categoryId`)")

            // ---- new user tables
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `child_achievements` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `profileId` INTEGER NOT NULL, " +
                    "`achievementId` TEXT NOT NULL, `unlockedAt` INTEGER NOT NULL)"
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_child_achievements_profileId_achievementId` ON `child_achievements` (`profileId`, `achievementId`)")

            // ---- bundled content tables: drop v2 versions, create v3 versions (empty)
            listOf("accepted_answers", "questions", "learning_content", "categories", "languages", "achievements")
                .forEach { db.execSQL("DROP TABLE IF EXISTS `$it`") }

            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `questions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER NOT NULL, " +
                    "`position` INTEGER NOT NULL, `itemKey` TEXT NOT NULL, `categoryId` TEXT NOT NULL, `activityType` TEXT NOT NULL, " +
                    "`inputMode` TEXT NOT NULL, `languageCode` TEXT NOT NULL, `prompt` TEXT NOT NULL, `correctAnswer` TEXT NOT NULL, `outcome` TEXT)"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_questions_sessionId` ON `questions` (`sessionId`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `languages` (`code` TEXT NOT NULL, `name` TEXT NOT NULL, `nativeName` TEXT NOT NULL, " +
                    "`isRtl` INTEGER NOT NULL, `isSupported` INTEGER NOT NULL, PRIMARY KEY(`code`))"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `categories` (`id` TEXT NOT NULL, `groupName` TEXT NOT NULL, `titleEn` TEXT NOT NULL, " +
                    "`titleUr` TEXT NOT NULL, `descriptionEn` TEXT NOT NULL, `descriptionUr` TEXT NOT NULL, `emoji` TEXT NOT NULL, " +
                    "`colorHex` TEXT NOT NULL, `displayOrder` INTEGER NOT NULL, `fixedLanguage` TEXT, `generator` TEXT, " +
                    "`promptEn` TEXT NOT NULL, `promptUr` TEXT NOT NULL, PRIMARY KEY(`id`))"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `activities` (`id` TEXT NOT NULL, `nameEn` TEXT NOT NULL, `nameUr` TEXT NOT NULL, " +
                    "`usesVoice` INTEGER NOT NULL, PRIMARY KEY(`id`))"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `category_activities` (`categoryId` TEXT NOT NULL, `activityId` TEXT NOT NULL, " +
                    "`position` INTEGER NOT NULL, PRIMARY KEY(`categoryId`, `activityId`), " +
                    "FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                    "FOREIGN KEY(`activityId`) REFERENCES `activities`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_category_activities_activityId` ON `category_activities` (`activityId`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `learning_content` (`id` INTEGER NOT NULL, `categoryId` TEXT NOT NULL, `titleEn` TEXT NOT NULL, " +
                    "`titleUr` TEXT NOT NULL, `emoji` TEXT, `visualHex` TEXT, `displayEn` TEXT, `displayUr` TEXT, `questionEn` TEXT, " +
                    "`questionUr` TEXT, `count` INTEGER, `imageAssetId` TEXT, `audioAssetEn` TEXT, `audioAssetUr` TEXT, " +
                    "`displayOrder` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                    "FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_learning_content_categoryId` ON `learning_content` (`categoryId`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `accepted_answers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `contentId` INTEGER NOT NULL, " +
                    "`languageCode` TEXT NOT NULL, `answerText` TEXT NOT NULL, " +
                    "FOREIGN KEY(`contentId`) REFERENCES `learning_content`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_accepted_answers_contentId` ON `accepted_answers` (`contentId`)")
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `media_assets` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, `path` TEXT NOT NULL, " +
                    "`languageCode` TEXT, `license` TEXT NOT NULL, `attribution` TEXT NOT NULL, PRIMARY KEY(`id`))"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `achievements` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, `titleEn` TEXT NOT NULL, " +
                    "`titleUr` TEXT NOT NULL, `descriptionEn` TEXT NOT NULL, `descriptionUr` TEXT NOT NULL, `emoji` TEXT NOT NULL, " +
                    "`threshold` INTEGER NOT NULL, `categoryId` TEXT, PRIMARY KEY(`id`))"
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_achievements_categoryId` ON `achievements` (`categoryId`)")
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_2_3)
}
