package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.intent.IncomingAppAction
import com.example.data.local.entity.GistWithFiles
import com.example.data.repository.SyncStatus
import com.example.ui.components.AdaptiveDetailPlaceholder
import com.example.ui.components.AdaptiveDualPaneLayout
import com.example.ui.components.DraftEditorOverlayState
import com.example.ui.components.GistHubBottomBar
import com.example.ui.components.GistHubModalOverlays
import com.example.ui.components.GistHubNavigationRail
import com.example.ui.components.GistHubTopAppBar
import com.example.ui.components.LoadingFeedbackBar
import com.example.ui.util.SyncNotificationUtil
import com.example.ui.viewmodel.GistViewModel
import com.example.ui.viewmodel.batchAddTag
import com.example.ui.viewmodel.batchDeleteGists
import com.example.ui.viewmodel.batchTogglePin
import com.example.ui.viewmodel.batchToggleStar
import com.example.ui.viewmodel.clearSearchHistory
import com.example.ui.viewmodel.clearSyncHistory
import com.example.ui.viewmodel.deleteSearchQuery
import com.example.ui.viewmodel.deleteSyncEvent
import com.example.ui.viewmodel.dismissSyncError
import com.example.ui.viewmodel.fetchRemoteGistsDirectly
import com.example.ui.viewmodel.forkGist
import com.example.ui.viewmodel.importGistById
import com.example.ui.viewmodel.loadMoreGists
import com.example.ui.viewmodel.loadMoreRemoteGists
import com.example.ui.viewmodel.refreshGists
import com.example.ui.viewmodel.saveSearchQuery
import com.example.ui.viewmodel.setExplorerMode
import com.example.ui.viewmodel.syncAll
import com.example.ui.viewmodel.toggleOfflineOnly
import com.example.ui.viewmodel.updateExplorerUsername
import kotlinx.coroutines.launch

private val EXPANDED_LAYOUT_BREAKPOINT = 840.dp

