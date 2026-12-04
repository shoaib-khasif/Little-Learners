package com.bsg.littlelearners.feature.parent

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bsg.littlelearners.R
import com.bsg.littlelearners.core.designsystem.components.ChildProgressBar
import com.bsg.littlelearners.core.designsystem.components.InfoCard
import com.bsg.littlelearners.core.designsystem.components.ScreenScaffold
import com.bsg.littlelearners.core.designsystem.components.ScriptText
import com.bsg.littlelearners.core.designsystem.components.SectionTitle
import com.bsg.littlelearners.core.designsystem.theme.LocalAppLanguage
import com.bsg.littlelearners.core.designsystem.theme.colorFromHex
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.Category
import com.bsg.littlelearners.domain.model.ChildProfile
import com.bsg.littlelearners.domain.repository.CategoryProgress
import com.bsg.littlelearners.domain.repository.ContentRepository
import com.bsg.littlelearners.domain.repository.DashboardStats
import com.bsg.littlelearners.domain.repository.ProfileRepository
import com.bsg.littlelearners.domain.repository.ProgressRepository
import com.bsg.littlelearners.domain.repository.SettingsRepository
import com.bsg.littlelearners.feature.profiles.Avatar
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class ParentDashboardState(
    val profiles: List<ChildProfile> = emptyList(),
    val selected: ChildProfile? = null,
    val categories: Map<String, Category> = emptyMap(),
    val stats: DashboardStats? = null,
    val progress: Map<String, CategoryProgress> = emptyMap(),
    val minutesToday: Int = 0,
    val dailyLimit: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ParentDashboardViewModel @Inject constructor(
    profileRepository: ProfileRepository,
    private val progressRepository: ProgressRepository,
    contentRepository: ContentRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {
    private val selectedId = MutableStateFlow<Long?>(null)

    val state: StateFlow<ParentDashboardState> = combine(
        profileRepository.observeProfiles(),
        profileRepository.observeActiveProfile(),
        selectedId,
        contentRepository.observeCategories(),
        settingsRepository.observeParentSettings(),
    ) { profiles, active, selected, categories, settings ->
        val profile = profiles.firstOrNull { it.id == selected } ?: active ?: profiles.firstOrNull()
        Triple(profiles, profile, categories.associateBy { it.id }) to settings.dailyLimitMinutes
    }.flatMapLatest { (base, limit) ->
        val (profiles, profile, categories) = base
        if (profile == null) flowOf(ParentDashboardState(profiles = profiles, categories = categories, dailyLimit = limit))
        else combine(
            progressRepository.observeDashboard(profile.id),
            progressRepository.observeCategoryProgress(profile.id),
            progressRepository.observeTodayLearningMillis(profile.id),
        ) { stats, progress, millis ->
            ParentDashboardState(profiles, profile, categories, stats, progress, (millis / 60_000).toInt(), limit)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ParentDashboardState())

    fun select(profileId: Long) {
        selectedId.value = profileId
    }
}

@Composable
fun ParentDashboardScreen(
    viewModel: ParentDashboardViewModel,
    onBack: () -> Unit,
    onCategoryProgress: (Long) -> Unit,
    onHistory: (Long) -> Unit,
    onSettings: () -> Unit,
    onPrivacy: () -> Unit,
    onProfiles: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val language = LocalAppLanguage.current
    ScreenScaffold(stringResource(R.string.parent_dashboard_title), onBack = onBack) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("parent_dashboard")) {
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.profiles, key = { it.id }) { p ->
                        FilterChip(
                            selected = state.selected?.id == p.id,
                            onClick = { viewModel.select(p.id) },
                            leadingIcon = { Avatar(p.avatar, 28) },
                            label = { ScriptText(p.name) },
                        )
                    }
                }
            }
            val stats = state.stats
            val selected = state.selected
            if (selected == null || stats == null) {
                item { ScriptText(stringResource(R.string.parent_no_data)) }
            } else {
                item {
                    InfoCard {
                        SectionTitle(stringResource(R.string.parent_summary))
                        StatLine(stringResource(R.string.parent_attempted), stats.totalAttempts.toString())
                        StatLine(stringResource(R.string.parent_correct), stats.totalCorrect.toString())
                        StatLine(stringResource(R.string.parent_incorrect), stats.totalIncorrect.toString())
                        StatLine(stringResource(R.string.parent_unclear), stats.totalUnclear.toString())
                        val judged = stats.totalCorrect + stats.totalIncorrect
                        StatLine(stringResource(R.string.parent_accuracy), if (judged == 0) "–" else "${stats.totalCorrect * 100 / judged}%")
                        StatLine(
                            stringResource(R.string.parent_time_today),
                            if (state.dailyLimit > 0) stringResource(R.string.parent_time_of_limit, state.minutesToday, state.dailyLimit)
                            else stringResource(R.string.minutes_short, state.minutesToday),
                        )
                    }
                }
                item {
                    InfoCard {
                        SectionTitle(stringResource(R.string.parent_language_progress))
                        if (stats.languageStats.isEmpty()) ScriptText(stringResource(R.string.parent_no_data))
                        stats.languageStats.forEach { l ->
                            ScriptText(if (l.language == AppLanguage.UR) "اردو" else "English", style = MaterialTheme.typography.titleMedium)
                            ChildProgressBar(l.accuracy)
                            Text(stringResource(R.string.parent_correct_of, l.correct, l.attempts), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item {
                    InfoCard {
                        SectionTitle(stringResource(R.string.parent_category_accuracy))
                        if (stats.categoryStats.isEmpty()) ScriptText(stringResource(R.string.parent_no_data))
                        stats.categoryStats.sortedByDescending { it.attempts }.take(8).forEach { c ->
                            val category = state.categories[c.categoryId]
                            ScriptText("${category?.emoji.orEmpty()} ${category?.title?.get(language) ?: c.categoryId}", style = MaterialTheme.typography.titleSmall)
                            ChildProgressBar(c.accuracy, color = colorFromHex(category?.colorHex))
                            Text("${(c.accuracy * 100).toInt()}% · ${c.attempts}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                item {
                    InfoCard {
                        SectionTitle(stringResource(R.string.parent_frequently_missed))
                        if (stats.frequentlyMissed.isEmpty()) ScriptText(stringResource(R.string.parent_nothing_missed))
                        stats.frequentlyMissed.forEach { m ->
                            val category = state.categories[m.categoryId]
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                ScriptText("${category?.emoji.orEmpty()} ${m.answer}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Text("×${m.misses}", style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                }
                item { NavRow(Icons.Rounded.BarChart, stringResource(R.string.category_progress_title)) { onCategoryProgress(selected.id) } }
                item { NavRow(Icons.Rounded.History, stringResource(R.string.history_title)) { onHistory(selected.id) } }
            }
            item { NavRow(Icons.Rounded.People, stringResource(R.string.manage_profiles_title), onProfiles) }
            item { NavRow(Icons.Rounded.Settings, stringResource(R.string.settings_title), onSettings) }
            item { NavRow(Icons.Rounded.PrivacyTip, stringResource(R.string.privacy_title), onPrivacy) }
        }
    }
}

@Composable
internal fun StatLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ScriptText(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun NavRow(icon: ImageVector, text: String, onClick: () -> Unit) {
    InfoCard(Modifier.clickable(onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            ScriptText(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null)
        }
    }
}

// ============================================================================ category progress

@HiltViewModel
class CategoryProgressViewModel @Inject constructor(
    private val progressRepository: ProgressRepository,
    private val contentRepository: ContentRepository,
) : ViewModel() {
    fun state(profileId: Long) = combine(contentRepository.observeCategories(), progressRepository.observeCategoryProgress(profileId)) { c, p -> c to p }
}

@Composable
fun CategoryProgressScreen(viewModel: CategoryProgressViewModel, profileId: Long, onBack: () -> Unit) {
    val flow = androidx.compose.runtime.remember(profileId) { viewModel.state(profileId) }
    val data by flow.collectAsStateWithLifecycle(null)
    val language = LocalAppLanguage.current
    ScreenScaffold(stringResource(R.string.category_progress_title), onBack = onBack) {
        val (categories, progress) = data ?: return@ScreenScaffold
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(categories, key = { it.id }) { c ->
                val p = progress[c.id]
                InfoCard {
                    ScriptText("${c.emoji}  ${c.title[language]}", style = MaterialTheme.typography.titleMedium)
                    ChildProgressBar(p?.mastery ?: 0f, color = colorFromHex(c.colorHex))
                    Text(
                        if (p == null) stringResource(R.string.progress_not_started)
                        else stringResource(R.string.progress_line, p.masteredItems, p.totalItems, p.stars, p.sessionsCompleted, p.correctAnswers, p.questionsAttempted),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}
