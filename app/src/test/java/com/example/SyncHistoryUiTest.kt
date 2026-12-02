package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.data.local.entity.SyncHistoryEntity
import com.example.ui.components.SyncHistoryView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncHistoryUiTest {
  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun testSyncHistoryViewEmptyState() {
    composeTestRule.setContent {
      SyncHistoryView(history = emptyList(), onClearHistory = {}, onDeleteEvent = {})
    }

    composeTestRule.onNodeWithTag("sync_history_container").assertIsDisplayed()
    composeTestRule.onNodeWithTag("sync_history_empty_state").assertIsDisplayed()
  }

  @Test
  fun testSyncHistoryViewWithItemsAndFilters() {
    var cleared = false
    var deletedId = -1L

    val items =
      listOf(
        SyncHistoryEntity(
          id = 101L,
          timestamp = System.currentTimeMillis(),
          status = "SUCCESS",
          message = "Synced 3 gists seamlessly",
          syncedCount = 3,
          failedCount = 0,
          cachedGistsCount = 7,
          trigger = "MANUAL",
        ),
        SyncHistoryEntity(
          id = 102L,
          timestamp = System.currentTimeMillis(),
          status = "FAILURE",
          message = "Socket connection lost",
          syncedCount = 0,
          failedCount = 1,
          cachedGistsCount = 7,
          trigger = "BACKGROUND",
        ),
      )

    composeTestRule.setContent {
      SyncHistoryView(
        history = items,
        onClearHistory = { cleared = true },
        onDeleteEvent = { deletedId = it },
      )
    }

    composeTestRule.onNodeWithTag("sync_history_container").assertIsDisplayed()
    composeTestRule.onNodeWithTag("sync_history_item_101").assertIsDisplayed()
    composeTestRule.onNodeWithTag("sync_history_item_102").assertIsDisplayed()
    composeTestRule.onNodeWithText("SUCCESS").assertIsDisplayed()
    composeTestRule.onNodeWithText("FAILED").assertIsDisplayed()

    // Test filter chips
    composeTestRule.onNodeWithTag("sync_history_filter_success").performClick()
    composeTestRule.onNodeWithTag("sync_history_item_101").assertIsDisplayed()

    // Delete item click
    composeTestRule.onNodeWithTag("sync_history_delete_btn_101").performClick()
    assertEquals(101L, deletedId)

    // Clear history click
    composeTestRule.onNodeWithTag("sync_history_clear_button").performClick()
    assertTrue(cleared)
  }
}
