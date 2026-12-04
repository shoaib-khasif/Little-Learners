package com.bsg.littlelearners.feature.profiles

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.bsg.littlelearners.R
import com.bsg.littlelearners.core.designsystem.components.BigButton
import com.bsg.littlelearners.core.designsystem.components.OwlSays
import com.bsg.littlelearners.core.designsystem.components.ParentalGateDialog
import com.bsg.littlelearners.core.designsystem.components.ScreenScaffold
import com.bsg.littlelearners.core.designsystem.components.ScriptText
import com.bsg.littlelearners.core.designsystem.theme.LLColors
import com.bsg.littlelearners.domain.engine.OwlMood
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.ChildProfile
import com.bsg.littlelearners.domain.repository.ProfileRepository
import com.bsg.littlelearners.domain.repository.SettingsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Avatar choices (Unicode ≤ 9 emoji so they render on Android 7+). */
val AVATARS = listOf("🦁", "🐼", "🐰", "🐯", "🐨", "🐸", "🐵", "🐧", "🐬", "🦊", "🐻", "🐱")

@HiltViewModel
class ProfilesViewModel @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    val profiles: StateFlow<List<ChildProfile>?> = profileRepository.observeProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun select(profile: ChildProfile, onDone: () -> Unit) = viewModelScope.launch {
        profileRepository.setActiveProfile(profile.id)
        settingsRepository.setAppLanguage(profile.preferredLanguage)
        onDone()
    }

    fun delete(profile: ChildProfile) = viewModelScope.launch { profileRepository.deleteProfile(profile.id) }
    fun resetProgress(profile: ChildProfile) = viewModelScope.launch { profileRepository.resetProgress(profile.id) }
}

// ============================================================================ selection (child mode)

@Composable
fun ProfileSelectionScreen(viewModel: ProfilesViewModel, onSelected: () -> Unit, onAddProfile: () -> Unit) {
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    var gate by remember { mutableStateOf(false) }
    ScreenScaffold(stringResource(R.string.profiles_title), onBack = null) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            OwlSays(stringResource(R.string.profiles_who), OwlMood.HAPPY)
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.weight(1f, fill = false),
            ) {
                items(profiles.orEmpty(), key = { it.id }) { profile ->
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { viewModel.select(profile, onSelected) }.testTag("profile_${profile.name}"),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(4.dp),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Avatar(profile.avatar, 88)
                            ScriptText(profile.name, style = MaterialTheme.typography.titleLarge, maxLines = 1)
                        }
                    }
                }
            }
            BigButton(stringResource(R.string.profiles_add), { gate = true }, icon = Icons.Rounded.Add, modifier = Modifier.fillMaxWidth().testTag("profiles_add"))
        }
    }
    if (gate) ParentalGateDialog(onDismiss = { gate = false }, onPassed = { gate = false; onAddProfile() })
}

@Composable
fun Avatar(emoji: String, sizeDp: Int) {
    Box(
        Modifier.size(sizeDp.dp).clip(CircleShape).background(LLColors.Sunshine.copy(alpha = 0.35f)),
        contentAlignment = Alignment.Center,
    ) { Text(emoji, fontSize = (sizeDp * 0.55f).sp) }
}

// ============================================================================ create / edit (parent)

