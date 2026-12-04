package com.bsg.littlelearners.feature.rewards

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bsg.littlelearners.R
import com.bsg.littlelearners.core.designsystem.components.ChildProgressBar
import com.bsg.littlelearners.core.designsystem.components.OwlSays
import com.bsg.littlelearners.core.designsystem.components.ScreenScaffold
import com.bsg.littlelearners.core.designsystem.components.ScriptText
import com.bsg.littlelearners.core.designsystem.components.SectionTitle
import com.bsg.littlelearners.core.designsystem.components.StarBadge
import com.bsg.littlelearners.core.designsystem.theme.LocalAppLanguage
import com.bsg.littlelearners.domain.engine.AchievementDef
import com.bsg.littlelearners.domain.engine.AchievementType
import com.bsg.littlelearners.domain.engine.OwlMood
import com.bsg.littlelearners.domain.repository.ProfileRepository
import com.bsg.littlelearners.domain.repository.ProgressRepository
import com.bsg.littlelearners.domain.repository.RewardsState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class RewardsViewModel @Inject constructor(
    profileRepository: ProfileRepository,
    progressRepository: ProgressRepository,
) : ViewModel() {
    val state: StateFlow<RewardsState?> = profileRepository.observeActiveProfile()
        .flatMapLatest { p -> if (p == null) flowOf(null) else progressRepository.observeRewards(p.id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

/** Stars, milestones, stickers, badges and category trophies. No leaderboards, nothing can be lost. */
@Composable
fun RewardsScreen(viewModel: RewardsViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val language = LocalAppLanguage.current
    val rewards = state ?: return
    val nextMilestone = rewards.definitions.filter { it.type == AchievementType.MILESTONE && it.id !in rewards.unlocked }.minByOrNull { it.threshold }

    ScreenScaffold(stringResource(R.string.rewards_title), onBack = onBack) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(104.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.testTag("rewards_grid"),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OwlSays(stringResource(R.string.rewards_owl, rewards.unlocked.size), OwlMood.CELEBRATING)
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { StarBadge(rewards.totalStars) }
                    nextMilestone?.let { m ->
                        ScriptText(stringResource(R.string.rewards_next_milestone, m.threshold), style = MaterialTheme.typography.titleMedium)
                        ChildProgressBar(rewards.totalStars.toFloat() / m.threshold)
                    }
                }
            }
            section(R.string.rewards_stickers, rewards, AchievementType.STICKER, language)
            section(R.string.rewards_badges, rewards, AchievementType.BADGE, language)
            section(R.string.rewards_trophies, rewards, AchievementType.TROPHY, language)
            section(R.string.rewards_milestones, rewards, AchievementType.MILESTONE, language)
        }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.section(
    titleRes: Int,
    rewards: RewardsState,
    type: AchievementType,
    language: com.bsg.littlelearners.domain.model.AppLanguage,
) {
    item(span = { GridItemSpan(maxLineSpan) }) { SectionTitle(stringResource(titleRes)) }
    items(rewards.definitions.filter { it.type == type }, key = { it.id }) { def ->
        RewardTile(def, unlocked = def.id in rewards.unlocked, language = language)
    }
}

@Composable
private fun RewardTile(def: AchievementDef, unlocked: Boolean, language: com.bsg.littlelearners.domain.model.AppLanguage) {
    Card(
        modifier = Modifier.heightIn(min = 120.dp).testTag("reward_${def.id}"),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = if (unlocked) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(Modifier.fillMaxWidth().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (unlocked) def.emoji else "❔", fontSize = 40.sp, modifier = Modifier.alpha(if (unlocked) 1f else 0.5f))
            ScriptText(def.title[language], style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center, maxLines = 2)
            if (!unlocked) ScriptText(def.description[language], style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
