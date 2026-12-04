package com.bsg.littlelearners.core.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/** Every destination in the app. Keys are serializable so the back stack survives process death. */
@Serializable
sealed interface Route : NavKey {
    @Serializable data object Splash : Route
    @Serializable data object Onboarding : Route
    @Serializable data object ProfileSelection : Route
    @Serializable data class ProfileEdit(val profileId: Long? = null, val firstRun: Boolean = false) : Route
    @Serializable data object LanguageSelection : Route
    @Serializable data object Home : Route
    @Serializable data object CategoryListing : Route
    @Serializable data class CategoryConfig(val categoryId: String) : Route

    @Serializable
    data class Learning(
        val categoryId: String,
        val language: String,
        val size: Int,
        val difficulty: String,
        val rangeMin: Int,
        val rangeMax: Int,
        val mode: String,
    ) : Route {
        companion object {
            const val MIXED = "mixed"
        }
    }

    @Serializable data object Rewards : Route

    // ---- parent area (behind the parental gate)
    @Serializable data object ParentDashboard : Route
    @Serializable data class CategoryProgress(val profileId: Long) : Route
    @Serializable data class LearningHistory(val profileId: Long) : Route
    @Serializable data object ParentSettings : Route
    @Serializable data object PrivacyData : Route
    @Serializable data object ManageProfiles : Route
}
