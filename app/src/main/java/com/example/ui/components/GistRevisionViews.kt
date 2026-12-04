package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.remote.model.GistHistoryResponse
import com.example.ui.theme.JetBrainsMonoFontFamily

private const val TIMELINE_SHORT_SHA_LEN = 7

@Composable
fun RevisionHistoryListView(
  historyList: List<GistHistoryResponse>,
  defaultOwnerLogin: String,
  onSelectRevision: (String) -> Unit,
  hasMoreHistory: Boolean = false,
  isLoadingMoreHistory: Boolean = false,
  onLoadMoreHistory: (() -> Unit)? = null,
  useLazyContainer: Boolean = false,
) {
  if (historyList.isEmpty()) {
    RevisionHistoryEmptyState()
    return
  }

  val headerComposable: @Composable () -> Unit = {
    Row(
      modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Default.History,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          text = stringResource(R.string.revisions_title),
          fontSize = 14.sp,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
      ) {
        Text(
          text =
            stringResource(
              if (hasMoreHistory) R.string.revisions_count_more_badge
              else R.string.revisions_count_badge,
              historyList.size,
            ),
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold,
          color = MaterialTheme.colorScheme.onSecondaryContainer,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
      }
    }
  }

  val footerComposable: @Composable () -> Unit = {
    if (hasMoreHistory && onLoadMoreHistory != null) {
      Spacer(modifier = Modifier.height(6.dp))
      OutlinedButton(
        onClick = onLoadMoreHistory,
        enabled = !isLoadingMoreHistory,
        modifier =
          Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("revision_load_more_button"),
      ) {
        if (isLoadingMoreHistory) {
          CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          Spacer(modifier = Modifier.width(8.dp))
          Text(stringResource(R.string.revisions_loading_more), fontSize = 13.sp)
        } else {
          Text(stringResource(R.string.revisions_load_more), fontSize = 13.sp)
        }
      }
    }
  }

  if (useLazyContainer) {
    LazyColumn(
      modifier = Modifier.fillMaxWidth().testTag("revision_history_list"),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      item { headerComposable() }
      items(historyList.size) { idx ->
        RevisionTimelineRow(
          revision = historyList[idx],
          index = idx,
          totalCount = historyList.size,
          hasMoreHistory = hasMoreHistory,
          defaultOwnerLogin = defaultOwnerLogin,
          onSelectRevision = onSelectRevision,
        )
      }
      if (hasMoreHistory && onLoadMoreHistory != null) {
        item { footerComposable() }
      }
    }
  } else {
    Column(
      modifier = Modifier.fillMaxWidth().testTag("revision_history_list"),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      headerComposable()
      historyList.forEachIndexed { idx, rev ->
        RevisionTimelineRow(
          revision = rev,
          index = idx,
          totalCount = historyList.size,
          hasMoreHistory = hasMoreHistory,
          defaultOwnerLogin = defaultOwnerLogin,
          onSelectRevision = onSelectRevision,
        )
      }
      footerComposable()
    }
  }
}

