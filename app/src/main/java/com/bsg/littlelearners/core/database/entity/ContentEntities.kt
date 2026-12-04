package com.bsg.littlelearners.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/*
 * Bundled, read-only content. These tables are (re)filled from assets/content/content.json by
 * ContentSeeder whenever the bundled content version increases, so they never hold user data.
 */

@Entity(tableName = "languages")
data class LanguageEntity(
    @PrimaryKey val code: String,
    val name: String,
    val nativeName: String,
    val isRtl: Boolean,
    val isSupported: Boolean = true,
)

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val groupName: String,
    val titleEn: String,
    val titleUr: String,
    val descriptionEn: String,
    val descriptionUr: String,
    val emoji: String,
    val colorHex: String,
    val displayOrder: Int,
    val fixedLanguage: String?,
    val generator: String?,
    val promptEn: String,
    val promptUr: String,
)

/** The nine activity types, so parents' reports and category configuration can reference them. */
@Entity(tableName = "activities")
data class ActivityEntity(
    @PrimaryKey val id: String,
    val nameEn: String,
    val nameUr: String,
    val usesVoice: Boolean,
)

@Entity(
    tableName = "category_activities",
    primaryKeys = ["categoryId", "activityId"],
    foreignKeys = [
        ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ActivityEntity::class, parentColumns = ["id"], childColumns = ["activityId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("activityId")],
)
data class CategoryActivityEntity(
    val categoryId: String,
    val activityId: String,
    val position: Int,
)

@Entity(
    tableName = "learning_content",
    foreignKeys = [ForeignKey(entity = CategoryEntity::class, parentColumns = ["id"], childColumns = ["categoryId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("categoryId")],
)
data class LearningContentEntity(
    @PrimaryKey val id: Long,
    val categoryId: String,
    val titleEn: String,
    val titleUr: String,
    val emoji: String?,
    val visualHex: String?,
    val displayEn: String?,
    val displayUr: String?,
    val questionEn: String?,
    val questionUr: String?,
    val count: Int?,
    /** Reference into media_assets for a bundled illustration, if any. */
    val imageAssetId: String?,
    val audioAssetEn: String?,
    val audioAssetUr: String?,
    val displayOrder: Int,
)

/** Extra spoken forms accepted for a content item, per language. */
@Entity(
    tableName = "accepted_answers",
    foreignKeys = [ForeignKey(entity = LearningContentEntity::class, parentColumns = ["id"], childColumns = ["contentId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("contentId")],
)
data class AcceptedAnswerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val contentId: Long,
    val languageCode: String,
    val answerText: String,
)

/** Inventory of bundled media with licence information (shown in Privacy & Data > Licences). */
@Entity(tableName = "media_assets")
data class MediaAssetEntity(
    @PrimaryKey val id: String,
    /** IMAGE | AUDIO | FONT | SPEECH_MODEL */
    val type: String,
    val path: String,
    val languageCode: String?,
    val license: String,
    val attribution: String,
)

/** Achievement definitions (badges, milestones, stickers, trophies). */
@Entity(tableName = "achievements")
data class AchievementEntity(
    @PrimaryKey val id: String,
    val type: String,
    val titleEn: String,
    val titleUr: String,
    val descriptionEn: String,
    val descriptionUr: String,
    val emoji: String,
    val threshold: Int,
    @ColumnInfo(index = true) val categoryId: String?,
)
