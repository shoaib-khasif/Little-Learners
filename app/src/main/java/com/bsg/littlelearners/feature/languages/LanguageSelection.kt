package com.bsg.littlelearners.feature.languages

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import com.bsg.littlelearners.core.designsystem.components.OwlSays
import com.bsg.littlelearners.core.designsystem.components.ScreenScaffold
import com.bsg.littlelearners.core.designsystem.components.ScriptText
import com.bsg.littlelearners.domain.engine.OwlMood
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.repository.ProfileRepository
import com.bsg.littlelearners.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LanguageViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val profileRepository: ProfileRepository,
) : ViewModel() {
    val language = settingsRepository.observeAppLanguage()

    /** Changes the UI language and the active child's learning language – entirely offline. */
    fun select(language: AppLanguage, onDone: () -> Unit) = viewModelScope.launch {
        settingsRepository.setAppLanguage(language)
        profileRepository.observeActiveProfile().first()?.let { profileRepository.updateProfile(it.copy(preferredLanguage = language)) }
        onDone()
    }
}

@Composable
fun LanguageSelectionScreen(viewModel: LanguageViewModel, onBack: () -> Unit) {
    val language by viewModel.language.collectAsStateWithLifecycle(AppLanguage.EN)
    ScreenScaffold(stringResource(R.string.language_title), onBack = onBack) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            OwlSays(stringResource(R.string.language_prompt), OwlMood.HAPPY)
            LanguageCards(language) { viewModel.select(it, onBack) }
        }
    }
}

@Composable
fun LanguageCards(selected: AppLanguage, onSelect: (AppLanguage) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        LanguageCard("🇬🇧", "English", "Learn in English", selected == AppLanguage.EN, Modifier.testTag("language_en")) { onSelect(AppLanguage.EN) }
        LanguageCard("🇵🇰", "اردو", "اردو میں سیکھیں", selected == AppLanguage.UR, Modifier.testTag("language_ur")) { onSelect(AppLanguage.UR) }
    }
}

@Composable
private fun LanguageCard(flag: String, name: String, subtitle: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth().heightIn(min = 96.dp).clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        border = if (selected) BorderStroke(4.dp, MaterialTheme.colorScheme.primary) else null,
        colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(3.dp),
    ) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(flag, fontSize = 44.sp)
            Column(Modifier.weight(1f)) {
                ScriptText(name, style = MaterialTheme.typography.headlineSmall)
                ScriptText(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}
