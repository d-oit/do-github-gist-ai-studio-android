package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.remote.model.GistHistoryResponse
import com.example.ui.theme.DiffAddedGreen
import com.example.ui.theme.DiffDeletedRed
import com.example.ui.theme.DiffModifiedBlue
import com.example.ui.theme.JetBrainsMonoFontFamily

internal const val REVISION_SHORT_SHA_LENGTH = 7

@Composable
internal fun RevisionDiffTopNavBar(
  onBack: () -> Unit,
  hasNewerCommit: Boolean,
  hasOlderCommit: Boolean,
  onStepRevision: ((Boolean) -> Unit)?,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      modifier =
        Modifier.heightIn(min = 48.dp)
          .clip(RoundedCornerShape(8.dp))
          .clickable(onClick = onBack)
          .padding(end = 12.dp)
          .testTag("revision_back_button"),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
        contentDescription = stringResource(R.string.revisions_back_to_list),
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(6.dp))
      Text(
        text = stringResource(R.string.revisions_back_to_list),
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
      )
    }

    if (onStepRevision != null && (hasNewerCommit || hasOlderCommit)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
          onClick = { onStepRevision(false) },
          enabled = hasNewerCommit,
          modifier = Modifier.size(48.dp).testTag("revision_next_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
            contentDescription = stringResource(R.string.revisions_next_commit),
          )
        }
        IconButton(
          onClick = { onStepRevision(true) },
          enabled = hasOlderCommit,
          modifier = Modifier.size(48.dp).testTag("revision_prev_button"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = stringResource(R.string.revisions_prev_commit),
          )
        }
      }
    }
  }
}

@Composable
internal fun RevisionCommitSummaryCard(
  selectedRevisionSha: String,
  currentCommit: GistHistoryResponse?,
  defaultOwnerLogin: String,
  totalAdditions: Int,
  totalDeletions: Int,
  historyList: List<GistHistoryResponse>,
  compareBaseRevisionSha: String?,
  immediateParentSha: String?,
  onSelectBaseRevision: ((String?) -> Unit)?,
  onCopySha: () -> Unit,
) {
  var baseMenuExpanded by remember { mutableStateOf(false) }
  val authorLogin = currentCommit?.user?.login ?: defaultOwnerLogin.ifBlank { "unknown" }
  val formattedDate =
    currentCommit?.committedAt?.takeIf { it.isNotBlank() }?.let { formatGistDate(it) } ?: ""

  val currentBaseLabel =
    when {
      compareBaseRevisionSha == null -> stringResource(R.string.revisions_compare_initial)
      compareBaseRevisionSha == immediateParentSha ->
        stringResource(
          R.string.revisions_compare_parent,
          compareBaseRevisionSha.take(REVISION_SHORT_SHA_LENGTH),
        )
      else ->
        stringResource(
          R.string.revisions_compare_commit,
          compareBaseRevisionSha.take(REVISION_SHORT_SHA_LENGTH),
        )
    }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(modifier = Modifier.padding(12.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(6.dp),
          ) {
            Text(
              text = selectedRevisionSha.take(REVISION_SHORT_SHA_LENGTH),
              fontFamily = JetBrainsMonoFontFamily,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
          IconButton(
            onClick = onCopySha,
            modifier = Modifier.size(48.dp).testTag("revision_copy_sha_button"),
          ) {
            Icon(
              imageVector = Icons.Default.ContentCopy,
              contentDescription = stringResource(R.string.revisions_copy_sha),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(16.dp),
            )
          }
        }

        RevisionDeltaStatsRow(additions = totalAdditions, deletions = totalDeletions)
      }

      Text(
        text =
          if (formattedDate.isNotEmpty()) "@$authorLogin • $formattedDate" else "@$authorLogin",
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (onSelectBaseRevision != null && historyList.isNotEmpty()) {
        Spacer(modifier = Modifier.height(10.dp))
        Box {
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                .clickable { baseMenuExpanded = true }
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .testTag("revision_compare_base_selector"),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.CompareArrows,
                contentDescription = stringResource(R.string.revisions_compare_with),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(
                text = "${stringResource(R.string.revisions_compare_with)}: $currentBaseLabel",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Icon(
              imageVector = Icons.Default.ExpandMore,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp),
            )
          }

          DropdownMenu(
            expanded = baseMenuExpanded,
            onDismissRequest = { baseMenuExpanded = false },
          ) {
            DropdownMenuItem(
              text = { Text(stringResource(R.string.revisions_compare_initial), fontSize = 12.sp) },
              modifier = Modifier.testTag("revision_base_option_initial"),
              onClick = {
                baseMenuExpanded = false
                onSelectBaseRevision(null)
              },
            )
            historyList
              .filter { !it.version.isNullOrBlank() && it.version != selectedRevisionSha }
              .forEach { candidate ->
                val candidateSha = candidate.version ?: return@forEach
                val isParent = candidateSha == immediateParentSha
                val optionText =
                  if (isParent) {
                    stringResource(
                      R.string.revisions_compare_parent,
                      candidateSha.take(REVISION_SHORT_SHA_LENGTH),
                    )
                  } else {
                    val date = candidate.committedAt?.let { formatGistDate(it) } ?: ""
                    "${candidateSha.take(REVISION_SHORT_SHA_LENGTH)} • $date"
                  }
                DropdownMenuItem(
                  text = {
                    Text(text = optionText, fontFamily = JetBrainsMonoFontFamily, fontSize = 12.sp)
                  },
                  modifier = Modifier.testTag("revision_base_option_$candidateSha"),
                  onClick = {
                    baseMenuExpanded = false
                    onSelectBaseRevision(candidateSha)
                  },
                )
              }
          }
        }
      }
    }
  }
}

