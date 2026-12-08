package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.R
import com.example.data.remote.model.GistResponse
import com.example.ui.viewmodel.ExplorerMode

@Composable
fun GitHubGistApiList(
  gists: List<GistResponse>,
  isFetching: Boolean,
  error: String?,
  onRefresh: () -> Unit,
  isForking: String?,
  onForkClick: (String) -> Unit,
  modifier: Modifier = Modifier,
  explorerMode: ExplorerMode = ExplorerMode.MINE,
  onExplorerModeChange: ((ExplorerMode) -> Unit)? = null,
  explorerUsername: String = "",
  onExplorerUsernameChange: ((String) -> Unit)? = null,
  onImportClick: ((String) -> Unit)? = null,
  explorerPage: Int = 1,
  hasMorePages: Boolean = false,
  isLoadingMore: Boolean = false,
  onLoadMore: (() -> Unit)? = null,
) {
  Card(
    modifier = modifier.fillMaxWidth().testTag("github_gist_api_list_container"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    shape = RoundedCornerShape(16.dp),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Live GitHub API Explorer",
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              when (explorerMode) {
                ExplorerMode.MINE -> "Direct real-time query of your authenticated Gists"
                ExplorerMode.PUBLIC -> "Explore latest public GitHub Gists from the community"
                ExplorerMode.USER -> "Inspect public Gists authored by any GitHub user"
              },
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        IconButton(
          onClick = onRefresh,
          enabled = !isFetching,
          modifier = Modifier.testTag("remote_gist_refresh_button").size(48.dp),
        ) {
          if (isFetching) {
            CircularProgressIndicator(
              modifier = Modifier.size(20.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.primary,
            )
          } else {
            Icon(
              imageVector = Icons.Default.Refresh,
              contentDescription = "Refresh remote list",
              tint = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }

      if (onExplorerModeChange != null) {
        Spacer(modifier = Modifier.height(10.dp))
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
          modifier = Modifier.fillMaxWidth().testTag("explorer_mode_row"),
        ) {
          FilterChip(
            selected = explorerMode == ExplorerMode.MINE,
            onClick = { onExplorerModeChange(ExplorerMode.MINE) },
            label = { Text(stringResource(R.string.explorer_mode_mine), fontSize = 12.sp) },
            modifier = Modifier.testTag("explorer_mode_mine"),
          )
          FilterChip(
            selected = explorerMode == ExplorerMode.PUBLIC,
            onClick = { onExplorerModeChange(ExplorerMode.PUBLIC) },
            label = { Text(stringResource(R.string.explorer_mode_public), fontSize = 12.sp) },
            modifier = Modifier.testTag("explorer_mode_public"),
          )
          FilterChip(
            selected = explorerMode == ExplorerMode.USER,
            onClick = { onExplorerModeChange(ExplorerMode.USER) },
            label = { Text(stringResource(R.string.explorer_mode_user), fontSize = 12.sp) },
            modifier = Modifier.testTag("explorer_mode_user"),
          )
        }
      }

      if (explorerMode == ExplorerMode.USER && onExplorerUsernameChange != null) {
        Spacer(modifier = Modifier.height(8.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          OutlinedTextField(
            value = explorerUsername,
            onValueChange = onExplorerUsernameChange,
            label = { Text(stringResource(R.string.explorer_username_label)) },
            placeholder = { Text(stringResource(R.string.explorer_username_placeholder)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onRefresh() }),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.weight(1f).testTag("explorer_username_input"),
          )
          Button(
            onClick = onRefresh,
            enabled = !isFetching && explorerUsername.isNotBlank(),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.height(52.dp).testTag("explorer_fetch_user_button"),
          ) {
            Text(stringResource(R.string.explorer_fetch_user_button), fontWeight = FontWeight.Bold)
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      // Error state
      if (error != null) {
        Surface(
          color = MaterialTheme.colorScheme.errorContainer,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        ) {
          Text(
            text = "Error fetching live list: $error",
            color = MaterialTheme.colorScheme.onErrorContainer,
            fontSize = 12.sp,
            modifier = Modifier.padding(12.dp),
          )
        }
      }

      // List Content
      if (gists.isEmpty()) {
        if (isFetching) {
          SkeletonLoadingList(count = 2)
        } else {
          Box(
            modifier =
              Modifier.fillMaxWidth()
                .height(160.dp)
                .background(
                  color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                  shape = RoundedCornerShape(12.dp),
                ),
            contentAlignment = Alignment.Center,
          ) {
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              modifier = Modifier.padding(16.dp),
            ) {
              Icon(
                imageVector = Icons.Default.CloudDownload,
                contentDescription = "No Remote Gists",
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(36.dp),
              )
              Spacer(modifier = Modifier.height(8.dp))
              Text(
                text = "No live Gists loaded.",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurface,
              )
              Text(
                text = "Tap refresh to query GitHub Gists live.",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
              )
            }
          }
        }
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          gists.forEach { gist ->
            val filename = gist.files?.keys?.firstOrNull() ?: "untitled"
            val description = gist.description ?: "No description provided"
            val isPublic = gist.isPublic ?: true
            val totalFiles = gist.files?.size ?: 0

            Card(
              colors =
                CardDefaults.cardColors(
                  containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f),
                ),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth().testTag("remote_gist_card_${gist.id}"),
            ) {
              Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                  ) {
                    Text(
                      text = filename,
                      fontWeight = FontWeight.Bold,
                      fontSize = 14.sp,
                      color = MaterialTheme.colorScheme.onSurface,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                      modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                      imageVector = if (isPublic) Icons.Default.Public else Icons.Default.Lock,
                      contentDescription = if (isPublic) "Public Gist" else "Secret Gist",
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(12.dp),
                    )
                  }

                  gist.owner?.let { owner ->
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.End,
                    ) {
                      AsyncImage(
                        model = owner.avatarUrl,
                        contentDescription = "User Avatar",
                        modifier =
                          Modifier.size(18.dp)
                            .clip(CircleShape)
                            .border(0.5.dp, MaterialTheme.colorScheme.outline, CircleShape),
                      )
                      Spacer(modifier = Modifier.width(4.dp))
                      Text(
                        text = owner.login ?: "",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                  text = description,
                  fontSize = 12.sp,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Box(
                      modifier =
                        Modifier.background(
                            MaterialTheme.colorScheme.primaryContainer,
                            RoundedCornerShape(6.dp),
                          )
                          .padding(horizontal = 6.dp, vertical = 2.dp),
                    ) {
                      Text(
                        text = "$totalFiles File(s)",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                      )
                    }

                    val gistId = gist.id
                    if (gistId != null) {
                      val isThisGistForking = isForking == gistId
                      OutlinedButton(
                        onClick = { onForkClick(gistId) },
                        enabled = isForking == null,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier =
                          Modifier.height(32.dp).testTag("remote_gist_fork_button_$gistId"),
                        shape = RoundedCornerShape(6.dp),
                        colors =
                          ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.primary,
                          ),
                        border =
                          BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                      ) {
                        if (isThisGistForking) {
                          CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.5.dp,
                            color = MaterialTheme.colorScheme.primary,
                          )
                        } else {
                          Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                              imageVector = Icons.AutoMirrored.Filled.CallSplit,
                              contentDescription = "Fork Gist",
                              modifier = Modifier.size(12.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Fork", fontSize = 10.sp, fontWeight = FontWeight.Bold)
                          }
                        }
                      }

                      if (onImportClick != null) {
                        OutlinedButton(
                          onClick = { onImportClick(gistId) },
                          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                          modifier =
                            Modifier.height(32.dp).testTag("remote_gist_import_button_$gistId"),
                          shape = RoundedCornerShape(6.dp),
                          colors =
                            ButtonDefaults.outlinedButtonColors(
                              contentColor = MaterialTheme.colorScheme.secondary,
                            ),
                          border =
                            BorderStroke(
                              1.dp,
                              MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f),
                            ),
                        ) {
                          Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                              imageVector = Icons.Default.Download,
                              contentDescription = stringResource(R.string.explorer_import_button),
                              modifier = Modifier.size(12.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                              text = stringResource(R.string.explorer_import_button),
                              fontSize = 10.sp,
                              fontWeight = FontWeight.Bold,
                            )
                          }
                        }
                      }
                    }
                  }

                  gist.createdAt?.let { dateStr ->
                    val formattedDate =
                      try {
                        if (dateStr.length >= 16) {
                          dateStr.replace("T", " ").substring(0, 16)
                        } else {
                          dateStr
                        }
                      } catch (e: Exception) {
                        dateStr
                      }
                    Text(
                      text = "Created: $formattedDate",
                      fontSize = 9.sp,
                      color = MaterialTheme.colorScheme.outline,
                    )
                  }
                }
              }
            }
          }

          Text(
            text = stringResource(R.string.explorer_page_summary, gists.size, explorerPage),
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
              Modifier.align(Alignment.CenterHorizontally)
                .padding(top = 4.dp)
                .testTag("explorer_page_summary"),
          )

          if (onLoadMore != null && hasMorePages) {
            OutlinedButton(
              onClick = onLoadMore,
              enabled = !isLoadingMore && !isFetching,
              shape = RoundedCornerShape(12.dp),
              modifier =
                Modifier.fillMaxWidth()
                  .padding(top = 4.dp)
                  .height(48.dp)
                  .testTag("explorer_load_more_button"),
            ) {
              if (isLoadingMore) {
                CircularProgressIndicator(
                  modifier = Modifier.size(18.dp),
                  strokeWidth = 2.dp,
                  color = MaterialTheme.colorScheme.primary,
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  text = stringResource(R.string.loading_more_gists),
                  fontWeight = FontWeight.SemiBold,
                )
              } else {
                Text(
                  text = stringResource(R.string.explorer_load_more, explorerPage + 1),
                  fontWeight = FontWeight.Bold,
                )
              }
            }
          }
        }
      }
    }
  }
}
