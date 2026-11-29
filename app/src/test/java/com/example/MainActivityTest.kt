package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MainActivityTest {

  @get:Rule val composeTestRule = createEmptyComposeRule()

  @Test
  fun mainActivity_launchesAndDisplaysBaseScaffold() {
    val controller = Robolectric.buildActivity(MainActivity::class.java)
    controller.setup()
    val activity = controller.get()
    assertNotNull(activity)

    ShadowLooper.idleMainLooper()

    // Base scaffold elements should be present in the hierarchy
    composeTestRule.onNodeWithTag("fab_create_gist").assertExists().assertIsDisplayed()
    composeTestRule.onNodeWithTag("home_search_bar").assertExists().assertIsDisplayed()

    controller.pause().stop().destroy()
  }
}
