package com.bsg.littlelearners.feature.parent

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bsg.littlelearners.R
import com.bsg.littlelearners.core.audio.AudioPlayer
import com.bsg.littlelearners.core.common.IoDispatcher
import com.bsg.littlelearners.core.designsystem.components.BigButton
import com.bsg.littlelearners.core.designsystem.components.InfoCard
import com.bsg.littlelearners.core.designsystem.components.ScreenScaffold
import com.bsg.littlelearners.core.designsystem.components.ScriptText
import com.bsg.littlelearners.core.designsystem.components.SecondaryButton
import com.bsg.littlelearners.core.designsystem.components.SectionTitle
import com.bsg.littlelearners.core.designsystem.theme.LocalAppLanguage
import com.bsg.littlelearners.core.speech.SpeechCapability
import com.bsg.littlelearners.core.speech.SpeechRecognitionManager
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.Difficulty
import com.bsg.littlelearners.domain.model.ParentSettings
import com.bsg.littlelearners.domain.model.SessionSize
import com.bsg.littlelearners.domain.repository.AttemptDetail
import com.bsg.littlelearners.domain.repository.ContentRepository
import com.bsg.littlelearners.domain.repository.DataManagementRepository
import com.bsg.littlelearners.domain.repository.LicenseInfo
import com.bsg.littlelearners.domain.repository.ProgressRepository
import com.bsg.littlelearners.domain.repository.SessionHistoryItem
import com.bsg.littlelearners.domain.repository.SettingsRepository
import com.bsg.littlelearners.feature.categories.difficultyLabel
import com.bsg.littlelearners.feature.profiles.ConfirmDialog
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject

// ============================================================================ learning history

@HiltViewModel
class LearningHistoryViewModel @Inject constructor(
    private val progressRepository: ProgressRepository,
    contentRepository: ContentRepository,
) : ViewModel() {
    val categories = contentRepository.observeCategories()
    private val _details = MutableStateFlow<Map<Long, List<AttemptDetail>>>(emptyMap())
    val details: StateFlow<Map<Long, List<AttemptDetail>>> = _details.asStateFlow()

    fun history(profileId: Long) = progressRepository.observeHistory(profileId)

    fun toggle(sessionId: Long) = viewModelScope.launch {
        if (sessionId in _details.value) _details.update { it - sessionId }
        else _details.update { it + (sessionId to progressRepository.sessionDetail(sessionId)) }
    }
}