@Composable
internal fun RevisionDiffControlsRow(
  changedFileCount: Int,
  totalFileCount: Int,
  showChangedOnly: Boolean,
  onToggleChangedOnly: () -> Unit,
  diffViewMode: String,
  onDiffViewModeChange: (String) -> Unit,
) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    FilterChip(
      selected = showChangedOnly,
      onClick = onToggleChangedOnly,
      label = {
        Text(
          text =
            if (showChangedOnly) {
              stringResource(R.string.revisions_changed_only)
            } else {
              stringResource(R.string.revisions_files_summary, changedFileCount, totalFileCount)
            },
          fontSize = 11.sp,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      },
      modifier = Modifier.heightIn(min = 48.dp).testTag("revision_changed_only_toggle"),
    )

    Row(
      modifier =
        Modifier.clip(RoundedCornerShape(8.dp))
          .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
          .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      val unifiedLabel = stringResource(R.string.revisions_unified)
      val splitLabel = stringResource(R.string.revisions_split)
      listOf("unified" to unifiedLabel, "split" to splitLabel).forEach { (modeKey, label) ->
        val isSelected = diffViewMode == modeKey
        Box(
          modifier =
            Modifier.heightIn(min = 48.dp)
              .clip(RoundedCornerShape(6.dp))
              .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
              .clickable { onDiffViewModeChange(modeKey) }
              .padding(horizontal = 12.dp, vertical = 6.dp)
              .testTag("diff_mode_$modeKey"),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color =
              if (isSelected) MaterialTheme.colorScheme.onPrimary
              else MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
internal fun RevisionFileDiffCard(
  fileDiff: RevisionFileDiff,
  isExpanded: Boolean,
  onToggleExpand: () -> Unit,
  diffViewMode: String,
  baseLabel: String,
  targetLabel: String,
) {
  val (statusLabel, statusColor) =
    when (fileDiff.status) {
      FileChangeStatus.ADDED -> stringResource(R.string.revisions_file_added) to DiffAddedGreen
      FileChangeStatus.MODIFIED ->
        stringResource(R.string.revisions_file_modified) to DiffModifiedBlue
      FileChangeStatus.REMOVED -> stringResource(R.string.revisions_file_removed) to DiffDeletedRed
      FileChangeStatus.UNCHANGED ->
        stringResource(R.string.revisions_file_unchanged) to MaterialTheme.colorScheme.outline
    }

  Card(
    modifier = Modifier.fillMaxWidth().testTag("revision_file_card_${fileDiff.filename}"),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    shape = RoundedCornerShape(12.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
  ) {
    Column(modifier = Modifier.padding(12.dp)) {
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onToggleExpand)
            .testTag("revision_file_toggle_${fileDiff.filename}"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = fileDiff.filename,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(4.dp))
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(color = statusColor.copy(alpha = 0.14f), shape = RoundedCornerShape(4.dp)) {
              Text(
                text = statusLabel,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = statusColor,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
            RevisionDeltaStatsRow(additions = fileDiff.additions, deletions = fileDiff.deletions)
          }
        }

        Icon(
          imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(20.dp),
        )
      }

      if (isExpanded) {
        Spacer(modifier = Modifier.height(8.dp))
        if (diffViewMode == "split") {
          SplitDiffView(
            oldContent = fileDiff.oldContent,
            newContent = fileDiff.newContent,
            precomputedDiffLines = fileDiff.diffLines,
            baseLabel = baseLabel,
            targetLabel = targetLabel,
          )
        } else {
          UnifiedDiffView(
            oldContent = fileDiff.oldContent,
            newContent = fileDiff.newContent,
            precomputedDiffLines = fileDiff.diffLines,
          )
        }
      }
    }
  }
}

@Composable
internal fun RevisionDeltaStatsRow(additions: Int, deletions: Int) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = "+$additions",
      fontFamily = JetBrainsMonoFontFamily,
      fontSize = 11.sp,
      fontWeight = FontWeight.Bold,
      color = DiffAddedGreen,
    )
    Text(
      text = "-$deletions",
      fontFamily = JetBrainsMonoFontFamily,
      fontSize = 11.sp,
      fontWeight = FontWeight.Bold,
      color = DiffDeletedRed,
    )
  }
}

@Composable
internal fun RevisionErrorCard(
  message: String,
  testTag: String,
  retryTag: String,
  onRetry: (() -> Unit)?,
) {
  Card(
    modifier = Modifier.fillMaxWidth().testTag(testTag),
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
    colors =
      CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.3f),
      ),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(text = message, fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
      if (onRetry != null) {
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
          onClick = onRetry,
          modifier = Modifier.heightIn(min = 48.dp).testTag(retryTag),
        ) {
          Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = stringResource(R.string.revisions_retry),
            modifier = Modifier.size(16.dp),
          )
          Spacer(modifier = Modifier.width(6.dp))
          Text(stringResource(R.string.revisions_retry))
        }
      }
    }
  }
}
