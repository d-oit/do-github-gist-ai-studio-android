package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.entity.GistWithFiles

/**
 * A reusable Compose-based list view to display fetched Gists.
 *
 * Each item displays rich metadata and visual sync status indicators (synced, pending, or error)
 * using icons and accessible Material 3 design tokens.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GistListView(
  gists: List<GistWithFiles>,
  modifier: Modifier = Modifier,
  listState: LazyListState = rememberLazyListState(),
  errorGistIds: Set<String> = emptySet(),
  lastSyncTime: Long? = null,
  onGistClick: (GistWithFiles) -> Unit = {},
  onTogglePin: (String) -> Unit = {},
  onToggleStar: (String) -> Unit = {},
  onEdit: (GistWithFiles) -> Unit = {},
  onDelete: (String) -> Unit = {},
  onSyncIndicatorClick: ((GistWithFiles) -> Unit)? = null,
  enableSwipeToDismiss: Boolean = true,
  contentPadding: PaddingValues = PaddingValues(bottom = 80.dp),
  isRefreshing: Boolean = false,
  onRefresh: () -> Unit = {},
  onCreateDraftClick: (() -> Unit)? = null,
  emptyContent: (@Composable () -> Unit)? = null,
  onQuickPreview: ((GistWithFiles) -> Unit)? = null,
  hasMorePages: Boolean = false,
  isLoadingMore: Boolean = false,
  onLoadMore: (() -> Unit)? = null
) {
  if (gists.isEmpty()) {
    if (emptyContent != null) {
      emptyContent()
    } else {
      Column(
        modifier = modifier.fillMaxSize().testTag("gist_list_empty_container"),
        horizontalAlignment = Alignment.CenterHorizontally
      ) {
        if (lastSyncTime != null) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
              Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("last_synced_label")
          ) {
            Icon(
              imageVector = Icons.Default.Sync,
              contentDescription = "Sync status",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = "Last Synced: ${formatLastSynced(lastSyncTime)}",
              fontSize = 11.sp,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.testTag("last_synced_timestamp")
            )
          }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
          GistListEmptyState(
            onFetchClick = onRefresh,
            isRefreshing = isRefreshing,
            onCreateDraftClick = onCreateDraftClick
          )
        }
      }
    }
  } else {
    LazyColumn(
      state = listState,
      modifier = modifier.fillMaxWidth().testTag("gist_list_view"),
      verticalArrangement = Arrangement.spacedBy(12.dp),
      contentPadding = contentPadding
    ) {
      if (lastSyncTime != null) {
        item(key = "last_synced_header") {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier =
              Modifier.fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 2.dp)
                .testTag("last_synced_label")
          ) {
            Icon(
              imageVector = Icons.Default.Sync,
              contentDescription = "Sync status",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = "Last Synced: ${formatLastSynced(lastSyncTime)}",
              fontSize = 11.sp,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.testTag("last_synced_timestamp")
            )
          }
        }
      }
      items(gists, key = { it.gist.id }) { item ->
        val hasError = errorGistIds.contains(item.gist.id)

        if (enableSwipeToDismiss) {
          val dismissState =
            rememberSwipeToDismissBoxState(
              confirmValueChange = { dismissValue ->
                if (
                  dismissValue == SwipeToDismissBoxValue.EndToStart ||
                    dismissValue == SwipeToDismissBoxValue.StartToEnd
                ) {
                  onDelete(item.gist.id)
                  false
                } else {
                  false
                }
              }
            )

          SwipeToDismissBox(
            state = dismissState,
            modifier = Modifier.fillMaxWidth().testTag("swipe_to_dismiss_${item.gist.id}"),
            backgroundContent = {
              val isDismissed = dismissState.targetValue != SwipeToDismissBoxValue.Settled
              val backgroundColor =
                if (isDismissed) MaterialTheme.colorScheme.errorContainer else Color.Transparent

              Box(
                modifier =
                  Modifier.fillMaxSize()
                    .background(backgroundColor, RoundedCornerShape(16.dp))
                    .padding(horizontal = 20.dp),
                contentAlignment =
                  if (dismissState.targetValue == SwipeToDismissBoxValue.StartToEnd) {
                    Alignment.CenterStart
                  } else {
                    Alignment.CenterEnd
                  }
              ) {
                if (isDismissed) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                  ) {
                    if (dismissState.targetValue == SwipeToDismissBoxValue.StartToEnd) {
                      Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Swipe to delete",
                        tint = MaterialTheme.colorScheme.onErrorContainer
                      )
                      Text(
                        text = "Delete",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                      )
                    } else {
                      Text(
                        text = "Delete",
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                      )
                      Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Swipe to delete",
                        tint = MaterialTheme.colorScheme.onErrorContainer
                      )
                    }
                  }
                }
              }
            }
          ) {
            GistCard(
              item = item,
              onTogglePin = { onTogglePin(item.gist.id) },
              onToggleStar = { onToggleStar(item.gist.id) },
              onEdit = { onEdit(item) },
              onDelete = { onDelete(item.gist.id) },
              onPreview = { onGistClick(item) },
              hasSyncError = hasError,
              onSyncIndicatorClick =
                if (onSyncIndicatorClick != null) {
                  { onSyncIndicatorClick(item) }
                } else {
                  null
                },
              onQuickPreview =
                if (onQuickPreview != null) {
                  { onQuickPreview(item) }
                } else {
                  null
                }
            )
          }
        } else {
          GistCard(
            item = item,
            onTogglePin = { onTogglePin(item.gist.id) },
            onToggleStar = { onToggleStar(item.gist.id) },
            onEdit = { onEdit(item) },
            onDelete = { onDelete(item.gist.id) },
            onPreview = { onGistClick(item) },
            hasSyncError = hasError,
            onSyncIndicatorClick =
              if (onSyncIndicatorClick != null) {
                { onSyncIndicatorClick(item) }
              } else {
                null
              },
            onQuickPreview =
              if (onQuickPreview != null) {
                { onQuickPreview(item) }
              } else {
                null
              }
          )
        }
      }

      if (onLoadMore != null && hasMorePages) {
        item(key = "load_more_gists_footer") {
          OutlinedButton(
            onClick = onLoadMore,
            enabled = !isLoadingMore,
            shape = RoundedCornerShape(12.dp),
            modifier =
              Modifier.fillMaxWidth()
                .padding(top = 4.dp, bottom = 8.dp)
                .height(48.dp)
                .testTag("load_more_gists_button")
          ) {
            if (isLoadingMore) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = stringResource(R.string.loading_more_gists),
                fontWeight = FontWeight.SemiBold
              )
            } else {
              Text(text = stringResource(R.string.load_more_gists), fontWeight = FontWeight.Bold)
            }
          }
        }
      }
    }
  }
}
