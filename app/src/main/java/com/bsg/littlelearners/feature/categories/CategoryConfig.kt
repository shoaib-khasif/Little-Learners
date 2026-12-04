package com.bsg.littlelearners.feature.categories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bsg.littlelearners.R
import com.bsg.littlelearners.core.designsystem.components.BigButton
import com.bsg.littlelearners.core.designsystem.components.InfoCard
import com.bsg.littlelearners.core.designsystem.components.ScreenScaffold
import com.bsg.littlelearners.core.designsystem.components.ScriptText
import com.bsg.littlelearners.core.designsystem.theme.LocalAppLanguage
import com.bsg.littlelearners.core.navigation.Route
import com.bsg.littlelearners.core.speech.SpeechRecognitionManager
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.Category
import com.bsg.littlelearners.domain.model.Difficulty
import com.bsg.littlelearners.domain.model.NumberRange
import com.bsg.littlelearners.domain.model.SessionMode
import com.bsg.littlelearners.domain.model.SessionSize
import com.bsg.littlelearners.domain.repository.ContentRepository
import com.bsg.littlelearners.domain.repository.ProfileRepository
import com.bsg.littlelearners.domain.repository.ProgressRepository
import com.bsg.littlelearners.domain.repository.SettingsRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CategoryConfigUiState(
    val category: Category? = null,
    val language: AppLanguage = AppLanguage.EN,
    val size: SessionSize = SessionSize.TEN,
    val difficulty: Difficulty = Difficulty.EASY,
    val rangeMin: Int = 1,
    val rangeMax: Int = 10,
    val mode: SessionMode = SessionMode.PRACTICE,
    val revisionCount: Int = 0,
    val voiceAvailable: Boolean = false,
) {
    val contentLanguage: AppLanguage get() = category?.contentLanguage(language) ?: language
    val rangeValid: Boolean get() = rangeMin >= 0 && rangeMax <= NumberRange.MAX_SUPPORTED && rangeMax - rangeMin >= 3
}

