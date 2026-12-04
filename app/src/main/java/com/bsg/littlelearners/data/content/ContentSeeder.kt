package com.bsg.littlelearners.data.content

import android.content.Context
import com.bsg.littlelearners.core.common.IoDispatcher
import com.bsg.littlelearners.core.database.dao.ContentBundle
import com.bsg.littlelearners.core.database.dao.ContentDao
import com.bsg.littlelearners.core.database.dao.SettingsDao
import com.bsg.littlelearners.core.database.entity.AcceptedAnswerEntity
import com.bsg.littlelearners.core.database.entity.AchievementEntity
import com.bsg.littlelearners.core.database.entity.ActivityEntity
import com.bsg.littlelearners.core.database.entity.CategoryActivityEntity
import com.bsg.littlelearners.core.database.entity.CategoryEntity
import com.bsg.littlelearners.core.database.entity.LanguageEntity
import com.bsg.littlelearners.core.database.entity.LearningContentEntity
import com.bsg.littlelearners.core.database.entity.LocalSettingsEntity
import com.bsg.littlelearners.core.database.entity.MediaAssetEntity
import com.bsg.littlelearners.data.repository.toDomain
import com.bsg.littlelearners.domain.engine.AchievementCatalog
import com.bsg.littlelearners.domain.model.ActivityType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class ContentFile(val version: Int, val categories: List<CategoryJson>)

@Serializable
data class CategoryJson(
    val id: String,
    val group: String,
    val titleEn: String,
    val titleUr: String,
    val descriptionEn: String,
    val descriptionUr: String,
    val emoji: String,
    val colorHex: String,
    val displayOrder: Int,
    val fixedLanguage: String? = null,
    val generator: String? = null,
    val activities: List<String>,
    val promptEn: String = "",
    val promptUr: String = "",
    val items: List<ItemJson> = emptyList(),
)

@Serializable
data class ItemJson(
    val id: Long,
    val en: String = "",
    val ur: String = "",
    val altEn: List<String> = emptyList(),
    val altUr: List<String> = emptyList(),
    val emoji: String? = null,
    val visualHex: String? = null,
    val displayEn: String? = null,
    val displayUr: String? = null,
    val questionEn: String? = null,
    val questionUr: String? = null,
    val count: Int? = null,
    val audioEn: String? = null,
    val audioUr: String? = null,
)

/**
 * Loads `assets/content/content.json` into the content tables. Runs on every launch but only
 * writes when the bundled version is newer than what is stored (or the tables are empty, e.g. after
 * a migration). Content is validated first so a broken content file fails loudly in tests/CI.
 */
