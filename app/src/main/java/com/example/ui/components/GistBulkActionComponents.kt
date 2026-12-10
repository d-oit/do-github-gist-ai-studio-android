package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.R

@Composable
fun GistBulkActionBar(
  selectedCount: Int,
  totalCount: Int,
  onSelectAll: () -> Unit,
  onDeselectAll: () -> Unit,
  onBatchPin: () -> Unit,
  onBatchStar: () -> Unit,
  onBatchTag: () -> Unit,
  onBatchExport: () -> Unit,
  onBatchDelete: () -> Unit,
  onExitSelection: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val allSelected = selectedCount > 0 && selectedCount == totalCount

  Surface(
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.primaryContainer,
    tonalElevation = 6.dp,
    modifier =
      modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 6.dp)
        .testTag("bulk_action_bar"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
          onClick = { if (allSelected) onDeselectAll() else onSelectAll() },
          modifier =
            Modifier.size(48.dp)
              .testTag(if (allSelected) "btn_bulk_deselect_all" else "btn_bulk_select_all"),
        ) {
          Icon(
            imageVector =
              if (allSelected) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
            contentDescription =
              stringResource(
                if (allSelected) R.string.bulk_deselect_all else R.string.bulk_select_all,
              ),
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
          text = stringResource(R.string.bulk_selected_count, selectedCount),
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.testTag("bulk_selected_count"),
        )
      }

      Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.horizontalScroll(rememberScrollState()),
      ) {
        val hasSelection = selectedCount > 0
        IconButton(
          onClick = onBatchPin,
          enabled = hasSelection,
          modifier = Modifier.size(48.dp).testTag("btn_bulk_pin"),
        ) {
          Icon(
            imageVector = Icons.Default.Bookmark,
            contentDescription = stringResource(R.string.bulk_action_pin),
            tint =
              if (hasSelection) MaterialTheme.colorScheme.onPrimaryContainer
              else MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.38f),
          )
        }
        IconButton(
          onClick = onBatchStar,
          enabled = hasSelection,
          modifier = Modifier.size(48.dp).testTag("btn_bulk_star"),
        ) {
          Icon(
            imageVector = Icons.Default.Star,
            contentDescription = stringResource(R.string.bulk_action_star),
            tint =
              if (hasSelection) MaterialTheme.colorScheme.onPrimaryContainer
              else MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.38f),
          )
        }
        IconButton(
          onClick = onBatchTag,
          enabled = hasSelection,
          modifier = Modifier.size(48.dp).testTag("btn_bulk_tag"),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Filled.Label,
            contentDescription = stringResource(R.string.bulk_action_tag),
            tint =
              if (hasSelection) MaterialTheme.colorScheme.onPrimaryContainer
              else MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.38f),
          )
        }
        IconButton(
          onClick = onBatchExport,
          enabled = hasSelection,
          modifier = Modifier.size(48.dp).testTag("btn_bulk_export_zip"),
        ) {
          Icon(
            imageVector = Icons.Default.Archive,
            contentDescription = stringResource(R.string.bulk_action_export),
            tint =
              if (hasSelection) MaterialTheme.colorScheme.onPrimaryContainer
              else MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.38f),
          )
        }
        IconButton(
          onClick = onBatchDelete,
          enabled = hasSelection,
          modifier = Modifier.size(48.dp).testTag("btn_bulk_delete"),
        ) {
          Icon(
            imageVector = Icons.Default.Delete,
            contentDescription = stringResource(R.string.bulk_action_delete),
            tint =
              if (hasSelection) MaterialTheme.colorScheme.error
              else MaterialTheme.colorScheme.error.copy(alpha = 0.38f),
          )
        }
        IconButton(
          onClick = onExitSelection,
          modifier = Modifier.size(48.dp).testTag("btn_bulk_exit"),
        ) {
          Icon(
            imageVector = Icons.Default.Close,
            contentDescription = stringResource(R.string.bulk_exit),
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
      }
    }
  }
}

@Composable
fun GistBatchTagDialog(
  onConfirm: (String) -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var tagText by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = stringResource(R.string.bulk_tag_dialog_title),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
      )
    },
    text = {
      Column {
        Text(
          text = stringResource(R.string.bulk_tag_dialog_desc),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedTextField(
          value = tagText,
          onValueChange = { tagText = it },
          placeholder = { Text(stringResource(R.string.bulk_tag_placeholder)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("input_bulk_tag"),
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          if (tagText.isNotBlank()) {
            onConfirm(tagText.trim())
          }
        },
        enabled = tagText.isNotBlank(),
        modifier = Modifier.testTag("btn_confirm_bulk_tag"),
      ) {
        Text(stringResource(R.string.bulk_tag_confirm), fontWeight = FontWeight.Bold)
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.testTag("btn_cancel_bulk_tag")) {
        Text(stringResource(R.string.delete_dialog_cancel))
      }
    },
    shape = RoundedCornerShape(24.dp),
    properties = DialogProperties(usePlatformDefaultWidth = false),
    modifier = modifier.fillMaxWidth(0.92f).widthIn(max = 420.dp).testTag("dialog_bulk_tag"),
  )
}

@Composable
fun GistBatchDeleteDialog(
  count: Int,
  onConfirm: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = stringResource(R.string.bulk_delete_dialog_title),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
      )
    },
    text = {
      Text(
        text = stringResource(R.string.bulk_delete_dialog_message, count),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    },
    confirmButton = {
      TextButton(onClick = onConfirm, modifier = Modifier.testTag("btn_confirm_bulk_delete")) {
        Text(
          text = stringResource(R.string.delete_dialog_confirm),
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.error,
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.testTag("btn_cancel_bulk_delete")) {
        Text(
          text = stringResource(R.string.delete_dialog_cancel),
          fontWeight = FontWeight.Medium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    shape = RoundedCornerShape(24.dp),
    properties = DialogProperties(usePlatformDefaultWidth = false),
    modifier = modifier.fillMaxWidth(0.92f).widthIn(max = 420.dp).testTag("dialog_bulk_delete"),
  )
}
