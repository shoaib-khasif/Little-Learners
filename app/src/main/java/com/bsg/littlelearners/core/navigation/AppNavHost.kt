package com.bsg.littlelearners.core.navigation

import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.bsg.littlelearners.domain.model.Difficulty
import com.bsg.littlelearners.domain.model.SessionMode
import com.bsg.littlelearners.domain.model.SessionSize
import com.bsg.littlelearners.feature.categories.CategoryConfigScreen
import com.bsg.littlelearners.feature.categories.CategoryConfigViewModel
import com.bsg.littlelearners.feature.home.CategoryListingScreen
import com.bsg.littlelearners.feature.home.HomeScreen
import com.bsg.littlelearners.feature.home.HomeViewModel
import com.bsg.littlelearners.feature.languages.LanguageSelectionScreen
import com.bsg.littlelearners.feature.languages.LanguageViewModel
import com.bsg.littlelearners.feature.learning.LearningRoute
import com.bsg.littlelearners.feature.learning.LearningViewModel
import com.bsg.littlelearners.feature.onboarding.OnboardingScreen
import com.bsg.littlelearners.feature.onboarding.OnboardingViewModel
import com.bsg.littlelearners.feature.onboarding.SplashScreen
import com.bsg.littlelearners.feature.onboarding.SplashViewModel
import com.bsg.littlelearners.feature.onboarding.StartDestination
import com.bsg.littlelearners.feature.parent.CategoryProgressScreen
import com.bsg.littlelearners.feature.parent.CategoryProgressViewModel
import com.bsg.littlelearners.feature.parent.LearningHistoryScreen
import com.bsg.littlelearners.feature.parent.LearningHistoryViewModel
import com.bsg.littlelearners.feature.parent.ParentDashboardScreen
import com.bsg.littlelearners.feature.parent.ParentDashboardViewModel
import com.bsg.littlelearners.feature.parent.ParentSettingsScreen
import com.bsg.littlelearners.feature.parent.ParentSettingsViewModel
import com.bsg.littlelearners.feature.parent.PrivacyDataScreen
import com.bsg.littlelearners.feature.parent.PrivacyDataViewModel
import com.bsg.littlelearners.feature.profiles.ManageProfilesScreen
import com.bsg.littlelearners.feature.profiles.ProfileEditScreen
import com.bsg.littlelearners.feature.profiles.ProfileEditViewModel
import com.bsg.littlelearners.feature.profiles.ProfileSelectionScreen
import com.bsg.littlelearners.feature.profiles.ProfilesViewModel
import com.bsg.littlelearners.feature.rewards.RewardsScreen
import com.bsg.littlelearners.feature.rewards.RewardsViewModel

/**
 * Single navigation graph (Navigation 3). Child-mode screens have no way out of the app; the parent
 * area is only reachable through the parental gate on the home screen.
 */
