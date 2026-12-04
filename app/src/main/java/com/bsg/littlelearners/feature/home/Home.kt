package com.bsg.littlelearners.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bsg.littlelearners.R
import com.bsg.littlelearners.core.designsystem.components.BigButton
import com.bsg.littlelearners.core.designsystem.components.OwlMascot
import com.bsg.littlelearners.core.designsystem.components.OwlSays
import com.bsg.littlelearners.core.designsystem.components.ParentalGateDialog
import com.bsg.littlelearners.core.designsystem.components.ProgressRing
import com.bsg.littlelearners.core.designsystem.components.ScreenScaffold
import com.bsg.littlelearners.core.designsystem.components.ScriptText
import com.bsg.littlelearners.core.designsystem.components.SecondaryButton
import com.bsg.littlelearners.core.designsystem.components.SectionTitle
import com.bsg.littlelearners.core.designsystem.components.StarBadge
import com.bsg.littlelearners.core.designsystem.theme.LocalAppLanguage
import com.bsg.littlelearners.core.designsystem.theme.colorFromHex
import com.bsg.littlelearners.domain.engine.OwlMood
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.Category
import com.bsg.littlelearners.domain.model.CategoryGroup
import com.bsg.littlelearners.domain.model.ChildProfile
import com.bsg.littlelearners.domain.repository.ContentRepository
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

data class CategoryCardUi(val category: Category, val mastery: Float, val stars: Int)

data class HomeUiState(
    val loading: Boolean = true,
    val profile: ChildProfile? = null,
    val groups: List<Pair<CategoryGroup, List<CategoryCardUi>>> = emptyList(),
    val totalStars: Int = 0,
    val minutesToday: Int = 0,
    val dailyLimitMinutes: Int = 0,
    val breakTime: Boolean = false,
) {
    val allCards: List<CategoryCardUi> get() = groups.flatMap { it.second }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    contentRepository: ContentRepository,
    profileRepository: ProfileRepository,
    progressRepository: ProgressRepository,
    settingsRepository: SettingsRepository,
) : ViewModel() {

    /** Extra minutes a parent granted today through the parental gate (in-memory, resets on restart). */
    private val extraMinutes = MutableStateFlow(0)

    val state: StateFlow<HomeUiState> = profileRepository.observeActiveProfile().flatMapLatest { profile ->
        if (profile == null) flowOf(HomeUiState(loading = false))
        else combine(
            contentRepository.observeCategories(),
            progressRepository.observeCategoryProgress(profile.id),
            progressRepository.observeTotalStars(profile.id),
            progressRepository.observeTodayLearningMillis(profile.id),
            combine(settingsRepository.observeParentSettings(), extraMinutes) { s, extra -> s to extra },
        ) { categories, progress, stars, millis, (settings, extra) ->
            val minutes = (millis / 60_000L).toInt()
            HomeUiState(
                loading = false,
                profile = profile,
                groups = categories
                    .map { CategoryCardUi(it, progress[it.id]?.mastery ?: 0f, progress[it.id]?.stars ?: 0) }
                    .groupBy { it.category.group }
                    .toList()
                    .sortedBy { it.first.order },
                totalStars = stars,
                minutesToday = minutes,
                dailyLimitMinutes = settings.dailyLimitMinutes,
                breakTime = settings.hasDailyLimit && minutes >= settings.dailyLimitMinutes + extra,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun grantExtraTime() {
        extraMinutes.value += EXTRA_MINUTES
    }

    companion object {
        const val EXTRA_MINUTES = 15
    }
}

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onCategory: (String) -> Unit,
    onAllCategories: () -> Unit,
    onSurpriseMix: () -> Unit,
    onRewards: () -> Unit,
    onLanguage: () -> Unit,
    onSwitchChild: () -> Unit,
    onParentArea: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val language = LocalAppLanguage.current
    var gateFor by remember { mutableStateOf<String?>(null) }

    if (state.breakTime) {
        BreakTime(onParentUnlock = { gateFor = "time" })
    } else {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().testTag("home"),
            contentPadding = PaddingValues(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f).clip(CircleShape).clickable(onClick = onSwitchChild).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        state.profile?.let { Avatar(it.avatar, 52) }
                        Spacer(Modifier.width(8.dp))
                        ScriptText(state.profile?.name.orEmpty(), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    }
                    StarBadge(state.totalStars, Modifier.clickable(onClick = onRewards).testTag("home_stars"))
                    IconButton(onClick = onLanguage, modifier = Modifier.size(56.dp).testTag("home_language")) {
                        Icon(Icons.Rounded.Language, contentDescription = stringResource(R.string.language_title), modifier = Modifier.size(30.dp))
                    }
                    IconButton(onClick = { gateFor = "parent" }, modifier = Modifier.size(56.dp).testTag("home_parent")) {
                        Icon(Icons.Rounded.Lock, contentDescription = stringResource(R.string.parent_area), modifier = Modifier.size(28.dp))
                    }
                }
            }
            item {
                OwlSays(
                    stringResource(R.string.home_greeting, state.profile?.name.orEmpty()),
                    OwlMood.HAPPY,
                    Modifier.padding(horizontal = 16.dp),
                )
            }
            item {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BigButton(stringResource(R.string.home_surprise), onSurpriseMix, icon = Icons.Rounded.AutoAwesome, modifier = Modifier.weight(1f).testTag("home_mix"))
                    SecondaryButton(stringResource(R.string.home_all), onAllCategories, icon = Icons.Rounded.GridView, modifier = Modifier.weight(1f).testTag("home_all"))
                }
            }
            state.groups.forEach { (group, cards) ->
                item(key = group.name) {
                    SectionTitle(group.title[language], Modifier.padding(horizontal = 16.dp))
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(cards, key = { it.category.id }) { card -> CategoryCard(card, language, onCategory, Modifier.width(170.dp)) }
                    }
                }
            }
        }
    }

    gateFor?.let { target ->
        ParentalGateDialog(onDismiss = { gateFor = null }, onPassed = {
            gateFor = null
            if (target == "time") viewModel.grantExtraTime() else onParentArea()
        })
    }
}

