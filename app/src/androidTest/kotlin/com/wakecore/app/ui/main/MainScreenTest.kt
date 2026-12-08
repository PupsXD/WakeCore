package com.wakecore.app.ui.main

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class MainScreenTest {
    @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun tabsExposeAlarmSoundShieldAndFitnessFlows() {
        composeTestRule.setContent { MainScreen() }
        composeTestRule.onNodeWithText("Будильники").assertExists()
        composeTestRule.onNodeWithText("Защита").performClick()
        composeTestRule.onNodeWithText("ЗАЩИТА S24 ULTRA ·", substring = true).assertExists()
        composeTestRule.onNodeWithText("Максимум без Root").performClick()
        composeTestRule.onNodeWithText("Knox остаётся целым").assertExists()
        composeTestRule.onNodeWithText("Фитнес").performClick()
        composeTestRule.onNodeWithText("Утро в движении").assertExists()
        composeTestRule.onNodeWithText("Звуки").performClick()
        composeTestRule.onNodeWithText("Библиотека звуков").assertExists()
    }
}
