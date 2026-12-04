package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.repository.SyncStatus

@Suppress("UNUSED_PARAMETER")
@Composable
fun GistHubTopAppBar(
  isSearchExpanded: Boolean = false,
  onToggleSearch: () -> Unit = {},
  searchQuery: String = "",
  onSearchQueryChange: (String) -> Unit = {},
  isRefreshing: Boolean,
  onRefresh: () -> Unit,
  lastSyncTime: Long = 0L,
  syncStatus: SyncStatus = SyncStatus.Idle,
  isOfflineOnly: Boolean = false,
  onToggleOfflineOnly: (() -> Unit)? = null,
  token: String = "",
  ownerLogin: String = "",
  onAuthStatusClick: (() -> Unit)? = null,
  onDirectImportClick: (() -> Unit)? = null,
) {
  Column(
    modifier =
      Modifier.fillMaxWidth()
        .background(MaterialTheme.colorScheme.background)
        .statusBarsPadding()
        .padding(horizontal = 16.dp, vertical = 8.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(
        modifier = Modifier.weight(1f).padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
      ) {
        // Logo / Icon
        Box(
          modifier =
            Modifier.size(40.dp)
              .clip(RoundedCornerShape(12.dp))
              .background(
                brush =
                  Brush.linearGradient(
                    colors =
                      listOf(
                        MaterialTheme.colorScheme.primary,
                        MaterialTheme.colorScheme.secondary,
                      ),
                  ),
              ),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.Default.Code,
            contentDescription = "Gist Logo",
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(24.dp),
          )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "do-gist-hub",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            letterSpacing = (-0.5).sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag("top_bar_title"),
          )
          Text(
            text = "offline-first sync",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        // Global Offline-Only Mode Toggle
        IconButton(
          onClick = { onToggleOfflineOnly?.invoke() },
          modifier = Modifier.testTag("offline_only_toggle"),
        ) {
          Icon(
            imageVector = Icons.Default.CloudOff,
            contentDescription =
              if (isOfflineOnly) "Disable Offline-Only Mode" else "Enable Offline-Only Mode",
            tint =
              if (isOfflineOnly) MaterialTheme.colorScheme.error
              else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
          )
        }

        if (onDirectImportClick != null) {
          IconButton(
            onClick = onDirectImportClick,
            modifier = Modifier.testTag("direct_import_button"),
          ) {
            Icon(
              imageVector = Icons.Default.Download,
              contentDescription = "Direct Import",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
          }
        }

        // Refresh/Sync button
        IconButton(onClick = onRefresh, modifier = Modifier.testTag("refresh_button")) {
          if (isRefreshing) {
            CircularProgressIndicator(
              modifier = Modifier.size(20.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.primary,
            )
          } else {
            Icon(
              imageVector = Icons.Default.Refresh,
              contentDescription = "Refresh",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }
    }

    Spacer(modifier = Modifier.height(if (onAuthStatusClick != null) 2.dp else 6.dp))

    // Account Badge & Last Synced Status Row
    Row(
      modifier = Modifier.fillMaxWidth().testTag("top_bar_status_row"),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (onAuthStatusClick != null) {
        AuthStatusIndicatorChip(token = token, ownerLogin = ownerLogin, onClick = onAuthStatusClick)
      }

      SyncStatusBar(
        lastSyncTime = lastSyncTime,
        syncStatus = syncStatus,
        isOfflineOnly = isOfflineOnly,
        modifier = Modifier.weight(1f),
      )
    }

    AnimatedVisibility(visible = isOfflineOnly) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("top_bar_offline_banner"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
              imageVector = Icons.Default.CloudOff,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.size(16.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = "OFFLINE-ONLY MODE (Sync Paused)",
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
          }
          Text(
            text = "Tap to resume",
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.clickable { onToggleOfflineOnly?.invoke() },
          )
        }
      }
    }
  }
}

@Composable
fun GistHubBottomBar(activeTab: String, onTabSelected: (String) -> Unit) {
  Surface(
    modifier = Modifier.fillMaxWidth(),
    color = MaterialTheme.colorScheme.surface,
    tonalElevation = 3.dp,
    border =
      BorderStroke(
        width = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
      ),
  ) {
    Row(
      modifier =
        Modifier.fillMaxWidth()
          .navigationBarsPadding()
          .height(72.dp)
          .padding(horizontal = 8.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.SpaceAround,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      TabButton(
        label = "Home",
        icon = Icons.Default.Home,
        isActive = activeTab == "home",
        onClick = { onTabSelected("home") },
        modifier = Modifier.testTag("tab_home"),
      )
      TabButton(
        label = "Vault",
        icon = Icons.Default.FolderOpen,
        isActive = activeTab == "vault",
        onClick = { onTabSelected("vault") },
        modifier = Modifier.testTag("tab_vault"),
      )
      TabButton(
        label = "Sync",
        icon = Icons.Default.Sync,
        isActive = activeTab == "sync",
        onClick = { onTabSelected("sync") },
        modifier = Modifier.testTag("tab_sync"),
      )
      TabButton(
        label = "Config",
        icon = Icons.Default.Settings,
        isActive = activeTab == "config",
        onClick = { onTabSelected("config") },
        modifier = Modifier.testTag("tab_config"),
      )
    }
  }
}

@Composable
fun TabButton(
  label: String,
  icon: ImageVector,
  isActive: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier =
      modifier
        .width(72.dp)
        .clip(RoundedCornerShape(16.dp))
        .clickable(onClick = onClick)
        .padding(vertical = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Box(
      modifier =
        Modifier.width(56.dp)
          .height(32.dp)
          .clip(RoundedCornerShape(16.dp))
          .background(
            if (isActive) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
          ),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint =
          if (isActive) MaterialTheme.colorScheme.onPrimaryContainer
          else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(22.dp),
      )
    }
    Spacer(modifier = Modifier.height(4.dp))
    Text(
      text = label,
      fontSize = 11.sp,
      fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
      color =
        if (isActive) MaterialTheme.colorScheme.onSurface
        else MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}