@HiltViewModel
class ProfileEditViewModel @Inject constructor(
    private val profileRepository: ProfileRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {
    suspend fun load(id: Long): ChildProfile? = profileRepository.getProfile(id)

    fun save(existingId: Long?, name: String, avatar: String, age: Int, language: AppLanguage, onDone: () -> Unit) = viewModelScope.launch {
        if (existingId == null) {
            val id = profileRepository.createProfile(name, avatar, age, language)
            profileRepository.setActiveProfile(id)
            settingsRepository.setAppLanguage(language)
        } else {
            profileRepository.getProfile(existingId)?.let {
                profileRepository.updateProfile(it.copy(name = name, avatar = avatar, age = age, preferredLanguage = language))
            }
        }
        onDone()
    }

    suspend fun defaultLanguage(): AppLanguage = settingsRepository.observeAppLanguage().first()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileEditScreen(viewModel: ProfileEditViewModel, profileId: Long?, onBack: (() -> Unit)?, onSaved: () -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var avatar by rememberSaveable { mutableStateOf(AVATARS.first()) }
    var age by rememberSaveable { mutableIntStateOf(4) }
    var language by rememberSaveable { mutableStateOf(AppLanguage.EN) }
    LaunchedEffect(profileId) {
        if (profileId != null) viewModel.load(profileId)?.let {
            name = it.name; avatar = it.avatar; age = it.age; language = it.preferredLanguage
        } else language = viewModel.defaultLanguage()
    }
    ScreenScaffold(stringResource(if (profileId == null) R.string.profile_create_title else R.string.profile_edit_title), onBack = onBack) {
        Column(Modifier.padding(20.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Avatar(avatar, 120) }
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(MAX_NAME) },
                label = { ScriptText(stringResource(R.string.profile_name)) },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge,
                modifier = Modifier.fillMaxWidth().testTag("profile_name"),
            )
            ScriptText(stringResource(R.string.profile_avatar), style = MaterialTheme.typography.titleMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AVATARS.forEach { a ->
                    Card(
                        onClick = { avatar = a },
                        shape = CircleShape,
                        border = if (a == avatar) BorderStroke(4.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier.size(64.dp),
                    ) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(a, fontSize = 34.sp) } }
                }
            }
            ScriptText(stringResource(R.string.profile_age), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                (3..6).forEach { a ->
                    FilterChip(selected = age == a, onClick = { age = a }, label = { Text("$a", style = MaterialTheme.typography.titleLarge) }, modifier = Modifier.testTag("age_$a"))
                }
            }
            ScriptText(stringResource(R.string.profile_language), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilterChip(selected = language == AppLanguage.EN, onClick = { language = AppLanguage.EN }, label = { ScriptText("English") })
                FilterChip(selected = language == AppLanguage.UR, onClick = { language = AppLanguage.UR }, label = { ScriptText("اردو") })
            }
            Spacer(Modifier.height(8.dp))
            BigButton(
                stringResource(R.string.action_save),
                onClick = { viewModel.save(profileId, name, avatar, age, language, onSaved) },
                enabled = name.isNotBlank(),
                modifier = Modifier.fillMaxWidth().testTag("profile_save"),
            )
        }
    }
}

private const val MAX_NAME = 24

// ============================================================================ manage (parent)

@Composable
fun ManageProfilesScreen(viewModel: ProfilesViewModel, onBack: () -> Unit, onEdit: (Long) -> Unit, onAdd: () -> Unit) {
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    var toDelete by remember { mutableStateOf<ChildProfile?>(null) }
    var toReset by remember { mutableStateOf<ChildProfile?>(null) }
    ScreenScaffold(stringResource(R.string.manage_profiles_title), onBack = onBack) {
        LazyColumn(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(profiles.orEmpty(), key = { it.id }) { p ->
                Card(shape = MaterialTheme.shapes.medium, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p.avatar, 52)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            ScriptText(p.name, style = MaterialTheme.typography.titleMedium)
                            ScriptText(stringResource(R.string.profile_age_value, p.age) + " · " + if (p.preferredLanguage == AppLanguage.UR) "اردو" else "English",
                                style = MaterialTheme.typography.bodySmall)
                        }
                        IconButton(onClick = { onEdit(p.id) }) { Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.action_edit)) }
                        IconButton(onClick = { toReset = p }) { Icon(Icons.Rounded.RestartAlt, contentDescription = stringResource(R.string.privacy_reset_child)) }
                        IconButton(onClick = { toDelete = p }) { Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.action_delete), tint = MaterialTheme.colorScheme.error) }
                    }
                }
            }
            item { BigButton(stringResource(R.string.profiles_add), onAdd, icon = Icons.Rounded.Add, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) }
        }
    }
    toDelete?.let { p ->
        ConfirmDialog(stringResource(R.string.confirm_delete_child_title, p.name), stringResource(R.string.confirm_delete_child_body),
            onConfirm = { viewModel.delete(p); toDelete = null }, onDismiss = { toDelete = null })
    }
    toReset?.let { p ->
        ConfirmDialog(stringResource(R.string.confirm_reset_child_title, p.name), stringResource(R.string.confirm_reset_child_body),
            onConfirm = { viewModel.resetProgress(p); toReset = null }, onDismiss = { toReset = null })
    }
}

@Composable
fun ConfirmDialog(title: String, body: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { ScriptText(title, style = MaterialTheme.typography.titleLarge) },
        text = { ScriptText(body, textAlign = TextAlign.Start) },
        confirmButton = { TextButton(onClick = onConfirm, modifier = Modifier.testTag("confirm_yes")) { ScriptText(stringResource(R.string.action_confirm), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { ScriptText(stringResource(R.string.action_cancel)) } },
    )
}
