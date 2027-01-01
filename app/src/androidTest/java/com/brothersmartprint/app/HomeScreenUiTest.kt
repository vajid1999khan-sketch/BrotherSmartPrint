package com.brothersmartprint.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Rule
import org.junit.Test

class HomeScreenUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun homeScreenDisplaysAllSixPrimaryActions() {
        composeRule.onNodeWithText("Connect Printer").assertIsDisplayed()
        composeRule.onNodeWithText("Print PDF").assertIsDisplayed()
        composeRule.onNodeWithText("Print Photo").assertIsDisplayed()
        composeRule.onNodeWithText("Print Document").assertIsDisplayed()
        composeRule.onNodeWithText("Recent Prints").assertIsDisplayed()
        composeRule.onNodeWithText("Printer Settings").assertIsDisplayed()
    }
}
