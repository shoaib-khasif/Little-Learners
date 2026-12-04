package com.bsg.littlelearners.data.repository

import com.bsg.littlelearners.core.database.entity.AcceptedAnswerEntity
import com.bsg.littlelearners.core.database.entity.AchievementEntity
import com.bsg.littlelearners.core.database.entity.CategoryEntity
import com.bsg.littlelearners.core.database.entity.ChildProfileEntity
import com.bsg.littlelearners.core.database.entity.LearningContentEntity
import com.bsg.littlelearners.core.database.entity.LocalSettingsEntity
import com.bsg.littlelearners.domain.engine.AchievementDef
import com.bsg.littlelearners.domain.engine.AchievementType
import com.bsg.littlelearners.domain.model.ActivityType
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.Category
import com.bsg.littlelearners.domain.model.CategoryGroup
import com.bsg.littlelearners.domain.model.ChildProfile
import com.bsg.littlelearners.domain.model.ContentItem
import com.bsg.littlelearners.domain.model.Difficulty
import com.bsg.littlelearners.domain.model.LocalizedText
import com.bsg.littlelearners.domain.model.ParentSettings
import com.bsg.littlelearners.domain.model.SessionSize

fun CategoryEntity.toDomain(activityIds: List<String>) = Category(
    id = id,
    group = CategoryGroup.fromName(groupName),
    title = LocalizedText(titleEn, titleUr),
    description = LocalizedText(descriptionEn, descriptionUr),
    emoji = emoji,
    colorHex = colorHex,
    displayOrder = displayOrder,
    fixedLanguage = fixedLanguage?.let(AppLanguage::fromCode),
    generator = generator,
    activities = activityIds.mapNotNull(ActivityType::fromName),
    prompt = LocalizedText(promptEn, promptUr),
)

fun LearningContentEntity.toDomain(accepted: List<AcceptedAnswerEntity>) = ContentItem(
    id = id,
    categoryId = categoryId,
    answer = LocalizedText(titleEn, titleUr),
    altEn = accepted.filter { it.languageCode == "en" }.map { it.answerText },
    altUr = accepted.filter { it.languageCode == "ur" }.map { it.answerText },
    emoji = emoji,
    visualHex = visualHex,
    displayEn = displayEn,
    displayUr = displayUr,
    questionEn = questionEn,
    questionUr = questionUr,
    count = count,
    audioEn = audioAssetEn,
    audioUr = audioAssetUr,
    displayOrder = displayOrder,
)

fun ChildProfileEntity.toDomain() = ChildProfile(
    id = id,
    name = name,
    avatar = avatarRes,
    age = age,
    preferredLanguage = AppLanguage.fromCode(preferredLanguage),
    createdAt = createdAt,
)

fun LocalSettingsEntity.toDomain() = ParentSettings(
    soundEffectsEnabled = soundEffectsEnabled,
    voicePromptsEnabled = voicePromptsEnabled,
    voiceInputEnabled = voiceInputEnabled,
    dailyLimitMinutes = dailyLimitMinutes,
    defaultSessionSize = SessionSize.fromCount(defaultSessionSize),
    defaultDifficulty = Difficulty.fromName(defaultDifficulty),
)

fun LocalSettingsEntity.withDomain(settings: ParentSettings) = copy(
    soundEffectsEnabled = settings.soundEffectsEnabled,
    voicePromptsEnabled = settings.voicePromptsEnabled,
    voiceInputEnabled = settings.voiceInputEnabled,
    dailyLimitMinutes = settings.dailyLimitMinutes,
    defaultSessionSize = settings.defaultSessionSize.count,
    defaultDifficulty = settings.defaultDifficulty.name,
)

fun AchievementEntity.toDomain() = AchievementDef(
    id = id,
    type = AchievementType.valueOf(type),
    title = LocalizedText(titleEn, titleUr),
    description = LocalizedText(descriptionEn, descriptionUr),
    emoji = emoji,
    threshold = threshold,
    categoryId = categoryId,
)
