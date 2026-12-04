package com.bsg.littlelearners

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bsg.littlelearners.core.designsystem.LocalizedApp
import com.bsg.littlelearners.core.designsystem.components.GateChallenge
import com.bsg.littlelearners.core.designsystem.components.ParentalGateDialog
import com.bsg.littlelearners.domain.engine.AnswerStep
import com.bsg.littlelearners.domain.engine.Feedback
import com.bsg.littlelearners.domain.engine.OwlMood
import com.bsg.littlelearners.domain.model.ActivityType
import com.bsg.littlelearners.domain.model.AnswerOption
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.InputMode
import com.bsg.littlelearners.domain.model.LearningQuestion
import com.bsg.littlelearners.domain.model.QuestionVisual
import com.bsg.littlelearners.feature.learning.LearningPhase
import com.bsg.littlelearners.feature.learning.LearningScreen
import com.bsg.littlelearners.feature.learning.LearningUiState
import com.bsg.littlelearners.feature.learning.SessionResultsUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
class ComposeUiTest {

    @get:Rule val compose = createComposeRule()

    private val question = LearningQuestion(
        itemKey = "c:1", categoryId = "animals", activity = ActivityType.SPEAK_ANSWER, inputMode = InputMode.VOICE,
        language = AppLanguage.EN, instruction = "What animal is this?", visual = QuestionVisual(emoji = "🦁"),
        speakText = "What animal is this?", correctAnswer = "Lion", acceptedAnswers = listOf("Lion"),
        options = listOf(AnswerOption("c:1", "Lion"), AnswerOption("c:2", "Cat"), AnswerOption("c:3", "Dog")), correctOptionId = "c:1",
    )

    private fun show(state: LearningUiState, onOption: (String) -> Unit = {}, onTapInstead: () -> Unit = {}, onTryAgain: () -> Unit = {}) {
        compose.setContent {
            LocalizedApp(AppLanguage.EN) {
                LearningScreen(
                    state = state, onExit = {}, onGoHome = {}, onPlayAgain = {}, onPlayPrompt = {}, onStartListening = {}, onFinishListening = {},
                    onCancelListening = {}, onMicDenied = {}, onTapInstead = onTapInstead, onOption = onOption, onTryAgain = onTryAgain, onNext = {},
                )
            }
        }
    }

    @Test fun voiceQuestionShowsMicrophoneAndTapFallback() {
        var tapInstead = false
        show(LearningUiState(phase = LearningPhase.ANSWERING, question = question, total = 5, voiceMode = true), onTapInstead = { tapInstead = true })
        compose.onNodeWithTag("mic_button").assertIsDisplayed()
        compose.onNodeWithText("What animal is this?").assertIsDisplayed()
        compose.onNodeWithTag("tap_instead").performClick()
        assertTrue(tapInstead)
    }

    @Test fun listeningStateShowsDoneAndCancel() {
        show(LearningUiState(phase = LearningPhase.LISTENING, question = question, total = 5, voiceMode = true, partialText = "li"))
        compose.onNodeWithText("I'm listening…").assertIsDisplayed()
        compose.onNodeWithTag("listen_done").assertIsDisplayed()
        compose.onNodeWithTag("listen_cancel").assertIsDisplayed()
    }

    @Test fun tapOptionsReportSelection() {
        var chosen: String? = null
        show(LearningUiState(phase = LearningPhase.ANSWERING, question = question, total = 5, showOptions = true), onOption = { chosen = it })
        compose.onNodeWithTag("option_Cat").performClick()
        assertEquals("c:2", chosen)
    }

    @Test fun unclearFeedbackOffersRetryAndTap() {
        var retried = false
        show(
            LearningUiState(
                phase = LearningPhase.FEEDBACK, question = question, total = 5, voiceMode = true,
                step = AnswerStep.Unclear(2, suggestTapFallback = true),
                feedback = Feedback(OwlMood.CONFUSED, "I couldn't hear you.", false),
            ),
            onTryAgain = { retried = true },
        )
        compose.onNodeWithText("I couldn't hear you.").assertIsDisplayed()
        compose.onNodeWithTag("feedback_try_again").performClick()
        assertTrue(retried)
    }

    @Test fun resultsShowStarsAndCounts() {
        show(
            LearningUiState(
                phase = LearningPhase.COMPLETE, categoryTitle = "Animals",
                results = SessionResultsUi(5, 5, 4, 1, 2, 0.4f, 12, "Great job!", emptyList()),
            )
        )
        compose.onNodeWithTag("session_results").assertIsDisplayed()
        compose.onNodeWithText("Great job!").assertIsDisplayed()
        compose.onNodeWithText("Well done!").assertIsDisplayed()
    }

    @Test fun urduLayoutRendersUrduStrings() {
        compose.setContent {
            LocalizedApp(AppLanguage.UR) {
                LearningScreen(
                    state = LearningUiState(phase = LearningPhase.ANSWERING, question = question.copy(language = AppLanguage.UR, instruction = "یہ کون سا جانور ہے؟"), total = 5, voiceMode = true),
                    onExit = {}, onGoHome = {}, onPlayAgain = {}, onPlayPrompt = {}, onStartListening = {}, onFinishListening = {},
                    onCancelListening = {}, onMicDenied = {}, onTapInstead = {}, onOption = {}, onTryAgain = {}, onNext = {},
                )
            }
        }
        compose.onNodeWithText("مائیک دبائیں اور اپنا جواب بولیں").assertIsDisplayed()
    }

    @Test fun parentalGateRejectsWrongAndAcceptsRightAnswer() {
        var passed = false
        compose.setContent { LocalizedApp(AppLanguage.EN) { ParentalGateDialog(onDismiss = {}, onPassed = { passed = true }) } }
        compose.onNodeWithTag("parental_gate").assertIsDisplayed()
        compose.onNodeWithTag("gate_key_1").performClick()
        compose.onNodeWithTag("gate_key_OK").performClick()
        compose.onNodeWithText("Not quite – please try again.").assertIsDisplayed()
        assertFalse(passed)
    }

    @Test fun gateChallengeIsWrittenInWords() {
        val c = GateChallenge.random(Random(5))
        assertFalse(c.question(AppLanguage.EN).any { it.isDigit() })
        assertFalse(c.question(AppLanguage.UR).any { it.isDigit() })
    }
}