/** Category configuration: session length, difficulty, number range, practice/revision, language. */
@HiltViewModel(assistedFactory = CategoryConfigViewModel.Factory::class)
class CategoryConfigViewModel @AssistedInject constructor(
    @Assisted private val categoryId: String,
    private val contentRepository: ContentRepository,
    private val profileRepository: ProfileRepository,
    private val progressRepository: ProgressRepository,
    private val settingsRepository: SettingsRepository,
    private val speech: SpeechRecognitionManager,
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(categoryId: String): CategoryConfigViewModel
    }

    private val _state = MutableStateFlow(CategoryConfigUiState())
    val state: StateFlow<CategoryConfigUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val category = contentRepository.getCategory(categoryId) ?: return@launch
            val profile = profileRepository.observeActiveProfile().first()
            val settings = settingsRepository.observeParentSettings().first()
            val language = profile?.preferredLanguage ?: settingsRepository.observeAppLanguage().first()
            val revision = profile?.let { progressRepository.revisionKeys(it.id, categoryId).size } ?: 0
            _state.update {
                it.copy(
                    category = category, language = language, size = settings.defaultSessionSize,
                    difficulty = settings.defaultDifficulty, revisionCount = revision,
                )
            }
            refreshVoice(settings.voiceInputEnabled)
        }
    }

    private suspend fun refreshVoice(voiceInputEnabled: Boolean? = null) {
        val enabled = voiceInputEnabled ?: settingsRepository.observeParentSettings().first().voiceInputEnabled
        val available = enabled && speech.providerFor(_state.value.contentLanguage) != null
        _state.update { it.copy(voiceAvailable = available) }
    }

    fun setSize(size: SessionSize) = _state.update { it.copy(size = size) }
    fun setDifficulty(d: Difficulty) = _state.update { it.copy(difficulty = d) }
    fun setMode(mode: SessionMode) = _state.update { it.copy(mode = mode) }
    fun setLanguage(language: AppLanguage) {
        _state.update { it.copy(language = language) }
        viewModelScope.launch { refreshVoice() }
    }
    fun setPreset(range: NumberRange) = _state.update { it.copy(rangeMin = range.min, rangeMax = range.max) }
    fun adjustMin(delta: Int) = _state.update { it.copy(rangeMin = (it.rangeMin + delta).coerceIn(0, it.rangeMax - 3)) }
    fun adjustMax(delta: Int) = _state.update { it.copy(rangeMax = (it.rangeMax + delta).coerceIn(it.rangeMin + 3, NumberRange.MAX_SUPPORTED)) }

    fun buildRoute(): Route.Learning? {
        val s = _state.value
        if (s.category == null || !s.rangeValid) return null
        return Route.Learning(
            categoryId = s.category.id,
            language = s.language.code,
            size = s.size.count,
            difficulty = s.difficulty.name,
            rangeMin = s.rangeMin,
            rangeMax = s.rangeMax,
            mode = if (s.mode == SessionMode.REVISION && s.revisionCount == 0) SessionMode.PRACTICE.name else s.mode.name,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CategoryConfigScreen(viewModel: CategoryConfigViewModel, onBack: () -> Unit, onStart: (Route.Learning) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val uiLanguage = LocalAppLanguage.current
    val category = state.category ?: return
    ScreenScaffold(category.title[uiLanguage], onBack = onBack) {
        Column(Modifier.padding(horizontal = 20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Text(category.emoji, fontSize = 96.sp) }
            ScriptText(category.description[uiLanguage], style = MaterialTheme.typography.titleMedium)

            InfoCard {
                ScriptText(stringResource(R.string.config_questions), style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SessionSize.entries.forEach { s ->
                        FilterChip(selected = state.size == s, onClick = { viewModel.setSize(s) }, label = { Text("${s.count}", style = MaterialTheme.typography.titleLarge) }, modifier = Modifier.testTag("size_${s.count}"))
                    }
                }
                ScriptText(stringResource(R.string.config_difficulty), style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Difficulty.entries.forEach { d ->
                        FilterChip(selected = state.difficulty == d, onClick = { viewModel.setDifficulty(d) }, label = { ScriptText(stringResource(difficultyLabel(d))) })
                    }
                }
            }

            if (category.isNumberGenerator) {
                InfoCard {
                    ScriptText(stringResource(R.string.config_range), style = MaterialTheme.typography.titleMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberRange.PRESETS.forEach { r ->
                            FilterChip(
                                selected = state.rangeMin == r.min && state.rangeMax == r.max,
                                onClick = { viewModel.setPreset(r) },
                                label = { Text("${r.min}–${r.max}", style = MaterialTheme.typography.titleMedium) },
                                modifier = Modifier.testTag("range_${r.max}"),
                            )
                        }
                    }
                    ScriptText(stringResource(R.string.config_custom_range), style = MaterialTheme.typography.bodyMedium)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Stepper(state.rangeMin, onMinus = { viewModel.adjustMin(-1) }, onPlus = { viewModel.adjustMin(1) })
                        Text("–", style = MaterialTheme.typography.titleLarge)
                        Stepper(state.rangeMax, onMinus = { viewModel.adjustMax(-1) }, onPlus = { viewModel.adjustMax(1) })
                    }
                }
            }

            if (category.fixedLanguage == null) {
                InfoCard {
                    ScriptText(stringResource(R.string.config_language), style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        FilterChip(selected = state.language == AppLanguage.EN, onClick = { viewModel.setLanguage(AppLanguage.EN) }, label = { ScriptText("English") })
                        FilterChip(selected = state.language == AppLanguage.UR, onClick = { viewModel.setLanguage(AppLanguage.UR) }, label = { ScriptText("اردو") })
                    }
                }
            }

            InfoCard {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilterChip(selected = state.mode == SessionMode.PRACTICE, onClick = { viewModel.setMode(SessionMode.PRACTICE) }, label = { ScriptText(stringResource(R.string.config_practice)) })
                    FilterChip(
                        selected = state.mode == SessionMode.REVISION,
                        enabled = state.revisionCount > 0,
                        onClick = { viewModel.setMode(SessionMode.REVISION) },
                        label = { ScriptText(stringResource(R.string.config_revision, state.revisionCount)) },
                        modifier = Modifier.testTag("mode_revision"),
                    )
                }
                ScriptText(
                    stringResource(if (state.voiceAvailable) R.string.config_voice_on else R.string.config_voice_off),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            BigButton(
                stringResource(R.string.action_start),
                onClick = { viewModel.buildRoute()?.let(onStart) },
                icon = Icons.Rounded.PlayArrow,
                enabled = state.rangeValid,
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp).testTag("config_start"),
            )
        }
    }
}

@Composable
private fun Stepper(value: Int, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = onMinus, modifier = Modifier.size(48.dp)) { Icon(Icons.Rounded.Remove, contentDescription = "-") }
        Text("$value", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 10.dp))
        FilledTonalIconButton(onClick = onPlus, modifier = Modifier.size(48.dp)) { Icon(Icons.Rounded.Add, contentDescription = "+") }
    }
}

fun difficultyLabel(d: Difficulty): Int = when (d) {
    Difficulty.EASY -> R.string.difficulty_easy
    Difficulty.MEDIUM -> R.string.difficulty_medium
    Difficulty.HARD -> R.string.difficulty_hard
}
