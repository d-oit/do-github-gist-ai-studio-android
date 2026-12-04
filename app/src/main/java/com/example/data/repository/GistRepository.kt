package com.example.data.repository

import com.example.core.security.GistContentEncryptor
import com.example.core.util.UtcTimeFormatter
import com.example.data.local.dao.GistCommentDao
import com.example.data.local.dao.GistDao
import com.example.data.local.dao.SearchHistoryDao
import com.example.data.local.dao.SyncHistoryDao
import com.example.data.local.entity.GistCommentEntity
import com.example.data.local.entity.GistEntity
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.entity.GistWithFiles
import com.example.data.local.entity.SearchHistoryEntity
import com.example.data.local.entity.SyncHistoryEntity
import com.example.data.local.pref.ConfigPrefs
import com.example.data.local.search.GistFullTextSearchEngine
import com.example.data.local.search.SearchScope
import com.example.data.remote.api.GitHubApiService
import com.example.data.remote.api.GitHubApiServiceToGistApiAdapter
import com.example.data.remote.api.GitHubPagination
import com.example.data.remote.api.GithubGistApi
import com.example.data.remote.api.GithubGistApiAdapter
import com.example.data.remote.cache.EtagCacheStore
import com.example.data.remote.model.GistOwnerResponse
import com.example.data.remote.model.GistResponse
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import okhttp3.Cache

