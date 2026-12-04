package com.bsg.littlelearners.feature.learning

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bsg.littlelearners.R
import com.bsg.littlelearners.core.designsystem.components.BigButton
import com.bsg.littlelearners.core.designsystem.components.ChildProgressBar
import com.bsg.littlelearners.core.designsystem.components.Confetti
import com.bsg.littlelearners.core.designsystem.components.OwlSays
import com.bsg.littlelearners.core.designsystem.components.QuestionVisualView
import com.bsg.littlelearners.core.designsystem.components.ScriptText
import com.bsg.littlelearners.core.designsystem.components.SecondaryButton
import com.bsg.littlelearners.core.designsystem.theme.LLColors
import com.bsg.littlelearners.core.designsystem.theme.colorFromHex
import com.bsg.littlelearners.core.permissions.rememberMicPermissionHandler
import com.bsg.littlelearners.domain.engine.AnswerStep
import com.bsg.littlelearners.domain.model.AnswerOption
import com.bsg.littlelearners.domain.model.LearningQuestion
import com.bsg.littlelearners.feature.results.SessionResultsContent

@Composable
fun LearningRoute(viewModel: LearningViewModel, onExit: () -> Unit, onGoHome: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LearningScreen(
        state = state,
        onExit = onExit,
        onGoHome = onGoHome,
        // Restarting in place (same category/settings, fresh questions) – not a navigation action.
        onPlayAgain = viewModel::playAgain,
        onPlayPrompt = viewModel::playPrompt,
        onStartListening = viewModel::startListening,
        onFinishListening = viewModel::finishListening,
        onCancelListening = viewModel::cancelListening,
        onMicDenied = viewModel::onMicrophoneDenied,
        onTapInstead = viewModel::useTapInstead,
        onOption = viewModel::selectOption,
        onTryAgain = viewModel::tryAgain,
        onNext = viewModel::next,
    )
}

@Composable
fun LearningScreen(
    state: LearningUiState,
    onExit: () -> Unit,
    onGoHome: () -> Unit,
    onPlayAgain: () -> Unit,
    onPlayPrompt: () -> Unit,
    onStartListening: () -> Unit,
    onFinishListening: () -> Unit,
    onCancelListening: () -> Unit,
    onMicDenied: () -> Unit,
    onTapInstead: () -> Unit,
    onOption: (String) -> Unit,
    onTryAgain: () -> Unit,
    onNext: () -> Unit,
) {
    val accent = colorFromHex(state.categoryColor)
    val mic = rememberMicPermissionHandler(onGranted = onStartListening, onDenied = onMicDenied)

    when (state.phase) {
        LearningPhase.LOADING -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        LearningPhase.EMPTY -> EmptyState(onExit)
        LearningPhase.COMPLETE -> state.results?.let { SessionResultsContent(state.categoryTitle, it, accent, onPlayAgain, onGoHome) }
        else -> Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).navigationBarsPadding()) {
                TopRow(state, accent, onExit)
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val question = state.question ?: return@Column
                    OwlSays(question.instruction, state.owlMood, owlSize = 76.dp)
                    StimulusCard(question, state, accent, onPlayPrompt)
                    if (state.voiceMode && !state.showOptions) {
                        VoiceAnswerArea(state, accent, onMic = mic::requestMicrophone, onDone = onFinishListening, onCancel = onCancelListening, onTapInstead = onTapInstead)
                    }
                    if (state.showOptions) {
                        OptionsGrid(question, state.wrongOptionIds, enabled = state.phase == LearningPhase.ANSWERING, onOption = onOption)
                    }
                    if (state.micBlocked) {
                        ScriptText(stringResource(R.string.learning_mic_blocked), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                    }
                    Spacer(Modifier.height(140.dp))
                }
            }
            AnimatedVisibility(
                visible = state.phase == LearningPhase.FEEDBACK && state.feedback != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                FeedbackPanel(state, onTryAgain, onTapInstead, onNext)
            }
            if (state.phase == LearningPhase.FEEDBACK && state.step is AnswerStep.Correct) Confetti()
        }
    }

    if (mic.showRationale) {
        AlertDialog(
            onDismissRequest = mic::declineRationale,
            title = { ScriptText(stringResource(R.string.learning_mic_rationale_title), style = MaterialTheme.typography.titleLarge) },
            text = { ScriptText(stringResource(R.string.learning_mic_rationale_body)) },
            confirmButton = { TextButton(onClick = mic::acceptRationale) { ScriptText(stringResource(R.string.learning_mic_allow)) } },
            dismissButton = { TextButton(onClick = mic::declineRationale) { ScriptText(stringResource(R.string.learning_tap_instead)) } },
        )
    }
}

