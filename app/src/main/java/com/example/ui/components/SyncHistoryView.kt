package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.entity.SyncHistoryEntity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Displays the synchronization history and audit trail of cached Gists. Highlights timestamps,
 * success/failure status badges, affected counts, and sync triggers.
 */
@Composable
fun SyncHistoryView(
  history: List<SyncHistoryEntity>,
  onClearHistory: () -> Unit,
  onDeleteEvent: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  var selectedFilter by remember { mutableStateOf("ALL") }

  val filteredHistory =
    remember(history, selectedFilter) {
      when (selectedFilter) {
        "SUCCESS" -> history.filter { it.status.equals("SUCCESS", ignoreCase = true) }
        "FAILURE" -> history.filter { !it.status.equals("SUCCESS", ignoreCase = true) }
        else -> history
      }
    }

  Surface(
    modifier = modifier.fillMaxWidth().testTag("sync_history_container"),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
      // Header: Title, Icon & Clear action
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
          Box(
            modifier =
              Modifier.size(36.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              imageVector = Icons.Default.History,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
          }
          Spacer(modifier = Modifier.width(10.dp))
          Column {
            Text(
              text = stringResource(R.string.sync_history_title),
              style = MaterialTheme.typography.titleMedium,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = stringResource(R.string.sync_history_subtitle),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        if (history.isNotEmpty()) {
          OutlinedButton(
            onClick = onClearHistory,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.testTag("sync_history_clear_button"),
          ) {
            Text(
              text = stringResource(R.string.sync_history_clear_button),
              fontSize = 12.sp,
              fontWeight = FontWeight.Medium,
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      // Filter Chips: ALL, SUCCESS, FAILED
      if (history.isNotEmpty()) {
        Row(
          modifier = Modifier.fillMaxWidth().testTag("sync_history_filter_row"),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = selectedFilter == "ALL",
            onClick = { selectedFilter = "ALL" },
            label = {
              Text("${stringResource(R.string.sync_history_filter_all)} (${history.size})")
            },
            colors = FilterChipDefaults.filterChipColors(),
            modifier = Modifier.testTag("sync_history_filter_all"),
          )
          val successCount = history.count { it.status.equals("SUCCESS", ignoreCase = true) }
          FilterChip(
            selected = selectedFilter == "SUCCESS",
            onClick = { selectedFilter = "SUCCESS" },
            label = {
              Text("${stringResource(R.string.sync_history_filter_success)} ($successCount)")
            },
            colors = FilterChipDefaults.filterChipColors(),
            modifier = Modifier.testTag("sync_history_filter_success"),
          )
          val failedCount = history.count { !it.status.equals("SUCCESS", ignoreCase = true) }
          FilterChip(
            selected = selectedFilter == "FAILURE",
            onClick = { selectedFilter = "FAILURE" },
            label = {
              Text("${stringResource(R.string.sync_history_filter_failed)} ($failedCount)")
            },
            colors = FilterChipDefaults.filterChipColors(),
            modifier = Modifier.testTag("sync_history_filter_failed"),
          )
        }

        Spacer(modifier = Modifier.height(12.dp))
      }

      // History Items List or Empty state
      AnimatedVisibility(visible = filteredHistory.isEmpty(), enter = fadeIn(), exit = fadeOut()) {
        Box(
          modifier =
            Modifier.fillMaxWidth().padding(vertical = 24.dp).testTag("sync_history_empty_state"),
          contentAlignment = Alignment.Center,
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
              imageVector = Icons.Default.Sync,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.outline,
              modifier = Modifier.size(36.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
              text = stringResource(R.string.sync_history_empty_title),
              fontWeight = FontWeight.SemiBold,
              fontSize = 14.sp,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
              text = stringResource(R.string.sync_history_empty_desc),
              fontSize = 12.sp,
              color = MaterialTheme.colorScheme.outline,
              textAlign = androidx.compose.ui.text.style.TextAlign.Center,
              modifier = Modifier.padding(horizontal = 24.dp),
            )
          }
        }
      }

      Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        filteredHistory.forEach { item ->
          SyncHistoryItemCard(item = item, onDelete = { onDeleteEvent(item.id) })
        }
      }
    }
  }
}

@Composable
private fun SyncHistoryItemCard(item: SyncHistoryEntity, onDelete: () -> Unit) {
  val isSuccess = item.status.equals("SUCCESS", ignoreCase = true)
  val formattedDate =
    remember(item.timestamp) {
      SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(item.timestamp))
    }

  Surface(
    modifier = Modifier.fillMaxWidth().testTag("sync_history_item_${item.id}"),
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 1.dp,
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .border(
            width = 1.dp,
            color =
              if (isSuccess) {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
              } else {
                MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
              },
            shape = RoundedCornerShape(12.dp),
          )
          .padding(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // Status Badge + Timestamp
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
          Surface(
            shape = RoundedCornerShape(6.dp),
            color =
              if (isSuccess) {
                MaterialTheme.colorScheme.primaryContainer
              } else {
                MaterialTheme.colorScheme.errorContainer
              },
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
              Icon(
                imageVector =
                  if (isSuccess) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                contentDescription = null,
                tint =
                  if (isSuccess) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                  } else {
                    MaterialTheme.colorScheme.onErrorContainer
                  },
                modifier = Modifier.size(14.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text =
                  if (isSuccess) {
                    stringResource(R.string.sync_history_status_success)
                  } else {
                    stringResource(R.string.sync_history_status_failure)
                  },
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color =
                  if (isSuccess) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                  } else {
                    MaterialTheme.colorScheme.onErrorContainer
                  },
              )
            }
          }

          Spacer(modifier = Modifier.width(8.dp))

          Text(
            text = formattedDate,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
          )
        }

        // Delete single entry action
        IconButton(
          onClick = onDelete,
          modifier = Modifier.size(32.dp).testTag("sync_history_delete_btn_${item.id}"),
        ) {
          Icon(
            imageVector = Icons.Default.DeleteOutline,
            contentDescription = stringResource(R.string.sync_history_delete_item_desc),
            tint = MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(6.dp))

      // Message description
      Text(
        text = item.message,
        fontSize = 13.sp,
        fontWeight = FontWeight.Normal,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
      )

      Spacer(modifier = Modifier.height(8.dp))

      // Metrics pill row
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "${stringResource(R.string.sync_history_cached_label)} ${item.cachedGistsCount}",
          fontSize = 11.sp,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          fontWeight = FontWeight.Medium,
        )
        if (item.syncedCount > 0) {
          Text(
            text = "${stringResource(R.string.sync_history_synced_label)} ${item.syncedCount}",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
          )
        }
        if (item.failedCount > 0) {
          Text(
            text = "${stringResource(R.string.sync_history_failed_label)} ${item.failedCount}",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.SemiBold,
          )
        }
        Text(
          text = "${stringResource(R.string.sync_history_trigger_label)} ${item.trigger}",
          fontSize = 11.sp,
          color = MaterialTheme.colorScheme.outline,
          fontWeight = FontWeight.Normal,
        )
      }
    }
  }
}
