package org.tribetalk

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * End-to-end Android UI instrumentation tests covering offline translation,
 * unsupported input transparency, navigation, Teacher Review, and Student View.
 *
 * NOTE: Compiled during CI/local builds via `compileDebugAndroidTestKotlin`.
 * Execution requires an attached Android device or emulator (`connectedDebugAndroidTest`).
 */
@RunWith(AndroidJUnit4::class)
class TribeTalkAppTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun offlineCuratedHindiToSantaliTranslationAndStudentView() {
        composeRule.onNodeWithText("Offline Classroom Translator").assertIsDisplayed()
        composeRule.onNodeWithText("किताब निकालो").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("ᱯᱩᱛᱷᱤ ᱩᱰᱩᱠ ᱢᱮ").assertIsDisplayed()

        composeRule.onNodeWithText("Student").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithContentDescription("Close Student View").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Close Student View").performClick()
    }

    @Test
    fun unknownPhraseShowsUnsupportedAndBlocksBlankApproval() {
        composeRule.onNodeWithText("Type Hindi (Devanagari)...").performTextInput("क्वांटम यांत्रिकी")
        composeRule.onNodeWithContentDescription("Translate text").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Unsupported").assertIsDisplayed()

        composeRule.onNodeWithText("Add Translation").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Approve").performClick()
        composeRule.onNodeWithText("Cannot approve a blank source or translation.").assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
    }

    @Test
    fun navigatesToMemoryAndSettingsScreens() {
        composeRule.onNodeWithText("Memory").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Translation Memory").assertIsDisplayed()

        composeRule.onNodeWithText("Settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Settings & Offline Info").assertIsDisplayed()
        composeRule.onNodeWithText("Dataset & License Attribution").assertIsDisplayed()
    }
}