@Singleton
class ContentSeeder @Inject constructor(
    @ApplicationContext private val context: Context,
    private val contentDao: ContentDao,
    private val settingsDao: SettingsDao,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private val mutex = Mutex()

    suspend fun ensureSeeded() = withContext(ioDispatcher) {
        mutex.withLock {
            val settings = settingsDao.get() ?: LocalSettingsEntity().also { settingsDao.upsert(it) }
            val file = parse(context.assets.open(CONTENT_ASSET).bufferedReader().use { it.readText() })
            if (settings.contentVersion >= file.version && contentDao.countCategories() > 0) return@withLock
            contentDao.replaceAll(toBundle(file))
            settingsDao.upsert((settingsDao.get() ?: settings).copy(contentVersion = file.version))
        }
    }

    companion object {
        const val CONTENT_ASSET = "content/content.json"
        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

        fun parse(text: String): ContentFile = json.decodeFromString(ContentFile.serializer(), text).also(::validate)

        /** Structural checks that keep the generic engine safe from bad content. */
        fun validate(file: ContentFile) {
            val ids = HashSet<Long>()
            require(file.categories.map { it.id }.toSet().size == file.categories.size) { "Duplicate category id" }
            file.categories.forEach { c ->
                require(c.activities.isNotEmpty()) { "${c.id}: no activities" }
                c.activities.forEach { a -> requireNotNull(ActivityType.fromName(a)) { "${c.id}: unknown activity $a" } }
                if (c.generator == null) require(c.items.size >= 4) { "${c.id}: needs at least 4 items" }
                c.items.forEach { item ->
                    require(ids.add(item.id)) { "Duplicate item id ${item.id}" }
                    require(item.en.isNotBlank() || item.ur.isNotBlank()) { "Item ${item.id} has no answer" }
                }
            }
        }

        fun toBundle(file: ContentFile): ContentBundle {
            val categories = file.categories.map { c ->
                CategoryEntity(
                    id = c.id, groupName = c.group, titleEn = c.titleEn, titleUr = c.titleUr,
                    descriptionEn = c.descriptionEn, descriptionUr = c.descriptionUr, emoji = c.emoji,
                    colorHex = c.colorHex, displayOrder = c.displayOrder, fixedLanguage = c.fixedLanguage,
                    generator = c.generator, promptEn = c.promptEn, promptUr = c.promptUr,
                )
            }
            val content = file.categories.flatMap { c ->
                c.items.mapIndexed { index, i ->
                    LearningContentEntity(
                        id = i.id, categoryId = c.id, titleEn = i.en, titleUr = i.ur, emoji = i.emoji,
                        visualHex = i.visualHex, displayEn = i.displayEn, displayUr = i.displayUr,
                        questionEn = i.questionEn, questionUr = i.questionUr, count = i.count,
                        imageAssetId = null, audioAssetEn = i.audioEn, audioAssetUr = i.audioUr, displayOrder = index,
                    )
                }
            }
            val accepted = file.categories.flatMap { c ->
                c.items.flatMap { i ->
                    i.altEn.filter { it.isNotBlank() }.map { AcceptedAnswerEntity(contentId = i.id, languageCode = "en", answerText = it) } +
                        i.altUr.filter { it.isNotBlank() }.map { AcceptedAnswerEntity(contentId = i.id, languageCode = "ur", answerText = it) }
                }
            }
            val domainCategories = categories.map { it.toDomain(file.categories.first { c -> c.id == it.id }.activities) }
            val achievements = AchievementCatalog.all(domainCategories).map { d ->
                AchievementEntity(d.id, d.type.name, d.title.en, d.title.ur, d.description.en, d.description.ur, d.emoji, d.threshold, d.categoryId)
            }
            return ContentBundle(
                languages = listOf(
                    LanguageEntity("en", "English", "English", isRtl = false),
                    LanguageEntity("ur", "Urdu", "اردو", isRtl = true),
                ),
                categories = categories,
                activities = ActivityType.entries.map { ActivityEntity(it.name, ACTIVITY_NAMES.getValue(it).first, ACTIVITY_NAMES.getValue(it).second, it.usesVoice) },
                categoryActivities = file.categories.flatMap { c -> c.activities.distinct().mapIndexed { i, a -> CategoryActivityEntity(c.id, a, i) } },
                content = content,
                acceptedAnswers = accepted,
                mediaAssets = MEDIA_ASSETS,
                achievements = achievements,
            )
        }

        private val ACTIVITY_NAMES = mapOf(
            ActivityType.IDENTIFY_IMAGE to ("Identify the picture" to "تصویر پہچانیں"),
            ActivityType.SPEAK_ANSWER to ("Speak the answer" to "جواب بولیں"),
            ActivityType.LISTEN_REPEAT to ("Listen and repeat" to "سنیں اور دہرائیں"),
            ActivityType.COUNT_OBJECTS to ("Count the objects" to "چیزیں گنیں"),
            ActivityType.IDENTIFY_SOUND to ("Identify the sound" to "آواز پہچانیں"),
            ActivityType.COMPLETE_WORD to ("Complete the word" to "لفظ مکمل کریں"),
            ActivityType.PRONOUNCE_LETTER to ("Listen and choose the letter" to "سن کر حرف چنیں"),
            ActivityType.RECITE_RHYME to ("Recite the rhyme" to "نظم سنائیں"),
            ActivityType.SPEAK_SENTENCE to ("Speak the sentence" to "جملہ بولیں"),
        )

        /** Licence inventory of everything bundled (shown to parents). */
        val MEDIA_ASSETS = listOf(
            MediaAssetEntity("font_fredoka", "FONT", "res/font/fredoka.ttf", "en", "SIL Open Font License 1.1", "Fredoka – The Fredoka Project Authors"),
            MediaAssetEntity("font_nastaliq", "FONT", "res/font/noto_nastaliq_urdu.ttf", "ur", "SIL Open Font License 1.1", "Noto Nastaliq Urdu – Google LLC / The Noto Project Authors"),
            MediaAssetEntity("vosk_en_us", "SPEECH_MODEL", "assets/vosk/en-us", "en", "Apache License 2.0", "vosk-model-small-en-us-0.15 – Alpha Cephei Inc."),
            MediaAssetEntity("vosk_runtime", "SPEECH_MODEL", "com.alphacephei:vosk-android", null, "Apache License 2.0", "Vosk speech recognition toolkit – Alpha Cephei Inc."),
            MediaAssetEntity("illustrations", "IMAGE", "system emoji font", null, "Device system font", "Illustrations use the device's built-in emoji (Unicode ≤ 9.0) and original vector drawings"),
            MediaAssetEntity("sound_effects", "AUDIO", "synthesised at runtime", null, "Original", "Little Learners – generated tones"),
            MediaAssetEntity("rhymes", "AUDIO", "assets/content/content.json", null, "Public domain / original", "Traditional public-domain rhymes and original Urdu lines; read aloud by on-device TTS"),
        )
    }
}
