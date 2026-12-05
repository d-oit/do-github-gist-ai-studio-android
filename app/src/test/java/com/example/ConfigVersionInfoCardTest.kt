package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.ui.components.ConfigVersionInfoCard
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ConfigVersionInfoCardTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun configVersionInfoCardDisplaysVersionNameCodeAndBuildType() {
    composeTestRule.setContent {
      ConfigVersionInfoCard(
        versionName = "1.2.3",
        versionCode = 10203,
        buildType = "release",
      )
    }

    composeTestRule.onNodeWithTag("config_version_card").assertIsDisplayed()
    composeTestRule.onNodeWithTag("config_version_text").assertIsDisplayed()
    composeTestRule.onNodeWithText("App Version & Release Build").assertIsDisplayed()
    composeTestRule.onNodeWithText("v1.2.3 (Build 10203 · release)").assertIsDisplayed()
  }
}
