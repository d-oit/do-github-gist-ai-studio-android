package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.repository.ConflictGistData
import com.example.data.repository.ConflictResolutionStrategy

@Composable
fun ConflictResolutionDialog(
  conflict: ConflictGistData,
  isResolving: Boolean,
  onResolve: (ConflictResolutionStrategy) -> Unit,
  onDismiss: () -> Unit,
) {
  val localFiles = conflict.localGist.files
  val remoteFiles = conflict.remoteGist.files ?: emptyMap()
  val allFilenames =
    remember(localFiles, remoteFiles) {
      (localFiles.map { it.filename } + remoteFiles.keys).distinct().sorted()
    }

  var selectedFileIndex by remember { mutableIntStateOf(0) }
  var isSplitMode by remember { mutableStateOf(false) }

  val currentFilename =
    allFilenames.getOrElse(selectedFileIndex) { allFilenames.firstOrNull() ?: "" }
  val localContent = localFiles.find { it.filename == currentFilename }?.content ?: ""
  val remoteContent = remoteFiles[currentFilename]?.content ?: ""

  Dialog(
    onDismissRequest = { if (!isResolving) onDismiss() },
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = MaterialTheme.colorScheme.surface,
      tonalElevation = 6.dp,
      modifier =
        Modifier.fillMaxWidth(0.95f).heightIn(max = 680.dp).testTag("conflict_resolution_dialog"),
    ) {
      Column(
        modifier = Modifier.padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // Header
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Box(
            modifier =
              Modifier.size(40.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.errorContainer),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Default.Warning,
              contentDescription = stringResource(R.string.conflict_dialog_title),
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(24.dp),
            )
          }

          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = stringResource(R.string.conflict_dialog_title),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = conflict.reason,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.error,
              lineHeight = 16.sp,
            )
          }
        }

        Text(
          text = stringResource(R.string.conflict_dialog_desc),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // File tabs if multiple files
        if (allFilenames.size > 1) {
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            allFilenames.forEachIndexed { index, filename ->
              FilterChip(
                selected = selectedFileIndex == index,
                onClick = { selectedFileIndex = index },
                label = { Text(filename, maxLines = 1) },
                modifier = Modifier.testTag("conflict_file_chip_$index"),
              )
            }
          }
        }

        // View Mode Selector
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = currentFilename,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )

          Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(
              selected = !isSplitMode,
              onClick = { isSplitMode = false },
              label = { Text(stringResource(R.string.conflict_view_unified)) },
              modifier = Modifier.testTag("btn_conflict_mode_unified"),
            )
            FilterChip(
              selected = isSplitMode,
              onClick = { isSplitMode = true },
              label = { Text(stringResource(R.string.conflict_view_split)) },
              modifier = Modifier.testTag("btn_conflict_mode_split"),
            )
          }
        }

        // Diff Visualizer Box
        Box(
          modifier =
            Modifier.fillMaxWidth()
              .heightIn(min = 160.dp, max = 280.dp)
              .testTag("conflict_diff_container"),
        ) {
          if (isSplitMode) {
            SplitDiffView(oldContent = remoteContent, newContent = localContent)
          } else {
            UnifiedDiffView(oldContent = remoteContent, newContent = localContent)
          }
        }

        // Resolution Action Buttons
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          if (isResolving) {
            Row(
              modifier = Modifier.fillMaxWidth().padding(8.dp),
              horizontalArrangement = Arrangement.Center,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
              Spacer(modifier = Modifier.width(12.dp))
              Text(
                text = "Reconciling conflict...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          } else {
            // Keep Local (Force push)
            Button(
              onClick = { onResolve(ConflictResolutionStrategy.KEEP_LOCAL) },
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_conflict_keep_local"),
              colors =
                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
            ) {
              Icon(
                imageVector = Icons.Default.Upload,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(stringResource(R.string.conflict_keep_local))
            }

            // Accept Remote (Overwrite local)
            FilledTonalButton(
              onClick = { onResolve(ConflictResolutionStrategy.ACCEPT_REMOTE) },
              modifier =
                Modifier.fillMaxWidth().height(48.dp).testTag("btn_conflict_accept_remote"),
            ) {
              Icon(
                imageVector = Icons.Default.CloudDownload,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(stringResource(R.string.conflict_accept_remote))
            }

            // Save as Copy
            OutlinedButton(
              onClick = { onResolve(ConflictResolutionStrategy.SAVE_AS_COPY) },
              modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_conflict_save_copy"),
            ) {
              Icon(
                imageVector = Icons.Default.ContentCopy,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text(stringResource(R.string.conflict_save_copy))
            }

            // Dismiss Button
            TextButton(
              onClick = onDismiss,
              modifier =
                Modifier.align(Alignment.End).height(48.dp).testTag("btn_conflict_dismiss"),
            ) {
              Text(stringResource(R.string.conflict_dismiss))
            }
          }
        }
      }
    }
  }
}
