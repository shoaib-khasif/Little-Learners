package com.bsg.littlelearners.feature.learning

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.bsg.littlelearners.TestData
import com.bsg.littlelearners.core.audio.AudioPlayer
import com.bsg.littlelearners.core.audio.SoundEffect
import com.bsg.littlelearners.core.database.AppDatabase
import com.bsg.littlelearners.core.navigation.Route
import com.bsg.littlelearners.core.speech.SpeechErrorType
import com.bsg.littlelearners.core.speech.SpeechEvent
import com.bsg.littlelearners.core.speech.SpeechRecognitionManager
import com.bsg.littlelearners.core.speech.SpeechRecognitionProvider
import com.bsg.littlelearners.core.speech.SpeechRequest
import com.bsg.littlelearners.data.content.ContentSeeder
import com.bsg.littlelearners.data.repository.ContentRepositoryImpl
import com.bsg.littlelearners.data.repository.ProfileRepositoryImpl
import com.bsg.littlelearners.data.repository.ProgressRepositoryImpl
import com.bsg.littlelearners.data.repository.SettingsRepositoryImpl
import com.bsg.littlelearners.domain.engine.AnswerEvaluator
import com.bsg.littlelearners.domain.engine.AnswerStep
import com.bsg.littlelearners.domain.engine.FeedbackProvider
import com.bsg.littlelearners.domain.engine.QuestionGenerator
import com.bsg.littlelearners.domain.engine.SpeechHypothesis
import com.bsg.littlelearners.domain.model.AppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.newSingleThreadContext
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class, DelicateCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LearningViewModelTest {

    private enum class SpeechMode { ANSWER_CORRECTLY, SILENCE }

    private class FakeSpeechProvider(var available: Boolean, var mode: SpeechMode) : SpeechRecognitionProvider {
        override val engineName = "fake"
        override suspend fun isAvailable(language: AppLanguage) = available
        override fun listen(request: SpeechRequest, finishSignal: StateFlow<Boolean>): Flow<SpeechEvent> = when (mode) {
            // expectedPhrases starts with the accepted answers, the first being the canonical answer.
            SpeechMode.ANSWER_CORRECTLY -> flowOf(SpeechEvent.Ready, SpeechEvent.Result(listOf(SpeechHypothesis(request.expectedPhrases.first()))))
            SpeechMode.SILENCE -> flowOf(SpeechEvent.Ready, SpeechEvent.Error(SpeechErrorType.NO_SPEECH))
        }
    }

    private class FakeAudio : AudioPlayer {
        val effects = mutableListOf<SoundEffect>()
        override suspend fun canSpeak(language: AppLanguage) = false
        override suspend fun playPrompt(text: String, language: AppLanguage, assetPath: String?) = false
        override fun effect(effect: SoundEffect) { effects += effect }
        override fun stopPrompt() = Unit
    }

    private lateinit var main: ExecutorCoroutineDispatcher
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsRepositoryImpl
    private lateinit var profiles: ProfileRepositoryImpl
    private lateinit var content: ContentRepositoryImpl
    private lateinit var progress: ProgressRepositoryImpl
    private val speechProvider = FakeSpeechProvider(available = true, mode = SpeechMode.ANSWER_CORRECTLY)
    private val audio = FakeAudio()
    private var profileId = 0L

    @Before fun setUp() = runBlocking {
        main = newSingleThreadContext("test-main")
        Dispatchers.setMain(main)
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        // A voice-only animals category makes every question a spoken one.
        val voiceOnly = TestData.content.copy(categories = TestData.content.categories.map {
            if (it.id == "animals") it.copy(activities = listOf("SPEAK_ANSWER")) else it
        })
        db.contentDao().replaceAll(ContentSeeder.toBundle(voiceOnly))
        val store = PreferenceDataStoreFactory.create(
            scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
            produceFile = { File.createTempFile("prefs", ".preferences_pb").also { it.delete() } },
        )
        settings = SettingsRepositoryImpl(store, db.settingsDao())
        profiles = ProfileRepositoryImpl(db.profileDao(), settings)
        content = ContentRepositoryImpl(db.contentDao(), ContentSeeder(context, db.contentDao(), db.settingsDao(), Dispatchers.IO))
        progress = ProgressRepositoryImpl(db, db.sessionDao(), db.progressDao(), db.contentDao(), content)
        profileId = profiles.createProfile("Ali", "🦁", 5, AppLanguage.EN)
        profiles.setActiveProfile(profileId)
    }

    @After fun tearDown() {
        db.close()
        Dispatchers.resetMain()
        main.close()
    }

    private fun viewModel(categoryId: String = "animals") = LearningViewModel(
        args = Route.Learning(categoryId, "en", 5, "EASY", 1, 10, "PRACTICE"),
        contentRepository = content,
        profileRepository = profiles,
        settingsRepository = settings,
        progressRepository = progress,
        speech = SpeechRecognitionManager(listOf(speechProvider)),
        audio = audio,
        generator = QuestionGenerator(Random(11)),
        evaluator = AnswerEvaluator(),
        feedbackProvider = FeedbackProvider(Random(11)),
        appScope = CoroutineScope(Dispatchers.IO),
    )

    private fun await(vm: LearningViewModel, condition: (LearningUiState) -> Boolean): LearningUiState =
        runBlocking { withTimeout(10_000) { vm.state.first(condition) } }

    private fun onMain(block: () -> Unit) = runBlocking(main) { block() }

    @Test fun `spoken correct answers complete the session with three stars and are saved as voice attempts`() {
        val vm = viewModel()
        var state = await(vm) { it.phase == LearningPhase.ANSWERING }
        assertTrue(state.voiceMode)
        repeat(state.total) { i ->
            onMain { vm.startListening() }
            state = await(vm) { it.phase == LearningPhase.FEEDBACK && it.index == i }
            assertTrue(state.step is AnswerStep.Correct)
            onMain { vm.next() }
        }
        state = await(vm) { it.phase == LearningPhase.COMPLETE }
        assertEquals(3, state.results?.stars)
        assertEquals(5, state.results?.correct)
        assertTrue(SoundEffect.SUCCESS in audio.effects)
        runBlocking {
            val attempts = db.sessionDao().getAllAttempts(profileId)
            assertEquals(5, attempts.size)
            assertTrue(attempts.all { it.inputMode == "VOICE" && it.result == "CORRECT" })
            assertEquals(3, db.sessionDao().getTotalStars(profileId))
        }
    }

    @Test fun `silence is UNCLEAR, costs no attempt and can be retried`() {
        speechProvider.mode = SpeechMode.SILENCE
        val vm = viewModel()
        await(vm) { it.phase == LearningPhase.ANSWERING }
        repeat(3) {
            onMain { vm.startListening() }
            val s = await(vm) { it.phase == LearningPhase.FEEDBACK }
            assertTrue(s.step is AnswerStep.Unclear)
            onMain { vm.tryAgain() }
            await(vm) { it.phase == LearningPhase.ANSWERING }
        }
        // Still on the first question: unclear audio never forced a reveal.
        assertEquals(0, vm.state.value.index)
        speechProvider.mode = SpeechMode.ANSWER_CORRECTLY
        onMain { vm.startListening() }
        val s = await(vm) { it.phase == LearningPhase.FEEDBACK }
        assertEquals(AnswerStep.Correct(firstTry = true), s.step)
        runBlocking {
            val results = db.sessionDao().getAllAttempts(profileId).map { it.result }
            assertEquals(listOf("UNCLEAR", "UNCLEAR", "UNCLEAR", "CORRECT"), results)
        }
    }

    @Test fun `without an offline recognizer the child listens and taps`() {
        speechProvider.available = false
        val vm = viewModel()
        val state = await(vm) { it.phase == LearningPhase.ANSWERING }
        assertFalse(state.voiceMode)
        assertTrue(state.showOptions)
        val q = state.question!!
        val wrong = q.options.first { it.id != q.correctOptionId }
        onMain { vm.selectOption(wrong.id) }
        val afterWrong = await(vm) { it.phase == LearningPhase.FEEDBACK }
        assertTrue(afterWrong.step is AnswerStep.TryAgain)
        assertTrue(wrong.id in afterWrong.wrongOptionIds)
        onMain { vm.tryAgain() }
        await(vm) { it.phase == LearningPhase.ANSWERING }
        onMain { vm.selectOption(q.correctOptionId) }
        assertEquals(AnswerStep.Correct(firstTry = false), await(vm) { it.phase == LearningPhase.FEEDBACK && it.step is AnswerStep.Correct }.step)
    }

    @Test fun `microphone denial switches to tapping for the rest of the session`() {
        val vm = viewModel()
        await(vm) { it.phase == LearningPhase.ANSWERING && it.voiceMode }
        onMain { vm.onMicrophoneDenied() }
        val s = await(vm) { it.micBlocked }
        assertTrue(s.showOptions)
        onMain { vm.next() } // skip
        val next = await(vm) { it.index == 1 && it.phase == LearningPhase.ANSWERING }
        assertFalse(next.voiceMode)
        assertTrue(next.showOptions)
    }

    @Test fun `unknown category shows the empty state instead of fake questions`() {
        val vm = viewModel("does_not_exist")
        assertEquals(LearningPhase.EMPTY, await(vm) { it.phase != LearningPhase.LOADING }.phase)
    }

    @Test fun `playAgain starts a brand-new session instead of reusing the finished one`() {
        val vm = viewModel()

        fun playThroughToCompletion(): LearningUiState {
            val total = await(vm) { it.phase == LearningPhase.ANSWERING }.total
            repeat(total) { i ->
                onMain { vm.startListening() }
                await(vm) { it.phase == LearningPhase.FEEDBACK && it.index == i }
                onMain { vm.next() }
            }
            return await(vm) { it.phase == LearningPhase.COMPLETE }
        }

        val first = playThroughToCompletion()
        assertEquals(3, first.results?.stars)

        onMain { vm.playAgain() }
        val restarted = await(vm) { it.phase == LearningPhase.ANSWERING }
        assertEquals(0, restarted.index)
        assertNull(restarted.results)
        assertNotNull(restarted.question)

        val second = playThroughToCompletion()
        assertEquals(3, second.results?.stars)

        // Two full sessions, each with its own attempts – not the first session's data reused/doubled.
        runBlocking {
            assertEquals(2, db.sessionDao().getAllSessions(profileId).size)
            assertEquals(10, db.sessionDao().getAllAttempts(profileId).size)
            assertEquals(6, db.sessionDao().getTotalStars(profileId))
        }
    }
}