class GistRepository(
  val gistDao: GistDao,
  val apiService: GitHubApiService,
  val configPrefs: ConfigPrefs,
  val searchHistoryDao: SearchHistoryDao? = null,
  val contentEncryptor: GistContentEncryptor? = null,
  val syncHistoryDao: SyncHistoryDao? = null,
  val etagCacheStore: EtagCacheStore? = null,
  val httpCache: Cache? = null,
  val gistCommentDao: GistCommentDao? = null,
) {
  companion object {
    private const val TOKEN_MISSING_MSG = "GitHub token is not configured"
    private const val HTTP_NO_CONTENT = 204
    private const val HTTP_NOT_MODIFIED = 304
    private const val HTTP_NOT_FOUND = 404
    private const val DEFAULT_RECENT_SEARCH_LIMIT = 10
  }

  val githubGistApi: GithubGistApi
    get() =
      (apiService as? GithubGistApiAdapter)?.gistApi ?: GitHubApiServiceToGistApiAdapter(apiService)

  constructor(
    gistDao: GistDao,
    githubGistApi: GithubGistApi,
    configPrefs: ConfigPrefs,
    searchHistoryDao: SearchHistoryDao? = null,
    contentEncryptor: GistContentEncryptor? = null,
    syncHistoryDao: SyncHistoryDao? = null,
    etagCacheStore: EtagCacheStore? = null,
    httpCache: Cache? = null,
    gistCommentDao: GistCommentDao? = null,
  ) : this(
    gistDao = gistDao,
    apiService = GithubGistApiAdapter(githubGistApi),
    configPrefs = configPrefs,
    searchHistoryDao = searchHistoryDao,
    contentEncryptor = contentEncryptor,
    syncHistoryDao = syncHistoryDao,
    etagCacheStore = etagCacheStore,
    httpCache = httpCache,
    gistCommentDao = gistCommentDao,
  )

  internal val syncMutex = Mutex()

  private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
  val syncStatus: StateFlow<SyncStatus> = _syncStatus.asStateFlow()

  private val _activeConflict = MutableStateFlow<ConflictGistData?>(null)
  val activeConflict: StateFlow<ConflictGistData?> = _activeConflict.asStateFlow()

  fun setActiveConflict(conflict: ConflictGistData?) {
    _activeConflict.value = conflict
  }

  fun encryptContent(content: String): String = contentEncryptor?.encrypt(content) ?: content

  fun decryptContent(content: String): String = contentEncryptor?.decrypt(content) ?: content

  internal fun decryptGist(gistWithFiles: GistWithFiles): GistWithFiles {
    val decryptedFiles =
      gistWithFiles.files.map { file -> file.copy(content = decryptContent(file.content)) }
    return gistWithFiles.copy(files = decryptedFiles)
  }

  private fun decryptGistWithFiles(gistWithFiles: GistWithFiles?): GistWithFiles? =
    gistWithFiles?.let {
      decryptGist(it)
    }

  internal fun decryptGistWithFilesList(list: List<GistWithFiles>): List<GistWithFiles> = list.map {
    decryptGist(it)
  }

  private fun hasConfiguredToken(): Boolean = configPrefs.getGithubToken().trim().isNotEmpty()

  val searchHistory: Flow<List<SearchHistoryEntity>> =
    searchHistoryDao?.observeRecentSearchHistory() ?: flowOf(emptyList())

  suspend fun getRecentSearches(
    limit: Int = DEFAULT_RECENT_SEARCH_LIMIT,
  ): List<SearchHistoryEntity> = searchHistoryDao?.getRecentSearchHistory(limit) ?: emptyList()

  suspend fun saveSearchQuery(query: String) {
    if (query.isBlank()) return
    searchHistoryDao?.insertSearchQuery(
      SearchHistoryEntity(query = query.trim(), timestamp = System.currentTimeMillis()),
    )
  }

  suspend fun deleteSearchQuery(query: String) {
    searchHistoryDao?.deleteSearchQuery(query)
  }

  suspend fun clearSearchHistory() {
    searchHistoryDao?.clearAllSearchHistory()
  }

  val syncHistory: Flow<List<SyncHistoryEntity>> =
    syncHistoryDao?.observeRecentSyncHistory() ?: flowOf(emptyList())

  suspend fun recordSyncEvent(
    status: String,
    message: String,
    syncedCount: Int = 0,
    failedCount: Int = 0,
    cachedCount: Int = 0,
    trigger: String = "MANUAL",
    timestamp: Long = System.currentTimeMillis(),
  ) {
    syncHistoryDao?.insertSyncEvent(
      SyncHistoryEntity(
        timestamp = timestamp,
        status = status,
        message = message,
        syncedCount = syncedCount,
        failedCount = failedCount,
        cachedGistsCount = cachedCount,
        trigger = trigger,
      ),
    )
  }

  suspend fun deleteSyncEvent(id: Long) {
    syncHistoryDao?.deleteSyncEventById(id)
  }

  suspend fun clearSyncHistory() {
    syncHistoryDao?.clearSyncHistory()
  }

  init {
    val lastError = configPrefs.getLastSyncError()
    val lastTime = configPrefs.getLastSyncTime()
    if (lastError != null) {
      _syncStatus.value = SyncStatus.Error(lastError, lastTime)
    } else if (lastTime > 0) {
      _syncStatus.value = SyncStatus.Success("Synced", lastTime)
    }
  }

  fun updateSyncStatus(status: SyncStatus) {
    _syncStatus.value = status
    when (status) {
      is SyncStatus.Error -> {
        configPrefs.setLastSyncError(status.errorMessage)
        configPrefs.setLastSyncTime(status.timestamp)
      }
      is SyncStatus.Success -> {
        configPrefs.setLastSyncError(null)
        configPrefs.setLastSyncTime(status.timestamp)
      }
      else -> {}
    }
  }

  fun clearSyncStatus() {
    _syncStatus.value = SyncStatus.Idle
    configPrefs.setLastSyncError(null)
  }

  val allGists: Flow<List<GistWithFiles>> =
    gistDao.observeAllGists().map { list ->
      list.filter { !it.gist.isDeleted }.map { decryptGist(it) }
    }
  val unsynchronizedGists: Flow<List<GistWithFiles>> =
    gistDao.observeUnsynchronizedGists().map { decryptGistWithFilesList(it) }

  suspend fun getUnsynchronizedGists(): List<GistWithFiles> =
    decryptGistWithFilesList(gistDao.getUnsynchronizedGists())

  val unsynchronizedComments: Flow<List<GistCommentEntity>> =
    gistCommentDao?.observeUnsynchronizedComments() ?: flowOf(emptyList())

  suspend fun getUnsynchronizedComments(): List<GistCommentEntity> =
    gistCommentDao?.getUnsynchronizedComments() ?: emptyList()

  /**
   * Executes offline full-text search powered by Room SQLite FTS4 (`gists_fts`) with decrypted
   * fallback and relevance ranking across description, tags, filenames, languages, and content.
   */
  fun searchLocalGists(
    query: String,
    scope: SearchScope = SearchScope.ALL,
  ): Flow<List<GistWithFiles>> = searchLocalGistsFullText(query, scope)

  fun observeGist(id: String): Flow<GistWithFiles?> =
    gistDao.observeGistById(id).map { decryptGistWithFiles(it) }

  suspend fun getGist(id: String): GistWithFiles? = decryptGistWithFiles(gistDao.getGistById(id))

  suspend fun updateGistTags(id: String, tags: List<String>) {
    gistDao.updateTags(id, tags)
    reindexGistFts(id)
  }

  suspend fun fetchUserProfile(): Result<GistOwnerResponse> {
    if (!hasConfiguredToken()) {
      return Result.failure(Exception(TOKEN_MISSING_MSG))
    }
    return try {
      val userProfile = apiService.getAuthenticatedUser()
      userProfile.login?.let { configPrefs.setOwnerLogin(it) }
      userProfile.avatarUrl?.let { configPrefs.setOwnerAvatarUrl(it) }
      userProfile.id?.let { configPrefs.setOwnerId(it) }
      Result.success(userProfile)
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun fetchGistsDirectly(
    page: Int = GitHubPagination.MIN_PAGE,
    perPage: Int = configPrefs.getGistsPerPage(),
  ): Result<List<GistResponse>> {
    if (!hasConfiguredToken()) {
      return Result.failure(Exception(TOKEN_MISSING_MSG))
    }
    val safePage = GitHubPagination.sanitizePage(page)
    val safePerPage = GitHubPagination.sanitizePerPage(perPage)
    return try {
      Result.success(apiService.getGists(page = safePage, perPage = safePerPage))
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun fetchRemoteGist(id: String): Result<GistResponse> {
    if (!hasConfiguredToken()) {
      return Result.failure(Exception(TOKEN_MISSING_MSG))
    }
    return try {
      Result.success(apiService.getGist(id))
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun fetchRemoteGistRevision(id: String, sha: String): Result<GistResponse> {
    if (!hasConfiguredToken()) {
      return Result.failure(Exception(TOKEN_MISSING_MSG))
    }
    return try {
      Result.success(apiService.getGistRevision(id, sha))
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun fetchFromRemote(): Result<Unit> {
    return fetchFromRemoteConditional(
        page = GitHubPagination.MIN_PAGE,
        perPage = configPrefs.getGistsPerPage(),
      )
      .map {}
  }

  suspend fun fetchFromRemotePaginated(page: Int, perPage: Int): Result<Unit> {
    return fetchFromRemoteConditional(page = page, perPage = perPage).map {}
  }

  internal suspend fun fetchAndPersistRemoteResponses(responses: List<GistResponse>) {
    // Collect existing dirty / local states to avoid overwriting them
    val unsyncedIds = gistDao.getUnsynchronizedGists().map { it.gist.id }.toSet()

    for (response in responses) {
      val id = response.id ?: continue
      if (unsyncedIds.contains(id)) continue

      val previousLocal = gistDao.getGistById(id)
      val savedEtag =
        if (previousLocal != null && previousLocal.files.isNotEmpty()) {
          getGistDetailEtag(id)
        } else {
          null
        }

      // Conditionally fetch full gist details using stored per-gist ETag to skip unchanged bodies
      val detailResponse =
        try {
          apiService.getGistWithResponse(id = id, ifNoneMatch = savedEtag)
        } catch (e: Exception) {
          null
        }

      if (
        detailResponse != null &&
          detailResponse.code() == HTTP_NOT_MODIFIED &&
          previousLocal != null
      ) {
        continue
      }

      val fullGist =
        if (detailResponse != null && detailResponse.isSuccessful) {
          val detailEtag = detailResponse.headers()["ETag"] ?: detailResponse.headers()["etag"]
          if (!detailEtag.isNullOrBlank()) {
            saveGistDetailEtag(id, detailEtag)
          }
          detailResponse.body() ?: response
        } else {
          response // fallback to shallow info if details fail
        }

      val isPinned = previousLocal?.gist?.isPinned ?: false
      val isStarred =
        if (previousLocal?.gist?.isStarredDirty == true) {
          previousLocal.gist.isStarred
        } else {
          try {
            apiService.checkIsStarred(id).code() == HTTP_NO_CONTENT
          } catch (e: Exception) {
            previousLocal?.gist?.isStarred ?: false
          }
        }
      val isStarredDirty = previousLocal?.gist?.isStarredDirty ?: false

      saveResponseToDb(
        response = fullGist,
        isPinned = isPinned,
        isLocalOnly = false,
        isDirty = false,
        isStarred = isStarred,
        isStarredDirty = isStarredDirty,
      )
    }
  }

  suspend fun createLocalDraft(
    description: String,
    files: List<Pair<String, String>>, // filename to content
    isPublic: Boolean,
    isPinned: Boolean,
    tags: List<String> = emptyList(),
  ): String {
    val tempId = "draft_" + UUID.randomUUID().toString()
    val now = UtcTimeFormatter.nowIsoUtc()

    val gistEntity =
      GistEntity(
        id = tempId,
        description = description,
        htmlUrl = "",
        url = "",
        createdAt = now,
        updatedAt = now,
        nodeId = "",
        isPublic = isPublic,
        isPinned = isPinned,
        isLocalOnly = true,
        isDirty = false,
        tags = tags,
        ownerLogin = configPrefs.getOwnerLogin(),
        ownerId = configPrefs.getOwnerId(),
        ownerAvatarUrl = configPrefs.getOwnerAvatarUrl(),
      )

    val plainFiles = files.map { (name, content) ->
      GistFileEntity(
        fileId = UUID.randomUUID().toString(),
        gistId = tempId,
        filename = name,
        type = "text/plain",
        language = detectLanguage(name, content),
        rawUrl = "",
        size = content.length.toLong(),
        content = content,
      )
    }
    val encryptedFiles = plainFiles.map { file ->
      file.copy(content = encryptContent(file.content))
    }
    val ftsEntry = GistFullTextSearchEngine.buildFtsEntity(gistEntity, plainFiles)

    gistDao.upsertGistWithFilesAndFts(gistEntity, encryptedFiles, ftsEntry)
    return tempId
  }

  suspend fun updateGistLocal(
    id: String,
    description: String,
    files: List<Pair<String, String>>,
    isPublic: Boolean,
    isPinned: Boolean,
    tags: List<String> = emptyList(),
  ) {
    val previous = gistDao.getGistById(id) ?: return
    val now = UtcTimeFormatter.nowIsoUtc()
    val baselineSyncedAt =
      if (previous.gist.isLocalOnly) {
        ""
      } else {
        previous.gist.lastSyncedUpdatedAt.ifBlank { previous.gist.updatedAt }
      }

    val gistEntity =
      previous.gist.copy(
        description = description,
        isPublic = isPublic,
        isPinned = isPinned,
        isDirty = !previous.gist.isLocalOnly, // only dirty if it was already synced
        tags = tags,
        updatedAt = now,
        lastSyncedUpdatedAt = baselineSyncedAt,
      )

    val plainFiles = files.map { (name, content) ->
      GistFileEntity(
        fileId = UUID.randomUUID().toString(),
        gistId = id,
        filename = name,
        type = "text/plain",
        language = detectLanguage(name, content),
        rawUrl = "",
        size = content.length.toLong(),
        content = content,
      )
    }
    val encryptedFiles = plainFiles.map { file ->
      file.copy(content = encryptContent(file.content))
    }
    val ftsEntry = GistFullTextSearchEngine.buildFtsEntity(gistEntity, plainFiles)

    gistDao.upsertGistWithFilesAndFts(gistEntity, encryptedFiles, ftsEntry)
  }

  suspend fun togglePin(id: String) {
    val previous = gistDao.getGistById(id) ?: return
    gistDao.updatePinState(id = id, isPinned = !previous.gist.isPinned)
  }

  suspend fun toggleStar(id: String): Result<Unit> = toggleStarWithStatus(id).map {}

  suspend fun deleteGist(id: String): Result<Unit> {
    val gist = gistDao.getGistById(id) ?: return Result.failure(Exception("Gist not found"))
    if (gist.gist.isLocalOnly) {
      gistDao.deleteGistAndFtsById(id)
      gistCommentDao?.deleteCommentsForGist(id)
      return Result.success(Unit)
    }

    if (!hasConfiguredToken() || configPrefs.isOfflineOnly()) {
      // Offline delete: flag as pending deletion locally and remove from FTS index
      gistDao.insertGist(gist.gist.copy(isDeleted = true))
      gistDao.deleteFtsByGistId(id)
      return Result.success(Unit)
    }

    return try {
      val response = apiService.deleteGist(id)
      if (response.isSuccessful || response.code() == HTTP_NOT_FOUND) {
        gistDao.deleteGistAndFtsById(id)
        gistCommentDao?.deleteCommentsForGist(id)
        invalidateListEtags(gistId = id)
        Result.success(Unit)
      } else {
        Result.failure(Exception("Failed to delete from GitHub: ${response.message()}"))
      }
    } catch (e: Exception) {
      // Network failure: flag as pending deletion locally and remove from FTS index
      gistDao.insertGist(gist.gist.copy(isDeleted = true))
      gistDao.deleteFtsByGistId(id)
      Result.success(Unit)
    }
  }

  suspend fun forkGist(id: String): Result<Unit> {
    if (!hasConfiguredToken()) {
      return Result.failure(Exception(TOKEN_MISSING_MSG))
    }
    return try {
      val response = apiService.forkGist(id)
      val newId = response.id ?: return Result.failure(Exception("Forked Gist response has no ID"))

      // Fetch details for the newly created fork to get the full contents of the files
      val fullGist =
        try {
          apiService.getGist(newId)
        } catch (e: Exception) {
          response
        }

      saveResponseToDb(
        response = fullGist,
        isPinned = false,
        isLocalOnly = false,
        isDirty = false,
        isStarred = false,
        isStarredDirty = false,
      )
      invalidateListEtags(gistId = newId)
      Result.success(Unit)
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  suspend fun restoreGist(gistWithFiles: GistWithFiles) {
    val restoredGist = gistWithFiles.gist.copy(isDeleted = false)
    val plainFiles =
      gistWithFiles.files.map { file -> file.copy(content = decryptContent(file.content)) }
    val reEncryptedFiles = plainFiles.map { file ->
      file.copy(content = encryptContent(file.content))
    }
    val ftsEntry = GistFullTextSearchEngine.buildFtsEntity(restoredGist, plainFiles)
    gistDao.upsertGistWithFilesAndFts(restoredGist, reEncryptedFiles, ftsEntry)
  }

  suspend fun clearAllLocalData() {
    gistDao.clearAllData()
    gistCommentDao?.deleteAllComments()
    searchHistoryDao?.clearAllSearchHistory()
    syncHistoryDao?.clearSyncHistory()
    GistRevisionSnapshotCache.clear()
    clearAllCachedEtagsAndHttpCache()
  }

  fun clearAllCachedEtagsAndHttpCache() {
    configPrefs.clearAllEtags()
    etagCacheStore?.clearAll()
    try {
      httpCache?.evictAll()
    } catch (_: IOException) {
      // Ignore transient disk eviction errors during logout/reset
    }
  }

  fun detectLanguage(filename: String, content: String? = null): String {
    return LanguageDetector.detectLanguage(filename, content)
  }

  fun detectLanguageResult(filename: String, content: String? = null): LanguageDetectionResult {
    return LanguageDetector.detectLanguageResult(filename, content)
  }
}
