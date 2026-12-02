package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.sync.GistSyncWorker

private const val MINUTES_PER_HOUR = 60L

@Composable
fun ConfigBackgroundSyncCard(
  isPeriodicSyncEnabled: Boolean,
  intervalMinutes: Long,
  isWifiOnly: Boolean,
  isOfflineOnly: Boolean,
  onPeriodicSyncEnabledChange: (Boolean) -> Unit,
  onIntervalChange: (Long) -> Unit,
  onWifiOnlyChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val formattedInterval = formatSyncIntervalLabel(intervalMinutes)

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
        .testTag("config_background_sync_card"),
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surface,
  ) {
    Column(modifier = Modifier.padding(16.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = Icons.Default.Schedule,
          contentDescription = stringResource(R.string.config_background_sync_title),
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = stringResource(R.string.config_background_sync_title),
          fontWeight = FontWeight.Bold,
          fontSize = 15.sp,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text = stringResource(R.string.config_background_sync_desc),
        fontSize = 11.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (isOfflineOnly) {
        Spacer(modifier = Modifier.height(8.dp))
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = MaterialTheme.colorScheme.errorContainer,
          modifier = Modifier.fillMaxWidth().testTag("config_sync_offline_paused_banner"),
        ) {
          Text(
            text = stringResource(R.string.config_sync_paused_offline_only),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(12.dp))

      Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
          Text(
            text = stringResource(R.string.config_periodic_sync_toggle_title),
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
          )
          Text(
            text =
              if (isPeriodicSyncEnabled) {
                stringResource(R.string.config_periodic_sync_toggle_enabled, formattedInterval)
              } else {
                stringResource(R.string.config_periodic_sync_toggle_disabled)
              },
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Switch(
          checked = isPeriodicSyncEnabled,
          onCheckedChange = onPeriodicSyncEnabledChange,
          modifier = Modifier.testTag("periodic_sync_switch"),
        )
      }

      if (isPeriodicSyncEnabled) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
          text = stringResource(R.string.config_periodic_interval_label),
          fontSize = 12.sp,
          fontWeight = FontWeight.Medium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(8.dp))
        LazyRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          items(GistSyncWorker.SUPPORTED_PERIODIC_INTERVALS_MINUTES) { option ->
            val selected = intervalMinutes == option
            FilterChip(
              selected = selected,
              onClick = { onIntervalChange(option) },
              label = {
                Text(
                  text = formatSyncIntervalLabel(option),
                  fontSize = 12.sp,
                  fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                )
              },
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.heightIn(min = 48.dp).testTag("periodic_interval_chip_$option"),
            )
          }
        }
      }

      Spacer(modifier = Modifier.height(8.dp))

      Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f).padding(end = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Default.Wifi,
            contentDescription = stringResource(R.string.config_wifi_only_title),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Column {
            Text(
              text = stringResource(R.string.config_wifi_only_title),
              fontSize = 13.sp,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = stringResource(R.string.config_wifi_only_desc),
              fontSize = 11.sp,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Switch(
          checked = isWifiOnly,
          onCheckedChange = onWifiOnlyChange,
          modifier = Modifier.testTag("wifi_only_sync_switch"),
        )
      }
    }
  }
}

@Composable
private fun formatSyncIntervalLabel(intervalMinutes: Long): String {
  return if (intervalMinutes >= MINUTES_PER_HOUR && intervalMinutes % MINUTES_PER_HOUR == 0L) {
    stringResource(R.string.config_periodic_interval_hours, intervalMinutes / MINUTES_PER_HOUR)
  } else {
    stringResource(R.string.config_periodic_interval_minutes, intervalMinutes)
  }
}