@Composable
private fun TopRow(state: LearningUiState, accent: Color, onExit: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FilledIconButton(
            onClick = onExit,
            modifier = Modifier.size(52.dp).testTag("learning_exit"),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.onSurface),
        ) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_back)) }
        Column(Modifier.weight(1f)) {
            ScriptText(state.categoryTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            ChildProgressBar((state.index + if (state.phase == LearningPhase.FEEDBACK) 1 else 0).toFloat() / state.total.coerceAtLeast(1), color = accent)
        }
        Text(stringResource(R.string.learning_question_progress, state.index + 1, state.total), style = MaterialTheme.typography.titleMedium)
        if (state.streak >= 2) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, tint = LLColors.Tangerine)
                Text(state.streak.toString(), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun StimulusCard(question: LearningQuestion, state: LearningUiState, accent: Color, onPlayPrompt: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(4.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val visual = question.visual
            if (visual != null && !visual.isEmpty) {
                QuestionVisualView(visual, Modifier.testTag("question_visual"))
            } else if (state.audioAvailable) {
                // Listen-only question: the sound is the stimulus.
                FilledIconButton(
                    onClick = onPlayPrompt,
                    modifier = Modifier.size(120.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = accent),
                ) { Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = stringResource(R.string.learning_listen), modifier = Modifier.size(64.dp)) }
            }
            question.clozeText?.let { ScriptText(it, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center) }
            if (state.audioAvailable && (visual != null && !visual.isEmpty)) {
                TextButton(onClick = onPlayPrompt, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    ScriptText(stringResource(R.string.learning_listen), style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

@Composable
private fun VoiceAnswerArea(
    state: LearningUiState,
    accent: Color,
    onMic: () -> Unit,
    onDone: () -> Unit,
    onCancel: () -> Unit,
    onTapInstead: () -> Unit,
) {
    val listening = state.phase == LearningPhase.LISTENING
    val pulse by animateFloatAsState(if (listening) 1f + state.listeningLevel * 0.35f else 1f, tween(120), label = "mic")
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(contentAlignment = Alignment.Center) {
            if (listening) {
                Box(Modifier.size(150.dp).scale(pulse).clip(CircleShape).background(accent.copy(alpha = 0.25f)))
            }
            Surface(
                shape = CircleShape,
                color = if (listening) LLColors.Berry else accent,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .size(116.dp)
                    .clip(CircleShape)
                    .clickable(enabled = state.phase == LearningPhase.ANSWERING, onClick = onMic)
                    .semantics { contentDescription = "microphone" }
                    .testTag("mic_button"),
            ) {
                Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Mic, contentDescription = null, tint = Color.White, modifier = Modifier.size(60.dp)) }
            }
        }
        if (listening) {
            ScriptText(stringResource(R.string.learning_listening), style = MaterialTheme.typography.titleLarge, color = LLColors.Berry)
            if (state.partialText.isNotBlank()) ScriptText("“${state.partialText}”", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigButton(stringResource(R.string.learning_done), onDone, icon = Icons.Rounded.Check, containerColor = LLColors.Correct, modifier = Modifier.testTag("listen_done"))
                SecondaryButton(stringResource(R.string.learning_cancel), onCancel, icon = Icons.Rounded.Close, modifier = Modifier.testTag("listen_cancel"))
            }
        } else {
            ScriptText(stringResource(R.string.learning_tap_to_speak), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            TextButton(onClick = onTapInstead, modifier = Modifier.heightIn(min = 48.dp).testTag("tap_instead")) {
                Icon(Icons.Rounded.TouchApp, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                ScriptText(stringResource(R.string.learning_tap_instead))
            }
        }
    }
}

@Composable
private fun OptionsGrid(question: LearningQuestion, wrong: Set<String>, enabled: Boolean, onOption: (String) -> Unit) {
    val columns = if (question.options.size <= 3) 1 else 2
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        question.options.chunked(if (question.options.any { it.visual != null }) 2 else columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { option -> OptionCard(option, option.id in wrong, enabled, onOption, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun OptionCard(option: AnswerOption, isWrong: Boolean, enabled: Boolean, onOption: (String) -> Unit, modifier: Modifier) {
    val alpha = if (isWrong) 0.35f else 1f
    Card(
        modifier = modifier
            .heightIn(min = if (option.visual != null) 120.dp else 76.dp)
            .border(3.dp, if (isWrong) Color.Transparent else MaterialTheme.colorScheme.primary.copy(alpha = 0.25f), MaterialTheme.shapes.medium)
            .clickable(enabled = enabled && !isWrong) { onOption(option.id) }
            .semantics { contentDescription = option.label }
            .testTag("option_${option.label}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = alpha)),
        elevation = CardDefaults.cardElevation(if (isWrong) 0.dp else 3.dp),
    ) {
        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
            if (option.visual != null) QuestionVisualView(option.visual, large = false)
            else ScriptText(option.label, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha))
        }
    }
}

@Composable
private fun FeedbackPanel(state: LearningUiState, onTryAgain: () -> Unit, onTapInstead: () -> Unit, onNext: () -> Unit) {
    val step = state.step ?: return
    val feedback = state.feedback ?: return
    val color = when (step) {
        is AnswerStep.Correct -> LLColors.Correct
        is AnswerStep.TryAgain -> LLColors.Encourage
        is AnswerStep.Unclear -> LLColors.Unclear
        AnswerStep.Revealed -> LLColors.Grape
    }
    Surface(
        color = color,
        shape = MaterialTheme.shapes.large.copy(bottomStart = MaterialTheme.shapes.extraSmall.bottomStart, bottomEnd = MaterialTheme.shapes.extraSmall.bottomEnd),
        modifier = Modifier.fillMaxWidth().testTag("feedback_${step::class.simpleName}"),
    ) {
        Column(Modifier.padding(20.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OwlSays(feedback.message, feedback.mood, owlSize = 72.dp)
            state.heardText?.takeIf { step !is AnswerStep.Correct }?.let {
                ScriptText(stringResource(R.string.learning_i_heard, it), color = Color.White, style = MaterialTheme.typography.titleMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                when (step) {
                    is AnswerStep.Correct, AnswerStep.Revealed ->
                        BigButton(stringResource(R.string.learning_next), onNext, containerColor = Color.White, contentColor = color, modifier = Modifier.weight(1f).testTag("feedback_next"))
                    is AnswerStep.TryAgain ->
                        BigButton(stringResource(R.string.learning_try_again), onTryAgain, containerColor = Color.White, contentColor = color, modifier = Modifier.weight(1f).testTag("feedback_try_again"))
                    is AnswerStep.Unclear -> {
                        BigButton(stringResource(R.string.learning_try_again), onTryAgain, containerColor = Color.White, contentColor = color, modifier = Modifier.weight(1f).testTag("feedback_try_again"))
                        if (step.suggestTapFallback) {
                            BigButton(stringResource(R.string.learning_tap_instead), onTapInstead, containerColor = Color.White, contentColor = color, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyState(onExit: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        OwlSays(stringResource(R.string.learning_empty), com.bsg.littlelearners.domain.engine.OwlMood.THINKING)
        Spacer(Modifier.height(24.dp))
        BigButton(stringResource(R.string.action_home), onExit)
    }
}
