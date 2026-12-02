package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.config.AppConfiguration
import com.example.data.local.dao.GistDao
import com.example.data.local.entity.GistWithFiles
import com.example.data.local.pref.ConfigPrefs
import com.example.data.local.search.SearchScope
import com.example.data.repository.GistRepository
import com.example.data.repository.ensureFullTextIndexReady
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GistViewModel(
  val repository: GistRepository,
  val configPrefs: ConfigPrefs,
  val appConfiguration: AppConfiguration,
  private val networkConnectivityMonitor: com.example.core.network.NetworkConnectivityMonitor? =
    null,
) : ViewModel() {

  val gistDao: GistDao
    get() = repository.gistDao

  private val _gists = MutableStateFlow<List<GistWithFiles>>(emptyList())
  val gists: StateFlow<List<GistWithFiles>> = _gists.asStateFlow()

  private val _searchQuery = MutableStateFlow("")
  val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

  private val _searchScope = MutableStateFlow(SearchScope.ALL)
  val searchScope: StateFlow<SearchScope> = _searchScope.asStateFlow()

  private val _selectedTag = MutableStateFlow<String?>(null)
  val selectedTag: StateFlow<String?> = _selectedTag.asStateFlow()

  private val _sortOption = MutableStateFlow(GistSortOption.RECENTLY_UPDATED)
  val sortOption: StateFlow<GistSortOption> = _sortOption.asStateFlow()

  private val _showStarredOnly = MutableStateFlow(false)
  val showStarredOnly: StateFlow<Boolean> = _showStarredOnly.asStateFlow()

  val allTags: StateFlow<List<String>> =
    repository.allGists
      .map { list -> list.flatMap { it.gist.tags }.filter { it.isNotBlank() }.distinct().sorted() }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList(),
      )

  val searchHistory: StateFlow<List<com.example.data.local.entity.SearchHistoryEntity>> =
    repository.searchHistory.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = emptyList(),
    )

  val syncHistory: StateFlow<List<com.example.data.local.entity.SyncHistoryEntity>> =
    repository.syncHistory.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = emptyList(),
    )

  @Suppress("VariableNaming") internal val _isRefreshing = MutableStateFlow(false)
  val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

  @Suppress("VariableNaming") internal val _isSyncing = MutableStateFlow(false)
  val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

  @Suppress("VariableNaming") internal val _isDirectImporting = MutableStateFlow(false)
  val isDirectImporting: StateFlow<Boolean> = _isDirectImporting.asStateFlow()

  private val _isOnline = MutableStateFlow(networkConnectivityMonitor?.isOnline?.value ?: true)
  val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

  fun setOnlineState(online: Boolean) {
    _isOnline.value = online
  }

  @Suppress("VariableNaming")
  internal val _isOfflineOnly = MutableStateFlow(configPrefs.isOfflineOnly())
  val isOfflineOnly: StateFlow<Boolean> = _isOfflineOnly.asStateFlow()

  @Suppress("VariableNaming") internal val _statusMessage = MutableStateFlow<String?>(null)
  val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

  @Suppress("VariableNaming") internal val _errorMessage = MutableStateFlow<String?>(null)
  val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

  val activeConflict: StateFlow<com.example.data.repository.ConflictGistData?> =
    repository.activeConflict

  @Suppress("VariableNaming") internal val _isResolvingConflict = MutableStateFlow(false)
  val isResolvingConflict: StateFlow<Boolean> = _isResolvingConflict.asStateFlow()

  private val _recentlyDeletedGist = MutableStateFlow<GistWithFiles?>(null)
  val recentlyDeletedGist: StateFlow<GistWithFiles?> = _recentlyDeletedGist.asStateFlow()

  private val _pendingDeleteEvent = MutableStateFlow<GistWithFiles?>(null)
  val pendingDeleteEvent: StateFlow<GistWithFiles?> = _pendingDeleteEvent.asStateFlow()

  fun clearPendingDeleteEvent() {
    _pendingDeleteEvent.value = null
  }

  val syncStatus: StateFlow<com.example.data.repository.SyncStatus> = repository.syncStatus

  val lastSyncTime: StateFlow<Long> =
    repository.syncStatus
      .map { status ->
        when (status) {
          is com.example.data.repository.SyncStatus.Success -> status.timestamp
          is com.example.data.repository.SyncStatus.Error -> status.timestamp
          else -> configPrefs.getLastSyncTime()
        }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = configPrefs.getLastSyncTime(),
      )

  // Config form states
  @Suppress("VariableNaming") internal val _token = MutableStateFlow(configPrefs.getGithubToken())
  val token: StateFlow<String> = _token.asStateFlow()

  @Suppress("VariableNaming")
  internal val _ownerLogin = MutableStateFlow(configPrefs.getOwnerLogin())
  val ownerLogin: StateFlow<String> = _ownerLogin.asStateFlow()

  @Suppress("VariableNaming")
  internal val _ownerAvatar = MutableStateFlow(configPrefs.getOwnerAvatarUrl())
  val ownerAvatar: StateFlow<String> = _ownerAvatar.asStateFlow()

  @Suppress("VariableNaming") internal val _isFetchingProfile = MutableStateFlow(false)
  val isFetchingProfile: StateFlow<Boolean> = _isFetchingProfile.asStateFlow()

  @Suppress("VariableNaming")
  internal val _tokenVerificationState =
    MutableStateFlow<TokenVerificationState>(TokenVerificationState.Idle)
  val tokenVerificationState: StateFlow<TokenVerificationState> =
    _tokenVerificationState.asStateFlow()

  @Suppress("VariableNaming") internal val _appTheme = MutableStateFlow(configPrefs.getTheme())
  val appTheme: StateFlow<String> = _appTheme.asStateFlow()

  // Remote direct API states
  @Suppress("VariableNaming")
  internal val _remoteGists =
    MutableStateFlow<List<com.example.data.remote.model.GistResponse>>(emptyList())
  val remoteGists: StateFlow<List<com.example.data.remote.model.GistResponse>> =
    _remoteGists.asStateFlow()

  @Suppress("VariableNaming") internal val _isFetchingRemote = MutableStateFlow(false)
  val isFetchingRemote: StateFlow<Boolean> = _isFetchingRemote.asStateFlow()

  @Suppress("VariableNaming") internal val _remoteError = MutableStateFlow<String?>(null)
  val remoteError: StateFlow<String?> = _remoteError.asStateFlow()

  @Suppress("VariableNaming") internal val _explorerMode = MutableStateFlow(ExplorerMode.MINE)
  val explorerMode: StateFlow<ExplorerMode> = _explorerMode.asStateFlow()

  @Suppress("VariableNaming") internal val _explorerUsername = MutableStateFlow("")
  val explorerUsername: StateFlow<String> = _explorerUsername.asStateFlow()

  @Suppress("VariableNaming") internal val _currentRemotePage = MutableStateFlow(1)
  val currentRemotePage: StateFlow<Int> = _currentRemotePage.asStateFlow()

  @Suppress("VariableNaming") internal val _hasMoreRemotePages = MutableStateFlow(true)
  val hasMoreRemotePages: StateFlow<Boolean> = _hasMoreRemotePages.asStateFlow()

  @Suppress("VariableNaming") internal val _isLoadingMoreGists = MutableStateFlow(false)
  val isLoadingMoreGists: StateFlow<Boolean> = _isLoadingMoreGists.asStateFlow()

  @Suppress("VariableNaming") internal val _totalKnownRemotePages = MutableStateFlow<Int?>(null)
  val totalKnownRemotePages: StateFlow<Int?> = _totalKnownRemotePages.asStateFlow()

  @Suppress("VariableNaming") internal val _loadMoreError = MutableStateFlow<String?>(null)
  val loadMoreError: StateFlow<String?> = _loadMoreError.asStateFlow()

  @Suppress("VariableNaming")
  internal val _gistsPerPage = MutableStateFlow(configPrefs.getGistsPerPage())
  val gistsPerPage: StateFlow<Int> = _gistsPerPage.asStateFlow()

  val periodicSyncEnabled: StateFlow<Boolean> = configPrefs.periodicSyncEnabledFlow
  val periodicSyncIntervalMinutes: StateFlow<Long> = configPrefs.periodicSyncIntervalMinutesFlow
  val wifiOnlySync: StateFlow<Boolean> = configPrefs.wifiOnlySyncFlow

  @Suppress("VariableNaming") internal val _explorerPage = MutableStateFlow(1)
  val explorerPage: StateFlow<Int> = _explorerPage.asStateFlow()

  @Suppress("VariableNaming") internal val _explorerHasMorePages = MutableStateFlow(false)
  val explorerHasMorePages: StateFlow<Boolean> = _explorerHasMorePages.asStateFlow()

  @Suppress("VariableNaming") internal val _isLoadingMoreRemote = MutableStateFlow(false)
  val isLoadingMoreRemote: StateFlow<Boolean> = _isLoadingMoreRemote.asStateFlow()

  private val _incomingAction = MutableStateFlow<com.example.core.intent.IncomingAppAction?>(null)
  val incomingAction: StateFlow<com.example.core.intent.IncomingAppAction?> =
    _incomingAction.asStateFlow()

  fun handleIncomingAction(action: com.example.core.intent.IncomingAppAction) {
    _incomingAction.value = action
  }

  fun clearIncomingAction() {
    _incomingAction.value = null
  }

  init {
    networkConnectivityMonitor?.let { monitor ->
      viewModelScope.launch { monitor.isOnline.collect { online -> _isOnline.value = online } }
    }
    viewModelScope.launch {
      repository.syncStatus.collect { status ->
        _isRefreshing.value = status is com.example.data.repository.SyncStatus.Syncing
      }
    }
    viewModelScope.launch { repository.ensureFullTextIndexReady() }
    viewModelScope.launch {
      combine(_searchQuery, _selectedTag, _searchScope) { query, tag, scope ->
          Triple(query, tag, scope)
        }
        .collectLatest { (query, tag, scope) ->
          val flow =
            if (query.isBlank()) {
              repository.allGists
            } else {
              repository.searchLocalGists(query.trim(), scope)
            }
          flow.collectLatest { list ->
            val filteredList =
              if (tag == null) {
                list
              } else {
                list.filter { it.gist.tags.contains(tag) }
              }
            _gists.value = filteredList
          }
        }
    }
    if (configPrefs.getGithubToken().trim().isNotEmpty()) {
      viewModelScope.launch {
        // Fetch user profile if details are anonymous or missing
        if (
          configPrefs.getOwnerLogin() == "anonymous" || configPrefs.getOwnerAvatarUrl().isEmpty()
        ) {
          repository.fetchUserProfile().onSuccess { profile ->
            val login = profile.login ?: "anonymous"
            val avatar = profile.avatarUrl ?: ""
            _ownerLogin.value = login
            _ownerAvatar.value = avatar
            configPrefs.setOwnerLogin(login)
            configPrefs.setOwnerAvatarUrl(avatar)
            profile.id?.let { configPrefs.setOwnerId(it) }
          }
        }
        // Pre-populate the direct API list of remote Gists
        fetchRemoteGistsDirectly()
      }
    }
  }

  fun updateSearchQuery(query: String) {
    _searchQuery.value = query
  }

  fun updateSearchScope(scope: SearchScope) {
    _searchScope.value = scope
  }

  fun updateSelectedTag(tag: String?) {
    _selectedTag.value = tag
  }

  fun updateSortOption(option: GistSortOption) {
    _sortOption.value = option
  }

  fun toggleShowStarredOnly() {
    _showStarredOnly.value = !_showStarredOnly.value
  }

  fun updateGistTags(id: String, tags: List<String>) {
    viewModelScope.launch { repository.updateGistTags(id, tags) }
  }

  fun clearMessages() {
    _statusMessage.value = null
    _errorMessage.value = null
  }

  @Suppress("VariableNaming")
  internal val _aiAnalysis = MutableStateFlow<com.example.ui.components.GistAiAnalysis?>(null)
  val aiAnalysis: StateFlow<com.example.ui.components.GistAiAnalysis?> = _aiAnalysis.asStateFlow()

  @Suppress("VariableNaming") internal val _isAnalyzingGist = MutableStateFlow(false)
  val isAnalyzingGist: StateFlow<Boolean> = _isAnalyzingGist.asStateFlow()

  // Gist Comments States
  @Suppress("VariableNaming") internal var _commentsObservationJob: kotlinx.coroutines.Job? = null

  @Suppress("VariableNaming") internal var _observedCommentsGistId: String? = null

  @Suppress("VariableNaming")
  internal val _commentsList =
    MutableStateFlow<List<com.example.data.remote.model.GistCommentResponse>>(emptyList())
  val commentsList: StateFlow<List<com.example.data.remote.model.GistCommentResponse>> =
    _commentsList.asStateFlow()

  @Suppress("VariableNaming")
  internal val _commentSyncStates =
    MutableStateFlow<Map<Long, com.example.data.local.entity.CommentSyncBadgeState>>(emptyMap())
  val commentSyncStates: StateFlow<Map<Long, com.example.data.local.entity.CommentSyncBadgeState>> =
    _commentSyncStates.asStateFlow()

  val pendingCommentCount: StateFlow<Int> =
    repository.unsynchronizedComments
      .map { it.size }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = 0,
      )

  @Suppress("VariableNaming") internal val _isLoadingComments = MutableStateFlow(false)
  val isLoadingComments: StateFlow<Boolean> = _isLoadingComments.asStateFlow()

  @Suppress("VariableNaming") internal val _commentsError = MutableStateFlow<String?>(null)
  val commentsError: StateFlow<String?> = _commentsError.asStateFlow()

  @Suppress("VariableNaming") internal val _isPostingComment = MutableStateFlow(false)
  val isPostingComment: StateFlow<Boolean> = _isPostingComment.asStateFlow()

  fun createGist(
    description: String,
    files: List<Pair<String, String>>,
    isPublic: Boolean,
    isPinned: Boolean,
    tags: List<String> = emptyList(),
  ) {
    viewModelScope.launch {
      clearMessages()
      if (files.isEmpty() || files.any { it.first.isBlank() }) {
        _errorMessage.value = "Filenames cannot be empty"
        return@launch
      }
      if (files.any { it.second.isBlank() }) {
        _errorMessage.value = "Content cannot be empty"
        return@launch
      }

      repository.createLocalDraft(
        description = description,
        files = files,
        isPublic = isPublic,
        isPinned = isPinned,
        tags = tags,
      )
      clearAutoSavedDraft(null)
      _statusMessage.value = "Draft created successfully"
    }
  }

  fun createGist(
    description: String,
    filename: String,
    content: String,
    isPublic: Boolean,
    isPinned: Boolean,
    tags: List<String> = emptyList(),
  ) = createGist(description, listOf(filename to content), isPublic, isPinned, tags)

  fun updateGist(
    id: String,
    description: String,
    files: List<Pair<String, String>>,
    isPublic: Boolean,
    isPinned: Boolean,
    tags: List<String> = emptyList(),
  ) {
    viewModelScope.launch {
      clearMessages()
      if (files.isEmpty() || files.any { it.first.isBlank() }) {
        _errorMessage.value = "Filenames cannot be empty"
        return@launch
      }
      if (files.any { it.second.isBlank() }) {
        _errorMessage.value = "Content cannot be empty"
        return@launch
      }

      repository.updateGistLocal(
        id = id,
        description = description,
        files = files,
        isPublic = isPublic,
        isPinned = isPinned,
        tags = tags,
      )
      clearAutoSavedDraft(id)
      _statusMessage.value = "Local changes saved"
    }
  }

  fun updateGist(
    id: String,
    description: String,
    filename: String,
    content: String,
    isPublic: Boolean,
    isPinned: Boolean,
    tags: List<String> = emptyList(),
  ) = updateGist(id, description, listOf(filename to content), isPublic, isPinned, tags)

  @Suppress("VariableNaming")
  internal val _starringGistIds = MutableStateFlow<Set<String>>(emptySet())
  val starringGistIds: StateFlow<Set<String>> = _starringGistIds.asStateFlow()

  fun togglePin(id: String) {
    viewModelScope.launch { repository.togglePin(id) }
  }

  fun toggleStar(id: String) {
    executeToggleStar(id)
  }

  fun deleteGist(id: String) {
    viewModelScope.launch {
      clearMessages()
      val itemToDelete = _gists.value.find { it.gist.id == id } ?: repository.getGist(id)
      if (itemToDelete != null) {
        _recentlyDeletedGist.value = itemToDelete
      }
      val result = repository.deleteGist(id)
      result
        .onSuccess {
          if (itemToDelete != null) {
            _pendingDeleteEvent.value = itemToDelete
          } else {
            _statusMessage.value = "Gist deleted successfully"
          }
        }
        .onFailure { error -> _errorMessage.value = "Delete failed: ${error.message}" }
    }
  }

  fun restoreGist(item: GistWithFiles) {
    viewModelScope.launch {
      repository.restoreGist(item)
      _recentlyDeletedGist.value = null
      _statusMessage.value = "Gist restored"
    }
  }

  @Suppress("VariableNaming") internal val _isForking = MutableStateFlow<String?>(null)
  val isForking: StateFlow<String?> = _isForking.asStateFlow()

  // Gist Revision/History States for Preview Dialog
  @Suppress("VariableNaming")
  internal val _historyList =
    MutableStateFlow<List<com.example.data.remote.model.GistHistoryResponse>?>(null)
  val historyList: StateFlow<List<com.example.data.remote.model.GistHistoryResponse>?> =
    _historyList.asStateFlow()

  @Suppress("VariableNaming") internal val _isLoadingHistory = MutableStateFlow(false)
  val isLoadingHistory: StateFlow<Boolean> = _isLoadingHistory.asStateFlow()

  @Suppress("VariableNaming") internal val _historyError = MutableStateFlow<String?>(null)
  val historyError: StateFlow<String?> = _historyError.asStateFlow()

  @Suppress("VariableNaming") internal val _selectedRevisionSha = MutableStateFlow<String?>(null)
  val selectedRevisionSha: StateFlow<String?> = _selectedRevisionSha.asStateFlow()

  @Suppress("VariableNaming") internal val _compareBaseRevisionSha = MutableStateFlow<String?>(null)
  val compareBaseRevisionSha: StateFlow<String?> = _compareBaseRevisionSha.asStateFlow()

  @Suppress("VariableNaming") internal val _historyCurrentPage = MutableStateFlow(1)
  val historyCurrentPage: StateFlow<Int> = _historyCurrentPage.asStateFlow()

  @Suppress("VariableNaming") internal val _hasMoreHistoryPages = MutableStateFlow(false)
  val hasMoreHistoryPages: StateFlow<Boolean> = _hasMoreHistoryPages.asStateFlow()

  @Suppress("VariableNaming") internal val _isLoadingMoreHistory = MutableStateFlow(false)
  val isLoadingMoreHistory: StateFlow<Boolean> = _isLoadingMoreHistory.asStateFlow()

  @Suppress("VariableNaming")
  internal val _currentRevisionGist =
    MutableStateFlow<com.example.data.remote.model.GistResponse?>(null)
  val currentRevisionGist: StateFlow<com.example.data.remote.model.GistResponse?> =
    _currentRevisionGist.asStateFlow()

  @Suppress("VariableNaming")
  internal val _parentRevisionGist =
    MutableStateFlow<com.example.data.remote.model.GistResponse?>(null)
  val parentRevisionGist: StateFlow<com.example.data.remote.model.GistResponse?> =
    _parentRevisionGist.asStateFlow()

  @Suppress("VariableNaming") internal val _isLoadingRevisionContent = MutableStateFlow(false)
  val isLoadingRevisionContent: StateFlow<Boolean> = _isLoadingRevisionContent.asStateFlow()

  @Suppress("VariableNaming") internal val _revisionContentError = MutableStateFlow<String?>(null)
  val revisionContentError: StateFlow<String?> = _revisionContentError.asStateFlow()
}