@Composable
fun CategoryCard(card: CategoryCardUi, language: AppLanguage, onStart: (String) -> Unit, modifier: Modifier = Modifier) {
    val color = colorFromHex(card.category.colorHex)
    Card(
        modifier = modifier
            .clickable { onStart(card.category.id) }
            .semantics { contentDescription = card.category.title[language] }
            .testTag("category_${card.category.id}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.18f)),
        elevation = CardDefaults.cardElevation(3.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(96.dp)) {
                ProgressRing(card.mastery, color, Modifier.size(96.dp), stroke = 7.dp)
                Box(Modifier.size(76.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                    Text(card.category.emoji, fontSize = 44.sp)
                }
            }
            ScriptText(card.category.title[language], style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, maxLines = 2, modifier = Modifier.heightIn(min = 52.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${(card.mastery * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                FilledIconButton(
                    onClick = { onStart(card.category.id) },
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = color),
                    modifier = Modifier.size(48.dp),
                ) { Icon(Icons.Rounded.PlayArrow, contentDescription = stringResource(R.string.action_start), tint = Color.White) }
            }
        }
    }
}

@Composable
private fun BreakTime(onParentUnlock: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp).testTag("break_time"), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        OwlMascot(OwlMood.SLEEPY, size = 180.dp)
        Spacer(Modifier.height(16.dp))
        ScriptText(stringResource(R.string.break_title), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        ScriptText(stringResource(R.string.break_body), textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) {
            SecondaryButton(stringResource(R.string.break_parent_unlock, HomeViewModel.EXTRA_MINUTES), onParentUnlock, icon = Icons.Rounded.Lock)
        }
    }
}

// ============================================================================ all categories

@Composable
fun CategoryListingScreen(viewModel: HomeViewModel, onBack: () -> Unit, onCategory: (String) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val language = LocalAppLanguage.current
    var filter by remember { mutableStateOf<CategoryGroup?>(null) }
    ScreenScaffold(stringResource(R.string.categories_title), onBack = onBack) {
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip(selected = filter == null, onClick = { filter = null }, label = { ScriptText(stringResource(R.string.categories_all, state.allCards.size)) }) }
            items(CategoryGroup.entries) { g ->
                FilterChip(selected = filter == g, onClick = { filter = g }, label = { ScriptText(g.title[language]) })
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.testTag("category_grid"),
        ) {
            items(state.allCards.filter { filter == null || it.category.group == filter }, key = { it.category.id }) { card ->
                CategoryCard(card, language, onCategory)
            }
        }
    }
}
