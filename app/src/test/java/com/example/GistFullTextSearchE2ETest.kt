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
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.config.AppConfigurationImpl
import com.example.core.security.GistContentEncryptor
import com.example.data.local.AppDatabase
import com.example.data.local.entity.GistEntity
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.entity.GistWithFiles
import com.example.data.local.pref.ConfigPrefs
import com.example.data.local.search.GistFullTextSearchEngine
import com.example.data.local.search.SearchScope
import com.example.data.repository.GistRepository
import com.example.data.repository.ensureFullTextIndexReady
import com.example.data.repository.rebuildFullTextSearchIndex
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LocalGistsScreen
import com.example.ui.viewmodel.GistViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w800dp-h2400dp")
class GistFullTextSearchE2ETest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var configPrefs: ConfigPrefs
  private lateinit var fakeApi: FakeGitHubApiService
  private lateinit var encryptor: GistContentEncryptor
  private lateinit var repository: GistRepository
  private val testDispatcher = StandardTestDispatcher()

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
    configPrefs.clear()
    fakeApi = FakeGitHubApiService()
    encryptor = GistContentEncryptor(context)
    repository =
      GistRepository(
        gistDao = db.gistDao(),
        apiService = fakeApi,
        configPrefs = configPrefs,
        contentEncryptor = encryptor,
      )
  }

  @After
  fun tearDown() {
    db.close()
    Dispatchers.resetMain()
  }

  private fun sampleGist(
    id: String,
    description: String,
    filename: String,
    content: String,
    language: String = "Kotlin",
    tags: List<String> = emptyList(),
    updatedAt: String = "2026-05-01T10:00:00Z",
  ): GistWithFiles {
    val entity =
      GistEntity(
        id = id,
        description = description,
        htmlUrl = "https://gist.github.com/$id",
        url = "https://api.github.com/gists/$id",
        createdAt = updatedAt,
        updatedAt = updatedAt,
        nodeId = "node_$id",
        isPublic = true,
        isPinned = false,
        isLocalOnly = false,
        isDirty = false,
        ownerLogin = "dev",
        ownerId = 1,
        ownerAvatarUrl = "",
        tags = tags,
      )
    val file =
      GistFileEntity(
        fileId = "file_$id",
        gistId = id,
        filename = filename,
        type = "text/plain",
        language = language,
        rawUrl = "",
        size = content.length.toLong(),
        content = content,
      )
    return GistWithFiles(gist = entity, files = listOf(file))
  }

  @Test
  fun roomFts4_supportsMultiWordPrefixQuotedPhraseCamelCaseAndFieldPrefixes() =
    runTest(testDispatcher) {
      val retrofitGist =
        sampleGist(
          id = "g_retrofit",
          description = "Android Retrofit Networking Client",
          filename = "NetworkClient.kt",
          content = "class OkHttpClientFactory {\n  fun buildInterceptor() = true\n}",
          tags = listOf("network", "http"),
        )
      val roomGist =
        sampleGist(
          id = "g_room",
          description = "Room Database Offline Cache",
          filename = "script_quantum.py",
          content = "abstract class AppDatabase : RoomDatabase()\nval result = a -> b",
          language = "Python",
          tags = listOf("storage", "sqlite"),
        )
      db.gistDao().upsertGistWithFiles(retrofitGist.gist, retrofitGist.files)
      db.gistDao().upsertGistWithFiles(roomGist.gist, roomGist.files)

      // 1. Direct SQLite FTS4 MATCH: multi-word across description + file content
      val ftsMulti = GistFullTextSearchEngine.buildFtsMatchQuery("retrofit interceptor")!!
      val multiHits = db.gistDao().searchLocalGistsFtsDirect(ftsMulti)
      assertEquals(listOf("g_retrofit"), multiHits.map { it.gist.id })

      // 2. Direct SQLite FTS4 MATCH: camelCase identifier expansion ("AppDatabase" -> "Database")
      val ftsCamel = GistFullTextSearchEngine.buildFtsMatchQuery("Database")!!
      val camelHits = db.gistDao().searchLocalGistsFtsDirect(ftsCamel)
      assertEquals(listOf("g_room"), camelHits.map { it.gist.id })

      // 3. Direct SQLite FTS4 MATCH: snake_case prefix ("script_quantum.py" -> "quant")
      val ftsSnake = GistFullTextSearchEngine.buildFtsMatchQuery("file:quant")!!
      val snakeHits = db.gistDao().searchLocalGistsFtsDirect(ftsSnake)
      assertEquals(listOf("g_room"), snakeHits.map { it.gist.id })

      // 4. Quoted exact phrase
      val phraseHits = repository.searchLocalGists("\"Room Database\"").first()
      assertEquals(listOf("g_room"), phraseHits.map { it.gist.id })

      val nonPhraseHits = repository.searchLocalGists("\"Room Offline\"").first()
      assertTrue(nonPhraseHits.isEmpty())

      // 5. Field prefix filters (tag:, code:)
      val tagHits = repository.searchLocalGists("tag:sqlite").first()
      assertEquals(listOf("g_room"), tagHits.map { it.gist.id })

      val codeHits = repository.searchLocalGists("code:OkHttpClientFactory").first()
      assertEquals(listOf("g_retrofit"), codeHits.map { it.gist.id })

      // 6. Symbol-only fallback & dangerous FTS4 syntax chars + uppercase boolean words never crash
      val arrowHits = repository.searchLocalGists("->").first()
      assertEquals(listOf("g_room"), arrowHits.map { it.gist.id })

      val syntaxSafeHits = repository.searchLocalGists("foo(bar): -baz* AND OR NOT NEAR").first()
      assertTrue(syntaxSafeHits.isEmpty())
    }

  @Test
  fun repository_encryptedGistsRemainSearchableViaRoomFts4AndStayInSyncAcrossCrud() =
    runTest(testDispatcher) {
      // Create draft with AES-256-GCM encryption enabled while offline (no token)
      val draftId =
        repository.createLocalDraft(
          description = "Encrypted Vault Utilities",
          files =
            listOf(
              "CipherHelper.kt" to
                "package crypto\nfun deriveMasterKey(salt: String): ByteArray = ByteArray(32)",
            ),
          isPublic = false,
          isPinned = false,
          tags = listOf("security"),
        )

      // Confirm raw Room file content is encrypted ciphertext
      val rawRow = db.gistDao().getGistById(draftId)!!
      assertTrue(rawRow.files.first().content.startsWith("GIST_ENC_v1:"))

      // Yet native SQLite FTS4 finds decrypted plaintext identifier directly!
      val ftsQuery = GistFullTextSearchEngine.buildFtsMatchQuery("deriveMasterKey")!!
      val directFtsHits = db.gistDao().searchLocalGistsFtsDirect(ftsQuery)
      assertEquals(listOf(draftId), directFtsHits.map { it.gist.id })

      // Repository search returns decrypted files
      val repoHits = repository.searchLocalGists("MasterKey").first()
      assertEquals(1, repoHits.size)
      assertTrue(repoHits.first().files.first().content.contains("deriveMasterKey"))

      // Tag update reindexes FTS4
      repository.updateGistTags(draftId, listOf("security", "aes256"))
      val ftsTagQuery = GistFullTextSearchEngine.buildFtsMatchQuery("aes256", SearchScope.TAGS)!!
      assertEquals(
        listOf(draftId),
        db.gistDao().searchLocalGistsFtsDirect(ftsTagQuery).map { it.gist.id },
      )

      // Simulated v8->v9 migration: wipe gists_fts, verify ensureFullTextIndexReady rebuilds index
      db.gistDao().clearAllFts()
      assertEquals(0, db.gistDao().countFtsEntries())
      repository.ensureFullTextIndexReady()
      assertEquals(1, db.gistDao().countFtsEntries())
      assertEquals(
        listOf(draftId),
        db.gistDao().searchLocalGistsFtsDirect(ftsQuery).map { it.gist.id },
      )

      // Explicit rebuild returns indexed count
      assertEquals(1, repository.rebuildFullTextSearchIndex())

      // Deleting local draft removes it from both gists and gists_fts
      val snapshot = repository.getGist(draftId)!!
      repository.deleteGist(draftId)
      assertEquals(0, db.gistDao().countFtsEntries())
      assertTrue(repository.searchLocalGists("deriveMasterKey").first().isEmpty())

      // Restoring re-populates FTS4 with decrypted searchable text
      repository.restoreGist(snapshot)
      assertEquals(1, db.gistDao().countFtsEntries())
      assertEquals(
        listOf(draftId),
        repository.searchLocalGists("deriveMasterKey").first().map { it.gist.id },
      )
    }

  @Test
  fun viewModel_reactiveOfflineFullTextSearch_ranksAndFiltersByScope() =
    runTest(testDispatcher) {
      val bodyOnlyId =
        repository.createLocalDraft(
          description = "Misc Utilities",
          files = listOf("Helpers.kt" to "val note = \"coroutines flow dispatcher\""),
          isPublic = true,
          isPinned = false,
          tags = listOf("utils"),
        )
      val filenameHitId =
        repository.createLocalDraft(
          description = "Kotlin Coroutines Guide",
          files = listOf("CoroutinesFlow.kt" to "fun runFlow() = Unit"),
          isPublic = true,
          isPinned = false,
          tags = listOf("coroutines"),
        )

      val viewModel = GistViewModel(repository, configPrefs, AppConfigurationImpl())
      advanceUntilIdle()

      // Search "coroutines" -> filename+description hit ranks above body-only hit
      viewModel.updateSearchQuery("coroutines")
      advanceUntilIdle()
      assertEquals(listOf(filenameHitId, bodyOnlyId), viewModel.gists.value.map { it.gist.id })

      // Narrow scope to FILENAME -> only CoroutinesFlow.kt remains
      viewModel.updateSearchScope(SearchScope.FILENAME)
      advanceUntilIdle()
      assertEquals(listOf(filenameHitId), viewModel.gists.value.map { it.gist.id })

      // Narrow scope to CONTENT -> body-only gist matches "dispatcher"
      viewModel.updateSearchScope(SearchScope.CONTENT)
      viewModel.updateSearchQuery("dispatcher")
      advanceUntilIdle()
      assertEquals(listOf(bodyOnlyId), viewModel.gists.value.map { it.gist.id })
    }

  @Test
  fun homeScreen_and_localGistsScreen_renderScopeChipsAndHighlightedMatchSnippets() {
    val g1 =
      sampleGist(
        id = "ui_1",
        description = "Offline Sync Worker",
        filename = "SyncEngine.kt",
        content = "line1\nval retryPolicy = ExponentialBackoff()\nline3",
        tags = listOf("workmanager"),
      )
    val g2 =
      sampleGist(
        id = "ui_2",
        description = "Compose Theme Tokens",
        filename = "Theme.kt",
        content = "val primaryColor = Color.Blue",
        tags = listOf("compose"),
      )

    composeTestRule.setContent {
      var query by remember { mutableStateOf("sync ExponentialBackoff") }
      var scope by remember { mutableStateOf(SearchScope.ALL) }
      HomeScreen(
        gists = listOf(g1, g2),
        searchQuery = query,
        onSearchQueryChange = { query = it },
        searchScope = scope,
        onSearchScopeChange = { scope = it },
        onTogglePin = {},
        onToggleStar = {},
        onEdit = {},
        onDelete = {},
        onPreview = {},
      )
    }

    // Multi-word search across description ("Sync") + code body ("ExponentialBackoff") matches ui_1
    composeTestRule.onNodeWithTag("search_scope_bar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("offline_fts_match_count").assertIsDisplayed()
    composeTestRule.onNodeWithTag("gist_card_ui_1").assertExists()
    composeTestRule.onNodeWithTag("gist_card_ui_2").assertDoesNotExist()
    composeTestRule
      .onNodeWithTag("search_match_snippet_ui_1", useUnmergedTree = true)
      .assertIsDisplayed()
    composeTestRule
      .onNodeWithText("Match in SyncEngine.kt · Line 2", useUnmergedTree = true)
      .assertIsDisplayed()

    // Switching scope to Tags excludes ui_1 (tags only contain "workmanager")
    composeTestRule.onNodeWithTag("search_scope_chip_tags").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("gist_card_ui_1").assertDoesNotExist()
    composeTestRule.onNodeWithText("No Matching Gists").assertIsDisplayed()

    // Verify snippet extraction utility directly
    val snippet = GistFullTextSearchEngine.extractMatchSnippet(g1, "ExponentialBackoff")
    assertNotNull(snippet)
    assertEquals("SyncEngine.kt", snippet!!.filename)
    assertEquals(2, snippet.lineNumber)
    assertFalse(snippet.snippetText.isBlank())
  }

  @Test
  fun localGistsScreen_multiTermSearch_rendersOfflineFtsBarAndCodeSnippet() {
    val g1 =
      sampleGist(
        id = "local_fts_1",
        description = "SQLite FTS Helper",
        filename = "SearchIndex.kt",
        content = "fun queryFtsVirtualTable() = \"MATCH\"",
        tags = listOf("room"),
      )
    val g2 =
      sampleGist(
        id = "local_fts_2",
        description = "Unrelated CSS",
        filename = "styles.css",
        content = "body { margin: 0; }",
        language = "CSS",
        tags = listOf("web"),
      )

    composeTestRule.setContent {
      var query by remember { mutableStateOf("sqlite VirtualTable") }
      LocalGistsScreen(
        gists = listOf(g1, g2),
        searchQuery = query,
        onSearchQueryChange = { query = it },
        onTogglePin = {},
        onToggleStar = {},
        onEdit = {},
        onDelete = {},
        onPreview = {},
      )
    }

    composeTestRule.onNodeWithTag("search_scope_bar").assertIsDisplayed()
    composeTestRule.onNodeWithTag("local_gist_card_local_fts_1").assertExists()
    composeTestRule.onNodeWithTag("local_gist_card_local_fts_2").assertDoesNotExist()
    composeTestRule
      .onNodeWithTag("search_match_snippet_local_fts_1", useUnmergedTree = true)
      .assertIsDisplayed()
  }
}
