package com.example

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.entity.GistEntity
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.entity.GistWithFiles
import com.example.data.local.pref.ConfigPrefs
import com.example.data.repository.GistRepository
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LocalGistsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w800dp-h2400dp")
class GistSearchFilterTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var repository: GistRepository
  private val testDispatcher = StandardTestDispatcher()

  private val gistA =
    GistWithFiles(
      gist =
        GistEntity(
          id = "gist_retrofit_1",
          description = "Android Retrofit Client",
          htmlUrl = "https://gist.github.com/gist_retrofit_1",
          url = "https://api.github.com/gists/gist_retrofit_1",
          createdAt = "2026-01-01T00:00:00Z",
          updatedAt = "2026-01-01T00:00:00Z",
          nodeId = "node_1",
          isPublic = true,
          isPinned = false,
          isLocalOnly = false,
          isDirty = false,
          ownerLogin = "devUser",
          ownerId = 1,
          ownerAvatarUrl = "https://github.com/devUser.png",
          tags = listOf("network", "kotlin"),
        ),
      files =
        listOf(
          GistFileEntity(
            fileId = "file_1",
            gistId = "gist_retrofit_1",
            filename = "NetworkModule.kt",
            type = "text/plain",
            language = "Kotlin",
            rawUrl = "https://gist.github.com/raw/1",
            size = 200L,
            content = "val retrofit = Retrofit.Builder().build()",
          ),
        ),
    )

  private val gistB =
    GistWithFiles(
      gist =
        GistEntity(
          id = "gist_room_2",
          description = "Room Database Helper",
          htmlUrl = "https://gist.github.com/gist_room_2",
          url = "https://api.github.com/gists/gist_room_2",
          createdAt = "2026-01-02T00:00:00Z",
          updatedAt = "2026-01-02T00:00:00Z",
          nodeId = "node_2",
          isPublic = true,
          isPinned = false,
          isLocalOnly = false,
          isDirty = false,
          ownerLogin = "devUser",
          ownerId = 1,
          ownerAvatarUrl = "https://github.com/devUser.png",
          tags = listOf("storage"),
        ),
      files =
        listOf(
          GistFileEntity(
            fileId = "file_2",
            gistId = "gist_room_2",
            filename = "DatabaseModule.kt",
            type = "text/plain",
            language = "Kotlin",
            rawUrl = "https://gist.github.com/raw/2",
            size = 300L,
            content = "abstract class AppDatabase : RoomDatabase()",
          ),
        ),
    )

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    context = ApplicationProvider.getApplicationContext()
    db =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()
    configPrefs = ConfigPrefs(context)
    val fakeApi = FakeGitHubApiService()
    repository = GistRepository(db.gistDao(), fakeApi, configPrefs)
  }

  @After
  fun tearDown() {
    db.close()
    Dispatchers.resetMain()
  }

  @Test
  fun homeScreen_searchByDescription_filtersMatchingGists() {
    var query by mutableStateOf("")
    composeTestRule.setContent {
      HomeScreen(
        gists = listOf(gistA, gistB),
        searchQuery = query,
        onSearchQueryChange = { query = it },
        isRefreshing = false,
        onRefresh = {},
        onTogglePin = {},
        onToggleStar = {},
        onEdit = {},
        onDelete = {},
        onPreview = {},
      )
    }

    // Both gists are initially displayed
    composeTestRule.onNodeWithTag("gist_card_gist_retrofit_1").assertExists()
    composeTestRule.onNodeWithTag("gist_card_gist_room_2").assertExists()

    // Filter by description "Retrofit"
    query = "Retrofit"
    composeTestRule.waitForIdle()

    // Only Gist A matches
    composeTestRule.onNodeWithTag("gist_card_gist_retrofit_1").assertExists()
    composeTestRule.onNodeWithTag("gist_card_gist_room_2").assertDoesNotExist()

    // Clear search query
    query = ""
    composeTestRule.waitForIdle()

    // Both gists visible again
    composeTestRule.onNodeWithTag("gist_card_gist_retrofit_1").assertExists()
    composeTestRule.onNodeWithTag("gist_card_gist_room_2").assertExists()
  }

  @Test
  fun homeScreen_searchByFilename_filtersMatchingGists() {
    composeTestRule.setContent {
      var query by remember { mutableStateOf("") }
      HomeScreen(
        gists = listOf(gistA, gistB),
        searchQuery = query,
        onSearchQueryChange = { query = it },
        isRefreshing = false,
        onRefresh = {},
        onTogglePin = {},
        onToggleStar = {},
        onEdit = {},
        onDelete = {},
        onPreview = {},
      )
    }

    // Search by filename "DatabaseModule"
    composeTestRule.onNodeWithTag("home_search_bar").performTextInput("DatabaseModule")

    // Only Gist B matches
    composeTestRule.onNodeWithTag("gist_card_gist_room_2").assertExists()
    composeTestRule.onNodeWithTag("gist_card_gist_retrofit_1").assertDoesNotExist()
  }

  @Test
  fun homeScreen_searchWithNoMatches_showsEmptyState() {
    composeTestRule.setContent {
      var query by remember { mutableStateOf("") }
      HomeScreen(
        gists = listOf(gistA, gistB),
        searchQuery = query,
        onSearchQueryChange = { query = it },
        isRefreshing = false,
        onRefresh = {},
        onTogglePin = {},
        onToggleStar = {},
        onEdit = {},
        onDelete = {},
        onPreview = {},
      )
    }

    // Search for non-existent keyword
    composeTestRule.onNodeWithTag("home_search_bar").performTextInput("XYZNonExistentQuery")

    // No matching gists empty state is displayed
    composeTestRule.onNodeWithText("No Matching Gists").assertIsDisplayed()
    composeTestRule.onNodeWithTag("gist_card_gist_retrofit_1").assertDoesNotExist()
    composeTestRule.onNodeWithTag("gist_card_gist_room_2").assertDoesNotExist()
  }

  @Test
  fun localGistsScreen_filtersByDescriptionAndFilename() {
    var query by mutableStateOf("")
    composeTestRule.setContent {
      LocalGistsScreen(
        gists = listOf(gistA, gistB),
        searchQuery = query,
        onSearchQueryChange = { query = it },
        onTogglePin = {},
        onToggleStar = {},
        onEdit = {},
        onDelete = {},
        onPreview = {},
      )
    }

    // Both gists initially displayed
    composeTestRule.onNodeWithTag("local_gist_card_gist_retrofit_1").assertExists()
    composeTestRule.onNodeWithTag("local_gist_card_gist_room_2").assertExists()

    // Filter by filename
    query = "NetworkModule"
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("local_gist_card_gist_retrofit_1").assertExists()
    composeTestRule.onNodeWithTag("local_gist_card_gist_room_2").assertDoesNotExist()

    // Filter by description
    query = "Room Database"
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("local_gist_card_gist_room_2").assertExists()
    composeTestRule.onNodeWithTag("local_gist_card_gist_retrofit_1").assertDoesNotExist()
  }

  @Test
  fun repository_searchLocalGists_filtersByDescriptionAndFilename() =
    runTest(testDispatcher) {
      db.gistDao().upsertGistWithFiles(gistA.gist, gistA.files)
      db.gistDao().upsertGistWithFiles(gistB.gist, gistB.files)

      // Search by description "Retrofit"
      val descResults = repository.searchLocalGists("Retrofit").first()
      assertEquals(1, descResults.size)
      assertEquals("gist_retrofit_1", descResults[0].gist.id)

      // Search by filename "DatabaseModule"
      val fileResults = repository.searchLocalGists("DatabaseModule").first()
      assertEquals(1, fileResults.size)
      assertEquals("gist_room_2", fileResults[0].gist.id)

      // Search case-insensitively
      val lowerResults = repository.searchLocalGists("retrofit").first()
      assertEquals(1, lowerResults.size)
      assertEquals("gist_retrofit_1", lowerResults[0].gist.id)
    }
}
