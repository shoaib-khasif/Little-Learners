package com.bsg.littlelearners.feature.learning

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bsg.littlelearners.core.audio.AudioPlayer
import com.bsg.littlelearners.core.audio.SoundEffect
import com.bsg.littlelearners.core.common.ApplicationScope
import com.bsg.littlelearners.core.navigation.Route
import com.bsg.littlelearners.core.speech.SpeechErrorType
import com.bsg.littlelearners.core.speech.SpeechEvent
import com.bsg.littlelearners.core.speech.SpeechRecognitionManager
import com.bsg.littlelearners.core.speech.SpeechRequest
import com.bsg.littlelearners.domain.engine.AchievementDef
import com.bsg.littlelearners.domain.engine.AnswerEvaluator
import com.bsg.littlelearners.domain.engine.AnswerStep
import com.bsg.littlelearners.domain.engine.EvaluationResult
import com.bsg.littlelearners.domain.engine.EvaluationState
import com.bsg.littlelearners.domain.engine.Feedback
import com.bsg.littlelearners.domain.engine.FeedbackProvider
import com.bsg.littlelearners.domain.engine.OwlMood
import com.bsg.littlelearners.domain.engine.QuestionGenerator
import com.bsg.littlelearners.domain.engine.QuestionOutcome
import com.bsg.littlelearners.domain.engine.RewardsCalculator
import com.bsg.littlelearners.domain.engine.SessionEngine
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.Difficulty
import com.bsg.littlelearners.domain.model.InputMode
import com.bsg.littlelearners.domain.model.LearningQuestion
import com.bsg.littlelearners.domain.model.LocalizedText
import com.bsg.littlelearners.domain.model.NumberRange
import com.bsg.littlelearners.domain.model.SessionMode
import com.bsg.littlelearners.domain.model.SessionRequest
import com.bsg.littlelearners.domain.model.SessionSize
import com.bsg.littlelearners.domain.repository.ContentRepository
import com.bsg.littlelearners.domain.repository.ProfileRepository
import com.bsg.littlelearners.domain.repository.ProgressRepository
import com.bsg.littlelearners.domain.repository.SessionHandle
import com.bsg.littlelearners.domain.repository.SettingsRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LearningPhase { LOADING, EMPTY, ANSWERING, LISTENING, FEEDBACK, COMPLETE }

data class SessionResultsUi(
    val total: Int,
    val attempted: Int,
    val correct: Int,
    val retries: Int,
    val stars: Int,
    val categoryMastery: Float?,
    val totalStars: Int,
    val message: String,
    val newAchievements: List<AchievementDef>,
)

data class LearningUiState(
    val phase: LearningPhase = LearningPhase.LOADING,
    val categoryTitle: String = "",
    val categoryColor: String = "#3FA9F5",
    val language: AppLanguage = AppLanguage.EN,
    val question: LearningQuestion? = null,
    val index: Int = 0,
    val total: Int = 0,
    /** Show tappable answer options (tap activities, or voice fallback). */
    val showOptions: Boolean = false,
    /** The current question expects a spoken answer and a recognizer is available. */
    val voiceMode: Boolean = false,
    val audioAvailable: Boolean = false,
    val listeningLevel: Float = 0f,
    val partialText: String = "",
    val heardText: String? = null,
    val step: AnswerStep? = null,
    val feedback: Feedback? = null,
    val wrongOptionIds: Set<String> = emptySet(),
    val streak: Int = 0,
    val micBlocked: Boolean = false,
    val results: SessionResultsUi? = null,
) {
    val owlMood: OwlMood
        get() = when {
            phase == LearningPhase.LISTENING -> OwlMood.LISTENING
            feedback != null -> feedback.mood
            else -> OwlMood.HAPPY
        }
}

/**
 * Drives one learning session for any category (or a random mix). All category behaviour comes
 * from content configuration via [QuestionGenerator]; this class only orchestrates:
 * generate -> present -> listen/tap -> evaluate -> feedback -> persist -> rewards.
 */