@Composable
fun LearningHistoryScreen(viewModel: LearningHistoryViewModel, profileId: Long, onBack: () -> Unit) {
    val historyFlow = remember(profileId) { viewModel.history(profileId) }
    val history by historyFlow.collectAsStateWithLifecycle(emptyList())
    val categories by viewModel.categories.collectAsStateWithLifecycle(emptyList())
    val details by viewModel.details.collectAsStateWithLifecycle()
    val language = LocalAppLanguage.current
    val format = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    ScreenScaffold(stringResource(R.string.history_title), onBack = onBack) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.testTag("history_list")) {
            if (history.isEmpty()) item { ScriptText(stringResource(R.string.parent_no_data)) }
            items(history, key = { it.id }) { s: SessionHistoryItem ->
                val category = categories.firstOrNull { it.id == s.categoryId }
                InfoCard(Modifier.clickable { viewModel.toggle(s.id) }) {
                    ScriptText(
                        "${category?.emoji ?: "✨"}  ${category?.title?.get(language) ?: stringResource(R.string.home_surprise)}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(format.format(Date(s.startTime)), style = MaterialTheme.typography.bodySmall)
                    Text(
                        stringResource(
                            R.string.history_line, s.correct, s.questionCount, s.retries, s.unclear, s.stars,
                            ((s.endTime - s.startTime) / 60_000).toInt(), if (s.language == AppLanguage.UR) "UR" else "EN",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    details[s.id]?.forEach { a ->
                        ScriptText(
                            "${resultIcon(a.result)} ${a.expected}  ←  ${a.answer.ifBlank { "…" }}  (${if (a.inputMode.name == "VOICE") "🎤" else "👆"})",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

private fun resultIcon(result: String) = when (result) {
    "CORRECT" -> "✅"
    "RETRY" -> "🔁"
    else -> "❓"
}

// ============================================================================ parent settings

data class SpeechStatus(val recognition: List<SpeechCapability>, val tts: Map<AppLanguage, Boolean>)

@HiltViewModel
class ParentSettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val speech: SpeechRecognitionManager,
    private val audio: AudioPlayer,
) : ViewModel() {
    val settings: StateFlow<ParentSettings?> = settingsRepository.observeParentSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val appLanguage = settingsRepository.observeAppLanguage()

    private val _speechStatus = MutableStateFlow<SpeechStatus?>(null)
    val speechStatus: StateFlow<SpeechStatus?> = _speechStatus.asStateFlow()

    fun refreshSpeechStatus() = viewModelScope.launch {
        _speechStatus.value = SpeechStatus(
            recognition = AppLanguage.entries.map { speech.capability(it) },
            tts = AppLanguage.entries.associateWith { audio.canSpeak(it) },
        )
    }

    fun update(transform: (ParentSettings) -> ParentSettings) = viewModelScope.launch { settingsRepository.updateParentSettings(transform) }
    fun setAppLanguage(language: AppLanguage) = viewModelScope.launch { settingsRepository.setAppLanguage(language) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ParentSettingsScreen(viewModel: ParentSettingsViewModel, onBack: () -> Unit) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val status by viewModel.speechStatus.collectAsStateWithLifecycle()
    val appLanguage by viewModel.appLanguage.collectAsStateWithLifecycle(AppLanguage.EN)
    val context = LocalContext.current
    LaunchedEffect(Unit) { viewModel.refreshSpeechStatus() }
    val s = settings ?: return
    ScreenScaffold(stringResource(R.string.settings_title), onBack = onBack) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("parent_settings")) {
            item {
                InfoCard {
                    SectionTitle(stringResource(R.string.settings_time_limit))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 15, 30, 45, 60, 90).forEach { m ->
                            FilterChip(
                                selected = s.dailyLimitMinutes == m,
                                onClick = { viewModel.update { it.copy(dailyLimitMinutes = m) } },
                                label = { ScriptText(if (m == 0) stringResource(R.string.settings_no_limit) else stringResource(R.string.minutes_short, m)) },
                                modifier = Modifier.testTag("limit_$m"),
                            )
                        }
                    }
                }
            }
            item {
                InfoCard {
                    SectionTitle(stringResource(R.string.settings_audio))
                    SwitchRow(stringResource(R.string.settings_sound_effects), s.soundEffectsEnabled) { v -> viewModel.update { it.copy(soundEffectsEnabled = v) } }
                    SwitchRow(stringResource(R.string.settings_voice_prompts), s.voicePromptsEnabled) { v -> viewModel.update { it.copy(voicePromptsEnabled = v) } }
                    SwitchRow(stringResource(R.string.settings_voice_input), s.voiceInputEnabled, Modifier.testTag("switch_voice_input")) { v -> viewModel.update { it.copy(voiceInputEnabled = v) } }
                }
            }
            item {
                InfoCard {
                    SectionTitle(stringResource(R.string.settings_learning_defaults))
                    ScriptText(stringResource(R.string.config_questions))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SessionSize.entries.forEach { size ->
                            FilterChip(selected = s.defaultSessionSize == size, onClick = { viewModel.update { it.copy(defaultSessionSize = size) } }, label = { Text("${size.count}") })
                        }
                    }
                    ScriptText(stringResource(R.string.config_difficulty))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Difficulty.entries.forEach { d ->
                            FilterChip(selected = s.defaultDifficulty == d, onClick = { viewModel.update { it.copy(defaultDifficulty = d) } }, label = { ScriptText(stringResource(difficultyLabel(d))) })
                        }
                    }
                }
            }
            item {
                InfoCard {
                    SectionTitle(stringResource(R.string.settings_language))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = appLanguage == AppLanguage.EN, onClick = { viewModel.setAppLanguage(AppLanguage.EN) }, label = { ScriptText("English") })
                        FilterChip(selected = appLanguage == AppLanguage.UR, onClick = { viewModel.setAppLanguage(AppLanguage.UR) }, label = { ScriptText("اردو") })
                    }
                }
            }
            item {
                InfoCard {
                    SectionTitle(stringResource(R.string.settings_speech_status))
                    status?.let { st ->
                        st.recognition.forEach { c ->
                            val lang = if (c.language == AppLanguage.UR) "اردو" else "English"
                            ScriptText(
                                if (c.available) stringResource(R.string.settings_speech_available, lang, c.engineName.orEmpty())
                                else stringResource(R.string.settings_speech_unavailable, lang),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        st.tts.forEach { (l, ok) ->
                            val lang = if (l == AppLanguage.UR) "اردو" else "English"
                            ScriptText(stringResource(if (ok) R.string.settings_tts_available else R.string.settings_tts_unavailable, lang), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    ScriptText(stringResource(R.string.settings_speech_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    // Parent area only: the child-mode UI never links out of the app.
                    SecondaryButton(stringResource(R.string.settings_open_permissions), onClick = { openAppSettings(context) }, icon = Icons.Rounded.Mic)
                }
            }
        }
    }
}

private fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ScriptText(label, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

// ============================================================================ privacy & data

@HiltViewModel
class PrivacyDataViewModel @Inject constructor(
    private val dataManagement: DataManagementRepository,
    private val contentRepository: ContentRepository,
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    private val _licenses = MutableStateFlow<List<LicenseInfo>>(emptyList())
    val licenses: StateFlow<List<LicenseInfo>> = _licenses.asStateFlow()
    private val _message = MutableStateFlow<Int?>(null)
    val message: StateFlow<Int?> = _message.asStateFlow()

    init {
        viewModelScope.launch { _licenses.value = contentRepository.getLicenses() }
    }

    /** Writes the export to a file the parent chose with the system file picker (local storage). */
    fun export(uri: Uri) = viewModelScope.launch {
        val ok = runCatching {
            val json = dataManagement.exportAllData()
            withContext(io) {
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) } ?: error("no stream")
            }
        }.isSuccess
        _message.value = if (ok) R.string.privacy_export_done else R.string.privacy_export_failed
    }

    fun deleteAll(onDone: () -> Unit) = viewModelScope.launch {
        dataManagement.deleteAllData()
        onDone()
    }
}

@Composable
fun PrivacyDataScreen(viewModel: PrivacyDataViewModel, onBack: () -> Unit, onAllDataDeleted: () -> Unit) {
    val licenses by viewModel.licenses.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var confirmDelete by remember { mutableStateOf(0) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(viewModel::export)
    }
    ScreenScaffold(stringResource(R.string.privacy_title), onBack = onBack) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("privacy_screen")) {
            item {
                InfoCard {
                    SectionTitle(stringResource(R.string.onboarding_privacy_title))
                    listOf(
                        R.string.privacy_point_offline, R.string.privacy_point_no_account, R.string.privacy_point_mic,
                        R.string.privacy_point_no_audio_saved, R.string.privacy_point_no_ads, R.string.privacy_point_local_data,
                    ).forEach { ScriptText("• " + stringResource(it)) }
                }
            }
            item {
                InfoCard {
                    SectionTitle(stringResource(R.string.privacy_backup))
                    ScriptText(stringResource(R.string.privacy_backup_body), style = MaterialTheme.typography.bodyMedium)
                    BigButton(stringResource(R.string.privacy_export), onClick = { exportLauncher.launch("little-learners-backup.json") }, icon = Icons.Rounded.Download, modifier = Modifier.fillMaxWidth())
                    message?.let { ScriptText(stringResource(it), color = MaterialTheme.colorScheme.tertiary) }
                }
            }
            item {
                InfoCard {
                    SectionTitle(stringResource(R.string.privacy_delete_section))
                    ScriptText(stringResource(R.string.privacy_delete_body), style = MaterialTheme.typography.bodyMedium)
                    BigButton(
                        stringResource(R.string.privacy_delete_all),
                        onClick = { confirmDelete = 1 },
                        icon = Icons.Rounded.DeleteForever,
                        containerColor = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth().testTag("privacy_delete_all"),
                    )
                }
            }
            item {
                InfoCard {
                    SectionTitle(stringResource(R.string.privacy_licenses))
                    licenses.forEach { l -> ScriptText("${l.attribution} — ${l.license}", style = MaterialTheme.typography.bodySmall) }
                }
            }
        }
    }
    when (confirmDelete) {
        1 -> ConfirmDialog(stringResource(R.string.privacy_delete_all), stringResource(R.string.privacy_delete_confirm1), onConfirm = { confirmDelete = 2 }, onDismiss = { confirmDelete = 0 })
        2 -> ConfirmDialog(stringResource(R.string.privacy_delete_all), stringResource(R.string.privacy_delete_confirm2), onConfirm = {
            confirmDelete = 0
            viewModel.deleteAll(onAllDataDeleted)
        }, onDismiss = { confirmDelete = 0 })
    }
}
