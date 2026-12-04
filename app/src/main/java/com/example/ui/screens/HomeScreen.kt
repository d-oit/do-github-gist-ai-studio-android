package com.example.ui.screens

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.entity.GistWithFiles
import com.example.data.local.entity.SearchHistoryEntity
import com.example.data.local.search.GistFullTextSearchEngine
import com.example.data.local.search.SearchScope
import com.example.ui.components.GistListView
import com.example.ui.components.SearchHistoryView
import com.example.ui.components.SearchScopeBar
import com.example.ui.theme.StarAmber
import com.example.ui.viewmodel.GistSortOption

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun HomeScreen(
  gists: List<GistWithFiles>,
  searchQuery: String,
  onSearchQueryChange: (String) -> Unit,
  selectedTag: String? = null,
  allTags: List<String> = emptyList(),
  onSelectedTagChange: (String?) -> Unit = {},
  sortOption: GistSortOption = GistSortOption.RECENTLY_UPDATED,
  onSortOptionChange: (GistSortOption) -> Unit = {},
  showStarredOnly: Boolean = false,
  onToggleShowStarredOnly: () -> Unit = {},
  isRefreshing: Boolean = false,
  onRefresh: () -> Unit = {},
  onTogglePin: (String) -> Unit,
  onToggleStar: (String) -> Unit,
  onEdit: (GistWithFiles) -> Unit,
  onDelete: (String) -> Unit,
  onPreview: (GistWithFiles) -> Unit,
  lastSyncTime: Long = 0L,
  searchHistory: List<SearchHistoryEntity> = emptyList(),
  onSaveSearchQuery: (String) -> Unit = {},
  onDeleteSearchQuery: (String) -> Unit = {},
  onClearSearchHistory: () -> Unit = {},
  onCreateDraftClick: (() -> Unit)? = null,
  onQuickPreview: ((GistWithFiles) -> Unit)? = null,
  hasMorePages: Boolean = false,
  isLoadingMore: Boolean = false,
  onLoadMore: (() -> Unit)? = null,
  currentPage: Int = 1,
  totalKnownPages: Int? = null,
  loadMoreError: String? = null,
  searchScope: SearchScope = SearchScope.ALL,
  onSearchScopeChange: (SearchScope) -> Unit = {},
) {
  val filtered =
    remember(gists, searchQuery, searchScope, selectedTag, sortOption, showStarredOnly) {
      val baseList = gists.filter { item ->
        val matchesStarred = !showStarredOnly || item.gist.isStarred
        val matchesSearch = GistFullTextSearchEngine.matchesGist(item, searchQuery, searchScope)
        matchesStarred && matchesSearch
      }

      if (searchQuery.isNotBlank()) {
        GistFullTextSearchEngine.rankSearchResults(baseList, searchQuery, searchScope)
      } else {
        val comparator: Comparator<GistWithFiles> =
          when (sortOption) {
            GistSortOption.RECENTLY_UPDATED ->
              compareByDescending<GistWithFiles> { it.gist.isPinned }
                .thenByDescending { it.gist.updatedAt.ifBlank { it.gist.createdAt } }
            GistSortOption.CREATED_DATE ->
              compareByDescending<GistWithFiles> { it.gist.isPinned }
                .thenByDescending { it.gist.createdAt }
            GistSortOption.TITLE ->
              compareByDescending<GistWithFiles> { it.gist.isPinned }
                .thenBy {
                  (it.gist.description?.takeIf { d -> d.isNotBlank() }
                      ?: it.files.firstOrNull()?.filename
                      ?: "Untitled Gist")
                    .lowercase()
                }
          }
        baseList.sortedWith(comparator)
      }
    }

  val pullRefreshState = rememberPullToRefreshState()
  val focusManager = LocalFocusManager.current

  PullToRefreshBox(
    isRefreshing = isRefreshing,
    onRefresh = onRefresh,
    state = pullRefreshState,
    modifier = Modifier.fillMaxSize(),
    indicator = {
      PullToRefreshDefaults.Indicator(
        state = pullRefreshState,
        isRefreshing = isRefreshing,
        modifier = Modifier.align(Alignment.TopCenter).testTag("pull_refresh_indicator"),
        containerColor = MaterialTheme.colorScheme.surface,
        color = MaterialTheme.colorScheme.primary,
      )
    },
  ) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
      // Persistent Search Bar
      OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchQueryChange,
        placeholder = {
          Text("Search gists by filename, content, or description...", fontSize = 13.sp)
        },
        leadingIcon = {
          IconButton(
            onClick = {
              if (searchQuery.isNotBlank()) {
                onSaveSearchQuery(searchQuery)
                focusManager.clearFocus()
              }
            },
            modifier = Modifier.testTag("submit_search_button"),
          ) {
            Icon(
              imageVector = Icons.Default.Search,
              contentDescription = "Search icon",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
          }
        },
        trailingIcon = {
          if (searchQuery.isNotEmpty()) {
            IconButton(
              onClick = { onSearchQueryChange("") },
              modifier = Modifier.testTag("clear_search_button"),
            ) {
              Icon(
                imageVector = Icons.Default.Close,
                contentDescription = "Clear search",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        },
        modifier =
          Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp).testTag("home_search_bar"),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions =
          KeyboardActions(
            onSearch = {
              onSaveSearchQuery(searchQuery)
              focusManager.clearFocus()
            },
          ),
        shape = RoundedCornerShape(16.dp),
        colors =
          OutlinedTextFieldDefaults.colors(
            focusedBorderColor = MaterialTheme.colorScheme.primary,
            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
            focusedContainerColor = MaterialTheme.colorScheme.surface,
            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
          ),
      )

      // Search History View
      SearchHistoryView(
        searchHistory = searchHistory,
        onSelectQuery = { query ->
          onSearchQueryChange(query)
          onSaveSearchQuery(query)
        },
        onDeleteQuery = onDeleteSearchQuery,
        onClearHistory = onClearSearchHistory,
        modifier = Modifier.padding(bottom = 4.dp),
      )

      if (searchQuery.isNotBlank()) {
        SearchScopeBar(
          selectedScope = searchScope,
          onScopeSelected = onSearchScopeChange,
          matchCount = filtered.size,
          modifier = Modifier.padding(bottom = 4.dp),
        )
      }

      // Horizontal Scrollable Tag & Star Filter Row
      LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        item {
          FilterChip(
            selected = !showStarredOnly && selectedTag == null,
            onClick = {
              if (showStarredOnly) onToggleShowStarredOnly()
              onSelectedTagChange(null)
            },
            label = { Text("All", fontSize = 12.sp, fontWeight = FontWeight.Medium) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("tag_filter_all"),
          )
        }
        item {
          FilterChip(
            selected = showStarredOnly,
            onClick = onToggleShowStarredOnly,
            label = { Text("Starred", fontSize = 12.sp, fontWeight = FontWeight.Medium) },
            shape = RoundedCornerShape(12.dp),
            leadingIcon = {
              Icon(
                imageVector = if (showStarredOnly) Icons.Default.Star else Icons.Default.StarBorder,
                contentDescription = "Starred filter",
                tint =
                  if (showStarredOnly) StarAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
              )
            },
            modifier = Modifier.testTag("tag_filter_starred"),
          )
        }
        items(allTags) { tag ->
          FilterChip(
            selected = selectedTag == tag,
            onClick = {
              if (selectedTag == tag) {
                onSelectedTagChange(null)
              } else {
                onSelectedTagChange(tag)
              }
            },
            label = { Text("#$tag", fontSize = 12.sp, fontWeight = FontWeight.Medium) },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.testTag("tag_filter_$tag"),
          )
        }
      }

      Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Local Cache & Sync Status",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            letterSpacing = 0.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
          )
          Box(
            modifier =
              Modifier.background(
                  MaterialTheme.colorScheme.primaryContainer,
                  RoundedCornerShape(12.dp),
                )
                .padding(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Text(
              text = "${filtered.size} Items",
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              maxLines = 1,
              softWrap = false,
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f).padding(end = 8.dp).testTag("last_synced_label"),
          ) {
            Icon(
              imageVector = Icons.Default.Sync,
              contentDescription = "Sync status",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(13.dp),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
              text = "Last Synced: ${formatLastSynced(lastSyncTime)}",
              fontSize = 11.sp,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.testTag("last_synced_timestamp"),
            )
          }

          Box {
            var showSortMenu by remember { mutableStateOf(false) }

            OutlinedButton(
              onClick = { showSortMenu = true },
              shape = RoundedCornerShape(12.dp),
              border =
                androidx.compose.foundation.BorderStroke(
                  1.dp,
                  MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                ),
              contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
              modifier = Modifier.heightIn(min = 36.dp).testTag("sort_menu_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.Sort,
                contentDescription = "Sort gists",
                modifier = Modifier.size(14.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = sortOption.label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
              )
            }

            DropdownMenu(
              expanded = showSortMenu,
              onDismissRequest = { showSortMenu = false },
              modifier = Modifier.testTag("sort_dropdown_menu"),
            ) {
              GistSortOption.entries.forEach { option ->
                DropdownMenuItem(
                  text = {
                    Text(
                      text = option.label,
                      fontWeight = if (sortOption == option) FontWeight.Bold else FontWeight.Normal,
                      fontSize = 13.sp,
                    )
                  },
                  trailingIcon = {
                    if (sortOption == option) {
                      Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                      )
                    }
                  },
                  onClick = {
                    onSortOptionChange(option)
                    showSortMenu = false
                  },
                  modifier = Modifier.testTag("sort_option_${option.name.lowercase()}"),
                )
              }
            }
          }
        }
      }

      Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
        GistListView(
          gists = filtered,
          onGistClick = onPreview,
          onTogglePin = onTogglePin,
          onToggleStar = onToggleStar,
          onEdit = onEdit,
          onDelete = onDelete,
          isRefreshing = isRefreshing,
          onRefresh = onRefresh,
          onCreateDraftClick = onCreateDraftClick,
          onQuickPreview = onQuickPreview,
          hasMorePages = hasMorePages,
          isLoadingMore = isLoadingMore,
          onLoadMore = onLoadMore,
          currentPage = currentPage,
          totalKnownPages = totalKnownPages,
          loadMoreError = loadMoreError,
          autoLoadMoreOnScroll = searchQuery.isBlank() && selectedTag == null && !showStarredOnly,
          searchQuery = searchQuery,
          searchScope = searchScope,
          emptyContent =
            if (filtered.isEmpty() && gists.isNotEmpty()) {
              {
                Column(
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.Center,
                  modifier = Modifier.fillMaxWidth().padding(24.dp),
                ) {
                  Box(
                    modifier =
                      Modifier.size(72.dp)
                        .background(
                          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                          shape = RoundedCornerShape(36.dp),
                        ),
                    contentAlignment = Alignment.Center,
                  ) {
                    Icon(
                      imageVector = Icons.Default.Search,
                      contentDescription = "No matches",
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(28.dp),
                    )
                  }
                  Spacer(modifier = Modifier.height(16.dp))
                  Text(
                    text = "No Matching Gists",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                  )
                  Spacer(modifier = Modifier.height(6.dp))
                  Text(
                    text =
                      "We couldn't find any local gists matching \"$searchQuery\"${if (selectedTag != null) " with tag #$selectedTag" else ""}. Try verifying the spelling or reset your filters.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 24.dp),
                  )
                  Spacer(modifier = Modifier.height(24.dp))

                  // Reset filters CTA
                  Button(
                    onClick = {
                      onSearchQueryChange("")
                      onSearchScopeChange(SearchScope.ALL)
                      onSelectedTagChange(null)
                    },
                    colors =
                      ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                      ),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.height(40.dp).testTag("reset_filters_btn"),
                  ) {
                    Text("Reset Search & Filters", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                  }
                }
              }
            } else {
              null
            },
        )
      }
    }
  }
}

private fun formatLastSynced(timestamp: Long): String =
  com.example.ui.components.formatLastSynced(timestamp)