@Composable
private fun RevisionTimelineRow(
  revision: GistHistoryResponse,
  index: Int,
  totalCount: Int,
  hasMoreHistory: Boolean,
  defaultOwnerLogin: String,
  onSelectRevision: (String) -> Unit,
) {
  val isLatest = index == 0
  val isInitial = !hasMoreHistory && index == totalCount - 1
  val revisionNumber = totalCount - index
  val sha = revision.version.orEmpty()
  val shortSha = sha.take(TIMELINE_SHORT_SHA_LEN).ifEmpty { "unknown" }
  val formattedDate = formatGistDate(revision.committedAt ?: "")
  val authorLogin = revision.user?.login ?: defaultOwnerLogin.ifBlank { "unknown" }
  val change = revision.changeStatus

  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    // Visual Git Timeline Rail
    Column(modifier = Modifier.width(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
      Box(
        modifier =
          Modifier.size(if (isLatest) 12.dp else 9.dp)
            .clip(CircleShape)
            .background(
              when {
                isLatest -> MaterialTheme.colorScheme.primary
                isInitial -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.outline
              },
            ),
      )
      if (index < totalCount - 1) {
        Spacer(modifier = Modifier.height(4.dp))
        Box(
          modifier =
            Modifier.width(2.dp).height(42.dp).background(MaterialTheme.colorScheme.outlineVariant),
        )
      }
    }

    Spacer(modifier = Modifier.width(8.dp))

    Card(
      modifier =
        Modifier.weight(1f).heightIn(min = 48.dp).testTag("revision_item_$sha").clickable(
          enabled = sha.isNotEmpty(),
        ) {
          onSelectRevision(sha)
        },
      shape = RoundedCornerShape(12.dp),
      border =
        BorderStroke(
          width = 1.dp,
          color =
            if (isLatest) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.outlineVariant,
        ),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
      Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              color =
                when {
                  isLatest -> MaterialTheme.colorScheme.primaryContainer
                  isInitial -> MaterialTheme.colorScheme.tertiaryContainer
                  else -> MaterialTheme.colorScheme.surfaceVariant
                },
              shape = RoundedCornerShape(4.dp),
            ) {
              Text(
                text =
                  when {
                    isLatest -> stringResource(R.string.revisions_latest_badge)
                    isInitial -> stringResource(R.string.revisions_initial_badge)
                    else -> stringResource(R.string.revisions_index_badge, revisionNumber)
                  },
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color =
                  when {
                    isLatest -> MaterialTheme.colorScheme.onPrimaryContainer
                    isInitial -> MaterialTheme.colorScheme.onTertiaryContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                  },
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
              shape = RoundedCornerShape(4.dp),
            ) {
              Text(
                text = shortSha,
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
          }

          if (change != null) {
            RevisionDeltaStatsRow(
              additions = change.additions ?: 0,
              deletions = change.deletions ?: 0,
            )
          }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            UserAvatarPlaceholder(login = authorLogin, size = 26.dp)
            Spacer(modifier = Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "@$authorLogin",
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = formattedDate,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun RevisionHistoryEmptyState() {
  Card(
    modifier = Modifier.fillMaxWidth().testTag("detail_revisions_empty"),
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Icon(
        imageVector = Icons.Default.History,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(32.dp),
      )
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = stringResource(R.string.revisions_empty_title),
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = stringResource(R.string.revisions_empty_desc),
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
fun DetailRevisionsTabSection(
  selectedRevisionSha: String?,
  isLoadingHistory: Boolean,
  historyError: String?,
  historyList: List<GistHistoryResponse>?,
  defaultOwnerLogin: String,
  onSelectRevision: (String?) -> Unit,
  diffViewMode: String,
  onDiffViewModeChange: (String) -> Unit,
  isLoadingRevisionContent: Boolean,
  revisionContentError: String?,
  filesToCompare: List<Triple<String, String, String>>,
  compareBaseRevisionSha: String? = null,
  revisionFileDiffs: List<RevisionFileDiff>? = null,
  hasMoreHistory: Boolean = false,
  isLoadingMoreHistory: Boolean = false,
  onRetryHistory: (() -> Unit)? = null,
  onLoadMoreHistory: (() -> Unit)? = null,
  onSelectBaseRevision: ((String?) -> Unit)? = null,
  onStepRevision: ((Boolean) -> Unit)? = null,
  onRetryRevisionContent: (() -> Unit)? = null,
) {
  if (selectedRevisionSha == null) {
    when {
      isLoadingHistory -> {
        Box(
          modifier = Modifier.height(180.dp).fillMaxWidth().testTag("detail_revisions_loading"),
          contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
        }
      }
      historyError != null -> {
        RevisionErrorCard(
          message = historyError,
          testTag = "detail_revisions_error",
          retryTag = "revision_retry_button",
          onRetry = onRetryHistory,
        )
      }
      historyList != null -> {
        RevisionHistoryListView(
          historyList = historyList,
          defaultOwnerLogin = defaultOwnerLogin,
          onSelectRevision = { sha -> onSelectRevision(sha) },
          hasMoreHistory = hasMoreHistory,
          isLoadingMoreHistory = isLoadingMoreHistory,
          onLoadMoreHistory = onLoadMoreHistory,
          useLazyContainer = false,
        )
      }
      else -> {
        RevisionHistoryEmptyState()
      }
    }
  } else {
    DetailedRevisionChangesView(
      selectedRevisionSha = selectedRevisionSha,
      diffViewMode = diffViewMode,
      onDiffViewModeChange = onDiffViewModeChange,
      isLoadingRevisionContent = isLoadingRevisionContent,
      revisionContentError = revisionContentError,
      filesToCompare = filesToCompare,
      onBack = { onSelectRevision(null) },
      historyList = historyList.orEmpty(),
      compareBaseRevisionSha = compareBaseRevisionSha,
      revisionFileDiffs = revisionFileDiffs,
      defaultOwnerLogin = defaultOwnerLogin,
      onSelectBaseRevision = onSelectBaseRevision,
      onStepRevision = onStepRevision,
      onRetryRevisionContent = onRetryRevisionContent,
      useLazyContainer = false,
    )
  }
}