@Composable
fun GistHubAppScreen(viewModel: GistViewModel) {
  val context = LocalContext.current
  val gists by viewModel.gists.collectAsStateWithLifecycle()
  val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
  val isSyncing by viewModel.isSyncing.collectAsStateWithLifecycle()
  val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
  val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
  val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
  val syncStatus by viewModel.syncStatus.collectAsStateWithLifecycle()
  val lastSyncTime by viewModel.lastSyncTime.collectAsStateWithLifecycle()
  val isOfflineOnly by viewModel.isOfflineOnly.collectAsStateWithLifecycle()
  val pendingDeleteEvent by viewModel.pendingDeleteEvent.collectAsStateWithLifecycle()
  val syncHistory by viewModel.syncHistory.collectAsStateWithLifecycle()
  val pendingCommentCount by viewModel.pendingCommentCount.collectAsStateWithLifecycle()
  val activeConflict by viewModel.activeConflict.collectAsStateWithLifecycle()
  val isResolvingConflict by viewModel.isResolvingConflict.collectAsStateWithLifecycle()
  val isDirectImporting by viewModel.isDirectImporting.collectAsStateWithLifecycle()

  val selectedTag by viewModel.selectedTag.collectAsStateWithLifecycle()
  val allTags by viewModel.allTags.collectAsStateWithLifecycle()
  val sortOption by viewModel.sortOption.collectAsStateWithLifecycle()
  val showStarredOnly by viewModel.showStarredOnly.collectAsStateWithLifecycle()
  val currentRemotePage by viewModel.currentRemotePage.collectAsStateWithLifecycle()
  val hasMoreRemotePages by viewModel.hasMoreRemotePages.collectAsStateWithLifecycle()
  val isLoadingMoreGists by viewModel.isLoadingMoreGists.collectAsStateWithLifecycle()
  val totalKnownRemotePages by viewModel.totalKnownRemotePages.collectAsStateWithLifecycle()
  val loadMoreError by viewModel.loadMoreError.collectAsStateWithLifecycle()

  val remoteGists by viewModel.remoteGists.collectAsStateWithLifecycle()
  val isFetchingRemote by viewModel.isFetchingRemote.collectAsStateWithLifecycle()
  val remoteError by viewModel.remoteError.collectAsStateWithLifecycle()
  val explorerMode by viewModel.explorerMode.collectAsStateWithLifecycle()
  val explorerUsername by viewModel.explorerUsername.collectAsStateWithLifecycle()
  val explorerPage by viewModel.explorerPage.collectAsStateWithLifecycle()
  val explorerHasMorePages by viewModel.explorerHasMorePages.collectAsStateWithLifecycle()
  val isLoadingMoreRemote by viewModel.isLoadingMoreRemote.collectAsStateWithLifecycle()
  val isForking by viewModel.isForking.collectAsStateWithLifecycle()
  val isFetchingProfile by viewModel.isFetchingProfile.collectAsStateWithLifecycle()
  val token by viewModel.token.collectAsStateWithLifecycle()
  val ownerLogin by viewModel.ownerLogin.collectAsStateWithLifecycle()
  val tokenVerificationState by viewModel.tokenVerificationState.collectAsStateWithLifecycle()
  val aiAnalysis by viewModel.aiAnalysis.collectAsStateWithLifecycle()
  val isAnalyzingGist by viewModel.isAnalyzingGist.collectAsStateWithLifecycle()
  val incomingAction by viewModel.incomingAction.collectAsStateWithLifecycle()

  var showAuthDialog by remember { mutableStateOf(false) }
  var showDirectImportDialog by remember { mutableStateOf(false) }
  var activeTab by remember { mutableStateOf("home") }
  val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
  val searchScope by viewModel.searchScope.collectAsStateWithLifecycle()
  val searchHistory by viewModel.searchHistory.collectAsStateWithLifecycle()
  var editorSessionCounter by remember { mutableLongStateOf(0L) }

  // Editor form state
  var editorState by remember {
    mutableStateOf(
      DraftEditorOverlayState(
        show = false,
        editingGistId = null,
        description = "",
        files = emptyList(),
        isPublic = true,
        isPinned = false,
        tags = emptyList(),
      ),
    )
  }

  fun openNewDraftEditor(
    initialDescription: String = "",
    initialFiles: List<Pair<String, String>> = emptyList(),
  ) {
    editorSessionCounter += 1L
    editorState =
      DraftEditorOverlayState(
        show = true,
        editingGistId = null,
        description = initialDescription,
        files = initialFiles,
        isPublic = true,
        isPinned = false,
        tags = emptyList(),
        sessionNonce = editorSessionCounter,
      )
  }

  fun openEditGistEditor(item: GistWithFiles) {
    editorSessionCounter += 1L
    editorState =
      DraftEditorOverlayState(
        show = true,
        editingGistId = item.gist.id,
        description = item.gist.description ?: "",
        files = item.files.map { it.filename to it.content },
        isPublic = item.gist.isPublic,
        isPinned = item.gist.isPinned,
        tags = item.gist.tags,
        sessionNonce = editorSessionCounter,
      )
  }

  // Reactive Detail View and Preview state
  var selectedDetailGistId by remember { mutableStateOf<String?>(null) }
  val selectedDetailGist =
    remember(gists, selectedDetailGistId) { gists.find { it.gist.id == selectedDetailGistId } }
  var previewGist by remember { mutableStateOf<GistWithFiles?>(null) }

  // Deletion confirmation state
  var gistIdToDelete by remember { mutableStateOf<String?>(null) }

  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()

  // Handle incoming Android Share (ACTION_SEND) & Deep Link (ACTION_VIEW) actions
  LaunchedEffect(incomingAction) {
    when (val action = incomingAction) {
      is IncomingAppAction.CreateDraftFromShare -> {
        openNewDraftEditor(
          initialDescription = action.description,
          initialFiles = listOf(action.filename to action.content),
        )
        viewModel.clearIncomingAction()
      }
      is IncomingAppAction.OpenOrImportGist -> {
        val existing = gists.find { it.gist.id == action.gistId }
        if (existing != null) {
          activeTab = "home"
          selectedDetailGistId = existing.gist.id
        } else {
          viewModel.importGistById(action.gistId) { success, _ ->
            if (success) {
              activeTab = "home"
              selectedDetailGistId = action.gistId
            }
          }
        }
        viewModel.clearIncomingAction()
      }
      null -> Unit
    }
  }

  LaunchedEffect(statusMessage) {
    statusMessage?.let {
      scope.launch {
        snackbarHostState.showSnackbar(it)
        viewModel.clearMessages()
      }
    }
  }

  LaunchedEffect(errorMessage) {
    errorMessage?.let {
      scope.launch {
        snackbarHostState.showSnackbar(it)
        viewModel.clearMessages()
      }
    }
  }

  LaunchedEffect(syncStatus) {
    if (syncStatus is SyncStatus.Error || syncStatus is SyncStatus.Success) {
      scope.launch {
        SyncNotificationUtil.showSyncStatusSnackbar(
          snackbarHostState = snackbarHostState,
          syncStatus = syncStatus,
          onDismiss = { viewModel.dismissSyncError() },
        )
      }
    }
  }

  LaunchedEffect(pendingDeleteEvent) {
    val deletedItem = pendingDeleteEvent
    if (deletedItem != null) {
      scope.launch {
        val filename = deletedItem.files.firstOrNull()?.filename ?: "Gist"
        val result =
          snackbarHostState.showSnackbar(
            message = "\"$filename\" deleted",
            actionLabel = "Undo",
            duration = SnackbarDuration.Short,
          )
        if (result == SnackbarResult.ActionPerformed) {
          viewModel.restoreGist(deletedItem)
        }
        viewModel.clearPendingDeleteEvent()
      }
    }
  }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val isExpanded = maxWidth >= EXPANDED_LAYOUT_BREAKPOINT

    Row(modifier = Modifier.fillMaxSize()) {
      if (isExpanded) {
        GistHubNavigationRail(
          activeTab = activeTab,
          onTabSelected = {
            activeTab = it
            selectedDetailGistId = null
          },
        )
      }

      Scaffold(
        modifier = Modifier.weight(1f),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
          if (!isExpanded && selectedDetailGist != null) {
            // In compact detail view, topBar is rendered inside GistDetailScreen
          } else {
            GistHubTopAppBar(
              isRefreshing = isRefreshing,
              onRefresh = { viewModel.refreshGists(context) },
              lastSyncTime = lastSyncTime,
              syncStatus = syncStatus,
              isOfflineOnly = isOfflineOnly,
              onToggleOfflineOnly = { viewModel.toggleOfflineOnly() },
              token = token,
              ownerLogin = ownerLogin,
              onAuthStatusClick = { showAuthDialog = true },
              onDirectImportClick = { showDirectImportDialog = true },
            )
          }
        },
        bottomBar = {
          if (!isExpanded && selectedDetailGist == null) {
            GistHubBottomBar(activeTab = activeTab, onTabSelected = { activeTab = it })
          }
        },
        floatingActionButton = {
          if (
            (!isExpanded && selectedDetailGist == null || isExpanded) &&
              (activeTab == "home" || activeTab == "vault")
          ) {
            FloatingActionButton(
              onClick = { openNewDraftEditor() },
              containerColor = MaterialTheme.colorScheme.primary,
              contentColor = MaterialTheme.colorScheme.onPrimary,
              shape = RoundedCornerShape(16.dp),
              modifier = Modifier.padding(bottom = 16.dp).testTag("fab_create_gist"),
            ) {
              Icon(imageVector = Icons.Default.Add, contentDescription = "New Draft")
            }
          }
        },
        containerColor = MaterialTheme.colorScheme.background,
      ) { innerPadding ->
        if (!isExpanded && selectedDetailGist != null) {
          BackHandler { selectedDetailGistId = null }
          GistDetailScreen(
            item = selectedDetailGist,
            viewModel = viewModel,
            onBack = { selectedDetailGistId = null },
            onEdit = {
              val currentItem = selectedDetailGist
              selectedDetailGistId = null
              openEditGistEditor(currentItem)
            },
            onDelete = { gistIdToDelete = selectedDetailGist.gist.id },
            onTogglePin = { viewModel.togglePin(selectedDetailGist.gist.id) },
            onToggleStar = { viewModel.toggleStar(selectedDetailGist.gist.id) },
            onFork =
              if (selectedDetailGist.gist.isPublic) {
                { viewModel.forkGist(selectedDetailGist.gist.id) }
              } else null,
            isForking = isForking == selectedDetailGist.gist.id,
          )
        } else {
          Column(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            LoadingFeedbackBar(
              isLoading = isSyncing,
              message = "Synchronizing Gists with GitHub...",
            )
            when (activeTab) {
              "home" -> {
                val homePane =
                  @Composable { onOpenDetail: (GistWithFiles) -> Unit ->
                    HomeScreen(
                      gists = gists,
                      searchQuery = searchQuery,
                      onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                      selectedTag = selectedTag,
                      allTags = allTags,
                      onSelectedTagChange = { viewModel.updateSelectedTag(it) },
                      sortOption = sortOption,
                      onSortOptionChange = { viewModel.updateSortOption(it) },
                      showStarredOnly = showStarredOnly,
                      onToggleShowStarredOnly = { viewModel.toggleShowStarredOnly() },
                      isRefreshing = isRefreshing,
                      onRefresh = { viewModel.refreshGists(context) },
                      onTogglePin = { viewModel.togglePin(it) },
                      onToggleStar = { viewModel.toggleStar(it) },
                      onEdit = { openEditGistEditor(it) },
                      onDelete = { gistIdToDelete = it },
                      onPreview = onOpenDetail,
                      lastSyncTime = lastSyncTime,
                      searchHistory = searchHistory,
                      onSaveSearchQuery = { viewModel.saveSearchQuery(it) },
                      onDeleteSearchQuery = { viewModel.deleteSearchQuery(it) },
                      onClearSearchHistory = { viewModel.clearSearchHistory() },
                      onCreateDraftClick = { openNewDraftEditor() },
                      onQuickPreview = { previewGist = it },
                      hasMorePages = hasMoreRemotePages,
                      isLoadingMore = isLoadingMoreGists,
                      onLoadMore = { viewModel.loadMoreGists() },
                      currentPage = currentRemotePage,
                      totalKnownPages = totalKnownRemotePages,
                      loadMoreError = loadMoreError,
                      searchScope = searchScope,
                      onSearchScopeChange = { viewModel.updateSearchScope(it) },
                    )
                  }

                if (isExpanded) {
                  AdaptiveDualPaneLayout(
                    listPane = { homePane { selectedDetailGistId = it.gist.id } },
                    detailPane = {
                      if (selectedDetailGist == null) {
                        AdaptiveDetailPlaceholder()
                      } else {
                        GistDetailScreen(
                          item = selectedDetailGist,
                          viewModel = viewModel,
                          onBack = { selectedDetailGistId = null },
                          onEdit = {
                            val currentItem = selectedDetailGist
                            selectedDetailGistId = null
                            openEditGistEditor(currentItem)
                          },
                          onDelete = { gistIdToDelete = selectedDetailGist.gist.id },
                          onTogglePin = { viewModel.togglePin(selectedDetailGist.gist.id) },
                          onToggleStar = { viewModel.toggleStar(selectedDetailGist.gist.id) },
                          onFork =
                            if (selectedDetailGist.gist.isPublic) {
                              { viewModel.forkGist(selectedDetailGist.gist.id) }
                            } else null,
                          isForking = isForking == selectedDetailGist.gist.id,
                        )
                      }
                    },
                  )
                } else {
                  homePane { selectedDetailGistId = it.gist.id }
                }
              }
              "vault" -> {
                VaultScreen(
                  gists = gists,
                  searchQuery = searchQuery,
                  onSearchQueryChange = { viewModel.updateSearchQuery(it) },
                  onTogglePin = { viewModel.togglePin(it) },
                  onToggleStar = { viewModel.toggleStar(it) },
                  onEdit = { openEditGistEditor(it) },
                  onDelete = { gistIdToDelete = it },
                  onCreateDraftClick = { openNewDraftEditor() },
                  onPreview = { selectedDetailGistId = it.gist.id },
                  isRefreshing = isRefreshing,
                  onRefresh = { viewModel.refreshGists(context) },
                  onBatchPin = { ids, pin -> viewModel.batchTogglePin(ids, pin) },
                  onBatchStar = { ids, star -> viewModel.batchToggleStar(ids, star) },
                  onBatchAddTag = { ids, tag -> viewModel.batchAddTag(ids, tag) },
                  onBatchDelete = { ids -> viewModel.batchDeleteGists(ids) },
                  onQuickPreview = { previewGist = it },
                )
              }
              "sync" -> {
                SyncScreen(
                  gists = gists,
                  isSyncing = isSyncing,
                  onSyncClick = { viewModel.syncAll() },
                  remoteGists = remoteGists,
                  isFetchingRemote = isFetchingRemote,
                  remoteError = remoteError,
                  onRefreshRemote = { viewModel.fetchRemoteGistsDirectly() },
                  isForking = isForking,
                  onForkClick = { viewModel.forkGist(it) },
                  lastSyncTime = lastSyncTime,
                  syncStatus = syncStatus,
                  isOnline = isOnline,
                  isOfflineOnly = isOfflineOnly,
                  onToggleOfflineOnly = { viewModel.toggleOfflineOnly() },
                  syncHistory = syncHistory,
                  onClearSyncHistory = { viewModel.clearSyncHistory() },
                  onDeleteSyncEvent = { viewModel.deleteSyncEvent(it) },
                  explorerMode = explorerMode,
                  onExplorerModeChange = { viewModel.setExplorerMode(it) },
                  explorerUsername = explorerUsername,
                  onExplorerUsernameChange = { viewModel.updateExplorerUsername(it) },
                  onImportClick = { id -> viewModel.importGistById(id) { _, _ -> } },
                  explorerPage = explorerPage,
                  explorerHasMorePages = explorerHasMorePages,
                  isLoadingMoreRemote = isLoadingMoreRemote,
                  onLoadMoreRemote = { viewModel.loadMoreRemoteGists() },
                  pendingCommentsCount = pendingCommentCount,
                )
              }
              "config" -> {
                ConfigScreen(viewModel = viewModel)
              }
            }
          }
        }
      }
    }
  }

  GistHubModalOverlays(
    viewModel = viewModel,
    editorState = editorState,
    onDismissEditor = { editorState = editorState.copy(show = false) },
    aiAnalysis = aiAnalysis,
    isAnalyzingGist = isAnalyzingGist,
    previewGist = previewGist,
    onDismissPreview = { previewGist = null },
    gistIdToDelete = gistIdToDelete,
    onConfirmDelete = { id ->
      viewModel.deleteGist(id)
      if (selectedDetailGistId == id) {
        selectedDetailGistId = null
      }
      gistIdToDelete = null
    },
    onDismissDelete = { gistIdToDelete = null },
    showAuthDialog = showAuthDialog,
    token = token,
    ownerLogin = ownerLogin,
    tokenVerificationState = tokenVerificationState,
    isFetchingProfile = isFetchingProfile,
    onDismissAuthDialog = { showAuthDialog = false },
    showDirectImportDialog = showDirectImportDialog,
    isDirectImporting = isDirectImporting,
    onDirectImport = { queryOrId ->
      viewModel.importGistById(queryOrId) { success, _ ->
        if (success) {
          showDirectImportDialog = false
        }
      }
    },
    onDismissDirectImport = { showDirectImportDialog = false },
    activeConflict = activeConflict,
    isResolvingConflict = isResolvingConflict,
    isForking = isForking,
  )
}
