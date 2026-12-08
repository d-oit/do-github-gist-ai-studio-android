package com.example.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.remote.model.GistHistoryResponse

@Composable
fun DetailedRevisionChangesView(
  selectedRevisionSha: String,
  diffViewMode: String,
  onDiffViewModeChange: (String) -> Unit,
  isLoadingRevisionContent: Boolean,
  revisionContentError: String?,
  filesToCompare: List<Triple<String, String, String>>,
  onBack: () -> Unit,
  historyList: List<GistHistoryResponse> = emptyList(),
  compareBaseRevisionSha: String? = null,
  revisionFileDiffs: List<RevisionFileDiff>? = null,
  defaultOwnerLogin: String = "",
  onSelectBaseRevision: ((String?) -> Unit)? = null,
  onStepRevision: ((Boolean) -> Unit)? = null,
  onRetryRevisionContent: (() -> Unit)? = null,
  useLazyContainer: Boolean = false,
) {
  val context = LocalContext.current
  val currentIdx =
    remember(historyList, selectedRevisionSha) {
      historyList.indexOfFirst { it.version == selectedRevisionSha }
    }
  val currentCommit = remember(historyList, currentIdx) { historyList.getOrNull(currentIdx) }
  val hasNewerCommit = currentIdx > 0
  val hasOlderCommit = currentIdx != -1 && currentIdx + 1 < historyList.size
  val immediateParentSha = historyList.getOrNull(currentIdx + 1)?.version

  val resolvedFileDiffs =
    remember(revisionFileDiffs, filesToCompare) {
      revisionFileDiffs
        ?: filesToCompare.map { (name, oldText, newText) ->
          val lines = computeDiff(oldText, newText)
          val status =
            when {
              oldText.isEmpty() && newText.isNotEmpty() -> FileChangeStatus.ADDED
              oldText.isNotEmpty() && newText.isEmpty() -> FileChangeStatus.REMOVED
              oldText != newText -> FileChangeStatus.MODIFIED
              else -> FileChangeStatus.UNCHANGED
            }
          RevisionFileDiff(
            filename = name,
            oldContent = oldText,
            newContent = newText,
            status = status,
            additions = lines.count { it.type == DiffLineType.ADDED },
            deletions = lines.count { it.type == DiffLineType.DELETED },
            diffLines = lines,
          )
        }
    }

  var showChangedOnly by
    remember(selectedRevisionSha, compareBaseRevisionSha) { mutableStateOf(false) }
  val changedFileCount =
    remember(resolvedFileDiffs) {
      resolvedFileDiffs.count { it.status != FileChangeStatus.UNCHANGED }
    }
  val displayedDiffs =
    remember(resolvedFileDiffs, showChangedOnly) {
      if (showChangedOnly) {
        resolvedFileDiffs.filter { it.status != FileChangeStatus.UNCHANGED }
      } else {
        resolvedFileDiffs
      }
    }
  val expandedByFile =
    remember(selectedRevisionSha, compareBaseRevisionSha) { mutableStateMapOf<String, Boolean>() }

  val totalAdditions = remember(resolvedFileDiffs) { resolvedFileDiffs.sumOf { it.additions } }
  val totalDeletions = remember(resolvedFileDiffs) { resolvedFileDiffs.sumOf { it.deletions } }

  val baseHeaderLabel =
    if (compareBaseRevisionSha != null) {
      stringResource(
        R.string.revisions_base_header,
        compareBaseRevisionSha.take(REVISION_SHORT_SHA_LENGTH),
      )
    } else {
      stringResource(R.string.revisions_compare_initial)
    }
  val targetHeaderLabel =
    stringResource(
      R.string.revisions_target_header,
      selectedRevisionSha.take(REVISION_SHORT_SHA_LENGTH),
    )

  val copyShaAction: () -> Unit = {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText("Commit SHA", selectedRevisionSha))
  }

  if (useLazyContainer) {
    Box(modifier = Modifier.fillMaxSize().testTag("revision_diff_view")) {
      LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("revision_diff_list"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        item {
          RevisionDiffTopNavBar(
            onBack = onBack,
            hasNewerCommit = hasNewerCommit,
            hasOlderCommit = hasOlderCommit,
            onStepRevision = onStepRevision,
          )
        }
        item {
          RevisionCommitSummaryCard(
            selectedRevisionSha = selectedRevisionSha,
            currentCommit = currentCommit,
            defaultOwnerLogin = defaultOwnerLogin,
            totalAdditions = totalAdditions,
            totalDeletions = totalDeletions,
            historyList = historyList,
            compareBaseRevisionSha = compareBaseRevisionSha,
            immediateParentSha = immediateParentSha,
            onSelectBaseRevision = onSelectBaseRevision,
            onCopySha = copyShaAction,
          )
        }
        item {
          RevisionDiffControlsRow(
            changedFileCount = changedFileCount,
            totalFileCount = resolvedFileDiffs.size,
            showChangedOnly = showChangedOnly,
            onToggleChangedOnly = { showChangedOnly = !showChangedOnly },
            diffViewMode = diffViewMode,
            onDiffViewModeChange = onDiffViewModeChange,
          )
        }
        when {
          isLoadingRevisionContent -> {
            item { RevisionDiffLoadingPlaceholder() }
          }
          revisionContentError != null -> {
            item {
              RevisionErrorCard(
                message = revisionContentError,
                testTag = "revision_content_error",
                retryTag = "revision_content_retry_button",
                onRetry = onRetryRevisionContent,
              )
            }
          }
          displayedDiffs.isEmpty() -> {
            item { RevisionDiffEmptyCard() }
          }
          else -> {
            items(displayedDiffs, key = { it.filename }) { fileDiff ->
              val isExpanded =
                expandedByFile[fileDiff.filename] ?: (fileDiff.status != FileChangeStatus.UNCHANGED)
              RevisionFileDiffCard(
                fileDiff = fileDiff,
                isExpanded = isExpanded,
                onToggleExpand = { expandedByFile[fileDiff.filename] = !isExpanded },
                diffViewMode = diffViewMode,
                baseLabel = baseHeaderLabel,
                targetLabel = targetHeaderLabel,
              )
            }
          }
        }
      }
    }
  } else {
    Column(modifier = Modifier.fillMaxWidth().testTag("revision_diff_view")) {
      RevisionDiffTopNavBar(
        onBack = onBack,
        hasNewerCommit = hasNewerCommit,
        hasOlderCommit = hasOlderCommit,
        onStepRevision = onStepRevision,
      )

      Spacer(modifier = Modifier.height(8.dp))

      RevisionCommitSummaryCard(
        selectedRevisionSha = selectedRevisionSha,
        currentCommit = currentCommit,
        defaultOwnerLogin = defaultOwnerLogin,
        totalAdditions = totalAdditions,
        totalDeletions = totalDeletions,
        historyList = historyList,
        compareBaseRevisionSha = compareBaseRevisionSha,
        immediateParentSha = immediateParentSha,
        onSelectBaseRevision = onSelectBaseRevision,
        onCopySha = copyShaAction,
      )

      Spacer(modifier = Modifier.height(10.dp))

      RevisionDiffControlsRow(
        changedFileCount = changedFileCount,
        totalFileCount = resolvedFileDiffs.size,
        showChangedOnly = showChangedOnly,
        onToggleChangedOnly = { showChangedOnly = !showChangedOnly },
        diffViewMode = diffViewMode,
        onDiffViewModeChange = onDiffViewModeChange,
      )

      Spacer(modifier = Modifier.height(12.dp))

      when {
        isLoadingRevisionContent -> {
          RevisionDiffLoadingPlaceholder()
        }
        revisionContentError != null -> {
          RevisionErrorCard(
            message = revisionContentError,
            testTag = "revision_content_error",
            retryTag = "revision_content_retry_button",
            onRetry = onRetryRevisionContent,
          )
        }
        displayedDiffs.isEmpty() -> {
          RevisionDiffEmptyCard()
        }
        else -> {
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            displayedDiffs.forEach { fileDiff ->
              val isExpanded =
                expandedByFile[fileDiff.filename] ?: (fileDiff.status != FileChangeStatus.UNCHANGED)
              RevisionFileDiffCard(
                fileDiff = fileDiff,
                isExpanded = isExpanded,
                onToggleExpand = { expandedByFile[fileDiff.filename] = !isExpanded },
                diffViewMode = diffViewMode,
                baseLabel = baseHeaderLabel,
                targetLabel = targetHeaderLabel,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun RevisionDiffLoadingPlaceholder() {
  Box(
    modifier = Modifier.height(180.dp).fillMaxWidth().testTag("revision_content_loading"),
    contentAlignment = Alignment.Center,
  ) {
    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
  }
}

@Composable
private fun RevisionDiffEmptyCard() {
  Surface(
    modifier = Modifier.fillMaxWidth().testTag("revision_no_file_changes"),
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
  ) {
    Text(
      text = stringResource(R.string.revisions_no_file_changes),
      fontSize = 13.sp,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(16.dp),
    )
  }
}
