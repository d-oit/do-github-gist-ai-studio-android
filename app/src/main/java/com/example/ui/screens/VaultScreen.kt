package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.GistWithFiles
import com.example.ui.components.GistBatchDeleteDialog
import com.example.ui.components.GistBatchTagDialog
import com.example.ui.components.GistBulkActionBar
import com.example.ui.components.GistCard
import com.example.ui.util.GistExportShareHelper

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
  gists: List<GistWithFiles>,
  searchQuery: String,
  onSearchQueryChange: (String) -> Unit,
  onTogglePin: (String) -> Unit,
  onToggleStar: (String) -> Unit,
  onEdit: (GistWithFiles) -> Unit,
  onDelete: (String) -> Unit,
  onCreateDraftClick: () -> Unit,
  onPreview: (GistWithFiles) -> Unit,
  isRefreshing: Boolean = false,
  onRefresh: (() -> Unit)? = null,
  onBatchPin: ((List<String>, Boolean) -> Unit)? = null,
  onBatchStar: ((List<String>, Boolean) -> Unit)? = null,
  onBatchAddTag: ((List<String>, String) -> Unit)? = null,
  onBatchDelete: ((List<String>) -> Unit)? = null,
  onQuickPreview: ((GistWithFiles) -> Unit)? = null
) {
  var viewAllLocalGists by remember { mutableStateOf(false) }

  if (viewAllLocalGists) {
    Column(modifier = Modifier.fillMaxSize()) {
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
      ) {
        Text(
          text = "Switch View Mode:",
          fontSize = 12.sp,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Box(
            modifier =
              Modifier.minimumInteractiveComponentSize()
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                .clickable { viewAllLocalGists = false }
                .padding(horizontal = 10.dp, vertical = 4.dp)
                .testTag("switch_to_unsynced_drafts_button"),
            contentAlignment = Alignment.Center
          ) {
            Text(
              text = "Unsynced Drafts",
              fontSize = 11.sp,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
          Box(
            modifier =
              Modifier.background(
                  MaterialTheme.colorScheme.primaryContainer,
                  RoundedCornerShape(8.dp)
                )
                .padding(horizontal = 10.dp, vertical = 4.dp)
          ) {
            Text(
              text = "All Local Gists",
              fontSize = 11.sp,
              fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
              color = MaterialTheme.colorScheme.onPrimaryContainer
            )
          }
        }
      }

      LocalGistsScreen(
        gists = gists,
        searchQuery = searchQuery,
        onSearchQueryChange = onSearchQueryChange,
        onTogglePin = onTogglePin,
        onToggleStar = onToggleStar,
        onEdit = onEdit,
        onDelete = onDelete,
        onPreview = onPreview,
        onCreateDraftClick = onCreateDraftClick,
        isRefreshing = isRefreshing,
        onRefresh = onRefresh
      )
    }
  } else {
    val context = LocalContext.current
    var isMultiSelectMode by remember { mutableStateOf(false) }
    var selectedGistIds by remember { mutableStateOf(setOf<String>()) }
    var showBatchTagDialog by remember { mutableStateOf(false) }
    var showBatchDeleteDialog by remember { mutableStateOf(false) }

    val draftGists = remember(gists) { gists.filter { it.gist.isLocalOnly || it.gist.isDirty } }

    val filtered =
      remember(draftGists, searchQuery) {
        if (searchQuery.isBlank()) {
          draftGists.sortedWith(
            compareByDescending<GistWithFiles> { it.gist.isPinned }
              .thenByDescending { it.gist.createdAt }
          )
        } else {
          draftGists
            .filter { item ->
              val desc = item.gist.description ?: ""
              val matchesDescription = desc.contains(searchQuery, ignoreCase = true)
              val matchesFiles =
                item.files.any { file ->
                  file.filename.contains(searchQuery, ignoreCase = true) ||
                    file.content.contains(searchQuery, ignoreCase = true)
                }
              matchesDescription || matchesFiles
            }
            .sortedWith(
              compareByDescending<GistWithFiles> { it.gist.isPinned }
                .thenByDescending { it.gist.createdAt }
            )
        }
      }

    val vaultContent: @Composable () -> Unit = {
      Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        // View Mode Toggle Banner
        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Text(
            text = "Vault Mode:",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
              modifier =
                Modifier.background(
                    MaterialTheme.colorScheme.primaryContainer,
                    RoundedCornerShape(8.dp)
                  )
                  .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
              Text(
                text = "Unsynced Drafts",
                fontSize = 11.sp,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
              )
            }
            Box(
              modifier =
                Modifier.minimumInteractiveComponentSize()
                  .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                  .clickable { viewAllLocalGists = true }
                  .padding(horizontal = 10.dp, vertical = 4.dp)
                  .testTag("switch_to_all_local_gists_button"),
              contentAlignment = Alignment.Center
            ) {
              Text(
                text = "All Local Gists (${gists.size})",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
        }

        // Persistent Search Bar
        OutlinedTextField(
          value = searchQuery,
          onValueChange = onSearchQueryChange,
          placeholder = { Text("Search drafts by filename or description...", fontSize = 14.sp) },
          leadingIcon = {
            Icon(
              imageVector = Icons.Default.Search,
              contentDescription = "Search icon",
              tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
          },
          trailingIcon = {
            if (searchQuery.isNotEmpty()) {
              IconButton(
                onClick = { onSearchQueryChange("") },
                modifier = Modifier.testTag("clear_vault_search_button")
              ) {
                Icon(
                  imageVector = Icons.Default.Close,
                  contentDescription = "Clear search",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
              }
            }
          },
          modifier =
            Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp).testTag("vault_search_bar"),
          singleLine = true,
          shape = RoundedCornerShape(24.dp),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedBorderColor = MaterialTheme.colorScheme.primary,
              unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
              focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f),
              unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f),
            )
        )

        Row(
          modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Text(
              text = "Unsaved Drafts & Local Vault",
              fontSize = 12.sp,
              fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary,
              letterSpacing = 1.sp
            )
            IconButton(
              onClick = {
                isMultiSelectMode = !isMultiSelectMode
                if (!isMultiSelectMode) selectedGistIds = emptySet()
              },
              modifier = Modifier.testTag("btn_vault_toggle_multiselect")
            ) {
              Icon(
                imageVector = Icons.Default.Checklist,
                contentDescription = "Toggle Multiselect",
                tint =
                  if (isMultiSelectMode) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.onSurfaceVariant
              )
            }
          }
          Box(
            modifier =
              Modifier.background(
                  MaterialTheme.colorScheme.primaryContainer,
                  RoundedCornerShape(10.dp)
                )
                .padding(horizontal = 8.dp, vertical = 2.dp)
          ) {
            Text(
              text = "${filtered.size} Unsynced",
              fontSize = 11.sp,
              fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
              color = MaterialTheme.colorScheme.onPrimaryContainer
            )
          }
        }

        if (isMultiSelectMode) {
          val selectedItems =
            remember(filtered, selectedGistIds) {
              filtered.filter { selectedGistIds.contains(it.gist.id) }
            }
          GistBulkActionBar(
            selectedCount = selectedGistIds.size,
            totalCount = filtered.size,
            onSelectAll = { selectedGistIds = filtered.map { it.gist.id }.toSet() },
            onDeselectAll = { selectedGistIds = emptySet() },
            onBatchPin = {
              val ids = selectedGistIds.toList()
              if (onBatchPin != null) {
                val shouldPin = selectedItems.any { !it.gist.isPinned }
                onBatchPin(ids, shouldPin)
              } else {
                ids.forEach { onTogglePin(it) }
              }
            },
            onBatchStar = {
              val ids = selectedGistIds.toList()
              if (onBatchStar != null) {
                val shouldStar = selectedItems.any { !it.gist.isStarred }
                onBatchStar(ids, shouldStar)
              } else {
                ids.forEach { onToggleStar(it) }
              }
            },
            onBatchTag = {
              if (selectedGistIds.isNotEmpty()) {
                showBatchTagDialog = true
              }
            },
            onBatchExport = {
              if (selectedItems.isNotEmpty()) {
                GistExportShareHelper.shareMultipleGistsZip(context, selectedItems)
              }
            },
            onBatchDelete = {
              if (selectedGistIds.isNotEmpty()) {
                showBatchDeleteDialog = true
              }
            },
            onExitSelection = {
              isMultiSelectMode = false
              selectedGistIds = emptySet()
            }
          )
          Spacer(modifier = Modifier.height(8.dp))
        }

        if (showBatchTagDialog) {
          GistBatchTagDialog(
            onConfirm = { tag ->
              val ids = selectedGistIds.toList()
              onBatchAddTag?.invoke(ids, tag)
              showBatchTagDialog = false
            },
            onDismiss = { showBatchTagDialog = false }
          )
        }

        if (showBatchDeleteDialog) {
          GistBatchDeleteDialog(
            count = selectedGistIds.size,
            onConfirm = {
              val ids = selectedGistIds.toList()
              if (onBatchDelete != null) {
                onBatchDelete(ids)
              } else {
                ids.forEach { onDelete(it) }
              }
              selectedGistIds = emptySet()
              isMultiSelectMode = false
              showBatchDeleteDialog = false
            },
            onDismiss = { showBatchDeleteDialog = false }
          )
        }

        LazyColumn(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
          if (!isMultiSelectMode) {
            item {
              // Dashed Add Card
              Box(
                modifier =
                  Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                    .clickable(onClick = onCreateDraftClick)
                    .padding(vertical = 24.dp),
                contentAlignment = Alignment.Center
              ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  Box(
                    modifier =
                      Modifier.size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface),
                    contentAlignment = Alignment.Center
                  ) {
                    Icon(
                      imageVector = Icons.Default.Add,
                      contentDescription = "Add Draft",
                      tint = MaterialTheme.colorScheme.primary
                    )
                  }
                  Spacer(modifier = Modifier.height(8.dp))
                  Text(
                    text = "New Local Draft",
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface
                  )
                  Text(
                    text = "Auto-tracks with isLocalOnly: true",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                  )
                }
              }
            }
          }

          if (filtered.isEmpty()) {
            item {
              Box(
                modifier = Modifier.fillMaxWidth().padding(top = 40.dp),
                contentAlignment = Alignment.Center
              ) {
                Text(
                  text = "No offline changes or local drafts.",
                  fontSize = 13.sp,
                  color = MaterialTheme.colorScheme.onSurfaceVariant
                )
              }
            }
          } else {
            items(filtered, key = { it.gist.id }) { item ->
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

              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
              ) {
                if (isMultiSelectMode) {
                  Checkbox(
                    checked = selectedGistIds.contains(item.gist.id),
                    onCheckedChange = { checked ->
                      selectedGistIds =
                        if (checked) selectedGistIds + item.gist.id
                        else selectedGistIds - item.gist.id
                    },
                    modifier =
                      Modifier.padding(end = 8.dp).testTag("checkbox_select_${item.gist.id}")
                  )
                }
                Box(modifier = Modifier.weight(1f)) {
                  SwipeToDismissBox(
                    state = dismissState,
                    modifier =
                      Modifier.fillMaxWidth().testTag("vault_swipe_to_dismiss_${item.gist.id}"),
                    backgroundContent = {
                      val isDismissed = dismissState.targetValue != SwipeToDismissBoxValue.Settled
                      val color =
                        if (isDismissed) MaterialTheme.colorScheme.errorContainer
                        else androidx.compose.ui.graphics.Color.Transparent
                      Box(
                        modifier =
                          Modifier.fillMaxSize()
                            .background(color, RoundedCornerShape(16.dp))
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
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                fontSize = 14.sp
                              )
                            } else {
                              Text(
                                text = "Delete",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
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
                      onPreview = { onPreview(item) },
                      onQuickPreview =
                        if (onQuickPreview != null) {
                          { onQuickPreview(item) }
                        } else null
                    )
                  }
                }
              }
            }
          }
          item { Spacer(modifier = Modifier.height(80.dp)) }
        }
      }
    }

    if (onRefresh != null) {
      val pullRefreshState = rememberPullToRefreshState()
      PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullRefreshState,
        modifier = Modifier.fillMaxSize(),
        indicator = {
          PullToRefreshDefaults.Indicator(
            state = pullRefreshState,
            isRefreshing = isRefreshing,
            modifier = Modifier.align(Alignment.TopCenter).testTag("vault_pull_refresh_indicator"),
            containerColor = MaterialTheme.colorScheme.surface,
            color = MaterialTheme.colorScheme.primary
          )
        }
      ) {
        vaultContent()
      }
    } else {
      Box(modifier = Modifier.fillMaxSize()) { vaultContent() }
    }
  }
}
