package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.GistWithFiles
import com.example.data.local.entity.SyncHistoryEntity
import com.example.data.repository.SyncStatus
import com.example.ui.components.GitHubGistApiList
import com.example.ui.components.SyncHistoryView
import com.example.ui.components.SyncStatusBar
import com.example.ui.components.SyncStatusDashboardView
import com.example.ui.viewmodel.ExplorerMode

@Composable
fun SyncScreen(
  gists: List<GistWithFiles>,
  isSyncing: Boolean,
  onSyncClick: () -> Unit,
  remoteGists: List<com.example.data.remote.model.GistResponse>,
  isFetchingRemote: Boolean,
  remoteError: String?,
  onRefreshRemote: () -> Unit,
  isForking: String?,
  onForkClick: (String) -> Unit,
  lastSyncTime: Long = 0L,
  syncStatus: SyncStatus = SyncStatus.Idle,
  isOnline: Boolean = true,
  isOfflineOnly: Boolean = false,
  onToggleOfflineOnly: (() -> Unit)? = null,
  syncHistory: List<SyncHistoryEntity> = emptyList(),
  onClearSyncHistory: () -> Unit = {},
  onDeleteSyncEvent: (Long) -> Unit = {},
  explorerMode: ExplorerMode = ExplorerMode.MINE,
  onExplorerModeChange: ((ExplorerMode) -> Unit)? = null,
  explorerUsername: String = "",
  onExplorerUsernameChange: ((String) -> Unit)? = null,
  onImportClick: ((String) -> Unit)? = null,
  explorerPage: Int = 1,
  explorerHasMorePages: Boolean = false,
  isLoadingMoreRemote: Boolean = false,
  onLoadMoreRemote: (() -> Unit)? = null,
  pendingCommentsCount: Int = 0,
) {
  val unsynced =
    remember(gists) {
      gists.filter {
        it.gist.isLocalOnly || it.gist.isDirty || it.gist.isDeleted || it.gist.isStarredDirty
      }
    }
  val totalPendingCount = unsynced.size + pendingCommentsCount
  val scrollState = rememberScrollState()

  Column(
    modifier =
      Modifier.fillMaxSize()
        .verticalScroll(scrollState)
        .padding(16.dp)
        .testTag("sync_screen_scroll"),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Top,
  ) {
    // Status Bar
    SyncStatusBar(
      lastSyncTime = lastSyncTime,
      syncStatus = syncStatus,
      isOfflineOnly = isOfflineOnly,
    )

    Spacer(modifier = Modifier.height(16.dp))

    // Synchronization Dashboard for locally modified Gists and Comments
    SyncStatusDashboardView(
      gists = gists,
      isSyncing = isSyncing,
      isOnline = isOnline,
      onSyncClick = onSyncClick,
      lastSyncTime = lastSyncTime,
      syncStatus = syncStatus,
      isOfflineOnly = isOfflineOnly,
      onToggleOfflineOnly = onToggleOfflineOnly,
      pendingCommentsCount = pendingCommentsCount,
    )

    // Local state card
    Spacer(modifier = Modifier.height(16.dp))
    Box(
      modifier =
        Modifier.size(100.dp)
          .clip(CircleShape)
          .background(MaterialTheme.colorScheme.primaryContainer),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector =
          if (totalPendingCount == 0) Icons.Default.CloudDone else Icons.Default.CloudUpload,
        contentDescription = "Sync state",
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size(48.dp),
      )
    }

    Spacer(modifier = Modifier.height(24.dp))

    Text(
      text = if (totalPendingCount == 0) "All Gists Synchronized" else "Offline Changes Pending",
      fontSize = 20.sp,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onBackground,
    )

    Spacer(modifier = Modifier.height(8.dp))

    Text(
      text =
        if (totalPendingCount == 0) {
          "Your local repository matches your cloud profile perfectly."
        } else {
          "You have $totalPendingCount unsaved changes waiting to be pushed online."
        },
      fontSize = 14.sp,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = androidx.compose.ui.text.style.TextAlign.Center,
      modifier = Modifier.padding(horizontal = 24.dp),
    )

    if (unsynced.isNotEmpty()) {
      Spacer(modifier = Modifier.height(16.dp))

      Surface(
        modifier =
          Modifier.fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
      ) {
        Column(modifier = Modifier.padding(12.dp)) {
          Text(
            text = "Pending Queue",
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 8.dp),
          )
          unsynced.forEach { item ->
            Row(
              modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = item.files.firstOrNull()?.filename ?: "untitled",
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              Box(
                modifier =
                  Modifier.background(
                      when {
                        item.gist.isDeleted -> MaterialTheme.colorScheme.errorContainer
                        item.gist.isLocalOnly -> MaterialTheme.colorScheme.error
                        item.gist.isStarredDirty && !item.gist.isDirty ->
                          MaterialTheme.colorScheme.tertiaryContainer
                        else -> MaterialTheme.colorScheme.primaryContainer
                      },
                      RoundedCornerShape(6.dp),
                    )
                    .padding(horizontal = 6.dp, vertical = 2.dp),
              ) {
                Text(
                  text =
                    when {
                      item.gist.isDeleted -> "Delete"
                      item.gist.isLocalOnly -> "Draft"
                      item.gist.isDirty -> "Dirty"
                      item.gist.isStarredDirty && item.gist.isStarred -> "Star Pending"
                      item.gist.isStarredDirty -> "Unstar Pending"
                      else -> "Dirty"
                    },
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold,
                  color =
                    when {
                      item.gist.isDeleted -> MaterialTheme.colorScheme.onErrorContainer
                      item.gist.isLocalOnly -> MaterialTheme.colorScheme.onError
                      item.gist.isStarredDirty && !item.gist.isDirty ->
                        MaterialTheme.colorScheme.onTertiaryContainer
                      else -> MaterialTheme.colorScheme.onPrimaryContainer
                    },
                )
              }
            }
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(24.dp))

    Button(
      onClick = onSyncClick,
      enabled = !isSyncing && totalPendingCount > 0,
      colors =
        ButtonDefaults.buttonColors(
          containerColor = MaterialTheme.colorScheme.primary,
          contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
      shape = RoundedCornerShape(12.dp),
      modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sync_submit_button"),
    ) {
      if (isSyncing) {
        CircularProgressIndicator(
          modifier = Modifier.size(24.dp),
          color = MaterialTheme.colorScheme.onPrimary,
        )
      } else {
        Text("Sync with GitHub", fontWeight = FontWeight.Bold, fontSize = 15.sp)
      }
    }

    Spacer(modifier = Modifier.height(24.dp))

    SyncHistoryView(
      history = syncHistory,
      onClearHistory = onClearSyncHistory,
      onDeleteEvent = onDeleteSyncEvent,
    )

    Spacer(modifier = Modifier.height(24.dp))

    // Direct GitHub Gists list component from GITHUB_PAT / Public / User Explorer
    GitHubGistApiList(
      gists = remoteGists,
      isFetching = isFetchingRemote,
      error = remoteError,
      onRefresh = onRefreshRemote,
      isForking = isForking,
      onForkClick = onForkClick,
      explorerMode = explorerMode,
      onExplorerModeChange = onExplorerModeChange,
      explorerUsername = explorerUsername,
      onExplorerUsernameChange = onExplorerUsernameChange,
      onImportClick = onImportClick,
      explorerPage = explorerPage,
      hasMorePages = explorerHasMorePages,
      isLoadingMore = isLoadingMoreRemote,
      onLoadMore = onLoadMoreRemote,
      modifier = Modifier.padding(bottom = 24.dp),
    )
  }
}
