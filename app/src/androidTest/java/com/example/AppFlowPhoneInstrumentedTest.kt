package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * On-device app flow tests for the phone (starter choice, first-run guide,
 * editor open, background/foreground survival).
 */
@RunWith(AndroidJUnit4::class)
class AppFlowPhoneInstrumentedTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private fun markOnboardingSeen(context: Context) {
        context.getSharedPreferences("formia_studio_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("has_seen_viewport_onboarding", true)
            .commit()
    }

    private fun enterEditorFromStarterIfNeeded() {
        composeRule.waitUntil(60_000) {
            composeRule.onAllNodesWithTag("frost_top_capsule").fetchSemanticsNodes().isNotEmpty() ||
                composeRule.onAllNodesWithTag("starter_choice_screen").fetchSemanticsNodes().isNotEmpty()
        }
        if (composeRule.onAllNodesWithTag("starter_choice_screen").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("starter_choice_blank").performClick()
        }
        composeRule.waitUntil(60_000) {
            composeRule.onAllNodesWithTag("frost_top_capsule").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test(timeout = 180_000)
    fun mainActivity_firstLaunchShowsPhoneGuideFromStarterChoice() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences("formia_studio_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("has_seen_viewport_onboarding", false)
            .commit()
        File(context.filesDir, "cad_drafts").deleteRecursively()
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            composeRule.waitUntil(60_000) {
                composeRule.onAllNodesWithTag("starter_choice_screen").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("starter_choice_blank").performClick()
            composeRule.waitUntil(60_000) {
                composeRule.onAllNodesWithTag("onboarding_coach").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Orbit the model").assertIsDisplayed()
            composeRule.onNodeWithTag("onboarding_skip_button").performClick()
            composeRule.waitUntil(60_000) {
                composeRule.onAllNodesWithTag("onboarding_coach").fetchSemanticsNodes().isEmpty()
            }
            composeRule.onNodeWithTag("scene_title_pill").assertIsDisplayed()
        } finally {
            scenario.close()
        }
    }

    @Test(timeout = 120_000)
    fun mainActivity_opensLocalEditorScreen() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        markOnboardingSeen(context)
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            enterEditorFromStarterIfNeeded()
            composeRule.waitUntil(60_000) {
                composeRule.onAllNodesWithTag("scene_title_pill").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("scene_title_pill").assertIsDisplayed()
            composeRule.onNodeWithTag("top_export_button").assertIsDisplayed()
            composeRule.onNodeWithTag("frost_top_capsule").assertIsDisplayed()
        } finally {
            scenario.close()
        }
    }

    @Test(timeout = 120_000)
    fun mainActivity_survivesBackgroundForegroundRoundTrip() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        markOnboardingSeen(context)
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            enterEditorFromStarterIfNeeded()
            composeRule.waitUntil(60_000) {
                composeRule.onAllNodesWithTag("frost_top_capsule").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("frost_top_capsule").assertIsDisplayed()

            scenario.moveToState(Lifecycle.State.CREATED)
            Thread.sleep(1_000)
            scenario.moveToState(Lifecycle.State.RESUMED)

            composeRule.waitUntil(90_000) {
                composeRule.onAllNodesWithTag("scene_title_pill").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.waitUntil(30_000) {
                composeRule.onAllNodesWithTag("frost_top_capsule").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("scene_title_pill").assertIsDisplayed()
            composeRule.onNodeWithTag("frost_top_capsule").assertIsDisplayed()
            composeRule.onNodeWithTag("top_export_button").assertIsDisplayed()
        } finally {
            scenario.close()
        }
    }
}
