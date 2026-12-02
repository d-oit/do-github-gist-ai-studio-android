package com.example

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.entity.GistEntity
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.entity.GistWithFiles
import com.example.ui.components.GistShareExportBottomSheet
import com.example.ui.screens.GistDetailScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.util.GistExportShareHelper
import java.io.FileInputStream
import java.util.zip.ZipInputStream
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GistShareExportTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var sampleGist: GistWithFiles

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    sampleGist =
      GistWithFiles(
        gist =
          GistEntity(
            id = "gist_share_test_123",
            description = "Sample Export & Share Gist",
            htmlUrl = "https://gist.github.com/user/gist_share_test_123",
            url = "https://api.github.com/gists/gist_share_test_123",
            createdAt = "2026-07-09T09:00:00Z",
            updatedAt = "2026-07-09T10:00:00Z",
            nodeId = "node_123",
            isPublic = true,
            ownerLogin = "test_developer",
            ownerId = 12345,
            ownerAvatarUrl = "https://avatars.githubusercontent.com/u/123",
            isStarred = false,
            isPinned = false,
            isDirty = false,
            isLocalOnly = false,
            isDeleted = false,
            tags = listOf("kotlin", "export"),
          ),
        files =
          listOf(
            GistFileEntity(
              fileId = "file_1",
              gistId = "gist_share_test_123",
              filename = "Main.kt",
              type = "text/plain",
              content = "fun main() = println(\"Hello Share\")",
              rawUrl = "https://gist.github.com/raw/Main.kt",
              language = "Kotlin",
              size = 35,
            ),
            GistFileEntity(
              fileId = "file_2",
              gistId = "gist_share_test_123",
              filename = "README.md",
              type = "text/markdown",
              content = "# Export Readme\nShared via d.o.Gist Hub",
              rawUrl = "https://gist.github.com/raw/README.md",
              language = "Markdown",
              size = 40,
            ),
          ),
      )
  }

  @Test
  fun test_generateGistShareText_formatsProperly() {
    val text = GistExportShareHelper.generateGistShareText(sampleGist)
    assertTrue(text.contains("Sample Export & Share Gist"))
    assertTrue(text.contains("https://gist.github.com/user/gist_share_test_123"))
    assertTrue(text.contains("--- File: Main.kt ---"))
    assertTrue(text.contains("fun main() = println(\"Hello Share\")"))
    assertTrue(text.contains("--- File: README.md ---"))
    assertTrue(text.contains("# Export Readme"))
  }

  @Test
  fun test_exportGistFilesAsZip_createsValidZipWithAllFiles() {
    val zipFile = GistExportShareHelper.exportGistFilesAsZip(context, sampleGist)
    assertTrue(zipFile.exists())
    assertTrue(zipFile.length() > 0)

    val extractedEntries = mutableMapOf<String, String>()
    ZipInputStream(FileInputStream(zipFile)).use { zipIn ->
      var entry = zipIn.nextEntry
      while (entry != null) {
        val content = zipIn.bufferedReader(Charsets.UTF_8).readText()
        extractedEntries[entry.name] = content
        entry = zipIn.nextEntry
      }
    }

    assertEquals(2, extractedEntries.size)
    assertTrue(extractedEntries.containsKey("Main.kt"))
    assertEquals("fun main() = println(\"Hello Share\")", extractedEntries["Main.kt"])
    assertTrue(extractedEntries.containsKey("README.md"))
    assertEquals("# Export Readme\nShared via d.o.Gist Hub", extractedEntries["README.md"])
  }

  @Test
  fun test_shareGistTextAndZip_triggersActivityIntentSafely() {
    // Should not throw exceptions in Robolectric environment
    GistExportShareHelper.shareGistText(context, sampleGist)
    GistExportShareHelper.shareGistZip(context, sampleGist)
    GistExportShareHelper.shareSingleFile(context, sampleGist.files.first())
  }

  @Test
  fun test_gistShareExportBottomSheet_rendersOptionsAndTriggersActions() {
    var shareTextClicked = false
    var exportZipClicked = false
    var copyLinkClicked = false
    var dismissed = false

    composeTestRule.setContent {
      MyApplicationTheme {
        GistShareExportBottomSheet(
          item = sampleGist,
          onShareText = { shareTextClicked = true },
          onExportZip = { exportZipClicked = true },
          onCopyLink = { copyLinkClicked = true },
          onDismiss = { dismissed = true },
        )
      }
    }

    composeTestRule.onNodeWithTag("gist_share_export_bottom_sheet").assertIsDisplayed()
    composeTestRule.onNodeWithTag("btn_share_text").assertIsDisplayed()
    composeTestRule.onNodeWithTag("btn_export_zip").assertIsDisplayed()
    composeTestRule.onNodeWithTag("btn_copy_link").assertIsDisplayed()

    // Click Share Text
    composeTestRule.onNodeWithTag("btn_share_text").performClick()
    assertTrue(shareTextClicked)
    assertTrue(dismissed)
  }

  @Test
  fun test_gistDetailScreen_opensShareBottomSheetWhenButtonClicked() {
    composeTestRule.setContent {
      MyApplicationTheme {
        GistDetailScreen(
          item = sampleGist,
          onBack = {},
          onEdit = {},
          onDelete = {},
          onTogglePin = {},
          onToggleStar = {},
        )
      }
    }

    // Share bottom sheet should not be visible initially
    composeTestRule.onNodeWithTag("gist_share_export_bottom_sheet").assertDoesNotExist()

    // Click the detail share button
    composeTestRule.onNodeWithTag("detail_share_button").assertIsDisplayed()
    composeTestRule.onNodeWithTag("detail_share_button").performClick()

    // Share bottom sheet should now be visible
    composeTestRule.onNodeWithTag("gist_share_export_bottom_sheet").assertIsDisplayed()
    composeTestRule.onNodeWithTag("btn_share_text").assertIsDisplayed()
    composeTestRule.onNodeWithTag("btn_export_zip").assertIsDisplayed()
  }
}
