package com.bsg.littlelearners.domain.engine

import com.bsg.littlelearners.domain.model.Category
import com.bsg.littlelearners.domain.model.LocalizedText

/**
 * Reward rules. Rewards are only ever *added* – there are no leaderboards, no lost stars and no
 * negative scores. Finishing a session always earns at least one star.
 */
object RewardsCalculator {

    /** Points per outcome: effort counts even when the answer had to be revealed. */
    private fun points(outcome: QuestionOutcome): Double = when (outcome) {
        QuestionOutcome.CORRECT_FIRST_TRY -> 1.0
        QuestionOutcome.CORRECT_AFTER_RETRY -> 0.6
        QuestionOutcome.REVEALED -> 0.2
        QuestionOutcome.SKIPPED -> 0.0
    }

    fun starsFor(summary: SessionSummary): Int {
        if (summary.total == 0 || summary.attempted == 0) return 0
        val ratio = summary.records.sumOf { points(it.outcome) } / summary.total
        return when {
            ratio >= 0.85 -> 3
            ratio >= 0.5 -> 2
            else -> 1
        }
    }

    /** Fraction of a category's items the child has answered correctly at least once. */
    fun mastery(masteredItems: Int, totalItems: Int): Float =
        if (totalItems <= 0) 0f else (masteredItems.toFloat() / totalItems).coerceIn(0f, 1f)
}

enum class AchievementType { BADGE, MILESTONE, STICKER, TROPHY }

data class AchievementDef(
    val id: String,
    val type: AchievementType,
    val title: LocalizedText,
    val description: LocalizedText,
    val emoji: String,
    val threshold: Int = 1,
    val categoryId: String? = null,
)

/** Everything [AchievementEvaluator] needs to know about a profile after a session was saved. */
data class ProfileStats(
    val sessionsCompleted: Int,
    val totalStars: Int,
    val categoriesPlayed: Set<String>,
    val languagesPlayed: Set<String>,
    val voiceCorrectAnswers: Int,
    /** categoryId -> mastery 0..1 */
    val categoryMastery: Map<String, Float>,
    /** categoryId -> best stars in a single session */
    val categoryBestStars: Map<String, Int>,
)

object AchievementCatalog {

    const val STICKER_MIN_STARS = 2
    const val TROPHY_MASTERY = 0.8f

    val badges: List<AchievementDef> = listOf(
        AchievementDef("first_session", AchievementType.BADGE, LocalizedText("First Steps", "پہلا قدم"), LocalizedText("Finish your first session", "اپنا پہلا سبق مکمل کریں"), "🐣", 1),
        AchievementDef("sessions_5", AchievementType.BADGE, LocalizedText("Keen Learner", "شوقین طالب علم"), LocalizedText("Finish 5 sessions", "5 سبق مکمل کریں"), "📚", 5),
        AchievementDef("sessions_20", AchievementType.BADGE, LocalizedText("Super Learner", "سپر طالب علم"), LocalizedText("Finish 20 sessions", "20 سبق مکمل کریں"), "🌟", 20),
        AchievementDef("perfect_session", AchievementType.BADGE, LocalizedText("Perfect!", "شاندار!"), LocalizedText("Get every answer right first time", "ہر جواب پہلی بار میں درست دیں"), "💯", 1),
        AchievementDef("streak_5", AchievementType.BADGE, LocalizedText("On a Roll", "زبردست سلسلہ"), LocalizedText("5 right answers in a row", "لگاتار 5 درست جواب"), "🔥", 5),
        AchievementDef("streak_10", AchievementType.BADGE, LocalizedText("Unstoppable", "بے مثال"), LocalizedText("10 right answers in a row", "لگاتار 10 درست جواب"), "🚀", 10),
        AchievementDef("explorer_5", AchievementType.BADGE, LocalizedText("Explorer", "کھوجی"), LocalizedText("Try 5 different categories", "5 مختلف موضوعات آزمائیں"), "🗺", 5),
        AchievementDef("explorer_all", AchievementType.BADGE, LocalizedText("World Traveller", "سیاح"), LocalizedText("Try all 21 categories", "تمام 21 موضوعات آزمائیں"), "🌍", 21),
        AchievementDef("bilingual", AchievementType.BADGE, LocalizedText("Two Languages", "دو زبانیں"), LocalizedText("Learn in English and Urdu", "انگریزی اور اردو دونوں میں سیکھیں"), "🗣", 2),
        AchievementDef("voice_10", AchievementType.BADGE, LocalizedText("Big Voice", "بلند آواز"), LocalizedText("Say 10 answers out loud correctly", "10 جواب بول کر درست بتائیں"), "🎤", 10),
    )

    val milestones: List<AchievementDef> = listOf(10, 25, 50, 100, 250, 500).map { n ->
        AchievementDef("stars_$n", AchievementType.MILESTONE, LocalizedText("$n Stars", "$n ستارے"), LocalizedText("Collect $n stars", "$n ستارے جمع کریں"), "⭐", n)
    }

    fun stickerFor(category: Category) = AchievementDef(
        id = "sticker_${category.id}", type = AchievementType.STICKER,
        title = category.title, description = LocalizedText("Earn $STICKER_MIN_STARS stars in ${category.title.en}", "${category.title.ur} میں $STICKER_MIN_STARS ستارے حاصل کریں"),
        emoji = category.emoji, threshold = STICKER_MIN_STARS, categoryId = category.id,
    )

    fun trophyFor(category: Category) = AchievementDef(
        id = "trophy_${category.id}", type = AchievementType.TROPHY,
        title = LocalizedText("${category.title.en} Trophy", "${category.title.ur} ٹرافی"),
        description = LocalizedText("Master most of ${category.title.en}", "${category.title.ur} کا زیادہ تر حصہ سیکھ لیں"),
        emoji = "🏆", threshold = (TROPHY_MASTERY * 100).toInt(), categoryId = category.id,
    )

    fun all(categories: List<Category>): List<AchievementDef> =
        badges + milestones + categories.map(::stickerFor) + categories.map(::trophyFor)
}

/** Pure rules deciding which achievements a session newly unlocked. */
object AchievementEvaluator {

    fun newlyUnlocked(
        definitions: List<AchievementDef>,
        alreadyUnlocked: Set<String>,
        stats: ProfileStats,
        session: SessionSummary,
    ): List<AchievementDef> = definitions.filter { def ->
        def.id !in alreadyUnlocked && isMet(def, stats, session)
    }

    private fun isMet(def: AchievementDef, stats: ProfileStats, session: SessionSummary): Boolean = when (def.type) {
        AchievementType.MILESTONE -> stats.totalStars >= def.threshold
        AchievementType.STICKER -> (stats.categoryBestStars[def.categoryId] ?: 0) >= def.threshold
        AchievementType.TROPHY -> (stats.categoryMastery[def.categoryId] ?: 0f) >= def.threshold / 100f
        AchievementType.BADGE -> when (def.id) {
            "first_session", "sessions_5", "sessions_20" -> stats.sessionsCompleted >= def.threshold
            "perfect_session" -> session.isPerfect
            "streak_5", "streak_10" -> session.bestStreak >= def.threshold
            "explorer_5", "explorer_all" -> stats.categoriesPlayed.size >= def.threshold
            "bilingual" -> stats.languagesPlayed.size >= def.threshold
            "voice_10" -> stats.voiceCorrectAnswers >= def.threshold
            else -> false
        }
    }
}
