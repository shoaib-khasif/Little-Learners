package com.bsg.littlelearners.feature.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bsg.littlelearners.R
import com.bsg.littlelearners.core.designsystem.components.BigButton
import com.bsg.littlelearners.core.designsystem.components.InfoCard
import com.bsg.littlelearners.core.designsystem.components.OwlMascot
import com.bsg.littlelearners.core.designsystem.components.OwlSays
import com.bsg.littlelearners.core.designsystem.components.ScriptText
import com.bsg.littlelearners.domain.engine.OwlMood
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.repository.ContentRepository
import com.bsg.littlelearners.domain.repository.ProfileRepository
import com.bsg.littlelearners.domain.repository.SettingsRepository
import com.bsg.littlelearners.feature.languages.LanguageCards
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

// ============================================================================ Splash

enum class StartDestination { ONBOARDING, CREATE_FIRST_PROFILE, PROFILE_SELECTION }

sealed interface SplashState {
    data object Loading : SplashState
    data class Ready(val destination: StartDestination) : SplashState
    data class Failed(val message: String) : SplashState
}

@HiltViewModel
class SplashViewModel @Inject constructor(
    private val contentRepository: ContentRepository,
    private val settingsRepository: SettingsRepository,
    private val profileRepository: ProfileRepository,
) : ViewModel() {
    private val _state = MutableStateFlow<SplashState>(SplashState.Loading)
    val state: StateFlow<SplashState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            _state.value = runCatching {
                contentRepository.ensureContentSeeded()
                val onboarded = settingsRepository.observeOnboardingComplete().first()
                val profiles = profileRepository.observeProfiles().first()
                SplashState.Ready(
                    when {
                        !onboarded -> StartDestination.ONBOARDING
                        profiles.isEmpty() -> StartDestination.CREATE_FIRST_PROFILE
                        else -> StartDestination.PROFILE_SELECTION
                    }
                )
            }.getOrElse { SplashState.Failed(it.message ?: it.javaClass.simpleName) }
        }
    }
}

@Composable
fun SplashScreen(viewModel: SplashViewModel, onReady: (StartDestination) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state) {
        (state as? SplashState.Ready)?.let {
            kotlinx.coroutines.delay(700) // let the owl say hello
            onReady(it.destination)
        }
    }
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        OwlMascot(OwlMood.HAPPY, size = 180.dp)
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.displaySmall)
        ScriptText("سیکھیں، کھیلیں، بولیں", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))
        when (val s = state) {
            is SplashState.Failed -> ScriptText(stringResource(R.string.splash_failed, s.message), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            else -> CircularProgressIndicator()
        }
    }
}

// ============================================================================ Parent onboarding

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    val language = settingsRepository.observeAppLanguage()
    val parentSettings = settingsRepository.observeParentSettings()

    fun setLanguage(language: AppLanguage) = viewModelScope.launch { settingsRepository.setAppLanguage(language) }

    fun setDailyLimit(minutes: Int) = viewModelScope.launch {
        settingsRepository.updateParentSettings { it.copy(dailyLimitMinutes = minutes) }
    }

    fun complete(onDone: () -> Unit) = viewModelScope.launch {
        settingsRepository.setOnboardingComplete(true)
        onDone()
    }
}

@Composable
fun OnboardingScreen(viewModel: OnboardingViewModel, onFinished: () -> Unit) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val language by viewModel.language.collectAsStateWithLifecycle(AppLanguage.EN)
    val settings by viewModel.parentSettings.collectAsStateWithLifecycle(null)

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(20.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("${page + 1} / 4", style = MaterialTheme.typography.labelLarge)
        when (page) {
            0 -> {
                OwlMascot(OwlMood.HAPPY, size = 160.dp)
                ScriptText(stringResource(R.string.onboarding_welcome_title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                ScriptText(stringResource(R.string.onboarding_welcome_body), textAlign = TextAlign.Center)
                ScriptText(stringResource(R.string.onboarding_for_parents), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            }
            1 -> {
                OwlSays(stringResource(R.string.onboarding_privacy_title), OwlMood.HAPPY)
                InfoCard {
                    listOf(
                        R.string.privacy_point_offline, R.string.privacy_point_no_account, R.string.privacy_point_mic,
                        R.string.privacy_point_no_audio_saved, R.string.privacy_point_no_ads, R.string.privacy_point_local_data,
                    ).forEach { ScriptText("• " + stringResource(it), style = MaterialTheme.typography.bodyLarge) }
                }
            }
            2 -> {
                OwlSays(stringResource(R.string.onboarding_language_title), OwlMood.THINKING)
                LanguageCards(selected = language, onSelect = viewModel::setLanguage)
            }
            else -> {
                OwlSays(stringResource(R.string.onboarding_limit_title), OwlMood.SLEEPY)
                ScriptText(stringResource(R.string.onboarding_limit_body), textAlign = TextAlign.Center)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(15, 30, 45, 60, 0).forEach { minutes ->
                        FilterChip(
                            selected = settings?.dailyLimitMinutes == minutes,
                            onClick = { viewModel.setDailyLimit(minutes) },
                            label = { ScriptText(if (minutes == 0) stringResource(R.string.settings_no_limit) else stringResource(R.string.minutes_short, minutes)) },
                        )
                    }
                }
                ScriptText(stringResource(R.string.onboarding_gate_body), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
            }
        }
        Spacer(Modifier.height(8.dp))
        BigButton(
            text = stringResource(if (page < 3) R.string.action_continue else R.string.onboarding_add_child),
            onClick = { if (page < 3) page++ else viewModel.complete(onFinished) },
            icon = Icons.AutoMirrored.Rounded.ArrowForward,
            modifier = Modifier.fillMaxWidth().testTag("onboarding_next"),
        )
    }
}
