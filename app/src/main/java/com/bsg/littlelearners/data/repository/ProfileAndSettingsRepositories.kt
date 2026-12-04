package com.bsg.littlelearners.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.bsg.littlelearners.core.database.dao.ProfileDao
import com.bsg.littlelearners.core.database.dao.SettingsDao
import com.bsg.littlelearners.core.database.entity.ChildProfileEntity
import com.bsg.littlelearners.core.database.entity.LocalSettingsEntity
import com.bsg.littlelearners.domain.model.AppLanguage
import com.bsg.littlelearners.domain.model.ChildProfile
import com.bsg.littlelearners.domain.model.ParentSettings
import com.bsg.littlelearners.domain.repository.ProfileRepository
import com.bsg.littlelearners.domain.repository.SettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * App preferences (UI language, onboarding state, active child) live in DataStore; parent settings
 * live in Room so they are covered by local export and reset.
 */
@Singleton
class SettingsRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    private val settingsDao: SettingsDao,
) : SettingsRepository {

    override fun observeParentSettings(): Flow<ParentSettings> =
        settingsDao.observe().map { (it ?: LocalSettingsEntity()).toDomain() }.distinctUntilChanged()

    override suspend fun updateParentSettings(transform: (ParentSettings) -> ParentSettings) {
        val current = settingsDao.get() ?: LocalSettingsEntity()
        settingsDao.upsert(current.withDomain(transform(current.toDomain())))
    }

    override fun observeAppLanguage(): Flow<AppLanguage> =
        dataStore.data.map { AppLanguage.fromCode(it[KEY_LANGUAGE]) }.distinctUntilChanged()

    override suspend fun setAppLanguage(language: AppLanguage) {
        dataStore.edit { it[KEY_LANGUAGE] = language.code }
    }

    override fun observeOnboardingComplete(): Flow<Boolean> = dataStore.data.map { it[KEY_ONBOARDED] ?: false }.distinctUntilChanged()

    override suspend fun setOnboardingComplete(complete: Boolean) {
        dataStore.edit { it[KEY_ONBOARDED] = complete }
    }

    override fun observeActiveProfileId(): Flow<Long?> = dataStore.data.map { it[KEY_ACTIVE_PROFILE] }.distinctUntilChanged()

    override suspend fun setActiveProfileId(id: Long?) {
        dataStore.edit { if (id == null) it.remove(KEY_ACTIVE_PROFILE) else it[KEY_ACTIVE_PROFILE] = id }
    }

    override suspend fun clearPreferences() {
        dataStore.edit { it.clear() }
    }

    private companion object {
        val KEY_LANGUAGE = stringPreferencesKey("app_language")
        val KEY_ONBOARDED = booleanPreferencesKey("onboarding_complete")
        val KEY_ACTIVE_PROFILE = longPreferencesKey("active_profile_id")
    }
}

@Singleton
class ProfileRepositoryImpl @Inject constructor(
    private val profileDao: ProfileDao,
    private val settings: SettingsRepository,
) : ProfileRepository {

    override fun observeProfiles(): Flow<List<ChildProfile>> = profileDao.observeProfiles().map { list -> list.map { it.toDomain() } }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun observeActiveProfile(): Flow<ChildProfile?> = settings.observeActiveProfileId().flatMapLatest { id ->
        if (id == null) flowOf(null) else profileDao.observeProfile(id).map { it?.toDomain() }
    }

    override suspend fun getProfile(id: Long): ChildProfile? = profileDao.getProfile(id)?.toDomain()

    override suspend fun createProfile(name: String, avatar: String, age: Int, language: AppLanguage): Long {
        require(name.isNotBlank()) { "Name required" }
        return profileDao.insert(
            ChildProfileEntity(name = name.trim(), avatarRes = avatar, age = age, preferredLanguage = language.code)
        )
    }

    override suspend fun updateProfile(profile: ChildProfile) {
        val existing = profileDao.getProfile(profile.id) ?: return
        profileDao.update(
            existing.copy(name = profile.name.trim(), avatarRes = profile.avatar, age = profile.age, preferredLanguage = profile.preferredLanguage.code)
        )
    }

    override suspend fun setActiveProfile(id: Long?) = settings.setActiveProfileId(id)

    override suspend fun deleteProfile(id: Long) {
        profileDao.deleteProfileCompletely(id)
        // If the deleted child was active, fall back to another child (or none).
        if (settings.observeActiveProfileId().first() == id) {
            settings.setActiveProfileId(profileDao.getProfiles().firstOrNull()?.id)
        }
    }

    override suspend fun resetProgress(id: Long) = profileDao.resetProgress(id)
}