@Composable
fun AppNavHost() {
    val backStack = rememberNavBackStack(Route.Splash)

    fun go(route: Route) { backStack.add(route) }
    fun back() { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
    fun resetTo(vararg routes: Route) {
        backStack.clear()
        backStack.addAll(routes)
    }

    NavDisplay(
        backStack = backStack,
        onBack = { back() },
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = entryProvider {
            entry<Route.Splash> {
                SplashScreen(hiltViewModel<SplashViewModel>()) { destination ->
                    when (destination) {
                        StartDestination.ONBOARDING -> resetTo(Route.Onboarding)
                        StartDestination.CREATE_FIRST_PROFILE -> resetTo(Route.ProfileEdit(firstRun = true))
                        StartDestination.PROFILE_SELECTION -> resetTo(Route.ProfileSelection)
                    }
                }
            }
            entry<Route.Onboarding> {
                OnboardingScreen(hiltViewModel<OnboardingViewModel>()) { resetTo(Route.ProfileEdit(firstRun = true)) }
            }
            entry<Route.ProfileSelection> {
                ProfileSelectionScreen(
                    hiltViewModel<ProfilesViewModel>(),
                    onSelected = { resetTo(Route.Home) },
                    onAddProfile = { go(Route.ProfileEdit()) },
                )
            }
            entry<Route.ProfileEdit> { key ->
                ProfileEditScreen(
                    hiltViewModel<ProfileEditViewModel>(),
                    profileId = key.profileId,
                    onBack = if (key.firstRun) null else ({ back() }),
                    onSaved = { if (key.firstRun) resetTo(Route.Home) else back() },
                )
            }
            entry<Route.LanguageSelection> {
                LanguageSelectionScreen(hiltViewModel<LanguageViewModel>()) { back() }
            }
            entry<Route.Home> {
                HomeScreen(
                    hiltViewModel<HomeViewModel>(),
                    onCategory = { go(Route.CategoryConfig(it)) },
                    onAllCategories = { go(Route.CategoryListing) },
                    onSurpriseMix = { go(mixRoute()) },
                    onRewards = { go(Route.Rewards) },
                    onLanguage = { go(Route.LanguageSelection) },
                    onSwitchChild = { resetTo(Route.ProfileSelection) },
                    onParentArea = { go(Route.ParentDashboard) },
                )
            }
            entry<Route.CategoryListing> {
                CategoryListingScreen(hiltViewModel<HomeViewModel>(), onBack = { back() }, onCategory = { go(Route.CategoryConfig(it)) })
            }
            entry<Route.CategoryConfig> { key ->
                CategoryConfigScreen(
                    hiltViewModel<CategoryConfigViewModel, CategoryConfigViewModel.Factory>(creationCallback = { it.create(key.categoryId) }),
                    onBack = { back() },
                    onStart = { go(it) },
                )
            }
            entry<Route.Learning> { key ->
                LearningRoute(
                    hiltViewModel<LearningViewModel, LearningViewModel.Factory>(creationCallback = { it.create(key) }),
                    onExit = { back() },
                    // Replace the finished session with a fresh one (new random questions).
                    onPlayAgain = {
                        back()
                        go(key.copy())
                    },
                )
            }
            entry<Route.Rewards> { RewardsScreen(hiltViewModel<RewardsViewModel>()) { back() } }

            // ---- parent area
            entry<Route.ParentDashboard> {
                ParentDashboardScreen(
                    hiltViewModel<ParentDashboardViewModel>(),
                    onBack = { back() },
                    onCategoryProgress = { go(Route.CategoryProgress(it)) },
                    onHistory = { go(Route.LearningHistory(it)) },
                    onSettings = { go(Route.ParentSettings) },
                    onPrivacy = { go(Route.PrivacyData) },
                    onProfiles = { go(Route.ManageProfiles) },
                )
            }
            entry<Route.CategoryProgress> { key -> CategoryProgressScreen(hiltViewModel<CategoryProgressViewModel>(), key.profileId) { back() } }
            entry<Route.LearningHistory> { key -> LearningHistoryScreen(hiltViewModel<LearningHistoryViewModel>(), key.profileId) { back() } }
            entry<Route.ParentSettings> { ParentSettingsScreen(hiltViewModel<ParentSettingsViewModel>()) { back() } }
            entry<Route.PrivacyData> {
                PrivacyDataScreen(hiltViewModel<PrivacyDataViewModel>(), onBack = { back() }, onAllDataDeleted = { resetTo(Route.Splash) })
            }
            entry<Route.ManageProfiles> {
                ManageProfilesScreen(
                    hiltViewModel<ProfilesViewModel>(),
                    onBack = { back() },
                    onEdit = { go(Route.ProfileEdit(profileId = it)) },
                    onAdd = { go(Route.ProfileEdit()) },
                )
            }
        },
    )
}

private fun mixRoute() = Route.Learning(
    categoryId = Route.Learning.MIXED,
    language = "", // blank = the active child's preferred language
    size = SessionSize.TEN.count,
    difficulty = Difficulty.EASY.name,
    rangeMin = 1,
    rangeMax = 10,
    mode = SessionMode.RANDOM_MIX.name,
)
