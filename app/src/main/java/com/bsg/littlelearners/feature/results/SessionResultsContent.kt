package com.bsg.littlelearners.feature.results

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bsg.littlelearners.R
import com.bsg.littlelearners.core.designsystem.components.BigButton
import com.bsg.littlelearners.core.designsystem.components.ChildProgressBar
import com.bsg.littlelearners.core.designsystem.components.Confetti
import com.bsg.littlelearners.core.designsystem.components.InfoCard
import com.bsg.littlelearners.core.designsystem.components.OwlMascot
import com.bsg.littlelearners.core.designsystem.components.ScriptText
import com.bsg.littlelearners.core.designsystem.components.SecondaryButton
import com.bsg.littlelearners.core.designsystem.components.StarRow
import com.bsg.littlelearners.core.designsystem.theme.LocalAppLanguage
import com.bsg.littlelearners.domain.engine.OwlMood
import com.bsg.littlelearners.feature.learning.SessionResultsUi

/** Session results: attempted, correct, tries, stars, category progress, encouragement, new rewards. */
@Composable
fun SessionResultsContent(
    categoryTitle: String,
    results: SessionResultsUi,
    accent: Color,
    onPlayAgain: () -> Unit,
    onHome: () -> Unit,
) {
    val language = LocalAppLanguage.current
    Box(Modifier.fillMaxSize().testTag("session_results")) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().navigationBarsPadding().padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            OwlMascot(OwlMood.CELEBRATING, size = 140.dp)
            ScriptText(stringResource(R.string.results_title), style = MaterialTheme.typography.headlineLarge)
            ScriptText(categoryTitle, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            StarRow(results.stars, starSize = 64.dp, animate = true)
            ScriptText(results.message, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)

            InfoCard {
                StatRow(stringResource(R.string.results_attempted), "${results.attempted} / ${results.total}")
                StatRow(stringResource(R.string.results_correct), results.correct.toString())
                StatRow(stringResource(R.string.results_retries), results.retries.toString())
                StatRow(stringResource(R.string.results_stars), "+${results.stars} ⭐  (${results.totalStars})")
                results.categoryMastery?.let { mastery ->
                    ScriptText(stringResource(R.string.results_progress), style = MaterialTheme.typography.titleMedium)
                    ChildProgressBar(mastery, color = accent)
                    Text("${(mastery * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
                }
            }

            if (results.newAchievements.isNotEmpty()) {
                InfoCard(color = MaterialTheme.colorScheme.tertiaryContainer) {
                    ScriptText(stringResource(R.string.results_new_rewards), style = MaterialTheme.typography.titleLarge)
                    results.newAchievements.forEach { a ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(a.emoji, fontSize = 34.sp)
                            Spacer(Modifier.padding(6.dp))
                            ScriptText(a.title[language], style = MaterialTheme.typography.titleMedium)
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            BigButton(stringResource(R.string.results_play_again), onPlayAgain, icon = Icons.Rounded.Replay, modifier = Modifier.fillMaxWidth().testTag("results_play_again"))
            SecondaryButton(stringResource(R.string.action_home), onHome, icon = Icons.Rounded.Home, modifier = Modifier.fillMaxWidth().testTag("results_home"))
        }
        if (results.stars >= 2) Confetti(durationMs = 2600)
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        ScriptText(label, style = MaterialTheme.typography.titleMedium)
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}