@HiltViewModel(assistedFactory = LearningViewModel.Factory::class)
class LearningViewModel @AssistedInject constructor(
    @Assisted private val args: Route.Learning,
    private val contentRepository: ContentRepository,
    private val profileRepository: ProfileRepository,
    private val settingsRepository: SettingsRepository,
    private val progressRepository: ProgressRepository,
    private val speech: SpeechRecognitionManager,
    private val audio: AudioPlayer,
    private val generator: QuestionGenerator,
    private val evaluator: AnswerEvaluator,
    private val feedbackProvider: FeedbackProvider,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(args: Route.Learning): LearningViewModel
    }

    private val _state = MutableStateFlow(LearningUiState())
    val state: StateFlow<LearningUiState> = _state.asStateFlow()

    private var engine: SessionEngine? = null
    private var handle: SessionHandle? = null
    private var profileId: Long = 0
    private var difficulty: Difficulty = Difficulty.fromName(args.difficulty)
    private var voiceAvailable = false
    private var soundEffects = true
    private var attemptsOnQuestion = 0
    private var finishSignal = MutableStateFlow(false)
    private var listenJob: Job? = null
    private var autoAdvanceJob: Job? = null
    private var completed = false

    init {
        viewModelScope.launch { load() }
    }

    private suspend fun load() {
        val profile = profileRepository.observeActiveProfile().first()
        if (profile == null) {
            _state.update { it.copy(phase = LearningPhase.EMPTY) }
            return
        }
        profileId = profile.id
        val settings = settingsRepository.observeParentSettings().first()
        soundEffects = settings.soundEffectsEnabled
        val requestedLanguage = if (args.language.isBlank()) profile.preferredLanguage else AppLanguage.fromCode(args.language)
        val mode = runCatching { SessionMode.valueOf(args.mode) }.getOrDefault(SessionMode.PRACTICE)
        val range = runCatching { NumberRange(args.rangeMin, args.rangeMax) }.getOrDefault(NumberRange.ONE_TO_TEN)
        val size = SessionSize.fromCount(args.size)

        val questions: List<LearningQuestion>
        val title: LocalizedText
        val color: String
        val contentLanguage: AppLanguage
        if (args.categoryId == Route.Learning.MIXED) {
            contentLanguage = requestedLanguage
            voiceAvailable = settings.voiceInputEnabled && speech.providerFor(contentLanguage) != null
            val audioAvailable = settings.voicePromptsEnabled && audio.canSpeak(contentLanguage)
            val sources = contentRepository.getCategories().map { it to contentRepository.getItems(it.id) }
            questions = generator.generateMixed(
                SessionRequest(Route.Learning.MIXED, requestedLanguage, difficulty, size, range, mode, emptySet(), voiceAvailable, audioAvailable),
                sources,
            )
            title = LocalizedText("Surprise Mix", "سرپرائز مکس")
            color = "#8E5CD9"
            _state.update { it.copy(audioAvailable = audioAvailable) }
        } else {
            val category = contentRepository.getCategory(args.categoryId)
            if (category == null) {
                _state.update { it.copy(phase = LearningPhase.EMPTY) }
                return
            }
            contentLanguage = category.contentLanguage(requestedLanguage)
            voiceAvailable = settings.voiceInputEnabled && speech.providerFor(contentLanguage) != null
            val audioAvailable = settings.voicePromptsEnabled && audio.canSpeak(contentLanguage)
            val revisionKeys = if (mode == SessionMode.REVISION) progressRepository.revisionKeys(profileId, category.id) else emptySet()
            questions = generator.generate(
                SessionRequest(category.id, requestedLanguage, difficulty, size, range, mode, revisionKeys, voiceAvailable, audioAvailable),
                category,
                contentRepository.getItems(category.id),
            )
            title = category.title
            color = category.colorHex
            _state.update { it.copy(audioAvailable = audioAvailable) }
        }

        if (questions.isEmpty()) {
            _state.update { it.copy(phase = LearningPhase.EMPTY, categoryTitle = title[requestedLanguage]) }
            return
        }
        engine = SessionEngine(questions)
        handle = progressRepository.startSession(profileId, args.categoryId, contentLanguage, mode, difficulty, questions)
        _state.update {
            it.copy(categoryTitle = title[requestedLanguage], categoryColor = color, language = contentLanguage, total = questions.size)
        }
        presentCurrent()
    }

    // ------------------------------------------------------------------ presenting

    private fun presentCurrent() {
        val engine = engine ?: return
        val question = engine.current ?: return
        attemptsOnQuestion = 0
        val voice = question.inputMode == InputMode.VOICE && voiceAvailable && !_state.value.micBlocked
        _state.update {
            it.copy(
                phase = LearningPhase.ANSWERING,
                question = question,
                index = engine.index,
                showOptions = !voice,
                voiceMode = voice,
                feedback = null, step = null, heardText = null, partialText = "",
                wrongOptionIds = emptySet(),
                streak = engine.currentStreak,
            )
        }
        if (_state.value.audioAvailable) playPrompt()
    }

    fun playPrompt() {
        val q = _state.value.question ?: return
        if (!_state.value.audioAvailable) return
        viewModelScope.launch { audio.playPrompt(q.speakText, q.language, q.audioAsset) }
    }

    // ------------------------------------------------------------------ voice

    /** Call only after the microphone permission is granted (the screen handles the request). */
    fun startListening() {
        val q = _state.value.question ?: return
        if (_state.value.phase != LearningPhase.ANSWERING || !_state.value.voiceMode) return
        audio.stopPrompt()
        effect(SoundEffect.LISTEN_START)
        finishSignal = MutableStateFlow(false)
        _state.update { it.copy(phase = LearningPhase.LISTENING, partialText = "", listeningLevel = 0f, heardText = null) }
        val request = SpeechRequest(q.language, (q.acceptedAnswers + q.options.map { it.label }).distinct())
        listenJob = viewModelScope.launch {
            speech.listen(request, finishSignal).collect { event ->
                when (event) {
                    SpeechEvent.Ready -> Unit
                    is SpeechEvent.Level -> _state.update { it.copy(listeningLevel = event.level) }
                    is SpeechEvent.Partial -> _state.update { it.copy(partialText = event.text) }
                    is SpeechEvent.Result -> {
                        effect(SoundEffect.LISTEN_STOP)
                        val result = evaluator.evaluateSpeech(event.hypotheses, q.acceptedAnswers, q.activity, difficulty)
                        submit(result, event.hypotheses.firstOrNull()?.text.orEmpty(), InputMode.VOICE)
                    }
                    is SpeechEvent.Error -> onSpeechError(event.type, q)
                }
            }
        }
    }

    /** "I'm done" – stop and evaluate what was heard. */
    fun finishListening() {
        finishSignal.value = true
    }

    /** Cancel: stop the microphone immediately; nothing is evaluated or stored. */
    fun cancelListening() {
        listenJob?.cancel()
        listenJob = null
        effect(SoundEffect.LISTEN_STOP)
        _state.update { it.copy(phase = LearningPhase.ANSWERING, listeningLevel = 0f, partialText = "") }
    }

    private fun onSpeechError(type: SpeechErrorType, q: LearningQuestion) {
        when (type) {
            SpeechErrorType.PERMISSION -> onMicrophoneDenied()
            SpeechErrorType.UNAVAILABLE -> {
                voiceAvailable = false
                useTapInstead()
            }
            // Silence, nothing recognised, a busy/failed microphone: the child did nothing wrong.
            else -> submit(evaluator.evaluateSpeech(emptyList(), q.acceptedAnswers, q.activity, difficulty), "", InputMode.VOICE)
        }
    }

    fun onMicrophoneDenied() {
        _state.update { it.copy(micBlocked = true) }
        useTapInstead()
    }

    fun useTapInstead() {
        listenJob?.cancel()
        _state.update { it.copy(phase = LearningPhase.ANSWERING, showOptions = true, voiceMode = false, feedback = null, step = null) }
    }

    // ------------------------------------------------------------------ tap

    fun selectOption(optionId: String) {
        val q = _state.value.question ?: return
        if (_state.value.phase != LearningPhase.ANSWERING || optionId in _state.value.wrongOptionIds) return
        val result = evaluator.evaluateSelection(optionId, q.correctOptionId)
        if (result.state == EvaluationState.RETRY) _state.update { it.copy(wrongOptionIds = it.wrongOptionIds + optionId) }
        val label = q.options.firstOrNull { it.id == optionId }?.label.orEmpty()
        submit(result, label, InputMode.TAP)
    }

    // ------------------------------------------------------------------ evaluation

    private fun submit(result: EvaluationResult, answerText: String, inputMode: InputMode) {
        val engine = engine ?: return
        val handle = handle ?: return
        val q = engine.current ?: return
        val index = engine.index
        attemptsOnQuestion++
        val step = engine.submit(result)
        val attemptNumber = attemptsOnQuestion
        viewModelScope.launch {
            progressRepository.recordAttempt(handle, profileId, index, q, answerText, result, inputMode, attemptNumber)
            when (step) {
                is AnswerStep.Correct -> progressRepository.resolveQuestion(handle, index,
                    if (step.firstTry) QuestionOutcome.CORRECT_FIRST_TRY else QuestionOutcome.CORRECT_AFTER_RETRY)
                AnswerStep.Revealed -> progressRepository.resolveQuestion(handle, index, QuestionOutcome.REVEALED)
                else -> Unit
            }
        }
        val feedback = feedbackProvider.forStep(step, q.language, q.correctAnswer)
        when (step) {
            is AnswerStep.Correct -> effect(SoundEffect.SUCCESS)
            is AnswerStep.TryAgain -> effect(SoundEffect.TRY_AGAIN)
            else -> Unit
        }
        _state.update {
            it.copy(
                phase = LearningPhase.FEEDBACK,
                step = step,
                feedback = feedback,
                heardText = answerText.takeIf { inputMode == InputMode.VOICE && it.isNotBlank() },
                streak = engine.currentStreak,
                listeningLevel = 0f,
            )
        }
        if (_state.value.audioAvailable) {
            viewModelScope.launch {
                val spoken = if (step == AnswerStep.Revealed) q.correctAnswer else feedback.message
                audio.playPrompt(spoken, q.language)
            }
        }
        if (step is AnswerStep.Correct) {
            autoAdvanceJob = viewModelScope.launch {
                delay(AUTO_ADVANCE_MS)
                next()
            }
        }
    }

    /** After RETRY/UNCLEAR feedback: back to answering the same question. */
    fun tryAgain() {
        if (_state.value.phase != LearningPhase.FEEDBACK) return
        val step = _state.value.step
        if (step is AnswerStep.Correct || step == AnswerStep.Revealed) return
        _state.update { it.copy(phase = LearningPhase.ANSWERING, feedback = null, step = null) }
    }

    /** Move on (after correct/revealed, or skip an unanswered question). */
    fun next() {
        autoAdvanceJob?.cancel()
        listenJob?.cancel()
        val engine = engine ?: return
        val handle = handle ?: return
        if (engine.isComplete) return
        if (!engine.isCurrentResolved) {
            engine.skip()
            val index = engine.index
            viewModelScope.launch { progressRepository.resolveQuestion(handle, index, QuestionOutcome.SKIPPED) }
        }
        if (engine.next()) finishSession() else presentCurrent()
    }

    private fun finishSession() {
        val engine = engine ?: return
        val handle = handle ?: return
        completed = true
        val summary = engine.summary()
        val stars = RewardsCalculator.starsFor(summary)
        viewModelScope.launch {
            val result = progressRepository.completeSession(handle, profileId, summary, stars)
            effect(SoundEffect.REWARD)
            val message = feedbackProvider.forSession(stars, _state.value.language)
            _state.update {
                it.copy(
                    phase = LearningPhase.COMPLETE,
                    feedback = Feedback(OwlMood.CELEBRATING, message, celebrate = true),
                    results = SessionResultsUi(
                        total = summary.total, attempted = summary.attempted, correct = summary.correct,
                        retries = summary.retryCount, stars = stars, categoryMastery = result.categoryMastery,
                        totalStars = result.totalStars, message = message, newAchievements = result.newAchievements,
                    ),
                )
            }
            if (_state.value.audioAvailable) audio.playPrompt(message, _state.value.language)
        }
    }

    /**
     * Starts a brand-new session in the same category/settings (fresh random questions). This
     * restarts in place rather than relying on navigation: [args] (and so the route/NavKey) is a
     * data class, so popping and re-pushing an "equal" copy would hand back this same, already
     * completed ViewModel instance from the nav host's ViewModelStore instead of a new one.
     */
    fun playAgain() {
        if (_state.value.phase != LearningPhase.COMPLETE) return
        autoAdvanceJob?.cancel()
        listenJob?.cancel()
        completed = false
        engine = null
        handle = null
        attemptsOnQuestion = 0
        _state.update { LearningUiState(phase = LearningPhase.LOADING) }
        viewModelScope.launch { load() }
    }

    private fun effect(effect: SoundEffect) {
        if (soundEffects) audio.effect(effect)
    }

    override fun onCleared() {
        listenJob?.cancel()
        audio.stopPrompt()
        val engine = engine
        val handle = handle
        if (!completed && engine != null && handle != null) {
            // Leaving mid-session: close the session so time limits and history stay accurate.
            appScope.launch { progressRepository.abandonSession(handle, engine.summary()) }
        }
    }

    companion object {
        const val AUTO_ADVANCE_MS = 2_200L
    }
}
