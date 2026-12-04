package com.bsg.littlelearners

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import com.bsg.littlelearners.core.database.AppDatabase
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import java.io.File

/**
 * End-to-end flow on a device, starting from a fresh install state:
 * onboarding -> create child -> home with all categories -> configure -> learning screen,
 * and the parental gate protecting the parent area.
 */
@HiltAndroidTest
class AppFlowTest {

    @get:Rule(order = 0) val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1) val freshInstall = object : ExternalResource() {
        override fun before() {
            val context = InstrumentationRegistry.getInstrumentation().targetContext
            context.deleteDatabase(AppDatabase.NAME)
            File(context.filesDir, "datastore").deleteRecursively()
        }
    }

    @get:Rule(order = 2) val compose = createAndroidComposeRule<MainActivity>()

    private fun waitForTag(tag: String, timeoutMs: Long = 15_000) =
        compose.waitUntil(timeoutMs) { compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }

    @Test fun firstRunToLearningAndParentGate() {
        // Onboarding (4 pages)
        waitForTag("onboarding_next")
        repeat(4) { compose.onNodeWithTag("onboarding_next").performClick(); compose.waitForIdle() }

        // Create the first child
        waitForTag("profile_name")
        compose.onNodeWithTag("profile_name").performTextInput("Ali")
        compose.onNodeWithTag("age_5").performClick()
        compose.onNodeWithTag("profile_save").performClick()

        // Home shows grouped categories
        waitForTag("home")
        waitForTag("category_animals")
        compose.onNodeWithTag("home_all").performClick()
        waitForTag("category_grid")
        compose.onNodeWithTag("category_grid").performScrollToNode(hasTestTag("category_good_habits"))
        compose.onNodeWithTag("category_good_habits").assertIsDisplayed()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }

        // Configure and start a session
        waitForTag("category_animals")
        compose.onNodeWithTag("category_animals").performClick()
        waitForTag("config_start")
        compose.onNodeWithTag("size_5").performClick()
        compose.onNodeWithTag("config_start").performScrollTo()
        compose.onNodeWithTag("config_start").performClick()
        waitForTag("learning_exit")
        compose.onNodeWithTag("learning_exit").performClick()

        // Parent area needs the gate
        waitForTag("home_parent")
        compose.onNodeWithTag("home_parent").performClick()
        waitForTag("parental_gate")
        compose.onNodeWithTag("parental_gate").assertIsDisplayed()
    }
}
