package com.bsg.littlelearners.domain.model

/** Languages supported for both the app UI and learning content. */
enum class AppLanguage(val code: String, val isRtl: Boolean, val bcp47: String) {
    EN("en", isRtl = false, bcp47 = "en-US"),
    UR("ur", isRtl = true, bcp47 = "ur-PK");

    companion object {
        fun fromCode(code: String?): AppLanguage = entries.firstOrNull { it.code == code } ?: EN
    }
}

/** A string available in both supported languages. */
data class LocalizedText(val en: String, val ur: String) {
    operator fun get(language: AppLanguage): String = when (language) {
        AppLanguage.EN -> en
        AppLanguage.UR -> ur.ifBlank { en }
    }
}

/** The five visual groups the 21 categories are organised into on the home screen. */
enum class CategoryGroup(val title: LocalizedText, val order: Int) {
    FOUNDATIONAL(LocalizedText("Foundations", "بنیادی باتیں"), 0),
    OBJECTS(LocalizedText("Objects & World", "چیزیں اور ماحول"), 1),
    LANGUAGE(LocalizedText("Language", "زبان"), 2),
    LISTENING(LocalizedText("Listen & Speak", "سنیں اور بولیں"), 3),
    LIFE_SKILLS(LocalizedText("Life Skills", "زندگی کی مہارتیں"), 4);

    companion object {
        fun fromName(name: String?): CategoryGroup = entries.firstOrNull { it.name == name } ?: FOUNDATIONAL
    }
}

/**
 * The nine activity types the reusable engine can render.
 * [usesVoice] activities expect a spoken answer; when on-device recognition is unavailable for the
 * language they gracefully degrade to a listen-and-select (tap) variant.
 */
enum class ActivityType(val usesVoice: Boolean) {
    IDENTIFY_IMAGE(false),
    SPEAK_ANSWER(true),
    LISTEN_REPEAT(true),
    COUNT_OBJECTS(true),
    IDENTIFY_SOUND(false),
    COMPLETE_WORD(false),
    PRONOUNCE_LETTER(false),
    RECITE_RHYME(true),
    SPEAK_SENTENCE(true);

    companion object {
        fun fromName(name: String?): ActivityType? = entries.firstOrNull { it.name == name }
    }
}

enum class Difficulty { EASY, MEDIUM, HARD;
    companion object { fun fromName(name: String?) = entries.firstOrNull { it.name == name } ?: EASY }
}

enum class SessionMode { PRACTICE, REVISION, RANDOM_MIX }

enum class InputMode { VOICE, TAP }

/** Preset session lengths required by the spec. */
enum class SessionSize(val count: Int) { FIVE(5), TEN(10), TWENTY(20);
    companion object { fun fromCount(count: Int) = entries.firstOrNull { it.count == count } ?: TEN }
}

/** Number range for the numbers category. Presets plus a validated custom range. */
data class NumberRange(val min: Int, val max: Int) {
    init {
        require(min >= 0) { "min must be >= 0" }
        require(max <= MAX_SUPPORTED) { "max must be <= $MAX_SUPPORTED" }
        require(max - min >= 3) { "range must contain at least 4 numbers" }
    }
    val size: Int get() = max - min + 1

    companion object {
        const val MAX_SUPPORTED = 100
        val ONE_TO_TEN = NumberRange(1, 10)
        val ONE_TO_TWENTY = NumberRange(1, 20)
        val ONE_TO_FIFTY = NumberRange(1, 50)
        val ONE_TO_HUNDRED = NumberRange(1, 100)
        val PRESETS = listOf(ONE_TO_TEN, ONE_TO_TWENTY, ONE_TO_FIFTY, ONE_TO_HUNDRED)
    }
}

data class Category(
    val id: String,
    val group: CategoryGroup,
    val title: LocalizedText,
    val description: LocalizedText,
    val emoji: String,
    val colorHex: String,
    val displayOrder: Int,
    val fixedLanguage: AppLanguage?,
    val generator: String?,
    val activities: List<ActivityType>,
    val prompt: LocalizedText,
) {
    val isNumberGenerator: Boolean get() = generator == GENERATOR_NUMBERS

    /** Language the content is actually taught in, given the child's chosen language. */
    fun contentLanguage(requested: AppLanguage): AppLanguage = fixedLanguage ?: requested

    companion object {
        const val GENERATOR_NUMBERS = "NUMBERS"
    }
}

/** One piece of bundled learning content (an animal, a letter, a rhyme line, ...). */
data class ContentItem(
    val id: Long,
    val categoryId: String,
    val answer: LocalizedText,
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
    val displayOrder: Int = 0,
    /** Set for items synthesised by the numbers generator (they have no database row). */
    val numberValue: Int? = null,
) {
    /** Stable identity used for revision tracking: "c:<contentId>" or "n:<number>". */
    val key: String get() = if (numberValue != null) "n:$numberValue" else "c:$id"

    fun answer(language: AppLanguage): String = if (language == AppLanguage.EN) answer.en else answer.ur
    fun alternatives(language: AppLanguage): List<String> = if (language == AppLanguage.EN) altEn else altUr
    fun display(language: AppLanguage): String? = (if (language == AppLanguage.EN) displayEn else displayUr)?.takeIf { it.isNotBlank() }
    fun question(language: AppLanguage): String? = (if (language == AppLanguage.EN) questionEn else questionUr)?.takeIf { it.isNotBlank() }
    fun audio(language: AppLanguage): String? = if (language == AppLanguage.EN) audioEn else audioUr
    fun isAvailableIn(language: AppLanguage): Boolean = answer(language).isNotBlank()
}

data class ChildProfile(
    val id: Long,
    val name: String,
    val avatar: String,
    val age: Int,
    val preferredLanguage: AppLanguage,
    val createdAt: Long,
)

/** Parent-controlled settings (stored in Room so they are part of local backup/reset). */
data class ParentSettings(
    val soundEffectsEnabled: Boolean = true,
    val voicePromptsEnabled: Boolean = true,
    val voiceInputEnabled: Boolean = true,
    val dailyLimitMinutes: Int = 30,
    val defaultSessionSize: SessionSize = SessionSize.TEN,
    val defaultDifficulty: Difficulty = Difficulty.EASY,
) {
    val hasDailyLimit: Boolean get() = dailyLimitMinutes > 0
}
