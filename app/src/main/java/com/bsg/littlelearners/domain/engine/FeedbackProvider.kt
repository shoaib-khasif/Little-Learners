package com.bsg.littlelearners.domain.engine

import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.LocalizedText
import kotlin.random.Random

/** Mascot (Hoot the owl) expressions. */
enum class OwlMood { HAPPY, CELEBRATING, ENCOURAGING, LISTENING, CONFUSED, THINKING, SLEEPY }

data class Feedback(val mood: OwlMood, val message: String, val celebrate: Boolean)

/**
 * Child-friendly feedback wording. Messages are always positive or encouraging – never "wrong".
 * Several variants are rotated so repeated sessions don't feel robotic.
 */
class FeedbackProvider(private val random: Random = Random.Default) {

    fun forStep(step: AnswerStep, language: AppLanguage, correctAnswer: String): Feedback = when (step) {
        is AnswerStep.Correct -> Feedback(
            mood = OwlMood.CELEBRATING,
            message = (if (step.firstTry) CORRECT_FIRST else CORRECT_AFTER_RETRY).random(random)[language],
            celebrate = true,
        )
        is AnswerStep.TryAgain -> Feedback(
            mood = OwlMood.ENCOURAGING,
            message = (if (step.nearMiss) NEAR_MISS else TRY_AGAIN).random(random)[language],
            celebrate = false,
        )
        AnswerStep.Revealed -> Feedback(
            mood = OwlMood.HAPPY,
            message = REVEAL[language].replace("{answer}", correctAnswer),
            celebrate = false,
        )
        is AnswerStep.Unclear -> Feedback(
            mood = OwlMood.CONFUSED,
            message = (if (step.suggestTapFallback) UNCLEAR_TAP else UNCLEAR).random(random)[language],
            celebrate = false,
        )
    }

    fun forSession(stars: Int, language: AppLanguage): String = when (stars) {
        3 -> SESSION_GREAT
        2 -> SESSION_GOOD
        else -> SESSION_EFFORT
    }[language]

    companion object {
        private val CORRECT_FIRST = listOf(
            LocalizedText("Brilliant! You got it!", "زبردست! آپ نے ٹھیک بتایا!"),
            LocalizedText("Hooray! That's right!", "واہ! بالکل درست!"),
            LocalizedText("Super star!", "شاباش، ستارے!"),
            LocalizedText("Wow, you're so clever!", "واہ، آپ تو بہت ذہین ہیں!"),
        )
        private val CORRECT_AFTER_RETRY = listOf(
            LocalizedText("Yes! You kept trying – well done!", "جی ہاں! آپ نے ہمت نہیں ہاری – شاباش!"),
            LocalizedText("You did it!", "آپ نے کر دکھایا!"),
        )
        private val NEAR_MISS = listOf(
            LocalizedText("So close! Try once more.", "بس تھوڑا سا رہ گیا! ایک بار پھر کوشش کریں۔"),
            LocalizedText("Almost! Have another go.", "تقریباً! پھر سے کوشش کریں۔"),
        )
        private val TRY_AGAIN = listOf(
            LocalizedText("Good try! Let's try again.", "اچھی کوشش! آئیں پھر کوشش کریں۔"),
            LocalizedText("Hmm, have another look!", "ہمم، ایک بار پھر دیکھیں!"),
        )
        private val UNCLEAR = listOf(
            LocalizedText("I couldn't hear you. Can you say it again, a little louder?", "مجھے آواز نہیں آئی۔ کیا آپ تھوڑا اونچا دوبارہ بولیں گے؟"),
            LocalizedText("Oops, my ears missed that! Say it again?", "اوہ، میں سن نہیں سکا! دوبارہ بولیں؟"),
        )
        private val UNCLEAR_TAP = listOf(
            LocalizedText("It's a bit noisy! You can tap your answer instead.", "یہاں تھوڑا شور ہے! آپ جواب کو چھو بھی سکتے ہیں۔"),
        )
        private val REVEAL = LocalizedText("Good effort! The answer is: {answer}", "اچھی کوشش! جواب ہے: {answer}")
        private val SESSION_GREAT = LocalizedText("Amazing work! You're a learning superstar!", "کمال کر دیا! آپ تو سیکھنے کے ستارے ہیں!")
        private val SESSION_GOOD = LocalizedText("Great job! Keep practising!", "بہت اچھے! مشق جاری رکھیں!")
        private val SESSION_EFFORT = LocalizedText("Well done for trying! Every try helps you learn.", "کوشش کرنے پر شاباش! ہر کوشش سے آپ سیکھتے ہیں۔")
    }
}
